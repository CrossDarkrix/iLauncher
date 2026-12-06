package com.crossdarkrix.ioshome.cast

/**
 * 画面 (Activity) と送信サービス (CaptureService) の間の共有状態。
 * UCRT の AirPlaySendBridge と同じく、object シングルトンで素朴に繋ぐ。
 */
object LiveCast {
    @Volatile
    var running: Boolean = false

    @Volatile
    var status: String = L10n.t("待機中", "Idle")

    @Volatile
    var receiverName: String = ""

    /** 音量スライダの現在値 (0.0〜1.0)。接続時に初期値として使う。 */
    @Volatile
    var volumeF: Float = 0.7f

    @Volatile
    var service: CaptureService? = null

    /** UI 側の再描画コールバック (Activity が登録する)。 */
    @Volatile
    var uiListener: (() -> Unit)? = null

    private val lines = ArrayDeque<String>()

    fun log(msg: String) {
        synchronized(lines) {
            lines.addLast(msg)
            while (lines.size > 200) lines.removeFirst()
        }
        uiListener?.invoke()
    }

    fun logText(): String = synchronized(lines) { lines.joinToString("\n") }

    fun updateStatus(s: String) {
        status = s
        uiListener?.invoke()
    }

    fun setVolume(f: Float) {
        volumeF = f
        service?.applyVolume(f)
    }

    fun stop() {
        service?.stopCast()
    }
}
