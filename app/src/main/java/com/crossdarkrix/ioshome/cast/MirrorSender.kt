package com.crossdarkrix.ioshome.cast

import java.io.BufferedOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AirPlay ミラーリング (stream type 110) の送信側。
 *
 * プロトコルは ~/workspace/airplay-video-lab/MIRROR_PROTOCOL_MEMO_ja.md の
 * 通り (UxPlay 受信側と doubletake 送信側の両方から裏付け済み):
 * - 映像鍵 = SHA-512("AirPlayStreamKey" + streamConnectionID (10進) ‖
 *   セッション鍵)[0:16]、IV も "AirPlayStreamIV" で同様。
 * - データは dataPort への TCP。パケットは 128 バイトヘッダ + payload。
 * - type 0x01 = avcC コーデック設定 (平文)、type 0x00 = AES-128-CTR で
 *   暗号化した AVCC フレーム (セッションを通して連続するストリーム暗号)。
 * - type 0x02 のハートビートを 1 秒ごとに送る。
 *
 * すべてのメソッドはブロッキング IO。呼び出し側はワーカースレッドで使うこと。
 */
internal class MirrorSender(
    private val host: String,
    private val dataPort: Int,
    sessionKey: ByteArray,
    private val streamConnectionID: Long,
    private val log: (String) -> Unit = {},
) {
    private val videoKey: ByteArray
    private val videoIV: ByteArray
    private val cipher: Cipher

    private var socket: Socket? = null
    private var output: BufferedOutputStream? = null
    private val writeLock = Any()

    @Volatile
    private var running = false
    private var heartbeatThread: Thread? = null

    @Volatile
    var framesSent: Long = 0
        private set

    @Volatile
    var failed: Boolean = false
        private set

    init {
        val (k, iv) = deriveVideoKeys(sessionKey, streamConnectionID)
        videoKey = k
        videoIV = iv
        cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(videoKey, "AES"),
            IvParameterSpec(videoIV),
        )
    }

    private fun step(msg: String) {
        log("[mirror-send] $msg")
    }

    fun connect() {
        val sock = Socket()
        sock.connect(InetSocketAddress(host, dataPort), 10_000)
        sock.tcpNoDelay = true
        socket = sock
        output = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
        running = true
        step("TCP connected to $host:$dataPort (streamConnectionID=$streamConnectionID)")
        heartbeatThread = Thread { heartbeatLoop() }.apply {
            isDaemon = true
            this.name = "mirror-heartbeat"
            start()
        }
    }

    /** avcC コーデック設定パケット (type 0x01、平文) を送る。 */
    fun sendCodecConfig(sps: ByteArray, pps: ByteArray, width: Int, height: Int) {
        val payload = buildAVCC(sps, pps)
        val header = ByteArray(128)
        putLe32(header, 0, payload.size)
        header[4] = 0x01
        header[5] = 0x00
        header[6] = 0x16 // H.264
        header[7] = 0x01
        putLe64(header, 8, nowNtp())
        putFloatLe(header, 16, width.toFloat())
        putFloatLe(header, 20, height.toFloat())
        putFloatLe(header, 40, width.toFloat())
        putFloatLe(header, 44, height.toFloat())
        putFloatLe(header, 56, width.toFloat())
        putFloatLe(header, 60, height.toFloat())
        writePacket(header, payload)
        step("codec config sent: SPS ${sps.size} bytes, PPS ${pps.size} bytes, ${width}x$height")
    }

    /** AVCC 形式のフレームを暗号化して送る (type 0x00)。 */
    fun sendFrame(avcc: ByteArray, isKeyframe: Boolean) {
        val encrypted = synchronized(cipher) { cipher.update(avcc) } ?: ByteArray(0)
        val header = ByteArray(128)
        putLe32(header, 0, encrypted.size)
        header[4] = 0x00
        header[5] = if (isKeyframe) 0x10 else 0x00
        putLe64(header, 8, nowNtp())
        writePacket(header, encrypted)
        framesSent++
        if (framesSent <= 3L || framesSent % 300L == 0L) {
            step("frame #$framesSent ${if (isKeyframe) "IDR" else "non-IDR"} ${avcc.size} bytes")
        }
    }

    private fun writePacket(header: ByteArray, payload: ByteArray) {
        val out = output ?: throw IOException("mirror TCP not connected")
        synchronized(writeLock) {
            out.write(header)
            if (payload.isNotEmpty()) out.write(payload)
            out.flush()
        }
    }

    private fun heartbeatLoop() {
        while (running) {
            try {
                Thread.sleep(1000)
            } catch (e: InterruptedException) {
                return
            }
            if (!running) return
            try {
                val header = ByteArray(128)
                header[4] = 0x02
                header[6] = 0x1e
                val out = output ?: return
                synchronized(writeLock) {
                    out.write(header)
                    out.flush()
                }
            } catch (e: Exception) {
                if (running) {
                    step("heartbeat failed: ${e.message}")
                    failed = true
                }
                return
            }
        }
    }

    /** 送信側 (VideoCapture) から切断を検知した時に呼ばれる。見張り役が再接続を判断する。 */
    fun markFailed() {
        failed = true
    }

    fun stop() {
        running = false
        heartbeatThread?.interrupt()
        heartbeatThread = null
        try {
            socket?.close()
        } catch (e: Exception) {
            // 閉鎖時の例外は無視する。
        }
        socket = null
        output = null
    }

    companion object {
        /** 映像鍵の導出 (メモの式の通り)。 */
        fun deriveVideoKeys(sessionKey: ByteArray, streamConnectionID: Long): Pair<ByteArray, ByteArray> {
            val md = MessageDigest.getInstance("SHA-512")
            md.update("AirPlayStreamKey$streamConnectionID".toByteArray(Charsets.US_ASCII))
            md.update(sessionKey)
            val key = md.digest().copyOfRange(0, 16)
            md.reset()
            md.update("AirPlayStreamIV$streamConnectionID".toByteArray(Charsets.US_ASCII))
            md.update(sessionKey)
            val iv = md.digest().copyOfRange(0, 16)
            return Pair(key, iv)
        }

        /** avcC レコード + 4 バイトトレーラ (02 00 00 00) を組み立てる。 */
        fun buildAVCC(sps: ByteArray, pps: ByteArray): ByteArray {
            val out = ByteArray(6 + 2 + sps.size + 1 + 2 + pps.size + 4)
            out[0] = 0x01
            out[1] = sps[1]
            out[2] = sps[2]
            out[3] = sps[3]
            out[4] = 0xFF.toByte()
            out[5] = 0xE1.toByte()
            out[6] = (sps.size ushr 8).toByte()
            out[7] = sps.size.toByte()
            sps.copyInto(out, 8)
            var off = 8 + sps.size
            out[off] = 0x01
            out[off + 1] = (pps.size ushr 8).toByte()
            out[off + 2] = pps.size.toByte()
            pps.copyInto(out, off + 3)
            off += 3 + pps.size
            out[off] = 0x02
            return out
        }

        private fun putLe32(b: ByteArray, off: Int, v: Int) {
            b[off] = v.toByte()
            b[off + 1] = (v ushr 8).toByte()
            b[off + 2] = (v ushr 16).toByte()
            b[off + 3] = (v ushr 24).toByte()
        }

        private fun putLe64(b: ByteArray, off: Int, v: Long) {
            for (i in 0 until 8) b[off + i] = (v ushr (8 * i)).toByte()
        }

        private fun putFloatLe(b: ByteArray, off: Int, v: Float) {
            putLe32(b, off, v.toRawBits())
        }

        /** NTP 形式 (1900 年起点、秒<<32 | 小数) の現在時刻。 */
        private fun nowNtp(): Long {
            val now = System.currentTimeMillis()
            val sec = now / 1000 + 2208988800L
            val frac = (now % 1000) * 4294967296L / 1000
            return (sec shl 32) or frac
        }
    }
}
