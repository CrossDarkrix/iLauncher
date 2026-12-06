package com.crossdarkrix.ioshome

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.crossdarkrix.ioshome.cast.CaptureService
import com.crossdarkrix.ioshome.cast.CastDiscovery
import com.crossdarkrix.ioshome.cast.CastReceiver
import com.crossdarkrix.ioshome.cast.LiveCast
import java.util.Locale

/**
 * The Control Center / Notification Center shown OVER other apps.
 *
 * Launched by StripService when the user pulls the thin strip at the
 * top edge of the screen (iOS style: the right part of the edge opens
 * the Control Center, the rest opens the Notification Center). The
 * panels are adapted copies of the launcher's own panels in
 * MainActivity, hosted by this translucent activity so the app
 * underneath stays visible (dimmed) behind them. Closing the panel
 * finishes this activity and returns to the app.
 *
 * Landscape: the Control Center panel becomes a centered column of
 * capped width inside a scroll view, and the Notification Center
 * column is width-capped and centered too.
 */
class OverlayActivity : Activity() {

    private lateinit var usage: SharedPreferences
    private var mode: String = "cc"
    private var rootView: FrameLayout? = null

    // Control Center state (mirrors the MainActivity fields).
    private var ccOverlayView: View? = null
    private var ccPanelView: View? = null
    private var ccPanelTop = false
    private var ccRefresh: (() -> Unit)? = null
    private var ccTorchOn = false
    private var ccOpen = false

    // Media state (own copy; reads the same system media sessions).
    private var mediaController: android.media.session.MediaController? = null
    private var mediaTitle = ""
    private var mediaArtist = ""
    private var mediaArt: Bitmap? = null
    private var mediaPlaying = false
    private var mediaDuration = 0L
    private val ccMediaHandler = Handler(Looper.getMainLooper())
    private var ccMediaSeek: SeekBar? = null
    private var ccMediaPosText: TextView? = null
    private var ccMediaRemainText: TextView? = null
    private var ccMediaPlayGlyph: CcGlyphView? = null
    private var ccMediaTitleText: TextView? = null
    private var ccMediaArtistText: TextView? = null
    private var ccMediaArtView: ImageView? = null
    private var ccMediaSeeking = false
    private var ccMediaTicker: Runnable? = null

    // Cast sheet state (mirrors the MainActivity fields).
    private var castOverlay: View? = null
    private var castDiscovery: CastDiscovery? = null
    private var castReceivers: List<CastReceiver> = emptyList()
    private var castSelected: CastReceiver? = null
    private var castMode: Int = CaptureService.MODE_AUDIO_VIDEO
    private var castListBox: LinearLayout? = null
    private var castModeText: TextView? = null
    private var castStatusText: TextView? = null
    private var castActionBtn: TextView? = null
    private var castPending: CastReceiver? = null
    private var castAudioOnly = false

    // Notification Center state.
    private var notifRefill: (() -> Unit)? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun settingLang(): String =
        usage.getString("set_lang", null)
            ?: if (Locale.getDefault().language == "ja") "ja" else "en"

    private fun L(ja: String, en: String): String =
        if (settingLang() == "en") en else ja

    private fun settingCcBg(): Int =
        usage.getInt("set_cc_bg", 0xFFEDF0F3.toInt())

    private fun settingCcAlpha(): Int =
        usage.getInt("set_cc_alpha", 91)

    /** The theme's Control Center style, cached by MainActivity. */
    private fun ccStyle(): String =
        usage.getString("cc_style_cache", "top") ?: "top"

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun ccToast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun ccStart(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            ccToast(L("開けませんでした", "Could not open it"))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usage = getSharedPreferences("usage", MODE_PRIVATE)
        mode = intent.getStringExtra(EXTRA_MODE) ?: "cc"
        // Draw over the status bar area so the dim covers the whole
        // screen, like the home panels do.
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        val root = FrameLayout(this)
        rootView = root
        setContentView(root)
        if (mode == "nc") openNotifications() else openControlCenter()
    }

    override fun onResume() {
        super.onResume()
        // The panel is up: the strip must not float over it.
        StripService.setStripVisible(this, false)
    }

    override fun onPause() {
        super.onPause()
        StripService.setStripVisible(this, true)
    }

    override fun onDestroy() {
        stopCcMediaTicker()
        castDiscovery?.stop()
        castDiscovery = null
        if (LiveCast.uiListener != null) LiveCast.uiListener = null
        super.onDestroy()
    }

    /** Containers registered for tap-to-close; excluded from the
     *  near-clickable guard below (they are the background itself). */
    private val tapCloseHosts = mutableSetOf<View>()

    /** True when the screen point is on — or within a fingertip's
     *  miss distance of — a clickable element. A real finger aiming
     *  at a small button often lands a few pixels beside it; without
     *  this guard such a near-miss fell through to the background
     *  and closed the panel, which read as "the button closes the
     *  Control Center". */
    private fun nearClickable(x: Float, y: Float): Boolean {
        val root = rootView ?: return false
        val pad = dp(10)
        fun walk(v: View): Boolean {
            if (v.isClickable && v.isShown && v !in tapCloseHosts) {
                val loc = IntArray(2)
                v.getLocationOnScreen(loc)
                if (x >= loc[0] - pad && x <= loc[0] + v.width + pad &&
                    y >= loc[1] - pad && y <= loc[1] + v.height + pad
                ) {
                    return true
                }
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    if (walk(v.getChildAt(i))) return true
                }
            }
            return false
        }
        return walk(root)
    }

    /** Make a background container close the panel when it is
     *  TAPPED (not scrolled or dragged): the dim alone is not enough,
     *  because the panel containers cover most of the screen and eat
     *  the taps first. The listener never consumes the event, so
     *  scrolling and child clicks keep working; a tap on a child
     *  that consumes its touches (a notification card, a toggle)
     *  never reaches the parent's listener at all, and a tap that
     *  merely NEARLY hits a button is ignored via [nearClickable]. */
    private fun tapToClose(v: View) {
        tapCloseHosts.add(v)
        var tx = 0f
        var ty = 0f
        var tt = 0L
        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    tx = ev.rawX; ty = ev.rawY; tt = ev.eventTime
                }
                MotionEvent.ACTION_UP -> {
                    val dx = ev.rawX - tx
                    val dy = ev.rawY - ty
                    if (ev.eventTime - tt < 350 &&
                        dx * dx + dy * dy < dp(12) * dp(12) &&
                        !nearClickable(ev.rawX, ev.rawY)
                    ) {
                        closePanel()
                    }
                }
            }
            false
        }
    }

    /** Close the whole panel activity (optionally with the CC slide
     *  animation). Used by every close path of both panels. */
    private fun closePanel() {
        if (isFinishing) return
        stopCcMediaTicker()
        val panel = ccPanelView
        val overlay = ccOverlayView
        if (panel != null && overlay != null) {
            panel.animate()
                .translationY(if (ccPanelTop) -panel.height.toFloat() else panel.height.toFloat())
                .setDuration(180)
                .setInterpolator(android.view.animation.AccelerateInterpolator())
                .withEndAction { finish() }
                .start()
        } else {
            finish()
        }
        overridePendingTransition(0, 0)
    }

    // ---------- Control Center ----------

    private fun openControlCenter() {
        val am = getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        val nm = getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val root = rootView ?: return

        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x73000000)
            isClickable = true
            setOnClickListener { closePanel() }
        }
        // The scrim is background too: the near-clickable guard must
        // not treat this full-screen clickable as a "button".
        tapCloseHosts.add(overlay)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), if (ccStyle() == "top") dp(58) else dp(22))
            background = GradientDrawable().apply {
                setColor(
                    ((settingCcAlpha().coerceIn(0, 100) * 255 / 100) shl 24) or
                        (settingCcBg() and 0x00FFFFFF),
                )
                val r = dp(20).toFloat()
                cornerRadii = if (ccStyle() == "top") {
                    floatArrayOf(r, r, r, r, r, r, r, r)
                } else {
                    floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                }
            }
            isClickable = true
        }
        tapToClose(panel)
        ccPanelTop = ccStyle() == "top"
        if (isLandscape()) {
            // Centered, width-capped column that scrolls vertically:
            // the portrait panel is taller than a landscape screen.
            val scroll = ScrollView(this).apply {
                isVerticalScrollBarEnabled = false
                isFillViewport = false
            }
            val holder = FrameLayout(this)
            tapToClose(holder)
            tapToClose(scroll)
            val panelW = minOf(resources.displayMetrics.widthPixels - dp(24), dp(680))
            holder.addView(panel, FrameLayout.LayoutParams(
                panelW, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL })
            scroll.addView(holder, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            overlay.addView(scroll, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        } else {
            overlay.addView(panel, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = if (ccPanelTop) Gravity.TOP else Gravity.BOTTOM
                if (ccPanelTop) topMargin = statusBarHeight()
            })
        }

        // --- Toggle row ------------------------------------------------
        val toggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            weightSum = 5f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        panel.addView(toggleRow)
        val toggles = mutableListOf<Triple<GradientDrawable, CcGlyphView, () -> Triple<Boolean?, Int, () -> Unit>>>()
        fun addToggle(kind: Int, stateFn: () -> Triple<Boolean?, Int, () -> Unit>) {
            val bg = GradientDrawable().apply { shape = GradientDrawable.OVAL }
            val holder = FrameLayout(this).apply {
                background = bg
                layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
            }
            val glyph = CcGlyphView(this, kind, 0xFF48484A.toInt())
            holder.addView(glyph, FrameLayout.LayoutParams(dp(32), dp(32)).apply {
                gravity = Gravity.CENTER
            })
            holder.setOnClickListener { stateFn().third() }
            toggles.add(Triple(bg, glyph, stateFn))
            val wrap = LinearLayout(this).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, dp(58), 1f)
            }
            wrap.addView(holder)
            toggleRow.addView(wrap)
        }

        addToggle(CC_AIRPLANE) {
            val on = try {
                android.provider.Settings.Global.getInt(contentResolver,
                    android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) == 1
            } catch (e: Exception) { null }
            Triple(on, 0xFFFF9500.toInt()) {
                ccStart(Intent(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS))
            }
        }
        addToggle(CC_WIFI) {
            val on = try {
                (applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as
                    android.net.wifi.WifiManager).isWifiEnabled
            } catch (e: Exception) { null }
            Triple(on, 0xFF007AFF.toInt()) {
                try {
                    startActivity(Intent(android.provider.Settings.Panel.ACTION_WIFI))
                } catch (e: Exception) {
                    ccStart(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
                }
            }
        }
        addToggle(CC_BT) {
            val on = try {
                android.bluetooth.BluetoothAdapter.getDefaultAdapter()?.isEnabled
            } catch (e: Exception) { null }
            Triple(on, 0xFF007AFF.toInt()) {
                ccStart(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
            }
        }
        addToggle(CC_MOON) {
            val on = try {
                nm.currentInterruptionFilter !=
                    android.app.NotificationManager.INTERRUPTION_FILTER_ALL
            } catch (e: Exception) { null }
            Triple(on, 0xFF5856D6.toInt()) {
                if (nm.isNotificationPolicyAccessGranted) {
                    val cur = nm.currentInterruptionFilter
                    nm.setInterruptionFilter(
                        if (cur == android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
                            android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
                        else android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                    )
                    ccRefresh?.invoke()
                } else {
                    ccStart(Intent(
                        android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                }
            }
        }
        addToggle(CC_ROTATE) {
            val locked = try {
                android.provider.Settings.System.getInt(contentResolver,
                    android.provider.Settings.System.ACCELEROMETER_ROTATION, 1) == 0
            } catch (e: Exception) { null }
            Triple(locked, 0xFFFF3B30.toInt()) {
                if (android.provider.Settings.System.canWrite(this)) {
                    val cur = android.provider.Settings.System.getInt(contentResolver,
                        android.provider.Settings.System.ACCELEROMETER_ROTATION, 1)
                    android.provider.Settings.System.putInt(contentResolver,
                        android.provider.Settings.System.ACCELEROMETER_ROTATION, if (cur == 1) 0 else 1)
                    ccRefresh?.invoke()
                } else {
                    ccStart(Intent(
                        android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        android.net.Uri.parse("package:$packageName")))
                }
            }
        }

        fun refreshToggles() {
            for ((bg, glyph, fn) in toggles) {
                val (on, activeColor) = fn().let { it.first to it.second }
                when (on) {
                    true -> { bg.setColor(activeColor); glyph.glyphColor = 0xFFFFFFFF.toInt() }
                    false -> { bg.setColor(0xFFFFFFFF.toInt()); glyph.glyphColor = 0xFF48484A.toInt() }
                    null -> { bg.setColor(0xFFE3E3E8.toInt()); glyph.glyphColor = 0xFF8E8E93.toInt() }
                }
            }
        }

        // --- Sliders ---------------------------------------------------
        fun sliderRow(kind: Int, max: Int, value: Int, onChange: (Int) -> Unit): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(14), 0, 0)
            }
            row.addView(CcGlyphView(this, kind, 0xFF8E8E93.toInt()), LinearLayout.LayoutParams(dp(26), dp(26)))
            val bar = SeekBar(this).apply {
                this.max = max
                progress = value
                progressTintList = android.content.res.ColorStateList.valueOf(0xFF8E8E93.toInt())
                progressBackgroundTintList =
                    android.content.res.ColorStateList.valueOf(0xFFC7C7CC.toInt())
                thumbTintList = android.content.res.ColorStateList.valueOf(0xFFFFFFFF.toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(dp(10), 0, dp(10), 0) }
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                        if (fromUser) onChange(v)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            row.addView(bar)
            row.addView(CcGlyphView(this, kind, 0xFF48484A.toInt()), LinearLayout.LayoutParams(dp(34), dp(34)))
            return row
        }
        val brightNow = try {
            android.provider.Settings.System.getInt(contentResolver,
                android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (e: Exception) { 128 }
        panel.addView(sliderRow(CC_SUN, 255, brightNow) { v ->
            val clamped = v.coerceIn(10, 255)
            if (android.provider.Settings.System.canWrite(this)) {
                try {
                    android.provider.Settings.System.putInt(contentResolver,
                        android.provider.Settings.System.SCREEN_BRIGHTNESS, clamped)
                } catch (e: Exception) { /* window brightness below still applies */ }
            }
            val lp = window.attributes
            lp.screenBrightness = clamped / 255f
            window.attributes = lp
        })
        // While AirPlay casting, this slider is REPLACED by the
        // AirPlay volume (like iOS): the device volume stays untouched
        // so the captured audio keeps its level.
        if (LiveCast.running) {
            panel.addView(sliderRow(CC_VOL, 100, (LiveCast.volumeF * 100).toInt().coerceIn(0, 100)) { v ->
                LiveCast.setVolume(v / 100f)
            })
        } else {
            val volMax = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            val volNow = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            panel.addView(sliderRow(CC_VOL, volMax, volNow) { v ->
                try {
                    am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, v, 0)
                } catch (e: Exception) { /* DND may block ringer-linked changes */ }
            })
        }

        // --- Pills ------------------------------------------------------
        val pills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(16), 0, 0)
        }
        fun pill(kind: Int, label: String, act: () -> Unit): LinearLayout {
            val p = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = GradientDrawable().apply {
                    setColor(0xFFFFFFFF.toInt())
                    cornerRadius = dp(22).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(dp(4), 0, dp(4), 0) }
                setOnClickListener { act() }
            }
            p.addView(CcGlyphView(this, kind, 0xFF48484A.toInt()), LinearLayout.LayoutParams(dp(20), dp(20)))
            p.addView(TextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(0xFF1C1C1E.toInt())
                setPadding(dp(6), 0, 0, 0)
            })
            return p
        }
        pills.addView(pill(CC_CAST, "AirPlay") {
            openCastSheet()
        })
        pills.addView(pill(CC_MOON, "Night Shift") {
            ccStart(Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS))
        })
        panel.addView(pills)

        // --- Shortcut row ----------------------------------------------
        val shorts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
            weightSum = 4f
        }
        fun shortcut(kind: Int, act: (CcGlyphView, GradientDrawable) -> Unit) {
            val bg = GradientDrawable().apply {
                setColor(0xC93A3A3C.toInt())
                cornerRadius = dp(14).toFloat()
            }
            val holder = FrameLayout(this).apply {
                background = bg
                layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
            }
            val glyph = CcGlyphView(this, kind, 0xFFFFFFFF.toInt())
            holder.addView(glyph, FrameLayout.LayoutParams(dp(28), dp(28)).apply {
                gravity = Gravity.CENTER
            })
            holder.setOnClickListener { act(glyph, bg) }
            val wrap = LinearLayout(this).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f)
            }
            wrap.addView(holder)
            shorts.addView(wrap)
        }
        for (slot in 1..4) {
            when (val act = ccSlotAction(slot)) {
                "torch" -> shortcut(CC_TORCH) { glyph, bg ->
                try {
                    val cm = getSystemService(android.content.Context.CAMERA_SERVICE) as
                        android.hardware.camera2.CameraManager
                    val camId = cm.cameraIdList.firstOrNull { id ->
                        cm.getCameraCharacteristics(id).get(
                            android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE
                        ) == true
                    }
                    if (camId == null) {
                        ccToast(L("ライトがありません", "No flash available"))
                    } else {
                        ccTorchOn = !ccTorchOn
                        cm.setTorchMode(camId, ccTorchOn)
                        if (ccTorchOn) {
                            bg.setColor(0xFFFFFFFF.toInt()); glyph.glyphColor = 0xFF1C1C1E.toInt()
                        } else {
                            bg.setColor(0xC93A3A3C.toInt()); glyph.glyphColor = 0xFFFFFFFF.toInt()
                        }
                    }
                } catch (e: Exception) {
                    ccToast(L("ライトを切り替えられませんでした", "Could not toggle the flashlight"))
                }
            }
                "timer" -> shortcut(CC_TIMER) { _, _ ->
                try {
                    startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_TIMERS))
                } catch (e: Exception) {
                    ccStart(Intent(android.provider.AlarmClock.ACTION_SET_TIMER).apply {
                        putExtra(android.provider.AlarmClock.EXTRA_LENGTH, 300)
                        putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)
                    })
                }
            }
                "calc" -> shortcut(CC_CALC) { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_APP_CALCULATOR)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    })
                } catch (e: Exception) {
                    ccToast(L("計算機が見つかりません", "No calculator found"))
                }
            }
                "camera" -> shortcut(CC_CAMERA) { _, _ ->
                ccStart(Intent("android.media.action.STILL_IMAGE_CAMERA"))
            }
                else -> {
                    if (act.startsWith("app:")) {
                        ccAppShortcut(shorts, act.removePrefix("app:"))
                    }
                }
            }
        }
        panel.addView(shorts)

        // Now Playing card in the space below the shortcuts.
        ccMediaCard()?.let { panel.addView(it) }
        if (ccMediaSeek != null) startCcMediaTicker()

        ccRefresh = { refreshToggles() }
        refreshToggles()
        ccOverlayView = overlay
        ccPanelView = panel
        ccOpen = true
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        overlay.visibility = View.INVISIBLE
        overlay.post {
            overlay.visibility = View.VISIBLE
            panel.translationY = if (ccPanelTop) -panel.height.toFloat() else panel.height.toFloat()
            panel.animate().translationY(0f).setDuration(240)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
    }

    private fun ccSlotAction(slot: Int): String {
        val def = when (slot) {
            1 -> "torch"
            2 -> "timer"
            3 -> "calc"
            else -> "camera"
        }
        return usage.getString("set_cc_slot" + slot, def) ?: def
    }

    private fun ccAppShortcut(shorts: LinearLayout, pkg: String) {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(0xC93A3A3C.toInt())
            cornerRadius = dp(14).toFloat()
        }
        val holder = FrameLayout(this).apply {
            background = bg
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
        }
        val iv = ImageView(this).apply {
            try {
                setImageDrawable(packageManager.getApplicationIcon(pkg))
            } catch (e: Exception) {
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        holder.addView(iv, FrameLayout.LayoutParams(dp(36), dp(36)).apply {
            gravity = Gravity.CENTER
        })
        holder.setOnClickListener {
            val li = packageManager.getLaunchIntentForPackage(pkg)
            if (li != null) {
                try {
                    startActivity(li)
                } catch (e: Exception) {
                    ccToast(L("開けませんでした", "Could not open it"))
                }
            } else {
                ccToast(L("開けませんでした", "Could not open it"))
            }
        }
        val wrap = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f)
        }
        wrap.addView(holder)
        shorts.addView(wrap)
    }

    // ---------- Now Playing (media session state) ----------

    private fun refreshMediaController() {
        val mgr = getSystemService(android.media.session.MediaSessionManager::class.java) ?: return
        val cn = android.content.ComponentName(this, BadgeListenerService::class.java)
        val sessions = try {
            mgr.getActiveSessions(cn)
        } catch (e: Exception) {
            emptyList()
        }
        fun hasTitle(c: android.media.session.MediaController): Boolean {
            val md = c.metadata ?: return false
            return !(md.getString(android.media.MediaMetadata.METADATA_KEY_TITLE).isNullOrEmpty() &&
                md.getString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_TITLE).isNullOrEmpty())
        }
        mediaController = sessions.firstOrNull {
            it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING && hasTitle(it)
        } ?: sessions.firstOrNull {
            it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
        } ?: sessions.firstOrNull { hasTitle(it) } ?: sessions.firstOrNull()
        pullMediaMetadata()
    }

    private fun pullMediaMetadata() {
        val c = mediaController
        if (c == null) {
            mediaPlaying = false
            return
        }
        val md = c.metadata
        if (md != null) {
            mediaTitle = md.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
                ?: md.getString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: mediaTitle
            mediaArtist = md.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST)
                ?: md.getString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                ?: mediaArtist
            val art = md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART)
                ?: md.getBitmap(android.media.MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            if (art != null) mediaArt = art
            val dur = md.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION)
            if (dur > 0) mediaDuration = dur
        }
        val st = c.playbackState?.state
        mediaPlaying = st == android.media.session.PlaybackState.STATE_PLAYING ||
            st == android.media.session.PlaybackState.STATE_BUFFERING
    }

    private fun mediaPositionMs(): Long {
        val st = mediaController?.playbackState ?: return 0L
        var pos = st.position
        if (st.state == android.media.session.PlaybackState.STATE_PLAYING) {
            val dt = android.os.SystemClock.elapsedRealtime() - st.lastPositionUpdateTime
            pos += (dt * st.playbackSpeed).toLong()
        }
        return if (mediaDuration > 0) pos.coerceIn(0L, mediaDuration) else pos.coerceAtLeast(0L)
    }

    private fun fmtTime(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    private fun ccMediaCard(): View? {
        refreshMediaController()
        val tc = mediaController?.transportControls ?: return null
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(0xCC2C2C2E.toInt())
                cornerRadius = dp(16).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(16) }
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        ccMediaArtView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(8).toFloat())
                }
            }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
        }
        top.addView(ccMediaArtView)
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        ccMediaTitleText = TextView(this).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        texts.addView(ccMediaTitleText)
        ccMediaArtistText = TextView(this).apply {
            textSize = 12f
            setTextColor(0xFFAEAEB2.toInt())
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        texts.addView(ccMediaArtistText)
        top.addView(texts)
        // The glyph stays 32dp, but the tappable holder is 48dp: a
        // fingertip aiming at the corner of the card should not need
        // pixel precision.
        val apBtn = CcGlyphView(this, CC_CAST, 0xFFD1D1D6.toInt()).apply {
            layoutParams = FrameLayout.LayoutParams(dp(32), dp(32)).apply {
                gravity = Gravity.CENTER
            }
        }
        val apHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            addView(apBtn)
            setOnClickListener { openCastSheet(audioOnly = true) }
        }
        top.addView(apHolder)
        card.addView(top)
        val prog = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        ccMediaPosText = TextView(this).apply {
            textSize = 11f
            setTextColor(0xFFAEAEB2.toInt())
        }
        prog.addView(ccMediaPosText)
        ccMediaSeek = SeekBar(this).apply {
            max = (mediaDuration / 1000).toInt().coerceAtLeast(0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(sb: SeekBar?) {
                    ccMediaSeeking = true
                }

                override fun onStopTrackingTouch(sb: SeekBar?) {
                    ccMediaSeeking = false
                    try {
                        mediaController?.transportControls?.seekTo((sb?.progress ?: 0) * 1000L)
                    } catch (e: Exception) {
                    }
                }
            })
        }
        prog.addView(ccMediaSeek)
        ccMediaRemainText = TextView(this).apply {
            textSize = 11f
            setTextColor(0xFFAEAEB2.toInt())
        }
        prog.addView(ccMediaRemainText)
        card.addView(prog)
        val transport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        }
        fun tBtn(kind: Int, size: Int, act: () -> Unit): CcGlyphView =
            CcGlyphView(this, kind, 0xFFFFFFFF.toInt()).apply {
                layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply {
                    setMargins(dp(14), 0, dp(14), 0)
                }
                setOnClickListener {
                    try {
                        act()
                    } catch (e: Exception) {
                    }
                    ccMediaHandler.postDelayed({ refreshCcMedia() }, 350)
                }
            }
        transport.addView(tBtn(CC_PREV, 34) { tc.skipToPrevious() })
        ccMediaPlayGlyph = tBtn(CC_PLAY, 44) {
            val c = mediaController ?: return@tBtn
            if (mediaPlaying) c.transportControls.pause() else c.transportControls.play()
        }
        transport.addView(ccMediaPlayGlyph)
        transport.addView(tBtn(CC_NEXT, 34) { tc.skipToNext() })
        card.addView(transport)
        refreshCcMedia()
        return card
    }

    private fun refreshCcMedia() {
        if (ccMediaTitleText == null) return
        pullMediaMetadata()
        ccMediaTitleText?.text = mediaTitle.ifEmpty { L("メディア", "Media") }
        ccMediaArtistText?.text = mediaArtist
        val art = ccMediaArtView
        if (art != null) {
            if (mediaArt != null) {
                art.setImageBitmap(mediaArt)
                art.background = null
            } else {
                art.setImageBitmap(null)
                art.setBackgroundColor(0xFF3A3A3C.toInt())
            }
        }
        val pos = mediaPositionMs()
        ccMediaPosText?.text = fmtTime(pos)
        ccMediaRemainText?.text = if (mediaDuration > 0) "-" + fmtTime(mediaDuration - pos) else ""
        val seek = ccMediaSeek
        if (seek != null && !ccMediaSeeking) {
            seek.max = (mediaDuration / 1000).toInt().coerceAtLeast(0)
            seek.progress = (pos / 1000).toInt()
        }
        val g = ccMediaPlayGlyph
        if (g != null) {
            val want = if (mediaPlaying) CC_PAUSE else CC_PLAY
            if (g.kind != want) {
                g.kind = want
                g.invalidate()
            }
        }
    }

    private fun startCcMediaTicker() {
        ccMediaTicker?.let { ccMediaHandler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                if (!ccOpen || isFinishing) return
                refreshMediaController()
                refreshCcMedia()
                ccMediaHandler.postDelayed(this, 1000)
            }
        }
        ccMediaTicker = r
        ccMediaHandler.postDelayed(r, 1000)
    }

    private fun stopCcMediaTicker() {
        ccMediaTicker?.let { ccMediaHandler.removeCallbacks(it) }
        ccMediaTicker = null
        ccMediaSeek = null
        ccMediaPosText = null
        ccMediaRemainText = null
        ccMediaPlayGlyph = null
        ccMediaTitleText = null
        ccMediaArtistText = null
        ccMediaArtView = null
    }

    // ---------- AirPlay Cast sheet ----------

    private fun openCastSheet(audioOnly: Boolean = false) {
        closeCastSheet()
        castAudioOnly = audioOnly
        if (audioOnly) castMode = CaptureService.MODE_AUDIO_ONLY
        val root = rootView ?: return
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x73000000)
            isClickable = true
            setOnClickListener { closeCastSheet() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
            background = GradientDrawable().apply {
                setColor(0xFFFFFFFF.toInt())
                cornerRadius = dp(20).toFloat()
            }
            isClickable = true
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(this).apply {
            text = "AirPlay"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF1C1C1E.toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        titleRow.addView(TextView(this).apply {
            text = "✕"
            textSize = 15f
            setTextColor(0xFF8E8E93.toInt())
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener { closeCastSheet() }
        })
        card.addView(titleRow)
        castStatusText = TextView(this).apply {
            textSize = 12f
            setTextColor(0xFF8E8E93.toInt())
            setPadding(0, dp(4), 0, 0)
        }
        card.addView(castStatusText)
        castListBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val listScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            )
        }
        listScroll.addView(castListBox)
        card.addView(listScroll)
        val modeLabels = listOf(
            L("映像＋音楽", "Video + Audio"),
            L("音楽のみ", "Audio only"),
            L("映像のみ", "Video only"),
        )
        castModeText = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF1C1C1E.toInt())
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(0xFFF2F2F7.toInt())
                setStroke(dp(1), 0xFFD1D1D6.toInt())
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) }
            setOnClickListener {
                if (castAudioOnly) return@setOnClickListener
                AlertDialog.Builder(this@OverlayActivity)
                    .setItems(modeLabels.toTypedArray()) { _, which ->
                        castMode = which
                        refreshCastModeText(modeLabels)
                    }
                    .show()
            }
        }
        refreshCastModeText(modeLabels)
        card.addView(castModeText)
        val volRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        volRow.addView(TextView(this).apply {
            text = L("音量", "Volume")
            textSize = 13f
            setTextColor(0xFF1C1C1E.toInt())
            setPadding(0, 0, dp(10), 0)
        })
        volRow.addView(SeekBar(this).apply {
            max = 100
            progress = (LiveCast.volumeF * 100).toInt().coerceIn(0, 100)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) LiveCast.setVolume(p / 100f)
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        card.addView(volRow)
        castActionBtn = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, dp(12), 0, dp(12))
            background = GradientDrawable().apply {
                setColor(0xFF0A84FF.toInt())
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(14) }
            setOnClickListener { castStartTapped() }
        }
        card.addView(castActionBtn)
        val sheetH = (resources.displayMetrics.heightPixels * 0.55f).toInt()
        val cardW = if (isLandscape()) {
            minOf(resources.displayMetrics.widthPixels - dp(24), dp(680))
        } else {
            ViewGroup.LayoutParams.MATCH_PARENT
        }
        overlay.addView(card, FrameLayout.LayoutParams(
            cardW, sheetH,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            setMargins(dp(12), 0, dp(12), dp(12))
        })
        root.addView(overlay)
        castOverlay = overlay
        overlay.alpha = 0f
        card.translationY = dp(28).toFloat()
        overlay.animate().alpha(1f).setDuration(180).start()
        card.animate().translationY(0f).setDuration(220).start()
        castDiscovery = CastDiscovery(this) { list ->
            castReceivers = list
            rebuildCastRows()
        }.also { it.start() }
        LiveCast.uiListener = { runOnUiThread { refreshCastSheet() } }
        rebuildCastRows()
        refreshCastSheet()
    }

    private fun closeCastSheet() {
        val overlay = castOverlay ?: return
        castOverlay = null
        castDiscovery?.stop()
        castDiscovery = null
        if (LiveCast.uiListener != null) LiveCast.uiListener = null
        (overlay.parent as? ViewGroup)?.removeView(overlay)
        castListBox = null
        castModeText = null
        castStatusText = null
        castActionBtn = null
    }

    /** While casting, the hardware volume keys drive the AirPlay
     *  volume instead of the device volume (iOS AirPlay behaviour). */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (LiveCast.running && event.action == android.view.KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_VOLUME_UP -> {
                    LiveCast.setVolume((LiveCast.volumeF + 1f / 16f).coerceAtMost(1f))
                    return true
                }
                android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    LiveCast.setVolume((LiveCast.volumeF - 1f / 16f).coerceAtLeast(0f))
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun refreshCastModeText(labels: List<String>? = null) {
        val ls = labels ?: listOf(
            L("映像＋音楽", "Video + Audio"),
            L("音楽のみ", "Audio only"),
            L("映像のみ", "Video only"),
        )
        castModeText?.text = L("送るもの: ", "Send: ") + ls[castMode] +
            if (castAudioOnly) "" else "  ▾"
    }

    private fun rebuildCastRows() {
        val box = castListBox ?: return
        box.removeAllViews()
        if (castSelected != null && castReceivers.none {
                it.host == castSelected!!.host && it.port == castSelected!!.port
            }
        ) {
            if (!LiveCast.running) castSelected = null
        }
        if (castReceivers.isEmpty()) {
            box.addView(TextView(this).apply {
                text = L("受信機を探しています…", "Searching for receivers…")
                textSize = 13f
                setTextColor(0xFF8E8E93.toInt())
                setPadding(0, dp(6), 0, dp(6))
            })
            return
        }
        for (r in castReceivers) {
            val selected = castSelected?.host == r.host && castSelected?.port == r.port
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(9), dp(10), dp(9))
                background = GradientDrawable().apply {
                    setColor(if (selected) 0xFFE3F0FF.toInt() else 0xFFF2F2F7.toInt())
                    cornerRadius = dp(10).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(6) }
                setOnClickListener {
                    castSelected = r
                    rebuildCastRows()
                }
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            texts.addView(TextView(this).apply {
                text = r.name
                textSize = 14f
                setTextColor(0xFF1C1C1E.toInt())
            })
            texts.addView(TextView(this).apply {
                text = "${r.host}:${r.port}"
                textSize = 11f
                setTextColor(0xFF8E8E93.toInt())
            })
            row.addView(texts)
            if (selected) {
                row.addView(TextView(this).apply {
                    text = "✓"
                    textSize = 15f
                    setTextColor(0xFF0A84FF.toInt())
                })
            }
            box.addView(row)
        }
    }

    private fun refreshCastSheet() {
        castStatusText?.text = L("状態: ${LiveCast.status}", "Status: ${LiveCast.status}")
        castActionBtn?.text = if (LiveCast.running) L("停止", "Stop") else L("キャスト開始", "Start casting")
    }

    private fun castStartTapped() {
        if (LiveCast.running) {
            LiveCast.stop()
            refreshCastSheet()
            return
        }
        val target = castSelected
        if (target == null) {
            castStatusText?.text = L("受信機を選んでください", "Choose a receiver first")
            return
        }
        castPending = target
        if (castMode != CaptureService.MODE_VIDEO_ONLY &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_CAST_AUDIO)
            return
        }
        requestCastProjection()
    }

    private fun requestCastProjection() {
        if (castPending == null) return
        // Hide the panels but stay alive: the consent result comes
        // back to this activity, and only then can the service start.
        closeCastSheet()
        stopCcMediaTicker()
        ccOpen = false
        rootView?.removeAllViews()
        val mpm = getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE)
            as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAST_PROJ)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAST_AUDIO &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        ) {
            requestCastProjection()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAST_PROJ) {
            val target = castPending
            castPending = null
            if (resultCode == RESULT_OK && data != null && target != null) {
                val safeName = target.name.replace("\t", " ").replace("\n", " ")
                val encoded = "${target.host}\t${target.port}\t$safeName"
                startForegroundService(
                    CaptureService.startIntent(this, resultCode, data, encoded, castMode),
                )
            }
            finish()
        }
    }

    // ---------- Notification Center ----------

    private fun openNotifications() {
        val root = rootView ?: return
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x8C000000.toInt())
            isClickable = true
            setOnClickListener { closePanel() }
        }
        tapCloseHosts.add(overlay)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), statusBarHeight() + dp(14), dp(16), dp(10))
            isClickable = true
        }
        tapToClose(col)
        if (isLandscape()) {
            val colW = minOf(resources.displayMetrics.widthPixels, dp(680))
            overlay.addView(col, FrameLayout.LayoutParams(
                colW, ViewGroup.LayoutParams.MATCH_PARENT,
            ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL })
        } else {
            overlay.addView(col, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = L("通知センター", "Notification Center")
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val clearBtn = TextView(this).apply {
            text = L("すべて消す", "Clear all")
            textSize = 13f
            setTextColor(0xFF5BE7FF.toInt())
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener {
                try {
                    BadgeListenerService.instance?.cancelAllNotifications()
                } catch (e: Exception) { /* not connected */ }
                notifRefill?.invoke()
            }
        }
        header.addView(clearBtn)
        col.addView(header)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            ).apply { topMargin = dp(10) }
        }
        tapToClose(scroll)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tapToClose(list)
        scroll.addView(list, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        col.addView(scroll)

        notifRefill = refill@{
            list.removeAllViews()
            val svc = BadgeListenerService.instance
            if (svc == null) {
                list.addView(TextView(this).apply {
                    text = L("通知へのアクセスがオフです。有効にすると、ここに通知が並びます。",
                        "Notification access is off. Turn it on to see notifications here.")
                    textSize = 14f
                    setTextColor(0xDDFFFFFF.toInt())
                    setPadding(dp(6), dp(16), dp(6), dp(10))
                })
                list.addView(TextView(this).apply {
                    text = L("通知アクセスを開く", "Open notification access")
                    textSize = 14f
                    setTextColor(0xFF5BE7FF.toInt())
                    setPadding(dp(6), dp(8), dp(6), dp(8))
                    setOnClickListener {
                        ccStart(Intent(
                            android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                })
                return@refill
            }
            val items = try {
                svc.activeNotifications
                    .filter { sbn ->
                        sbn.packageName != packageName &&
                            (sbn.notification.flags and
                                android.app.Notification.FLAG_GROUP_SUMMARY) == 0
                    }
                    .sortedByDescending { it.postTime }
            } catch (e: Exception) { emptyList() }
            if (items.isEmpty()) {
                list.addView(TextView(this).apply {
                    text = L("通知はありません", "No notifications")
                    textSize = 14f
                    setTextColor(0xBBFFFFFF.toInt())
                    gravity = Gravity.CENTER
                    setPadding(0, dp(30), 0, 0)
                })
                return@refill
            }
            for (sbn in items) {
                list.addView(notifCard(sbn) { notifRefill?.invoke() })
            }
        }
        notifRefill?.invoke()
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration(150).start()
    }

    private fun notifCard(
        sbn: android.service.notification.StatusBarNotification,
        onRemoved: () -> Unit,
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(10), dp(8), dp(10))
            background = GradientDrawable().apply {
                setColor(0xD926262B.toInt())
                cornerRadius = dp(16).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }
        val iconView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            try {
                setImageDrawable(packageManager.getApplicationIcon(sbn.packageName))
            } catch (e: Exception) { /* leave blank */ }
        }
        card.addView(iconView)
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(10), 0, dp(4), 0) }
        }
        val appLabel = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) { sbn.packageName }
        val whenText = try {
            android.text.format.DateUtils.getRelativeTimeSpanString(
                sbn.postTime, System.currentTimeMillis(),
                android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
        } catch (e: Exception) { "" }
        texts.addView(TextView(this).apply {
            text = if (whenText.isEmpty()) appLabel else "$appLabel ・ $whenText"
            textSize = 11.5f
            setTextColor(0x99FFFFFF.toInt())
        })
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString()
        val body = extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString()
        if (!title.isNullOrEmpty()) {
            texts.addView(TextView(this).apply {
                text = title
                textSize = 14f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 2
            })
        }
        if (!body.isNullOrEmpty()) {
            texts.addView(TextView(this).apply {
                text = body
                textSize = 13f
                setTextColor(0xDDFFFFFF.toInt())
                maxLines = 3
            })
        }
        card.addView(texts)
        if (sbn.isClearable) {
            card.addView(TextView(this).apply {
                text = "✕"
                textSize = 14f
                setTextColor(0x99FFFFFF.toInt())
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
                setOnClickListener {
                    try {
                        BadgeListenerService.instance?.cancelNotification(sbn.key)
                    } catch (e: Exception) { /* raced a removal */ }
                    onRemoved()
                }
            })
        }
        card.setOnClickListener {
            try {
                sbn.notification.contentIntent?.send()
                closePanel()
            } catch (e: Exception) {
                ccToast(L("開けませんでした", "Could not open it"))
            }
        }
        return card
    }

    companion object {
        const val EXTRA_MODE = "mode"
        private const val REQ_CAST_AUDIO = 64
        private const val REQ_CAST_PROJ = 65
    }
}
