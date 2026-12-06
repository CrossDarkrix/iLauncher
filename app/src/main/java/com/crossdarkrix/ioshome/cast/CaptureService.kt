package com.crossdarkrix.ioshome.cast

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Point
import android.view.WindowManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 端末の再生音声を AudioPlaybackCapture で掴み、AirPlay で送る
 * フォアグラウンドサービス。v0.4.0 から複数受信機への同時送信
 * (マルチキャスト) に対応する。
 *
 * 構造: キャプチャ側 (投影・AudioRecord・エンコーダ) はサービスが
 * 1 つだけ保持して全セッションで共有し、ネットワークセッションは
 * 受信機ごとに TargetSession が独立に持つ (接続・再接続・見張りは
 * 台ごと)。PCM はキャプチャスレッドが全セッションのストリーマへ
 * 配り、映像はエンコード済みフレームを VideoCapture が全セッションの
 * MirrorSender へ配る。
 */
class CaptureService : Service() {

    /** 送信先 1 台分。 */
    private data class Target(val host: String, val port: Int, val name: String)

    private var sessionThread: Thread? = null
    private var captureThread: Thread? = null
    private var rotationThread: Thread? = null

    private val sessions = CopyOnWriteArrayList<TargetSession>()

    /** PCM の配り先 (接続中の全ストリーマ)。キャプチャスレッドが読む。 */
    private val activeStreamers = CopyOnWriteArrayList<LiveAirPlayStreamer>()

    @Volatile
    private var video: VideoCapture? = null
    private val videoLock = Any()

    private var record: AudioRecord? = null
    private var projection: MediaProjection? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val cleaned = AtomicBoolean(true)

    @Volatile
    private var capturing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL, "AirPlay Cast", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCast()
            return START_NOT_STICKY
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra(EXTRA_DATA) as? Intent
        val targets = parseTargets(intent)
        val mode = intent?.getIntExtra(EXTRA_MODE, MODE_AUDIO_ONLY) ?: MODE_AUDIO_ONLY
        if (data == null || targets.isEmpty()) {
            LiveCast.log(L10n.t("開始パラメータ不足のため中止しました", "Aborted: missing start parameters"))
            stopSelf()
            return START_NOT_STICKY
        }
        LiveCast.receiverName = targets.joinToString(", ") { it.name }
        startForegroundWithNotification(LiveCast.receiverName)
        cleaned.set(false)
        sessionThread = Thread { runSession(resultCode, data, targets, mode) }.apply {
            isDaemon = true
            this.name = "airplay-cast-session"
            start()
        }
        return START_NOT_STICKY
    }

    /** EXTRA_TARGETS (改行区切り "host\tport\tname") を解く。旧形式の単一指定も受ける。 */
    private fun parseTargets(intent: Intent?): List<Target> {
        val out = ArrayList<Target>()
        val encoded = intent?.getStringExtra(EXTRA_TARGETS)
        if (!encoded.isNullOrEmpty()) {
            for (line in encoded.split("\n")) {
                val parts = line.split("\t")
                if (parts.size >= 3) {
                    val port = parts[1].toIntOrNull() ?: 7000
                    out.add(Target(parts[0], port, parts[2]))
                }
            }
        }
        if (out.isEmpty()) {
            val host = intent?.getStringExtra(EXTRA_HOST) ?: ""
            if (host.isNotEmpty()) {
                val port = intent?.getIntExtra(EXTRA_PORT, 7000) ?: 7000
                val name = intent?.getStringExtra(EXTRA_NAME) ?: host
                out.add(Target(host, port, name))
            }
        }
        return out
    }

    private fun startForegroundWithNotification(name: String) {
        val notif = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("AirPlay Cast")
            .setContentText(L10n.t("送信中: $name", "Casting: $name"))
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun runSession(resultCode: Int, data: Intent, targets: List<Target>, mode: Int) {
        val withAudio = mode != MODE_VIDEO_ONLY
        val withVideo = mode != MODE_AUDIO_ONLY
        LiveCast.service = this
        LiveCast.running = true
        try {
            val names = targets.joinToString(", ") { it.name }
            LiveCast.updateStatus(L10n.t("接続中: $names", "Connecting: $names"))
            LiveCast.log(L10n.t(
                "接続開始: ${targets.size} 台 (${targets.joinToString { "${it.host}:${it.port} (${it.name})" }})",
                "Connecting to ${targets.size} receiver(s): ${targets.joinToString { "${it.host}:${it.port} (${it.name})" }}",
            ))

            val wm = applicationContext.getSystemService(WifiManager::class.java)
            wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "ilauncher-cast")
                ?.apply { setReferenceCounted(false); acquire() }

            val mpm = getSystemService(MediaProjectionManager::class.java)
            val proj = mpm?.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException(L10n.t("MediaProjection を取得できませんでした", "Could not get a MediaProjection"))
            projection = proj
            proj.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    LiveCast.log(L10n.t("画面共有の許可が取り消されました", "Screen sharing permission was revoked"))
                    stopCast()
                }
            }, null)

            var rec: AudioRecord? = null
            if (withAudio) {
                rec = buildRecorder(proj)
                record = rec
                if (rec.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException(L10n.t("AudioRecord の初期化に失敗しました", "Failed to initialize AudioRecord"))
                }
            }

            // キャプチャ側 (投影・録音・エンコーダ) は再接続をまたいで
            // 生かし続け、ネットワークセッションだけを作り直す。
            // 投影を止めると許可を取り直さないと再開できないため、
            // 回線断で cleanup まで落とすと自動復帰できない。
            capturing = true
            if (withAudio && rec != null) {
                rec.startRecording()
                val r = rec
                captureThread = Thread { captureLoop(r) }.apply {
                    isDaemon = true
                    this.name = "airplay-cast-capture"
                    start()
                }
            }

            for (t in targets) {
                val s = TargetSession(t, withAudio, withVideo, proj)
                sessions.add(s)
                s.start()
            }
            // 全セッションは capturing が落ちるまで自律的に回る。
            while (capturing) {
                Thread.sleep(200)
            }
            for (s in sessions) {
                try {
                    s.thread?.join(1500)
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
            LiveCast.log(L10n.t("エラー: ${e.message}", "Error: ${e.message}"))
        } finally {
            cleanup()
        }
    }

    /**
     * 共有エンコーダを用意し、m を送信先として取り付ける。
     * 最初のセッションが作って開始し、以降は既存のものへ取り付ける。
     */
    private fun videoForSession(m: MirrorSender, proj: MediaProjection): VideoCapture {
        synchronized(videoLock) {
            var vc = video
            if (vc == null) {
                val (vw, vh) = scaledScreenSize()
                vc = VideoCapture(
                    proj, vw, vh, resources.displayMetrics.densityDpi,
                ) { LiveCast.log(it) }
                video = vc
                vc.attachMirror(m)
                vc.start()
                rotationThread = Thread { rotationLoop(vc) }.apply {
                    isDaemon = true
                    this.name = "airplay-cast-rotation"
                    start()
                }
                return vc
            }
            vc.attachMirror(m)
            return vc
        }
    }

    /** 実画面サイズを、長辺 1280 以下・偶数寸法に丸める。 */
    private fun scaledScreenSize(): Pair<Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        val point = Point()
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealSize(point)
        var w = if (point.x > 0) point.x else 720
        var h = if (point.y > 0) point.y else 1280
        val maxDim = 1280
        val m = maxOf(w, h)
        if (m > maxDim) {
            w = w * maxDim / m
            h = h * maxDim / m
        }
        return Pair(w / 2 * 2, h / 2 * 2)
    }

    /** 画面回転に追従して映像サイズを実画面に合わせる (約0.7秒ごと)。 */
    private fun rotationLoop(vc: VideoCapture) {
        while (capturing) {
            try {
                Thread.sleep(700)
            } catch (e: InterruptedException) {
                return
            }
            if (!capturing) return
            try {
                val (w, h) = scaledScreenSize()
                val (cw, ch) = vc.currentSize()
                if (w != cw || h != ch) {
                    vc.resize(w, h)
                }
            } catch (e: Exception) {
                // サイズ監視の一時的な失敗は無視する。
            }
        }
    }

    private fun buildRecorder(proj: MediaProjection): AudioRecord {
        val config = AudioPlaybackCaptureConfiguration.Builder(proj)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(44100)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(
            44100, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT
        )
        val bufSize = maxOf(minBuf, 352 * 2 * 2 * 16)
        return AudioRecord.Builder()
            .setAudioPlaybackCaptureConfig(config)
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufSize)
            .build()
    }

    private fun captureLoop(rec: AudioRecord) {
        val buf = ShortArray(2048)
        while (capturing) {
            val n = try {
                rec.read(buf, 0, buf.size)
            } catch (e: Exception) {
                -1
            }
            if (n > 0) {
                // 接続中の全ストリーマへ同じ PCM を配る。再接続の合間で
                // 居ないセッションの分は単に届かない (その間は捨てる)。
                for (stm in activeStreamers) {
                    stm.offer(buf, n)
                }
            } else if (n < 0) {
                LiveCast.log(L10n.t("キャプチャ読み取りエラー: $n", "Capture read error: $n"))
                break
            }
        }
    }

    /** 音量 (0.0〜1.0) を全セッションへ送る。 */
    fun applyVolume(f: Float) {
        for (s in sessions) s.applyVolume(f)
    }

    /** セッション側の状態変化に合わせて全体の状態表示を組み直す。 */
    private fun refreshStatus() {
        val casting = sessions.filter { it.state == STATE_CASTING }.map { it.target.name }
        val waiting = sessions.filter { it.state == STATE_WAITING }.map { it.target.name }
        when {
            casting.isNotEmpty() -> LiveCast.updateStatus(
                L10n.t("送信中: ${casting.joinToString(", ")}", "Casting: ${casting.joinToString(", ")}")
            )
            waiting.isNotEmpty() -> LiveCast.updateStatus(
                L10n.t("再接続待機中: ${waiting.joinToString(", ")}", "Waiting to reconnect: ${waiting.joinToString(", ")}")
            )
            sessions.isNotEmpty() -> LiveCast.updateStatus(
                L10n.t("接続中: ${sessions.joinToString(", ") { it.target.name }}", "Connecting: ${sessions.joinToString(", ") { it.target.name }}")
            )
        }
    }

    fun stopCast() {
        capturing = false
        for (s in sessions) s.stopNetwork()
        try {
            video?.stop()
        } catch (e: Exception) {
            // 終了時の例外は無視する。
        }
        // streamLive が戻れば session スレッド側で cleanup が走る。
        // 接続途中で止められた場合はこちらでも掃除する。
        if (sessionThread?.isAlive != true) cleanup()
    }

    private fun cleanup() {
        if (!cleaned.compareAndSet(false, true)) return
        capturing = false
        for (s in sessions) s.stopNetwork()
        sessions.clear()
        activeStreamers.clear()
        try {
            record?.stop()
        } catch (e: Exception) {
        }
        try {
            record?.release()
        } catch (e: Exception) {
        }
        record = null
        try {
            video?.stop()
        } catch (e: Exception) {
        }
        video = null
        rotationThread?.interrupt()
        rotationThread = null
        try {
            projection?.stop()
        } catch (e: Exception) {
        }
        projection = null
        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (e: Exception) {
        }
        wifiLock = null
        LiveCast.running = false
        LiveCast.service = null
        LiveCast.updateStatus(L10n.t("待機中", "Idle"))
        LiveCast.log(L10n.t("送信を終了しました", "Casting finished"))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopCast()
        super.onDestroy()
    }

    /**
     * 受信機 1 台分のネットワークセッション。
     *
     * 接続→送信→切断→再接続のループを自分のスレッドで回す。
     * 作るのはネットワーク側だけ (AirPlaySender / LiveAirPlayStreamer /
     * MirrorSender)。キャプチャ側はサービス共有のものを借りる。
     */
    private inner class TargetSession(
        val target: Target,
        private val withAudio: Boolean,
        private val withVideo: Boolean,
        private val proj: MediaProjection,
    ) {
        var thread: Thread? = null

        @Volatile
        var state: Int = STATE_CONNECTING

        @Volatile
        private var sender: AirPlaySender? = null

        @Volatile
        private var streamer: LiveAirPlayStreamer? = null

        @Volatile
        private var mirror: MirrorSender? = null

        // 再接続の試行番号。終わった試行の付随スレッドを止めるのに使う。
        @Volatile
        private var gen = 0

        fun start() {
            thread = Thread { loop() }.apply {
                isDaemon = true
                this.name = "airplay-cast-target-${target.name}"
                start()
            }
        }

        private fun loop() {
            var attempt = 0
            while (capturing) {
                attempt++
                try {
                    if (attempt > 1) {
                        LiveCast.log(L10n.t(
                            "再接続します ($attempt 回目): ${target.host}:${target.port} (${target.name})",
                            "Reconnecting (attempt $attempt): ${target.host}:${target.port} (${target.name})",
                        ))
                    }
                    state = STATE_CONNECTING
                    refreshStatus()
                    attempt()
                } catch (e: Exception) {
                    LiveCast.log(L10n.t("エラー (${target.name}): ${e.message}", "Error (${target.name}): ${e.message}"))
                }
                if (!capturing) break
                // 回線断で終わった。少し待ってから再接続する
                // (停止ボタンに即応するため小刻みに寝る)。
                state = STATE_WAITING
                refreshStatus()
                val waitMs = minOf(3000L * attempt, 15_000L)
                var waited = 0L
                while (capturing && waited < waitMs) {
                    Thread.sleep(200)
                    waited += 200
                }
            }
        }

        /**
         * 1 回分の接続・送信。ネットワークが切れたら例外か正常復帰で
         * 戻るので、呼び出し側 (再接続ループ) が capturing を見て
         * 再試行を判断する。
         */
        private fun attempt() {
            val myGen = ++gen
            val snd = AirPlaySender(target.host, target.port, 0) { LiveCast.log(it) }
            sender = snd
            var mir: MirrorSender? = null
            var stm: LiveAirPlayStreamer? = null
            try {
                snd.connect(setupAudio = withAudio)
                if (withAudio) {
                    if (snd.announceMode) {
                        // 初代 AirTunes 方式にメタデータ (DMAP) の概念はなく、
                        // 送ると 400 で弾かれるだけなので送らない。
                        LiveCast.log(L10n.t(
                            "初代 AirTunes 方式のため、メタデータは送りません (${target.name})",
                            "Skipping metadata for the original AirTunes dialect (${target.name})",
                        ))
                    } else {
                        snd.sendMetadata(L10n.t("Android の音声", "Android audio"), "AirPlay Cast", "AirPlay Cast", "")
                    }
                    applyVolume(LiveCast.volumeF)
                }

                if (withAudio) {
                    stm = LiveAirPlayStreamer(snd, target.host) { LiveCast.log(it) }
                    streamer = stm
                    activeStreamers.add(stm)
                }

                if (withVideo && snd.announceMode) {
                    // 初代 AirTunes 方式は音声のみの規格。映像ストリーム (type 110)
                    // を開こうとすると受信機が bplist でない応答を返し、セッション
                    // ごと落ちるので、映像は送らず音声のみで続ける。
                    LiveCast.log(L10n.t(
                        "この受信機 (初代 AirTunes 方式) は音声のみ対応のため、映像は送りません (${target.name})",
                        "This receiver (original AirTunes) is audio-only; sending audio only (${target.name})",
                    ))
                }

                var feedbackThread: Thread? = null
                var watchdogThread: Thread? = null
                if (withVideo && !snd.announceMode) {
                    val mirrorPort = snd.setupMirror()
                    val m = MirrorSender(target.host, mirrorPort, snd.aesKey, snd.mirrorStreamConnectionID) { LiveCast.log(it) }
                    mir = m
                    mirror = m
                    m.connect()
                    videoForSession(m, proj)
                    feedbackThread = Thread { feedbackLoop(snd, myGen) }.apply {
                        isDaemon = true
                        this.name = "airplay-cast-feedback"
                        start()
                    }
                    if (stm != null) {
                        // 映像側の切断を検知して音声側も止め、再接続へ回す見張り。
                        val watchStm = stm
                        watchdogThread = Thread { watchdogLoop(myGen, watchStm, m) }.apply {
                            isDaemon = true
                            this.name = "airplay-cast-watchdog"
                            start()
                        }
                    }
                }

                state = STATE_CASTING
                refreshStatus()
                LiveCast.log(L10n.t("送信を開始しました (${target.name})", "Casting started (${target.name})"))
                if (stm != null) {
                    stm.streamLive()
                } else {
                    // 映像のみ: 映像側の生存を見ながら待つ。
                    while (capturing && gen == myGen) {
                        if (video?.failed == true || mir?.failed == true) {
                            LiveCast.log(L10n.t("映像送信が異常終了しました (${target.name})", "Video casting ended abnormally (${target.name})"))
                            break
                        }
                        Thread.sleep(200)
                    }
                }
            } finally {
                // ネットワーク側だけを片付ける。キャプチャ側は生かしたまま
                // 次の試行へ渡す (全て片付けるのは cleanup の役目)。
                if (stm != null) {
                    activeStreamers.remove(stm)
                }
                streamer = null
                try {
                    if (mir != null) video?.detachMirror(mir)
                } catch (e: Exception) {
                }
                try {
                    mir?.stop()
                } catch (e: Exception) {
                }
                if (mirror === mir) mirror = null
                try {
                    snd.teardown()
                } catch (e: Exception) {
                }
                if (sender === snd) sender = null
            }
        }

        /** 映像側の切断を音声側へ伝えて再接続へ回す見張り。 */
        private fun watchdogLoop(myGen: Int, stm: LiveAirPlayStreamer, mir: MirrorSender) {
            while (capturing && gen == myGen) {
                try {
                    Thread.sleep(500)
                } catch (e: InterruptedException) {
                    return
                }
                if (!capturing || gen != myGen) return
                if (video?.failed == true || mir.failed) {
                    LiveCast.log(L10n.t("映像送信の切断を検出しました (${target.name})", "Video stream failure detected (${target.name})"))
                    stm.stop()
                    return
                }
            }
        }

        /** ミラーリング中の POST /feedback (2 秒ごと)。試行が終わったら抜ける。 */
        private fun feedbackLoop(snd: AirPlaySender, myGen: Int) {
            while (capturing && gen == myGen) {
                try {
                    Thread.sleep(2000)
                } catch (e: InterruptedException) {
                    return
                }
                if (!capturing || gen != myGen) return
                snd.feedback()
            }
        }

        /** 音量 (0.0〜1.0) を dB にして送る。ネットワーク IO なので別スレッドで。 */
        fun applyVolume(f: Float) {
            val snd = sender ?: return
            val db = (f * 30f - 30f).toDouble()
            Thread {
                try {
                    snd.setVolume(db)
                } catch (e: Exception) {
                    LiveCast.log(L10n.t("音量送信に失敗 (${target.name}): ${e.message}", "Failed to send volume (${target.name}): ${e.message}"))
                }
            }.apply { isDaemon = true }.start()
        }

        /** ネットワーク側を止める (停止ボタン・cleanup から)。 */
        fun stopNetwork() {
            try {
                mirror?.stop()
            } catch (e: Exception) {
            }
            try {
                streamer?.stop()
            } catch (e: Exception) {
            }
        }
    }

    companion object {
        const val CHANNEL = "airplay_cast"
        const val NOTIF_ID = 0xAC01
        const val ACTION_STOP = "com.crossdarkrix.ioshome.cast.STOP"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_DATA = "data"
        const val EXTRA_TARGETS = "targets"
        const val EXTRA_HOST = "host"
        const val EXTRA_PORT = "port"
        const val EXTRA_NAME = "name"
        const val EXTRA_MODE = "mode"

        // モードは MainActivity のドロップダウンの並びと一致させる。
        const val MODE_AUDIO_VIDEO = 0
        const val MODE_AUDIO_ONLY = 1
        const val MODE_VIDEO_ONLY = 2

        // TargetSession の状態 (inner class には companion を置けないので
        // 外側の companion に置く)。
        const val STATE_CONNECTING = 0
        const val STATE_CASTING = 1
        const val STATE_WAITING = 2

        /**
         * targets は "host\tport\tname" の改行区切り文字列。
         * 受信機名にタブや改行が混ざらないよう、呼び出し側で除去しておくこと。
         */
        fun startIntent(
            ctx: Context, resultCode: Int, data: Intent,
            targetsEncoded: String, mode: Int,
        ): Intent = Intent(ctx, CaptureService::class.java).apply {
            putExtra(EXTRA_RESULT_CODE, resultCode)
            putExtra(EXTRA_DATA, data)
            putExtra(EXTRA_TARGETS, targetsEncoded)
            putExtra(EXTRA_MODE, mode)
        }
    }
}
