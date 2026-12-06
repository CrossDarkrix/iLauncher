package com.crossdarkrix.ioshome

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

/**
 * Keeps a thin, invisible touch strip along the top edge of the
 * screen so the Control Center / Notification Center can be pulled
 * down over OTHER apps, iOS style: a pull starting in the right part
 * of the edge opens the Control Center, anywhere else opens the
 * Notification Center (see OverlayActivity).
 *
 * The strip is hidden while the launcher itself (or the overlay
 * panel) is in the foreground, so the home screen keeps its own
 * built-in pull-down handling. Started and stopped by the
 * "set_overlay_cc" setting via [refresh].
 */
class StripService : Service() {

    private var wm: WindowManager? = null
    private var strip: View? = null
    private var stripShown = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        startForegroundWithNote()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        // A visible bar exactly as tall as the catch zone, so the
        // pull area reads as a UI element: on this device the status
        // bar band itself always belongs to the system shade (the
        // strip window DRAWS over the bar but SystemUI takes the
        // touches there — verified by measurement), so the bar sits
        // just under the status bar and spans the full width. Two
        // pills on it mark the zones, iPhone-ear style: the split is
        // at the center — right half Control Center, left half
        // Notification Center.
        val band = View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0x2BFFFFFF)
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat())
            }
        }
        fun pill() = View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xA6FFFFFF.toInt())
                cornerRadius = dp(3).toFloat()
            }
        }
        val handles = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            fun spacer(w: Float) = View(this@StripService).apply {
                layoutParams = android.widget.LinearLayout.LayoutParams(0, 1, w)
            }
            addView(spacer(26f))
            addView(pill(), android.widget.LinearLayout.LayoutParams(dp(64), dp(5)))
            addView(spacer(46f))
            addView(pill(), android.widget.LinearLayout.LayoutParams(dp(64), dp(5)))
            addView(spacer(12f))
        }
        strip = FrameLayout(this).apply {
            addView(band, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(28),
            ).apply {
                gravity = Gravity.TOP
                topMargin = statusBarHeight()
            })
            addView(handles, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(5),
            ).apply {
                gravity = Gravity.TOP
                topMargin = statusBarHeight() + dp(11)
            })
            var downX = 0f
            var downY = 0f
            var fired = false
            fun fire() {
                // Split at the center: the right half opens the
                // Control Center, the left half the Notification
                // Center — wide zones, easy to land on any device.
                launchPanel(if (downX > width * 0.5f) "cc" else "nc")
            }
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX
                        downY = ev.rawY
                        fired = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!fired && ev.rawY - downY > dp(22)) {
                            fired = true
                            fire()
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        // A short downward flick that never reached
                        // the move threshold still counts as a pull.
                        if (!fired && ev.rawY - downY > dp(14)) {
                            fired = true
                            fire()
                        }
                        true
                    }
                    else -> true
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE_STRIP -> hideStrip()
            else -> showStrip()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        hideStrip()
        strip = null
        wm = null
        running = false
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun showStrip() {
        val view = strip ?: return
        if (stripShown || !Settings.canDrawOverlays(this)) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            // On the Redmagic the status bar band itself always goes to
            // the system shade, so the practical catch zone is the band
            // just below the bar. Our panels are meant to REPLACE the
            // system shade, so the zone is wide (28dp): most edge pulls
            // that start under the bar land inside it. The trade-off is
            // that the top sliver of other apps belongs to the pull.
            statusBarHeight() + dp(28),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // LAYOUT_IN_SCREEN: without it the window's top starts BELOW
            // the status bar, so a pull beginning on the bar itself goes
            // to the system shade instead of the strip (verified on the
            // Redmagic: a drag from y=20 opened the shade, from just
            // below the bar it opened our panel).
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        try {
            wm?.addView(view, params)
            stripShown = true
        } catch (e: Exception) {
            // Permission revoked between the check and the add.
        }
    }

    private fun hideStrip() {
        val view = strip ?: return
        if (!stripShown) return
        try {
            wm?.removeView(view)
        } catch (e: Exception) {
            // Already detached.
        }
        stripShown = false
    }

    private fun launchPanel(mode: String) {
        try {
            startActivity(Intent(this, OverlayActivity::class.java).apply {
                putExtra(OverlayActivity.EXTRA_MODE, mode)
                // CLEAR_TASK: a panel left open earlier (e.g. the user
                // pressed Home instead of closing it) must never linger
                // under the new one — otherwise closing a fresh Control
                // Center would reveal a stale Notification Center and
                // look as if the wrong panel had opened.
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            })
        } catch (e: Exception) {
            // Background-start restrictions: nothing sensible to do.
        }
    }

    private fun startForegroundWithNote() {
        val channelId = "overlay_strip"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(channelId) == null) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Overlay", NotificationManager.IMPORTANCE_MIN),
            )
        }
        val note = android.app.Notification.Builder(this, channelId)
            .setContentTitle("iLauncher")
            .setContentText("Control Center strip is on")
            .setSmallIcon(applicationInfo.icon)
            .build()
        try {
            startForeground(NOTIF_ID, note)
        } catch (e: Exception) {
            // The platform rejected the foreground start (e.g. a
            // missing FGS permission): die quietly instead of taking
            // the whole launcher process down.
            stopSelf()
        }
    }

    companion object {
        private const val NOTIF_ID = 4201
        const val ACTION_SHOW_STRIP = "com.crossdarkrix.ioshome.strip.SHOW"
        const val ACTION_HIDE_STRIP = "com.crossdarkrix.ioshome.strip.HIDE"
        const val PREF_KEY = "set_overlay_cc"

        @Volatile
        var running: Boolean = false
            private set

        fun enabled(ctx: Context): Boolean =
            ctx.getSharedPreferences("usage", Context.MODE_PRIVATE)
                .getBoolean(PREF_KEY, false)

        /** Start the service when the setting is on and the overlay
         *  permission is granted; stop it otherwise. Safe to call
         *  from any lifecycle point. */
        fun refresh(ctx: Context) {
            // Never let a service-start failure crash the caller: the
            // launcher must stay alive even if the platform rejects
            // the foreground-service start.
            try {
                if (enabled(ctx) && Settings.canDrawOverlays(ctx)) {
                    ctx.startForegroundService(
                        Intent(ctx, StripService::class.java).setAction(ACTION_SHOW_STRIP),
                    )
                } else {
                    ctx.stopService(Intent(ctx, StripService::class.java))
                }
            } catch (e: Exception) {
                // Platform refused the start; the strip stays off.
            }
        }

        /** Show or hide just the strip window (the service keeps
         *  running). Used by the launcher and the panel activity so
         *  their own pull-down handling is never shadowed. */
        fun setStripVisible(ctx: Context, visible: Boolean) {
            if (!running) return
            val action = if (visible) ACTION_SHOW_STRIP else ACTION_HIDE_STRIP
            try {
                ctx.startService(Intent(ctx, StripService::class.java).setAction(action))
            } catch (e: Exception) {
                // Service died between the check and the call.
            }
        }
    }
}
