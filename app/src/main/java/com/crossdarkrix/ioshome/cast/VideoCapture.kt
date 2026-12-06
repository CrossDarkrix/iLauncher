package com.crossdarkrix.ioshome.cast

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.Build
import android.view.Surface

/**
 * 画面を MediaProjection → MediaCodec (H.264) でエンコードし、
 * MirrorSender へ流すパイプライン。
 *
 * エンコーダの出力は Annex-B 形式。SPS/PPS はコーデック設定パケット
 * (avcC) として先に送り、フレームは SPS/PPS と AUD を除いて AVCC 形式に
 * 直してから送る。
 */
internal class VideoCapture(
    private val projection: MediaProjection,
    private val width: Int,
    private val height: Int,
    private val densityDpi: Int,
    private val log: (String) -> Unit,
) {
    // 送信先は受信機ごとの MirrorSender の集合 (マルチキャスト対応)。
    // セッションの再接続のたびに付け外しされる。送信先が居ない間は
    // フレームを捨てる (受信機が居ないので捨てて正しく、再接続時に
    // コーデック設定とキーフレームから送り直すので予測チェーンの
    // 問題も起きない)。1 つの送信先が落ちても他は影響を受けない。
    private val mirrors = HashSet<MirrorSender>()
    private val mirrorsLock = Any()

    private fun mirrorSnapshot(): List<MirrorSender> =
        synchronized(mirrorsLock) { ArrayList(mirrors) }
    private var codec: MediaCodec? = null
    private var display: VirtualDisplay? = null
    private var thread: Thread? = null

    @Volatile
    private var running = false

    // エンコードループの世代。resize() で作り直すたびに進め、
    // 古いループは自分の世代が終わったのを見て抜ける。
    @Volatile
    private var gen = 0

    @Volatile
    private var curW: Int = width

    @Volatile
    private var curH: Int = height

    fun currentSize(): Pair<Int, Int> = Pair(curW, curH)

    private fun createEncoder(w: Int, h: Int): MediaCodec {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
            )
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1) // 1秒: 落下時の復帰を早める
            // 低遅延指定: エンコーダ内部のフレーム滞留を最小にして
            // 音声とのズレともっさり感を減らす (対応しない機種では無視される)。
            setInteger(MediaFormat.KEY_LATENCY, 0)
            setInteger(MediaFormat.KEY_PRIORITY, 0) // 0 = リアルタイム優先
            setInteger(MediaFormat.KEY_OPERATING_RATE, FRAME_RATE)
            // コーデック内部で入力を 60fps に間引く指定。エンコード
            // 前の間引きなので予測チェーンは壊れない (アプリ側で
            // 出力フレームを捨てると壊れる - v0.3.4 で実証)。
            setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, FRAME_RATE.toFloat())
            // CBR: VBR だと動きの激しい場面で瞬間ビットレートが
            // 目標の数倍に跳ねて WiFi が詰まり、滞留が数百msに育つ
            // (v0.3.2 の lag ログで実測)。CBR でバーストを抑える。
            setInteger(
                MediaFormat.KEY_BITRATE_MODE,
                MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
            )
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        return enc
    }

    private fun cappedSurface(enc: MediaCodec): Surface {
        val s = enc.createInputSurface()
        if (Build.VERSION.SDK_INT >= 30) {
            // 120Hz 機で上限なく生産させると、全画面動画のような
            // 重い場面で処理が追いつかず滞留が数百msに育つ (実測)。
            // 生産側へ 60fps を申告して頭打ちにする。
            runCatching {
                s.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
            }
        }
        return s
    }

    @Volatile
    var failed: Boolean = false
        private set

    /** 現在の送信先で送信に失敗した (回線切断)。セッション側が再接続を判断する。 */
    @Volatile
    var sinkFailed: Boolean = false
        private set

    // 直近のコーデック設定。再接続時に新しい送信先へ送り直すために保持する。
    @Volatile
    private var lastSps: ByteArray? = null

    @Volatile
    private var lastPps: ByteArray? = null

    /**
     * 送信先を取り付ける (接続・再接続時)。保持しているコーデック設定を
     * すぐ送り、次フレームをキーフレームにするよう要求する。
     * 複数の送信先を同時に取り付けられる (マルチキャスト)。
     */
    fun attachMirror(m: MirrorSender) {
        synchronized(mirrorsLock) { mirrors.add(m) }
        sinkFailed = false
        val sps = lastSps
        val pps = lastPps
        if (sps != null && pps != null) {
            try {
                m.sendCodecConfig(sps, pps, curW, curH)
            } catch (e: Exception) {
                onSinkError(m, e)
            }
        }
        requestSyncFrame()
    }

    /** 送信先を外す (セッション終了・再接続の片付け時)。 */
    fun detachMirror(m: MirrorSender) {
        synchronized(mirrorsLock) { mirrors.remove(m) }
    }

    /** 次の出力フレームをキーフレームにするようエンコーダへ要求する。 */
    fun requestSyncFrame() {
        try {
            codec?.setParameters(android.os.Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            })
        } catch (e: Exception) {
            // 対応しないエンコーダでは無視する (I フレーム間隔 1 秒で自然に復帰する)。
        }
    }

    /** コーデック設定を保持し、取り付いている全送信先へ送る。 */
    private fun onCodecConfig(sps: ByteArray, pps: ByteArray, w: Int, h: Int) {
        lastSps = sps
        lastPps = pps
        for (m in mirrorSnapshot()) {
            try {
                m.sendCodecConfig(sps, pps, w, h)
            } catch (e: Exception) {
                onSinkError(m, e)
            }
        }
    }

    /**
     * 送信先の切断を記録する。その送信先だけを外し、エンコードと
     * 他の送信先への送信は止めない (フレームは残りの送信先へ流れ続ける)。
     */
    private fun onSinkError(m: MirrorSender, e: Exception) {
        val removed = synchronized(mirrorsLock) { mirrors.remove(m) }
        if (removed) {
            m.markFailed()
            sinkFailed = true
            log(L10n.t("[video] 送信先が切断されました: ${e.message}", "[video] sink disconnected: ${e.message}"))
        }
    }

    fun start() {
        val enc = createEncoder(curW, curH)
        val surface = cappedSurface(enc)
        enc.start()
        codec = enc
        display = projection.createVirtualDisplay(
            "airplay-cast-video",
            curW, curH, densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            surface, null, null,
        )
        running = true
        val g = ++gen
        thread = Thread { encodeLoop(enc, g, curW, curH) }.apply {
            isDaemon = true
            this.name = "airplay-cast-video"
            start()
        }
        log(L10n.t("[video] エンコーダ開始: ${curW}x$curH ${BIT_RATE / 1000}kbps", "[video] encoder started: ${curW}x$curH ${BIT_RATE / 1000}kbps"))
    }

    /**
     * 画面の回転に追従する。VirtualDisplay を新しい寸法にリサイズし、
     * エンコーダを作り直して、新しいコーデック設定 (SPS/PPS + 寸法) を
     * 受信機へ送る。受信機は設定パケットを受けてデコーダを作り直すので、
     * 横画面では横画面の解像度のまま送れる。
     */
    fun resize(newW: Int, newH: Int) {
        if (!running || (newW == curW && newH == curH)) return
        val oldThread = thread
        val oldCodec = codec
        gen++
        try {
            oldThread?.join(800)
        } catch (e: Exception) {
        }
        try {
            oldCodec?.stop()
        } catch (e: Exception) {
        }
        try {
            oldCodec?.release()
        } catch (e: Exception) {
        }
        try {
            val enc = createEncoder(newW, newH)
            val surface = cappedSurface(enc)
            enc.start()
            codec = enc
            display?.resize(newW, newH, densityDpi)
            display?.surface = surface
            curW = newW
            curH = newH
            val g = gen
            thread = Thread { encodeLoop(enc, g, newW, newH) }.apply {
                isDaemon = true
                this.name = "airplay-cast-video"
                start()
            }
            log(L10n.t("[video] サイズ変更: ${newW}x$newH", "[video] resized: ${newW}x$newH"))
        } catch (e: Exception) {
            log(L10n.t("[video] サイズ変更に失敗: ${e.message}", "[video] resize failed: ${e.message}"))
            failed = true
        }
    }

    private fun encodeLoop(enc: MediaCodec, g: Int, w: Int, h: Int) {
        val info = MediaCodec.BufferInfo()
        var configSent = false
        var framesSeen = 0
        try {
            while (running && gen == g) {
                val idx = enc.dequeueOutputBuffer(info, 10_000)
                when {
                    idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = enc.outputFormat
                        val sps = f.getByteBuffer("csd-0")
                        val pps = f.getByteBuffer("csd-1")
                        if (sps != null && pps != null) {
                            onCodecConfig(stripStartCode(toBytes(sps)), stripStartCode(toBytes(pps)), w, h)
                            configSent = true
                        }
                    }
                    idx >= 0 -> {
                        try {
                            val buf = enc.getOutputBuffer(idx)
                            if (buf != null && info.size > 0) {
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                buf.get(bytes)
                                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                    val (sps, pps) = extractParameterSets(bytes)
                                    if (sps != null && pps != null) {
                                        onCodecConfig(sps, pps, w, h)
                                        configSent = true
                                    }
                                } else if (configSent) {
                                    val (avcc, isKey) = annexBToAVCC(bytes)
                                    if (avcc.isNotEmpty()) {
                                        framesSeen++
                                        if (framesSeen <= 3 || framesSeen % 300 == 0) {
                                            // このフレームが撮影されてから
                                            // エンコーダを出るまでの滞留。
                                            val lagMs = (System.nanoTime() / 1000 - info.presentationTimeUs) / 1000
                                            if (info.presentationTimeUs > 0 && lagMs in 0..10_000) {
                                                log("[video] encoder lag: ${lagMs}ms (frame #$framesSeen)")
                                            }
                                        }
                                        for (m in mirrorSnapshot()) {
                                            try {
                                                m.sendFrame(avcc, isKey)
                                            } catch (e: Exception) {
                                                onSinkError(m, e)
                                            }
                                        }
                                    }
                                }
                            }
                        } finally {
                            enc.releaseOutputBuffer(idx, false)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (running && gen == g) {
                log(L10n.t("[video] エンコード/送信エラー: ${e.message}", "[video] encode/send error: ${e.message}"))
                failed = true
            }
        }
    }

    fun stop() {
        running = false
        try {
            thread?.join(800)
        } catch (e: Exception) {
            // 終了時の例外は無視する。
        }
        thread = null
        try {
            display?.release()
        } catch (e: Exception) {
        }
        display = null
        try {
            codec?.stop()
        } catch (e: Exception) {
        }
        try {
            codec?.release()
        } catch (e: Exception) {
        }
        codec = null
    }

    companion object {
        private const val BIT_RATE = 6_000_000
        private const val FRAME_RATE = 60

        private fun toBytes(buf: java.nio.ByteBuffer): ByteArray {
            val dup = buf.duplicate()
            val out = ByteArray(dup.remaining())
            dup.get(out)
            return out
        }

        /** 先頭の Annex-B スタートコードを取り除く。 */
        fun stripStartCode(nal: ByteArray): ByteArray {
            if (nal.size >= 4 && nal[0].toInt() == 0 && nal[1].toInt() == 0 &&
                nal[2].toInt() == 0 && nal[3].toInt() == 1
            ) {
                return nal.copyOfRange(4, nal.size)
            }
            if (nal.size >= 3 && nal[0].toInt() == 0 && nal[1].toInt() == 0 && nal[2].toInt() == 1) {
                return nal.copyOfRange(3, nal.size)
            }
            return nal
        }

        /** Annex-B の塊を NAL 単位に割る (スタートコードなしの生 NAL を返す)。 */
        fun splitAnnexB(data: ByteArray): List<ByteArray> {
            val nals = ArrayList<ByteArray>()
            var start = -1
            var i = 0
            fun startCodeLen(at: Int): Int {
                if (at + 4 <= data.size && data[at].toInt() == 0 && data[at + 1].toInt() == 0 &&
                    data[at + 2].toInt() == 0 && data[at + 3].toInt() == 1
                ) return 4
                if (at + 3 <= data.size && data[at].toInt() == 0 && data[at + 1].toInt() == 0 &&
                    data[at + 2].toInt() == 1
                ) return 3
                return 0
            }
            while (i < data.size) {
                val sc = startCodeLen(i)
                if (sc > 0) {
                    if (start >= 0 && i > start) nals.add(data.copyOfRange(start, i))
                    start = i + sc
                    i += sc
                } else {
                    i++
                }
            }
            if (start >= 0 && data.size > start) nals.add(data.copyOfRange(start, data.size))
            return nals
        }

        /** Annex-B のフレームを AVCC (BE 長 + NAL) に変換し、IDR かどうかも返す。 */
        fun annexBToAVCC(data: ByteArray): Pair<ByteArray, Boolean> {
            val out = java.io.ByteArrayOutputStream()
            var isKey = false
            for (nal in splitAnnexB(data)) {
                if (nal.isEmpty()) continue
                val type = nal[0].toInt() and 0x1F
                when (type) {
                    7, 8, 9 -> continue // SPS / PPS / AUD はフレームに入れない
                    5 -> isKey = true
                }
                out.write((nal.size ushr 24) and 0xFF)
                out.write((nal.size ushr 16) and 0xFF)
                out.write((nal.size ushr 8) and 0xFF)
                out.write(nal.size and 0xFF)
                out.write(nal)
            }
            return Pair(out.toByteArray(), isKey)
        }

        /** コーデック設定バッファから SPS/PPS を取り出す。 */
        fun extractParameterSets(data: ByteArray): Pair<ByteArray?, ByteArray?> {
            var sps: ByteArray? = null
            var pps: ByteArray? = null
            for (nal in splitAnnexB(data)) {
                if (nal.isEmpty()) continue
                when (nal[0].toInt() and 0x1F) {
                    7 -> sps = nal
                    8 -> pps = nal
                }
            }
            return Pair(sps, pps)
        }
    }
}
