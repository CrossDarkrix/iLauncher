package com.crossdarkrix.ioshome.cast

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger

/**
 * ライブキャプチャ用の AirPlay 送信ストリーマ。
 *
 * AirPlayStreamer (ファイル送信用) の付随ループとパケット形式をそのまま使い、
 * 送出ループだけを「キャプチャ側がキューへ流し込む PCM を実時間で送る」形に
 * 変えたもの。データが間に合わない時は無音フレームで時刻を埋める (受信側は
 * 連続した RTP を期待するので、欠落させるより無音で繋ぐ方が安定する)。
 */
internal class LiveAirPlayStreamer(
    private val sender: AirPlaySender,
    private val host: String,
    private val log: (String) -> Unit = {},
) {
    private val random = SecureRandom()

    val seq0: Int
    val ts0: Int
    val ssrc: Int

    init {
        val seed = ByteArray(8).also { random.nextBytes(it) }
        seq0 = ((seed[0].toInt() and 0xFF) shl 8) or (seed[1].toInt() and 0xFF)
        ts0 = be32(seed, 2)
        ssrc = be32(seed, 4)
    }

    private val curTS = AtomicInteger(ts0)

    // Sync anchor: the stream-clock position (syncBaseTs) that was
    // current at syncBaseNs (System.nanoTime). Updated wherever the
    // pacing loop (re)bases its start time.
    @Volatile private var syncBaseNs: Long = 0
    @Volatile private var syncBaseTs: Int = 0

    @Volatile
    private var runGen = 0

    private fun alive(gen: Int) = runGen == gen

    /** 送った RTP パケット数。 */
    @Volatile
    var packetsSent: Int = 0
        private set

    /** 無音で埋めたパケット数 (キャプチャが間に合わなかった回数)。 */
    @Volatile
    var underruns: Int = 0
        private set

    // ---- PCM リングバッファ (キャプチャスレッド → 送出スレッド) ----
    // 2 秒分。offer はキャプチャ側、takeFrame は送出側から呼ぶ。
    private val ring = ShortArray(44100 * 2 * 2)
    private var ringHead = 0 // 次に読む位置
    private var ringCount = 0
    private val ringLock = Any()

    /** キャプチャした PCM (インターリーブ済み) を投入する。溢れた分は捨てる。 */
    fun offer(data: ShortArray, length: Int) {
        synchronized(ringLock) {
            var i = 0
            while (i < length) {
                if (ringCount >= ring.size) {
                    // 送出が追いついていない。古いものを 1 フレーム分捨てて進む。
                    ringHead = (ringHead + 704) % ring.size
                    ringCount -= 704
                }
                val tail = (ringHead + ringCount) % ring.size
                ring[tail] = data[i]
                ringCount++
                i++
            }
        }
    }

    /** 1 パケット分 (352 フレーム) を取り出す。足りない分は 0 で埋める。 */
    private fun takeFrame(out: ShortArray): Boolean {
        synchronized(ringLock) {
            val take = minOf(ringCount, out.size)
            for (i in 0 until take) {
                out[i] = ring[ringHead]
                ringHead = (ringHead + 1) % ring.size
            }
            ringCount -= take
            for (i in take until out.size) out[i] = 0
            return take == out.size
        }
    }

    private fun bufferedFrames(): Int = synchronized(ringLock) { ringCount / 2 }

    fun stop() {
        runGen++
    }

    /**
     * ライブ送出。ブロッキングで、stop() されるまで回る。
     * 先に 4 パケット分ほど溜めてから時計を始める (ジッタ吸収)。
     */
    fun streamLive() {
        val gen = ++runGen
        val addr = InetAddress.getByName(host)
        val dataSocket = DatagramSocket()
        dataSocket.connect(InetSocketAddress(addr, sender.dataPort))
        val controlSocket = DatagramSocket(null)
        controlSocket.bind(InetSocketAddress(0))
        val threads = listOf(
            Thread { timingLoop(gen) }.apply { isDaemon = true; name = "airplay-live-timing" },
            Thread { syncLoop(gen, controlSocket, addr) }.apply { isDaemon = true; name = "airplay-live-sync" },
            Thread { retransmitLoop(gen, controlSocket) }.apply { isDaemon = true; name = "airplay-live-retransmit" },
            Thread { keepaliveLoop(gen) }.apply { isDaemon = true; name = "airplay-live-keepalive" },
        )
        threads.forEach { it.start() }
        try {
            // プリバッファ: 4 パケット分 (約 32ms) 溜まるまで待つ (最大 2 秒)。
            val waitStart = System.nanoTime()
            while (alive(gen) && bufferedFrames() < 352 * 4 &&
                System.nanoTime() - waitStart < 2_000_000_000L
            ) {
                Thread.sleep(10)
            }
            step("live stream started (prebuffered ${bufferedFrames()} frames)")
            val intervalNs = 352L * 1_000_000_000L / 44100L
            var startNs = System.nanoTime()
            var seq = seq0
            var ts = curTS.get()
            syncBaseNs = startNs
            syncBaseTs = ts
            var sent = 0
            val chunk = ShortArray(352 * 2)
            while (alive(gen)) {
                if (!takeFrame(chunk)) {
                    underruns++
                    if (underruns == 1 || underruns % 500 == 0) {
                        step("capture underrun x$underruns (silence padded)")
                    }
                }
                val payload = AirPlayStreamer.encryptRAOP(
                    sender.aesKey, sender.aesIV,
                    AirPlayStreamer.encodeALACUncompressed(chunk)
                )
                val pkt = ByteArray(12 + payload.size)
                pkt[0] = 0x80.toByte()
                pkt[1] = if (sent == 0) 0xE0.toByte() else 0x60
                putBe16(pkt, 2, seq)
                putBe32(pkt, 4, ts)
                putBe32(pkt, 8, ssrc)
                payload.copyInto(pkt, 12)
                sendData(dataSocket, pkt, sent, startNs)
                remember(seq, pkt)
                curTS.set(ts)
                seq = (seq + 1) and 0xFFFF
                ts += 352
                sent++
                packetsSent = sent
                val target = startNs + sent * intervalNs
                val sleepNs = target - System.nanoTime()
                if (sleepNs > 0) {
                    Thread.sleep(sleepNs / 1_000_000, (sleepNs % 1_000_000).toInt())
                } else if (sleepNs < -500_000_000L) {
                    // 大幅に遅れたら時計を引き直す (バースト送信を避ける)。
                    startNs = System.nanoTime() - sent * intervalNs
                    syncBaseNs = startNs
                }
            }
            step("live stream stopped: $sent packets, $underruns underruns")
        } finally {
            if (runGen == gen) runGen++
            dataSocket.close()
            controlSocket.close()
            threads.forEach { it.join(300) }
        }
    }

    // ---- 再送リング (AirPlayStreamer と同じ) ----

    private val recentLock = Any()
    private val recent = HashMap<Int, ByteArray>()
    private val recentOrder = ArrayDeque<Int>()

    private fun remember(seq: Int, pkt: ByteArray) {
        synchronized(recentLock) {
            if (!recent.containsKey(seq)) recentOrder.addLast(seq)
            recent[seq] = pkt
            while (recentOrder.size > 1024) {
                val old = recentOrder.removeFirst()
                recent.remove(old)
            }
        }
    }

    // ---- 付随ループ (AirPlayStreamer と同じ実装) ----

    private fun keepaliveLoop(gen: Int) {
        var waited = 0L
        while (alive(gen)) {
            Thread.sleep(200)
            waited += 200
            if (waited >= 20_000) {
                waited = 0
                if (alive(gen)) sender.keepalive()
            }
        }
    }

    private fun ntpNow(): Pair<Int, Int> {
        val nowMs = System.currentTimeMillis()
        val sec = (nowMs / 1000 + 2208988800L).toInt()
        val frac = ((nowMs % 1000) * 4294967296L / 1000).toInt()
        return sec to frac
    }

    private fun ntpToNs(sec: Int, frac: Int): Long {
        val s = sec.toLong() and 0xFFFF_FFFFL
        val f = frac.toLong() and 0xFFFF_FFFFL
        return s * 1_000_000_000L + f * 1_000_000_000L / 4294967296L
    }

    private fun sendData(sock: DatagramSocket, pkt: ByteArray, index: Int, startNs: Long) {
        var last: IOException? = null
        for (attempt in 0 until 3) {
            try {
                sock.send(DatagramPacket(pkt, pkt.size))
                return
            } catch (e: IOException) {
                last = e
                if (attempt < 2) {
                    try {
                        Thread.sleep(50)
                    } catch (ie: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw IOException("interrupted", ie)
                    }
                }
            }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000
        throw IOException("UDP送信失敗: ${index}パケット/${elapsedMs}ms経過: ${last?.message}", last)
    }

    private fun timingLoop(gen: Int) {
        val timing = sender.timingSocket ?: return
        if (sender.serverTimingPort == 0) return
        val dst = InetSocketAddress(InetAddress.getByName(host), sender.serverTimingPort)
        val buf = ByteArray(64)
        var exchanges = 0
        var dumped = 0
        var answered = 0
        var lastReqSentMs = 0L
        var pendingT1 = 0L
        try {
            timing.soTimeout = 500
        } catch (e: Exception) {
            // ソケットが既に閉じている場合は何もしない。
        }
        while (alive(gen)) {
            // 自分のタイミング要求は 3 秒に 1 回だけ送り、残りの時間は
            // 受信機からの要求を待ち受けて即座に応答する (初代方式では
            // 受信機がタイミングの主で、こちらの応答から再生クロックを
            // 作る。応答が遅れると再生が始まらない受信機がある)。
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastReqSentMs >= 3000) {
                try {
                    val req = ByteArray(32)
                    req[0] = 0x80.toByte()
                    req[1] = 0xd2.toByte()
                    val (t1sec, t1frac) = ntpNow()
                    putBe32(req, 24, t1sec)
                    putBe32(req, 28, t1frac)
                    pendingT1 = ntpToNs(t1sec, t1frac)
                    timing.send(DatagramPacket(req, req.size, dst))
                    lastReqSentMs = nowMs
                } catch (e: Exception) {
                    // 送信失敗は無視して受信を続ける。
                }
            }
            try {
                val resp = DatagramPacket(buf, buf.size)
                timing.receive(resp)
                if (resp.length < 32) continue
                if (dumped < 3) {
                    dumped++
                    val n = if (resp.length < 32) resp.length else 32
                    val hex = (0 until n).joinToString("") { "%02x".format(buf[it]) }
                    step("timing raw #$dumped from ${resp.address.hostAddress}:${resp.port}: $hex")
                }
                if (buf[1] == 0xd2.toByte()) {
                    val r = ByteArray(32)
                    r[0] = 0x80.toByte()
                    r[1] = 0xd3.toByte()
                    r[2] = buf[2]
                    r[3] = buf[3]
                    System.arraycopy(buf, 24, r, 8, 8)
                    val (rs, rf) = ntpNow()
                    putBe32(r, 16, rs)
                    putBe32(r, 20, rf)
                    val (ts2, tf2) = ntpNow()
                    putBe32(r, 24, ts2)
                    putBe32(r, 28, tf2)
                    timing.send(DatagramPacket(r, r.size, resp.address, resp.port))
                    answered++
                    if (answered <= 3) step("timing: answered receiver's timing request (#$answered)")
                    continue
                }
                if (buf[1] == 0xd3.toByte() && pendingT1 != 0L) {
                    val (t4sec, t4frac) = ntpNow()
                    val t4 = ntpToNs(t4sec, t4frac)
                    val t2 = ntpToNs(be32(buf, 16), be32(buf, 20))
                    val t3 = ntpToNs(be32(buf, 24), be32(buf, 28))
                    val offset = ((t2 - pendingT1) + (t3 - t4)) / 2
                    val rtt = (t4 - pendingT1) - (t3 - t2)
                    exchanges++
                    if (exchanges <= 3 || exchanges % 20 == 0) {
                        step("timing #$exchanges: clock offset ${offset / 1_000_000.0}ms, rtt ${rtt / 1_000_000.0}ms")
                    }
                }
            } catch (e: Exception) {
                // 受信タイムアウト (500ms) は通常運転。
            }
        }
    }

    private fun syncLoop(gen: Int, controlSocket: DatagramSocket, addr: InetAddress) {
        val dst = InetSocketAddress(addr, sender.controlPort)
        while (alive(gen)) {
            Thread.sleep(1000)
            if (!alive(gen)) break
            try {
                val baseNs = syncBaseNs
                if (baseNs == 0L) continue
                // Position from the stream clock at full resolution,
                // not the packet-quantised curTS: strict receivers
                // difference consecutive sync anchors to measure the
                // sender clock, and a 352-step position makes that
                // measurement oscillate (audible warble). The NTP
                // field is the moment that position is to be PLAYED,
                // one latency (1 s, matching the +44100) ahead.
                val pos = syncBaseTs +
                    ((System.nanoTime() - baseNs) * 44100L / 1_000_000_000L).toInt()
                val pkt = ByteArray(20)
                pkt[0] = 0x80.toByte()
                pkt[1] = 0xD4.toByte()
                putBe32(pkt, 4, pos)
                val (sec, frac) = ntpNow()
                putBe32(pkt, 8, sec + 1)
                putBe32(pkt, 12, frac)
                putBe32(pkt, 16, pos + 44100)
                controlSocket.send(DatagramPacket(pkt, pkt.size, dst))
            } catch (e: Exception) {
                // 送信失敗は無視する。
            }
        }
    }

    private fun retransmitLoop(gen: Int, controlSocket: DatagramSocket) {
        val buf = ByteArray(2048)
        while (alive(gen)) {
            try {
                controlSocket.soTimeout = 1000
                val req = DatagramPacket(buf, buf.size)
                controlSocket.receive(req)
                if (req.length < 8) continue
                if ((buf[1].toInt() and 0x7F) != 0x55) continue
                val lostSeq = ((buf[4].toInt() and 0xFF) shl 8) or (buf[5].toInt() and 0xFF)
                val lostCount = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
                step("retransmit request: seq=$lostSeq count=$lostCount")
                for (i in 0 until lostCount) {
                    val s = (lostSeq + i) and 0xFFFF
                    val orig = synchronized(recentLock) { recent[s] } ?: continue
                    val resp = ByteArray(4 + orig.size)
                    resp[0] = 0x80.toByte()
                    resp[1] = 0xD6.toByte()
                    putBe16(resp, 2, s)
                    orig.copyInto(resp, 4)
                    controlSocket.send(DatagramPacket(resp, resp.size, req.address, req.port))
                }
            } catch (e: Exception) {
                // タイムアウトは通常動作。
            }
        }
    }

    // ---- バイト操作 ----

    private fun step(msg: String) {
        log("[airplay-live] $msg")
    }

    private fun be32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or (b[off + 3].toInt() and 0xFF)

    private fun putBe32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v ushr 24).toByte()
        b[off + 1] = (v ushr 16).toByte()
        b[off + 2] = (v ushr 8).toByte()
        b[off + 3] = v.toByte()
    }

    private fun putBe16(b: ByteArray, off: Int, v: Int) {
        b[off] = (v ushr 8).toByte()
        b[off + 1] = v.toByte()
    }
}
