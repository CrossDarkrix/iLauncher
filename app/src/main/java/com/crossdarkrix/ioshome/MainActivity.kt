package com.crossdarkrix.ioshome

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.os.Process
import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Base64
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.animation.Animation
import android.view.animation.RotateAnimation
import android.media.projection.MediaProjectionManager
import com.crossdarkrix.ioshome.cast.CaptureService
import com.crossdarkrix.ioshome.cast.CastDiscovery
import com.crossdarkrix.ioshome.cast.CastReceiver
import com.crossdarkrix.ioshome.cast.LiveCast
import android.provider.MediaStore
import android.provider.ContactsContract
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.LruCache
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Button
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * iOS-style home screen.
 *
 * Pages of apps in a 4-column grid over the system wallpaper, a translucent
 * dock, and — one page past the last grid page — an App Library with
 * category cards (おすすめ / 最近追加 / Android categories) and full-text
 * search across every installed app.
 */
internal const val CC_AIRPLANE = 1
internal const val CC_WIFI = 2
internal const val CC_BT = 3
internal const val CC_MOON = 4
internal const val CC_ROTATE = 5
internal const val CC_TORCH = 6
internal const val CC_TIMER = 7
internal const val CC_CALC = 8
internal const val CC_CAMERA = 9
internal const val CC_SUN = 10
internal const val CC_VOL = 11
internal const val CC_CAST = 12
internal const val CC_GEAR = 13
internal const val CC_HOUSE = 14
internal const val CC_BELL = 15
internal const val CC_NOTE = 16
internal const val CC_SPARKLE = 17
internal const val CC_PAINT = 18
internal const val CC_CLOCK = 19
internal const val CC_SLIDERS = 20
internal const val CC_PREV = 21
internal const val CC_PLAY = 22
internal const val CC_PAUSE = 23
internal const val CC_NEXT = 24
internal const val CC_AIRPLAY_AUDIO = 25

class MainActivity : Activity() {

    companion object {
        private const val COLUMNS = 4
        private const val ROWS = 6
        private const val REQ_HOME_ROLE = 42
        private const val REQ_PICK_WIDGET = 43
        private const val REQ_CONFIGURE_WIDGET = 44
        private const val REQ_PICK_ICON = 46
        private const val REQ_EXPORT = 47
        private const val REQ_IMPORT = 48
        private const val REQ_BIND_WIDGET = 49
        private const val REQ_CONTACTS = 50
        private const val REQ_LOCATION = 51
        private const val REQ_PRECISE_LOCATION = 52
        private const val REQ_MEDIA_AUDIO = 52
        private const val REQ_ILOS = 63
        private const val REQ_CAST_AUDIO = 64
        private const val REQ_CAST_PROJ = 65
        private const val REQ_PHOTO_PICK = 66
        private const val WIDGET_HOST_ID = 2021

        /** Pager layout: 0 = widget page, 1..gridPages = app grids,
         *  gridPages + 1 = App Library. */
        private const val FIRST_GRID_PAGE = 1
    }

    private lateinit var root: FrameLayout
    private lateinit var pager: SnapPager
    private lateinit var dotsBox: LinearLayout
    private lateinit var dockView: View
    private lateinit var setupChip: TextView
    private lateinit var usage: SharedPreferences

    private var apps: List<AppEntry> = emptyList()
    private val iconCache = LruCache<String, Drawable>(256)
    private var pageWidthPx = 0
    private var gridPages = 1

    private var searchOverlay: View? = null
    private var spotlightOverlay: View? = null
    private var ccOverlay: View? = null
    private var ccRefresh: (() -> Unit)? = null
    private var ccTorchOn = false
    private var ccPanelTop = false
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
    private var ccMediaSeek: android.widget.SeekBar? = null
    private var ccMediaPosText: TextView? = null
    private var ccMediaRemainText: TextView? = null
    private var ccMediaPlayGlyph: CcGlyphView? = null
    private var ccMediaTitleText: TextView? = null
    private var ccMediaArtistText: TextView? = null
    private var ccMediaArtView: android.widget.ImageView? = null
    private var ccMediaSeeking = false
    private val ccMediaHandler = Handler(Looper.getMainLooper())
    private var ccMediaTicker: Runnable? = null
    private var notifOverlay: View? = null
    private var notifScroll: ScrollView? = null
    private var notifStartScrollY = 0
    private var notifRefill: (() -> Unit)? = null
    private var hintBarLeft: View? = null
    private var hintBarRight: View? = null
    private var spotlightInput: EditText? = null
    private var spotlightResults: LinearLayout? = null
    private var spotlightScroll: ScrollView? = null
    private var swipeStartScrollY = 0
    private var currentPagerPage = FIRST_GRID_PAGE
    private var swipeTrackX = 0f
    private var swipeTrackY = 0f
    private var swipeTrackTime = 0L
    /** True once the current pull-down has been claimed for a panel
     *  (notification center / control center / Spotlight): the home
     *  underneath has been sent a cancel and stops reacting. */
    private var pullClaimed = false

    /** Set by a home view that owns the current gesture's drag
     *  (the volume pills, the todo list): the activity-level
     *  pull-down must stand down for this gesture. Views set it
     *  on ACTION_DOWN; dispatchTouchEvent clears it on the next
     *  ACTION_DOWN. */
    private var pullLocked = false
    private var pkgReceiver: BroadcastReceiver? = null
    private var appRefreshPending = false
    private val refreshAppsRunnable = Runnable { refreshAppsFromPackages() }
    private var categoryOverlay: View? = null

    private lateinit var widgetHost: AppWidgetHost
    private lateinit var widgetManager: AppWidgetManager
    private var widgetColumn: LinearLayout? = null
    private var pendingWidgetId = -1
    private var pendingWidgetInfo: AppWidgetProviderInfo? = null
    private var widgetPickerOverlay: View? = null
    private var pickerForHome = false
    private var pendingWidgetHome = false

    private var pagerInner: LinearLayout? = null
    private var widgetPageView: View? = null
    private var libraryPageView: View? = null
    private var menuOverlay: View? = null
    private var homeEffectView: HomeEffectView? = null
    private var editMode = false
    private var editBar: View? = null

    /** Delete badges of home/dock cells, shown only in edit mode. */
    private val homeBadges = mutableListOf<TextView>()

    /** Notification count badges (one per app/folder cell) with the
     *  provider that computes each badge's current count. The registry
     *  is cleared whenever the pages are rebuilt. */
    private val countBadges = mutableListOf<Pair<TextView, () -> Int>>()

    private fun badgesEnabled(): Boolean = usage.getBoolean("set_badges", true)

    private fun settingShowHidden(): Boolean = usage.getBoolean("set_show_hidden", false)

    private fun badgeCountFor(pkg: String): Int =
        if (badgesEnabled()) BadgeListenerService.counts[pkg] ?: 0 else 0

    private fun notificationAccessGranted(): Boolean {
        val flat = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners",
        ) ?: return false
        return flat.split(":").any { it.startsWith("$packageName/") }
    }

    /** Creates a red iOS-style count badge and registers it for live
     *  refreshes. The caller positions it over the cell's icon. */
    private fun makeCountBadge(provider: () -> Int): TextView {
        val badge = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(5), 0, dp(5), 0)
            minimumWidth = dp(19)
            background = GradientDrawable().apply {
                setColor(0xFFFF3B30.toInt())
                cornerRadius = dp(10).toFloat()
            }
            visibility = View.GONE
        }
        countBadges.add(badge to provider)
        applyCountBadge(badge, provider)
        return badge
    }

    private fun applyCountBadge(badge: TextView, provider: () -> Int) {
        val n = if (editMode) 0 else provider()
        if (n <= 0) {
            badge.visibility = View.GONE
        } else {
            badge.text = if (n > 99) "99+" else n.toString()
            badge.visibility = View.VISIBLE
        }
    }

    private fun refreshCountBadges() {
        if (!::usage.isInitialized) return
        for ((badge, provider) in countBadges) {
            if (badge.isAttachedToWindow) applyCountBadge(badge, provider)
        }
    }

    /** One slot of the home layout: a single app or a folder. */
    private sealed interface HomeItem {
        data class AppItem(val entry: AppEntry) : HomeItem
        data class FolderItem(val id: String, var name: String, val pkgs: MutableList<String>) : HomeItem
        /** An app widget placed on the home grid; its anchor slot is the
         *  top-left cell and it covers cols x rows cells from there. */
        data class WidgetItem(val widgetId: Int, val cols: Int, val rows: Int) : HomeItem
        /** A built-in widget (clock / analog clock / calendar) placed on
         *  the home grid, with the same span model as WidgetItem. */
        data class BuiltinItem(val type: String, val cols: Int, val rows: Int) : HomeItem
    }

    private var layout: MutableList<HomeItem> = mutableListOf()

    /** Free placement: each home item owns a grid slot (page * 24 +
     *  position in page), keyed by "a:<pkg>" / "f:<folder id>". Items
     *  render at their slot and gaps stay empty, instead of everything
     *  packing to the top-left. */
    private var layoutSlots = mutableMapOf<String, Int>()

    private fun itemKey(item: HomeItem): String = when (item) {
        is HomeItem.AppItem -> "a:" + item.entry.packageName
        is HomeItem.FolderItem -> "f:" + item.id
        is HomeItem.WidgetItem -> "w:" + item.widgetId
        is HomeItem.BuiltinItem -> "b:" + item.type
    }

    private fun slotOf(item: HomeItem): Int = layoutSlots[itemKey(item)] ?: Int.MAX_VALUE

    /** Home grid row height: the pager height divided by ROWS, so the
     *  six rows fill the whole page. (Rows used to be a fixed dp(88),
     *  which left an unreachable dead band above the dock on tall
     *  phones.) Measured after the first layout; dp(88) until then. */
    private var rowHeightPx = 0

    private fun rowH(): Int {
        if (rowHeightPx > 0) return rowHeightPx
        if (::pager.isInitialized && pager.height > 0) return pager.height / ROWS
        return dp(88)
    }

    private fun setSlot(item: HomeItem, slot: Int) {
        layoutSlots[itemKey(item)] = slot
    }

    private fun clearSlot(item: HomeItem) {
        layoutSlots.remove(itemKey(item))
    }

    private fun clearAppSlots(pkgs: Collection<String>) {
        for (p in pkgs) layoutSlots.remove("a:$p")
    }

    private fun firstFreeSlot(from: Int): Int {
        val used = occupiedSlots()
        var s = from
        while (s in used) s++
        return s
    }

    /** Grid span (cols to rows) for widget-like items, else null. */
    private fun spanOf(item: HomeItem): Pair<Int, Int>? = when (item) {
        is HomeItem.WidgetItem -> item.cols to item.rows
        is HomeItem.BuiltinItem -> item.cols to item.rows
        else -> null
    }

    /** Slots a spanned item covers besides its anchor (top-left) slot. */
    private fun coveredSlots(item: HomeItem): List<Int> {
        val span = spanOf(item) ?: return emptyList()
        val anchor = slotOf(item)
        if (anchor == Int.MAX_VALUE) return emptyList()
        val out = mutableListOf<Int>()
        for (r in 0 until span.second) {
            for (c in 0 until span.first) {
                if (r != 0 || c != 0) out.add(anchor + r * COLUMNS + c)
            }
        }
        return out
    }

    /** Every slot taken on the grid: anchors plus widget-covered cells. */
    private fun occupiedSlots(): Set<Int> {
        val out = layoutSlots.values.toMutableSet()
        for (item in layout) {
            if (spanOf(item) != null) out.addAll(coveredSlots(item))
        }
        return out
    }

    /** First anchor slot whose cols x rows rectangle is completely free. */
    private fun firstFreeRect(cols: Int, rows: Int): Int {
        val occupied = occupiedSlots()
        var anchor = 0
        while (anchor < 24 * 40) {
            val col = anchor % COLUMNS
            val row = (anchor / COLUMNS) % ROWS
            if (col + cols <= COLUMNS && row + rows <= ROWS) {
                var free = true
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        if (anchor + r * COLUMNS + c in occupied) free = false
                    }
                }
                if (free) return anchor
            }
            anchor++
        }
        return anchor
    }

    /** The last slot an item occupies (a widget's bottom-right cell). */
    private fun lastSlotOf(item: HomeItem): Int {
        val anchor = slotOf(item)
        val span = spanOf(item)
        return if (span != null && anchor != Int.MAX_VALUE) {
            anchor + (span.second - 1) * COLUMNS + (span.first - 1)
        } else {
            anchor
        }
    }

    private fun appendedSlot(): Int =
        firstFreeSlot((layoutSlots.values.maxOrNull() ?: -1) + 1)

    private fun itemAtSlot(slot: Int): HomeItem? {
        val visible = visibleItems()
        visible.firstOrNull { slotOf(it) == slot }?.let { return it }
        // A spanned item's covered cells belong to that item.
        return visible.filter { spanOf(it) != null }
            .firstOrNull { slot in coveredSlots(it) }
    }

    /** Apps checked (✓) during edit mode for batch folder moves. */
    private val checkedPkgs = mutableSetOf<String>()
    private val checkBadges = mutableListOf<Pair<TextView, String>>()

    private var dragLayer: FrameLayout? = null
    private var folderOverlay: View? = null

    /** Set when a folder was renamed in its overlay; the home grid still
     *  shows the old label until the pages are rebuilt on close. */
    private var folderDirty = false

    /** Status-bar height in px, captured from the main column's insets so
     *  full-screen overlays can keep clear of the status bar too. */
    private var topInsetPx: Int = 0

    /** Current status-bar inset, read from the window at call time. The
     *  captured field alone proved unreliable, so overlays ask the window
     *  directly when they open. */
    private fun currentTopInset(): Int {
        val ins = root.rootWindowInsets ?: return topInsetPx
        return if (Build.VERSION.SDK_INT >= 30) {
            ins.getInsets(WindowInsets.Type.statusBars()).top
        } else {
            @Suppress("DEPRECATION") ins.systemWindowInsetTop
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashReporter()
        // Notification badges: the listener service pushes new counts
        // here; the actual numbers live in its companion.
        BadgeListenerService.onChanged = {
            runOnUiThread {
                refreshCountBadges()
                if (notifOverlay != null) notifRefill?.invoke()
            }
        }
        usage = getSharedPreferences("usage", MODE_PRIVATE)
        loadTheme()
        usage.edit().putString("cc_style_cache", theme.ccStyle).apply()
        StripService.refresh(this)
        val storedCrash = usage.getString("last_crash", null)
        if (!storedCrash.isNullOrEmpty()) {
            // A previous crash is on record: show ONLY its trace and stop.
            // Normal startup would very likely die at the same spot again
            // (possibly before any dialog could appear), so the trace
            // gets its own screen. A plain button clears it and retries
            // (a long-press on a ScrollView proved unreliable).
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(0xFF1B1B1E.toInt())
                setPadding(0, dp(40), 0, 0)
            }
            container.addView(Button(this).apply {
                text = L("記録を消して通常起動", "Clear Log and Start Normally")
                setOnClickListener {
                    usage.edit().remove("last_crash").apply()
                    recreate()
                }
            })
            val traceView = TextView(this).apply {
                text = L("前回クラッシュしました。\n\n", "The app crashed last time.\n\n") + storedCrash
                textSize = 11f
                setTextColor(Color.WHITE)
                setPadding(dp(16), dp(12), dp(16), dp(16))
            }
            val scroll = ScrollView(this).apply { addView(traceView) }
            container.addView(scroll, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            ))
            setContentView(container)
            return
        }
        pageWidthPx = resources.displayMetrics.widthPixels
        apps = AppLoader.load(this)
        applyAppOverrides()
        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = AppWidgetHost(this, WIDGET_HOST_ID)
        loadDock()
        loadLayout()
        loadBuiltinWidgets()

        root = FrameLayout(this)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(
            column,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        // Faint hint bars for the two invisible top-corner gestures:
        // left = notification center, right = control center.
        val sbRes = resources.getIdentifier("status_bar_height", "dimen", "android")
        val sbH = if (sbRes > 0) resources.getDimensionPixelSize(sbRes) else dp(24)
        fun hintBar(right: Boolean): View {
            val bar = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(0x4DFFFFFF)
                    cornerRadius = dp(3).toFloat()
                }
                isClickable = false
                isFocusable = false
            }
            root.addView(bar, FrameLayout.LayoutParams(dp(56), dp(4)).apply {
                gravity = Gravity.TOP or (if (right) Gravity.END else Gravity.START)
                topMargin = sbH + dp(12)
                if (right) rightMargin = dp(16) else leftMargin = dp(16)
            })
            return bar
        }
        hintBarLeft = hintBar(false)
        hintBarRight = hintBar(true)
        column.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            val bars = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.systemBars())
            } else {
                android.graphics.Insets.of(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
                )
            }
            v.setPadding(bars.left, bars.top + dp(6), bars.right, bars.bottom + dp(6))
            topInsetPx = bars.top
            insets
        }

        setupChip = TextView(this).apply {
            text = "デフォルトのホームアプリに設定する"
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(0x66000000)
                cornerRadius = dp(18).toFloat()
            }
            setOnClickListener { requestHomeRole() }
        }
        val chipWrap = LinearLayout(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(setupChip)
        }
        column.addView(chipWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        pager = SnapPager(this)
        pager.onPageChanged = { page ->
            currentPagerPage = page
            applyPageAnim()
            updateDots((page - FIRST_GRID_PAGE).coerceIn(0, gridPages - 1))
            // The App Library page has no dock, like iOS; the widget
            // page drops it too so the widgets get the full height.
            if (::dockView.isInitialized) {
                dockView.visibility =
                    if (page == 0 || page >= gridPages + 1) View.GONE else View.VISIBLE
            }
        }
        column.addView(
            pager,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        buildPages()

        dotsBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
        }
        column.addView(dotsBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        buildDots(gridPages)
        updateDots(0)

        dockView = buildDock()
        column.addView(dockView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        dragLayer = FrameLayout(this)
        root.addView(dragLayer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        homeEffectView = HomeEffectView()
        homeEffectView?.reflectionSource = column
        // Under the home content (the owner's idea): the effects
        // play over the wallpaper but beneath icons, widgets and
        // folders, like a live wallpaper built into the launcher.
        root.addView(homeEffectView, 0, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))

        setContentView(root)
        root.post {
            if (!usage.getBoolean("setup_done", false)) openSetup(0)
            else routeFromIntent(intent)
        }
        registerPackageReceiver()
        // Audio-route changes (headphones, Bluetooth, speaker) are
        // another moment the global-mix Visualizer can go silent;
        // re-attach when one happens during playback.
        try {
            getSystemService(android.media.AudioManager::class.java)
                ?.registerAudioDeviceCallback(
                    object : android.media.AudioDeviceCallback() {
                        override fun onAudioDevicesAdded(
                            addedDevices: Array<out android.media.AudioDeviceInfo>?,
                        ) {
                            if (visualizer != null && mediaPlaying) {
                                recreateVisualizerThrottled()
                            }
                        }

                        override fun onAudioDevicesRemoved(
                            removedDevices: Array<out android.media.AudioDeviceInfo>?,
                        ) {
                            if (visualizer != null && mediaPlaying) {
                                recreateVisualizerThrottled()
                            }
                        }
                    },
                    null,
                )
        } catch (e: Exception) {
        }
        // The first grid page is home; the widget page sits to its left.
        pager.post {
            // Now that the pager has its real height, rebuild once so
            // the rows fill the page (they were built on the fallback).
            // rebuildPages, not buildPages: the pager (a scroll view)
            // can host only one direct child, which buildPages adds.
            if (pager.height > 0 && pager.height / ROWS != rowHeightPx) {
                rebuildPages()
            }
            pager.goToPage(FIRST_GRID_PAGE, smooth = false)
        }
    }

    override fun onStart() {
        super.onStart()
        if (::widgetHost.isInitialized) widgetHost.startListening()
    }

    override fun onStop() {
        super.onStop()
        if (::widgetHost.isInitialized) widgetHost.stopListening()
    }

    override fun onResume() {
        super.onResume()
        if (::setupChip.isInitialized) {
            setupChip.visibility = if (isDefaultHome()) View.GONE else View.VISIBLE
        }
        // Counts may have moved while we were away (including the user
        // granting notification access in the system settings).
        if (::root.isInitialized) refreshCountBadges()
        // A package change that landed mid-drag or mid-edit deferred
        // its refresh to here.
        if (appRefreshPending) refreshAppsFromPackages()
        if (setupOverlay != null) openSetup(setupPageIdx)
        // The home screen has its own pull-down handling; the
        // over-other-apps strip must not shadow it here.
        StripService.setStripVisible(this, false)
        StripService.refresh(this)
    }

    override fun onPause() {
        super.onPause()
        // Leaving the launcher: the strip takes over so the Control
        // Center / Notification Center stay one pull away in any app.
        StripService.setStripVisible(this, true)
    }

    /** Watches for apps being installed, updated or uninstalled so the
     *  home screen, dock and App Library never show stale icons (a
     *  removed app lingering, a new app missing). */
    private fun registerPackageReceiver() {
        if (pkgReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: Intent?) {
                if (!::root.isInitialized) return
                // Installs and removals arrive in bursts (added,
                // replaced, changed); coalesce into one refresh.
                root.removeCallbacks(refreshAppsRunnable)
                root.postDelayed(refreshAppsRunnable, 700)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        try {
            registerReceiver(receiver, filter)
            pkgReceiver = receiver
        } catch (e: Exception) {
            // Without the receiver the launcher still refreshes on its
            // next cold start; never let registration crash startup.
        }
    }

    /** Reloads the installed-app list and reconciles the home layout,
     *  dock and App Library with it, exactly like a cold start does. */
    private fun refreshAppsFromPackages() {
        if (!::root.isInitialized) return
        if (dragView != null || editMode) {
            // Rebuilding cells mid-drag or mid-edit would tear the
            // gesture apart; onResume picks the refresh up instead.
            appRefreshPending = true
            return
        }
        appRefreshPending = false
        apps = AppLoader.load(this)
        applyAppOverrides()
        loadDock()
        loadLayout()
        libraryPageView = null
        rebuildPages()
        refreshWidgets()
        refreshCountBadges()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (setupOverlay != null) return
        if (routeFromIntent(intent)) return
        // The Home button brings us back to the first grid page, like iOS.
        closeOverlays()
        closeSettingsAnimated()
        if (::pager.isInitialized) pager.goToPage(FIRST_GRID_PAGE)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Back closes an open menu / edit mode / overlay; on the home pages
        // themselves it does nothing (a launcher must not finish itself).
        when {
            setupOverlay != null -> { }
            menuOverlay != null -> {
                val a = if (menuOverlay === menuBackTarget) menuBackAction else null
                menuBackAction = null
                menuBackTarget = null
                closeMenu()
                a?.invoke()
            }
            resizeOverlay != null -> exitResizeMode()
            widgetPickerOverlay != null -> closeWidgetPicker()
            categoryPickerOverlay != null -> closeCategoryPicker()
            launcherSettingsOverlay != null ->
                settingsBackAction?.invoke() ?: closeLauncherSettings()
            appSettingsOverlay != null -> closeAppSettings()
            editMode -> exitEditMode()
            spotlightOverlay != null -> closeSpotlight()
            searchOverlay != null || categoryOverlay != null || folderOverlay != null -> closeOverlays()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_ILOS) {
            if (resultCode == RESULT_OK) {
                val uri = data?.data
                if (uri != null && importTheme(uri) != null) {
                    Toast.makeText(this, L("テーマを読み込めませんでした", "Could not import the theme"), Toast.LENGTH_SHORT).show()
                }
            }
            openThemePicker()
            menuBackAction = { openLauncherSettings() }
            menuBackTarget = menuOverlay
            return
        }
        when (requestCode) {
            REQ_CAST_PROJ -> {
                val target = castPending
                castPending = null
                if (resultCode == RESULT_OK && data != null && target != null) {
                    val safeName = target.name.replace("\t", " ").replace("\n", " ")
                    val encoded = "${target.host}\t${target.port}\t$safeName"
                    startForegroundService(
                        CaptureService.startIntent(this, resultCode, data, encoded, castMode),
                    )
                }
            }
            REQ_PHOTO_PICK -> {
                if (resultCode == RESULT_OK) {
                    val picked = mutableListOf<String>()
                    val clip = data?.clipData
                    if (clip != null) {
                        for (i in 0 until clip.itemCount) picked.add(clip.getItemAt(i).uri.toString())
                    } else {
                        data?.data?.let { picked.add(it.toString()) }
                    }
                    for (u in picked) {
                        try {
                            contentResolver.takePersistableUriPermission(
                                android.net.Uri.parse(u),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        } catch (e: Exception) { }
                    }
                    if (picked.isNotEmpty()) {
                        wdata.edit().putString("photo_uris", picked.joinToString("\n")).apply()
                        refreshWidgets()
                        rebuildPages()
                    }
                }
            }
            REQ_PICK_WIDGET -> {
                val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                    ?: pendingWidgetId
                if (resultCode == RESULT_OK && id >= 0) {
                    val configure = widgetManager.getAppWidgetInfo(id)?.configure
                    if (configure != null) {
                        try {
                            startActivityForResult(
                                Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                                    component = configure
                                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                                },
                                REQ_CONFIGURE_WIDGET,
                            )
                            return
                        } catch (e: Exception) {
                            // Configure screen unavailable; add the widget as-is.
                        }
                    }
                    finishAddWidget(id)
                } else if (id >= 0) {
                    widgetHost.deleteAppWidgetId(id)
                }
                pendingWidgetId = -1
            }
            REQ_BIND_WIDGET -> {
                val id = pendingWidgetId
                val info = pendingWidgetInfo
                if (resultCode == RESULT_OK && id >= 0 && info != null) {
                    proceedWidgetBind(id, info)
                } else {
                    if (id >= 0) widgetHost.deleteAppWidgetId(id)
                    pendingWidgetId = -1
                    pendingWidgetInfo = null
                    pendingWidgetHome = false
                }
            }
            REQ_CONFIGURE_WIDGET -> {
                val id = pendingWidgetId
                if (id >= 0) {
                    if (resultCode == RESULT_OK) {
                        finishPendingWidget(id)
                    } else {
                        widgetHost.deleteAppWidgetId(id)
                        pendingWidgetId = -1
                        pendingWidgetInfo = null
                        pendingWidgetHome = false
                    }
                } else {
                    pendingWidgetId = -1
                    pendingWidgetInfo = null
                    pendingWidgetHome = false
                }
            }
            REQ_PICK_ICON -> {
                val pkg = iconPickTarget
                iconPickTarget = null
                if (resultCode == RESULT_OK && pkg != null) {
                    data?.data?.let { saveCustomIcon(pkg, it) }
                    val e = entryFor(pkg)
                    if (e != null && settingsEntryPkg == pkg && appSettingsOverlay != null) {
                        refreshAppSettings(e)
                    }
                }
            }
            REQ_EXPORT -> {
                if (resultCode == RESULT_OK) {
                    data?.data?.let { writeBackup(it) }
                }
            }
            REQ_IMPORT -> {
                if (resultCode == RESULT_OK) {
                    data?.data?.let { readBackup(it) }
                }
            }
        }
    }

    // ---- widget page (left of the first grid page) ---------------------------

    private fun loadWidgetIds(): MutableList<Int> =
        (usage.getString("widget_ids", "") ?: "")
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .toMutableList()

    private fun saveWidgetIds(ids: List<Int>) {
        usage.edit().putString("widget_ids", ids.joinToString(",")).apply()
    }

    /** Built-in widgets rendered by the launcher itself ("clock", "calendar"). */
    private val builtinWidgets = mutableListOf<String>()

    private fun loadBuiltinWidgets() {
        builtinWidgets.clear()
        val raw = usage.getString("builtin_widgets", null) ?: return
        builtinWidgets.addAll(
            raw.split(",").map { it.trim() }
                .filter { it == "clock" || it == "aclock" || it == "calendar" || it == "weather" || it == "system" || it == "media" || it == "sysring" || it == "systext" || it == "netgraph" || it == "nettext" || it == "todo" || it == "memo" || it == "sticky" || it == "calc" || it == "battery" || it == "wifi" || it == "volume" || it == "photo" || it == "stocks" },
        )
    }

    private fun saveBuiltinWidgets() {
        usage.edit().putString("builtin_widgets", builtinWidgets.joinToString(",")).apply()
    }

    private fun buildWidgetPage(): View {
        // The page scrolls vertically through the stacked widgets.
        // Claiming vertical drags at intercept level matters: drags
        // that start on a clickable child (clock, weather, media
        // controls) never reach this view's own touch listener, so
        // without the intercept claim they could not start a scroll.
        val scroll = object : ScrollView(this) {
            private var iDownX = 0f
            private var iDownY = 0f

            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        iDownX = ev.x
                        iDownY = ev.y
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = ev.y - iDownY
                        val dx = ev.x - iDownX
                        if (abs(dy) > dp(8) && abs(dy) > abs(dx) * 1.2f) {
                            parent?.requestDisallowInterceptTouchEvent(true)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        parent?.requestDisallowInterceptTouchEvent(false)
                }
                return super.onInterceptTouchEvent(ev)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(pageWidthPx, ViewGroup.LayoutParams.MATCH_PARENT)
            isVerticalScrollBarEnabled = false
            setBackgroundColor(0x66000000)
        }
        // Let vertical drags scroll the widgets instead of turning the page.
        var downX = 0f
        var downY = 0f
        scroll.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.y - downY) > abs(ev.x - downX) * 1.2f) {
                        v.parent.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(16))
        }
        scroll.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(12))
        }
        header.addView(TextView(this).apply {
            text = "ウィジェット"
            textSize = 19f
            setTextColor(Color.WHITE)
            setShadowLayer(4f, 0f, 1f, 0xCC000000.toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        // No "+" button here: it sat right where a thumb lands when
        // scrolling the widget page and was too easy to hit by
        // accident. Widgets are added from the home edit menu
        // instead (each widget row offers "add to widget page").
        col.addView(header)

        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(container)
        widgetColumn = container
        refreshWidgets()
        return scroll
    }

    private fun refreshWidgets() {
        val col = widgetColumn ?: return
        col.removeAllViews()
        for (type in builtinWidgets) {
            col.addView(builtinWrap(type))
        }
        val ids = loadWidgetIds()
        if (builtinWidgets.isEmpty() && ids.isEmpty()) {
            col.addView(TextView(this).apply {
                text = L("ホームの編集メニューからウィジェットを追加できます", "Add widgets from the home edit menu")
                textSize = 14f
                setTextColor(0xDDFFFFFF.toInt())
                gravity = Gravity.CENTER
                setPadding(0, dp(48), 0, 0)
            })
            return
        }
        for (id in ids) {
            val info = widgetManager.getAppWidgetInfo(id) ?: continue
            val hostView = widgetHost.createView(this, id, info)
            hostView.setAppWidget(id, info)
            val storedH = usage.getInt("widget_h:$id", 0)
            val height = if (storedH > 0) dp(storedH) else maxOf(dp(info.minHeight), dp(90))
            val wrap = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, height,
                ).apply { bottomMargin = dp(14) }
            }
            attachPageWidgetHold(wrap, id, wrap)
            attachPageWidgetHold(hostView, id, wrap)
            wrap.addView(hostView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            col.addView(wrap)
        }
    }

    private fun pickWidget() {
        openWidgetPicker(forHome = false)
    }

    private fun closeWidgetPicker() {
        widgetPickerOverlay?.let {
            if (::root.isInitialized) root.removeView(it)
        }
        widgetPickerOverlay = null
    }

    /** Own widget picker (the system one squeezes every provider of
     *  every app into one cramped flat list): providers are grouped
     *  under their app, entries get breathing room, and a search box
     *  filters by app or widget name. */
    private fun openWidgetPicker(forHome: Boolean) {
        pickerForHome = forHome
        closeWidgetPicker()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { closeWidgetPicker() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xF21B1B1E.toInt())
                cornerRadius = dp(28).toFloat()
            }
            setPadding(dp(18), dp(16), dp(18), dp(16))
            isClickable = true
        }
        val cardH = (resources.displayMetrics.heightPixels * 0.78).toInt()
        overlay.addView(card, FrameLayout.LayoutParams(pageWidthPx - dp(32), cardH).apply {
            gravity = Gravity.CENTER
        })
        card.addView(TextView(this).apply {
            text = if (forHome) {
                L("ホームに追加するウィジェット", "Add a Widget to Home")
            } else {
                L("ウィジェットを追加", "Add a Widget")
            }
            textSize = 17f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(10))
        })
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val search = EditText(this).apply {
            hint = "アプリやウィジェットを検索"
            setHintTextColor(0x88FFFFFF.toInt())
            setTextColor(Color.WHITE)
            textSize = 15f
            isSingleLine = true
            background = GradientDrawable().apply {
                setColor(0x1EFFFFFF)
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    fillWidgetPickerList(listBox, s?.toString()?.trim() ?: "")
                }
            })
        }
        card.addView(search, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(8) })
        val scroll = ScrollView(this).apply { addView(listBox) }
        card.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ))
        fillWidgetPickerList(listBox, "")
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        widgetPickerOverlay = overlay
    }

    private fun fillWidgetPickerList(box: LinearLayout, query: String) {
        box.removeAllViews()
        val pm = packageManager
        val providers = try {
            widgetManager.installedProviders
        } catch (e: Exception) {
            emptyList()
        }
        val groups = providers.groupBy { it.provider.packageName }
            .map { (pkg, infos) ->
                val appLabel = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (e: Exception) {
                    pkg
                }
                Triple(pkg, appLabel, infos)
            }
            .sortedBy { it.second.lowercase() }
        var any = false
        for ((pkg, appLabel, infos) in groups) {
            val matched = infos.filter { info ->
                if (query.isEmpty()) {
                    true
                } else {
                    val wl = try { info.loadLabel(pm) } catch (e: Exception) { "" }
                    appLabel.contains(query, ignoreCase = true) ||
                        wl.contains(query, ignoreCase = true)
                }
            }
            if (matched.isEmpty()) continue
            any = true
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(14), dp(2), dp(6))
            }
            val entry = entryFor(pkg)
            val icon = if (entry != null) {
                iconFor(entry)
            } else {
                try { pm.getApplicationIcon(pkg) } catch (e: Exception) { null }
            }
            if (icon != null) {
                header.addView(ImageView(this).apply {
                    setImageDrawable(icon)
                    layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                        rightMargin = dp(8)
                    }
                })
            }
            header.addView(TextView(this).apply {
                text = appLabel
                textSize = 14f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
            })
            box.addView(header)
            for (info in matched) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply {
                        setColor(0x14FFFFFF)
                        cornerRadius = dp(14).toFloat()
                    }
                    setPadding(dp(12), dp(11), dp(12), dp(11))
                    setOnClickListener { chooseWidgetProvider(info) }
                }
                row.addView(TextView(this).apply {
                    text = try { info.loadLabel(pm) } catch (e: Exception) { info.provider.className }
                    textSize = 15f
                    setTextColor(0xDDFFFFFF.toInt())
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val cols = ((info.minWidth + 69) / 70).coerceIn(1, 9)
                val rows = ((info.minHeight + 69) / 70).coerceIn(1, 9)
                row.addView(TextView(this).apply {
                    text = "${cols}×${rows}"
                    textSize = 12f
                    setTextColor(0x88FFFFFF.toInt())
                })
                box.addView(row, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(4) })
            }
        }
        if (!any) {
            box.addView(TextView(this).apply {
                text = L("見つかりませんでした", "Not found")
                textSize = 14f
                setTextColor(0x99FFFFFF.toInt())
                gravity = Gravity.CENTER
                setPadding(0, dp(24), 0, 0)
            })
        }
    }

    private fun chooseWidgetProvider(info: AppWidgetProviderInfo) {
        val forHome = pickerForHome
        closeWidgetPicker()
        val id = widgetHost.allocateAppWidgetId()
        pendingWidgetId = id
        pendingWidgetInfo = info
        pendingWidgetHome = forHome
        val bound = try {
            widgetManager.bindAppWidgetIdIfAllowed(id, info.provider)
        } catch (e: Exception) {
            false
        }
        if (bound) {
            proceedWidgetBind(id, info)
            return
        }
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
        }
        try {
            startActivityForResult(intent, REQ_BIND_WIDGET)
        } catch (e: Exception) {
            widgetHost.deleteAppWidgetId(id)
            pendingWidgetId = -1
            pendingWidgetInfo = null
            pendingWidgetHome = false
        }
    }

    private fun proceedWidgetBind(id: Int, info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            try {
                startActivityForResult(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                        component = info.configure
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    },
                    REQ_CONFIGURE_WIDGET,
                )
                return
            } catch (e: Exception) {
                // Configure screen unavailable; add the widget as-is.
            }
        }
        finishPendingWidget(id)
    }

    private fun finishPendingWidget(id: Int) {
        val forHome = pendingWidgetHome
        pendingWidgetId = -1
        pendingWidgetInfo = null
        pendingWidgetHome = false
        if (forHome) {
            placeWidgetOnHome(id)
        } else {
            finishAddWidget(id)
        }
    }

    /** Places a freshly bound widget on the home grid: its cell size
     *  comes from the provider's minimum size, and it lands on the
     *  first completely free rectangle (a fresh page if needed). */
    private fun placeWidgetOnHome(id: Int) {
        val info = widgetManager.getAppWidgetInfo(id)
        if (info == null) {
            widgetHost.deleteAppWidgetId(id)
            return
        }
        val cellDpW = (pageWidthPx / COLUMNS) / resources.displayMetrics.density
        val cols = if (info.minWidth > 0) {
            ceil(info.minWidth / cellDpW).toInt().coerceIn(1, COLUMNS)
        } else {
            2
        }
        val rows = if (info.minHeight > 0) {
            ceil(info.minHeight / (rowH() / resources.displayMetrics.density).toDouble())
                .toInt().coerceIn(1, ROWS)
        } else {
            2
        }
        val item = HomeItem.WidgetItem(id, cols, rows)
        layout.add(item)
        setSlot(item, firstFreeRect(cols, rows))
        saveLayout()
        rebuildPages()
        pager.goToPage(FIRST_GRID_PAGE + slotOf(item) / (COLUMNS * ROWS))
        Toast.makeText(this, L("ホームに配置しました", "Added to Home Screen"), Toast.LENGTH_SHORT).show()
    }

    private fun finishAddWidget(id: Int) {
        val ids = loadWidgetIds()
        if (id !in ids) {
            ids.add(id)
            saveWidgetIds(ids)
        }
        refreshWidgets()
    }

    private fun builtinWrap(type: String): View {
        val card = when (type) {
            "clock" -> builtinClockCard()
            "aclock" -> builtinAnalogClockCard()
            "weather" -> builtinWeatherCard(cols = 4)
            "system" -> builtinSystemCard()
            "media" -> MediaCardView(this)
            "sysring" -> builtinSysRingCard()
            "systext" -> builtinSysTextCard()
            "netgraph" -> builtinNetGraphCard()
                        "nettext" -> builtinNetTextCard()
            "todo" -> builtinTodoCard()
            "memo" -> builtinMemoCard()
            "sticky" -> builtinStickyCard()
            "calc" -> builtinCalcCard()
            "battery" -> builtinBatteryCard()
            "wifi" -> builtinWifiCard()
            "volume" -> builtinVolumeCard()
            "photo" -> builtinPhotoCard()
            "stocks" -> builtinStocksCard()
            else -> builtinCalendarCard()
        }
        val wrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(14) }
            setOnLongClickListener { confirmRemoveBuiltin(type); true }
            if (type == "clock" || type == "aclock") {
                setOnClickListener { openClockTimezonePicker() }
            }
            if (type == "weather") {
                setOnClickListener { fetchWeather(force = true) }
            }
        }
        wrap.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return wrap
    }

    /** Per-widget-type background opacity (0-100%), set in
     *  Settings > Display > Widget Opacity. Multiplies the alpha
     *  of whatever background color the theme / user picked. */
    private fun widgetOpacity(type: String): Int =
        usage.getInt("walpha_" + type, 100).coerceIn(0, 100)

    private fun builtinCardBase(type: String? = null): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val op = type?.let { widgetOpacity(it) } ?: 100
        background = if (theme.widgetBgColor != null && theme.surfaceGloss > 0f) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                glossGradient(
                    theme.widgetBgColor!!, (theme.widgetBgAlpha ?: 0xFF) * op / 100, theme.surfaceGloss,
                ),
            ).apply { cornerRadius = dp(24).toFloat() }
        } else {
            GradientDrawable().apply {
                val wc = theme.widgetBgColor
                if (wc != null) {
                    val a = (theme.widgetBgAlpha ?: 0xFF) * op / 100
                    setColor((wc and 0x00FFFFFF) or (a shl 24))
                } else {
                    val bgc = settingWidgetBg()
                    val a = (bgc ushr 24) * op / 100
                    setColor((bgc and 0x00FFFFFF) or (a shl 24))
                }
                cornerRadius = dp(24).toFloat()
            }
        }
        setPadding(dp(18), dp(14), dp(18), dp(14))
    }

    private fun builtinClockCard(): View {
        val box = builtinCardBase("clock")
        box.addView(TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            textSize = 46f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            timeZone = clockTimeZone().id
        })
        box.addView(TextClock(this).apply {
            format24Hour = if (settingLang() == "en") "EEE, MMM d" else "M月d日 EEEE"
            format12Hour = if (settingLang() == "en") "EEE, MMM d" else "M月d日 EEEE"
            textSize = 14f
            setTextColor(0xCCFFFFFF.toInt())
            timeZone = clockTimeZone().id
        })
        return box
    }

    /** The clock widgets' zone: the user's pick, else the device zone. */
    private fun clockTimeZone(): TimeZone {
        val id = usage.getString("clock_tz", null)
        return if (id.isNullOrEmpty()) TimeZone.getDefault() else TimeZone.getTimeZone(id)
    }

    private fun openClockTimezonePicker() {
        val zones = listOf(
            "" to L("端末のタイムゾーン（自動）", "Device Time Zone (Automatic)"),
            "Asia/Tokyo" to "東京 (Asia/Tokyo)",
            "Asia/Seoul" to "ソウル (Asia/Seoul)",
            "Asia/Shanghai" to "上海 (Asia/Shanghai)",
            "Asia/Singapore" to "シンガポール (Asia/Singapore)",
            "Asia/Dubai" to "ドバイ (Asia/Dubai)",
            "Europe/London" to "ロンドン (Europe/London)",
            "Europe/Paris" to "パリ (Europe/Paris)",
            "Europe/Moscow" to "モスクワ (Europe/Moscow)",
            "America/New_York" to "ニューヨーク (America/New_York)",
            "America/Chicago" to "シカゴ (America/Chicago)",
            "America/Denver" to "デンバー (America/Denver)",
            "America/Los_Angeles" to "ロサンゼルス (America/Los_Angeles)",
            "America/Sao_Paulo" to "サンパウロ (America/Sao_Paulo)",
            "Australia/Sydney" to "シドニー (Australia/Sydney)",
            "Pacific/Auckland" to "オークランド (Pacific/Auckland)",
            "UTC" to "UTC",
        )
        val current = usage.getString("clock_tz", "") ?: ""
        val checked = zones.indexOfFirst { it.first == current }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(L("時計のタイムゾーン", "Clock Time Zone"))
            .setSingleChoiceItems(zones.map { it.second }.toTypedArray(), checked) { dialog, which ->
                val id = zones[which].first
                if (id.isEmpty()) usage.edit().remove("clock_tz").apply()
                else usage.edit().putString("clock_tz", id).apply()
                dialog.dismiss()
                refreshWidgets()
            }
            .setNegativeButton(L("キャンセル", "Cancel"), null)
            .show()
    }

    private fun builtinAnalogClockCard(clockDp: Int = 190): View {
        val box = builtinCardBase()
        // The card behind the dial takes the user's transparency and
        // the widget background color's RGB.
        val alpha = (100 - settingAclockBg().coerceIn(0, 100)) * 255 / 100
        val bg = settingWidgetBg()
        box.background = GradientDrawable().apply {
            setColor(
                Color.argb(alpha, Color.red(bg), Color.green(bg), Color.blue(bg)),
            )
            cornerRadius = dp(24).toFloat()
        }
        val clock = AnalogClockView(this)
        box.addView(clock, LinearLayout.LayoutParams(dp(clockDp), dp(clockDp)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        // No caption: the "tap to set timezone" hint was noise (owner's
        // call). Tapping still opens the timezone picker.
        return box
    }

    // ---- Built-in weather, from wttr.in ----

    private var weatherFetching = false

    /** Fallback location query for wttr.in, from the clock's timezone:
     *  the city part of the zone id ("Asia/Tokyo" -> "Tokyo"). */
    private fun weatherLocation(): String {
        val id = usage.getString("clock_tz", null)?.takeIf { it.isNotEmpty() }
            ?: java.util.TimeZone.getDefault().id
        return id.substringAfterLast("/").replace("_", " ")
    }

    private fun hasLocationPermission(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Precise (fine) location, opt-in from the settings: the weather
     *  query then works from GPS-grade fixes instead of settling for
     *  the coarse network estimate Android hands out otherwise. */
    private fun preciseLocationGranted(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private var sunCacheDay = -1
    private var sunCacheRise = 0L
    private var sunCacheSet = 0L

    /** Today's sunrise and sunset (epoch millis, local), from the
     *  standard solar approximation at the weather location when one
     *  is cached; 06:00 / 18:00 local otherwise. Cached per day: the
     *  home effects consult it on every frame to place the sun and
     *  the moon. */
    private fun sunTimesToday(): Pair<Long, Long> {
        val cal = java.util.Calendar.getInstance()
        val dayKey = cal.get(java.util.Calendar.YEAR) * 1000 +
            cal.get(java.util.Calendar.DAY_OF_YEAR)
        if (sunCacheDay == dayKey) return sunCacheRise to sunCacheSet
        fun atTime(hour: Double): Long {
            val c = java.util.Calendar.getInstance()
            c.set(java.util.Calendar.HOUR_OF_DAY, 0)
            c.set(java.util.Calendar.MINUTE, 0)
            c.set(java.util.Calendar.SECOND, 0)
            c.set(java.util.Calendar.MILLISECOND, 0)
            return c.timeInMillis + (hour * 3600000.0).toLong()
        }
        var rise = atTime(6.0)
        var set = atTime(18.0)
        val latLon = usage.getString("weather_latlon", null)
        if (latLon != null) {
            val parts = latLon.split(",")
            val lat = parts.getOrNull(0)?.toDoubleOrNull()
            val lon = parts.getOrNull(1)?.toDoubleOrNull()
            if (lat != null && lon != null) {
                solarRiseSet(lat, lon, cal)?.let { (r, s) ->
                    rise = atTime(r)
                    set = atTime(s)
                }
            }
        }
        sunCacheDay = dayKey
        sunCacheRise = rise
        sunCacheSet = set
        return rise to set
    }

    /** Sunrise/sunset as fractional local hours for the calendar's
     *  date (NOAA approximation), or null on polar day/night. */
    private fun solarRiseSet(
        lat: Double,
        lon: Double,
        cal: java.util.Calendar,
    ): Pair<Double, Double>? {
        val n = cal.get(java.util.Calendar.DAY_OF_YEAR).toDouble()
        val lngHour = lon / 15.0
        fun compute(isRise: Boolean): Double? {
            val t = n + ((if (isRise) 6.0 else 18.0) - lngHour) / 24.0
            val m = 0.9856 * t - 3.289
            var l = m + 1.916 * kotlin.math.sin(Math.toRadians(m)) +
                0.020 * kotlin.math.sin(Math.toRadians(2 * m)) + 282.634
            l = (l + 360.0) % 360.0
            var ra = Math.toDegrees(
                kotlin.math.atan(0.91764 * kotlin.math.tan(Math.toRadians(l))),
            )
            ra = (ra + 360.0) % 360.0
            ra += Math.floor(l / 90.0) * 90.0 - Math.floor(ra / 90.0) * 90.0
            ra /= 15.0
            val sinDec = 0.39782 * kotlin.math.sin(Math.toRadians(l))
            val cosDec = kotlin.math.cos(kotlin.math.asin(sinDec))
            val cosH = (kotlin.math.cos(Math.toRadians(90.833)) -
                sinDec * kotlin.math.sin(Math.toRadians(lat))) /
                (cosDec * kotlin.math.cos(Math.toRadians(lat)))
            if (cosH < -1.0 || cosH > 1.0) return null
            var h = if (isRise) {
                360.0 - Math.toDegrees(kotlin.math.acos(cosH))
            } else {
                Math.toDegrees(kotlin.math.acos(cosH))
            }
            h /= 15.0
            val tt = h + ra - 0.06571 * t - 6.622
            val ut = (tt - lngHour + 24.0) % 24.0
            val offsetH = java.util.TimeZone.getDefault()
                .getOffset(cal.timeInMillis) / 3600000.0
            return (ut + offsetH + 24.0) % 24.0
        }
        val r = compute(true) ?: return null
        val s = compute(false) ?: return null
        return r to s
    }

    /** The wttr.in query: the device's real location ("lat,lon") when
     *  permission is granted — the timezone city was only ever a
     *  fallback (the owner spotted that no permission was ever asked).
     *  The last fix is cached so a momentarily unavailable provider
     *  does not bounce the widget back to the timezone city. */
    private fun weatherQuery(): String {
        if (hasLocationPermission()) {
            try {
                val lm = getSystemService(android.location.LocationManager::class.java)
                val loc = listOf(
                    android.location.LocationManager.NETWORK_PROVIDER,
                    android.location.LocationManager.GPS_PROVIDER,
                    android.location.LocationManager.PASSIVE_PROVIDER,
                ).mapNotNull { p ->
                    try { lm?.getLastKnownLocation(p) } catch (e: Exception) { null }
                }.maxByOrNull { it.time }
                if (loc != null) {
                    val q = loc.latitude.toString() + "," + loc.longitude.toString()
                    usage.edit().putString("weather_latlon", q).apply()
                    return q
                }
            } catch (e: Exception) {
                // Fall through to the cached fix / timezone city.
            }
            usage.getString("weather_latlon", null)?.let { return it }
        }
        return weatherLocation()
    }

    /** WWO weather code -> (emoji, Japanese label). wttr.in translates
     *  the current condition but leaves hourly descriptions in English,
     *  so the forecast maps codes itself. Day/night variants apply to
     *  the clear/partly codes, by the device's clock. */
    private fun weatherLabel(code: String): Pair<String, String>? {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val day = hour in 6..17
        return when (code) {
            "113" -> if (day) "☀️" to L("晴れ", "Sunny") else "🌙" to L("快晴", "Clear")
            "116" -> if (day) "🌤️" to L("晴れ時々曇り", "Partly cloudy") else "🌙" to L("晴れ時々曇り", "Partly cloudy")
            "119" -> "☁️" to L("曇り", "Cloudy")
            "122" -> "☁️" to L("曇り", "Cloudy")
            "143" -> "🌫️" to L("霧", "Fog")
            "176" -> "🌦️" to L("小雨", "Light rain")
            "179" -> "❄️" to L("みぞれ", "Sleet")
            "182" -> "🌧️" to L("みぞれ", "Sleet")
            "185" -> "🌦️" to L("霧雨", "Drizzle")
            "200" -> "⛈️" to L("雷雨", "Thunderstorm")
            "227" -> "❄️" to L("雪", "Snow")
            "230" -> "🌨️" to L("吹雪", "Blizzard")
            "248" -> "🌫️" to L("霧", "Fog")
            "260" -> "🌫️" to L("霧", "Fog")
            "263" -> "🌦️" to L("小雨", "Light rain")
            "266" -> "🌦️" to L("小雨", "Light rain")
            "281" -> "🌧️" to L("霧雨", "Drizzle")
            "284" -> "🌧️" to L("霧雨", "Drizzle")
            "293" -> "🌧️" to L("小雨", "Light rain")
            "296" -> "🌧️" to L("小雨", "Light rain")
            "299" -> "🌧️" to L("雨", "Rain")
            "302" -> "🌧️" to L("雨", "Rain")
            "305" -> "🌧️" to L("大雨", "Heavy rain")
            "308" -> "🌧️" to L("大雨", "Heavy rain")
            "311" -> "🌧️" to L("雨", "Rain")
            "314" -> "🌧️" to L("雨", "Rain")
            "317" -> "🌧️" to L("みぞれ", "Sleet")
            "320" -> "❄️" to L("みぞれ", "Sleet")
            "323" -> "❄️" to L("小雪", "Light snow")
            "326" -> "❄️" to L("小雪", "Light snow")
            "329" -> "❄️" to L("雪", "Snow")
            "332" -> "❄️" to L("雪", "Snow")
            "335" -> "🌨️" to L("大雪", "Heavy snow")
            "338" -> "🌨️" to L("大雪", "Heavy snow")
            "350" -> "🧊" to L("ひょう", "Hail")
            "353" -> "🌦️" to L("にわか雨", "Rain showers")
            "356" -> "🌧️" to L("にわか雨", "Rain showers")
            "359" -> "🌧️" to L("豪雨", "Torrential rain")
            "362" -> "🌨️" to L("みぞれ", "Sleet")
            "365" -> "🌨️" to L("みぞれ", "Sleet")
            "368" -> "🌨️" to L("にわか雪", "Snow showers")
            "371" -> "🌨️" to L("にわか雪", "Snow showers")
            "374" -> "🧊" to L("ひょう", "Hail")
            "377" -> "🧊" to L("ひょう", "Hail")
            "386" -> "⛈️" to L("雷雨", "Thunderstorm")
            "389" -> "⛈️" to L("雷雨", "Thunderstorm")
            "392" -> "⛈️" to L("雷雪", "Thundersnow")
            "395" -> "⛈️" to L("雷雪", "Thundersnow")
            else -> null
        }
    }

    /** Fetches and caches a compact weather summary (at most every
     *  30 minutes unless forced). Failures keep the previous cache. */
    private fun fetchWeather(force: Boolean = false) {
        if (weatherFetching) return
        val age = System.currentTimeMillis() - usage.getLong("weather_at", 0L)
        // Caches from before weather codes were stored count as stale.
        val hasCode = (usage.getString("weather_json", null) ?: "").contains("\"code\"")
        if (!force && age < 30 * 60 * 1000L && hasCode) return
        weatherFetching = true
        val loc = weatherQuery()
        Thread {
            var ok = false
            try {
                val conn = java.net.URL(
                    "https://wttr.in/" + Uri.encode(loc) + "?format=j1&lang=ja",
                ).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val root = org.json.JSONObject(text)
                val cur = root.getJSONArray("current_condition").getJSONObject(0)
                val area = root.getJSONArray("nearest_area").getJSONObject(0)
                val days = root.getJSONArray("weather")
                val today = days.getJSONObject(0)
                fun descOf(obj: org.json.JSONObject): String =
                    obj.optJSONArray("lang_ja")?.optJSONObject(0)?.optString("value")
                        ?.takeIf { it.isNotEmpty() }
                        ?: obj.getJSONArray("weatherDesc").getJSONObject(0).getString("value")
                val out = org.json.JSONObject()
                out.put("city", area.getJSONArray("areaName").getJSONObject(0).getString("value"))
                out.put("code", cur.optString("weatherCode"))
                out.put("temp", cur.getString("temp_C"))
                out.put("feels", cur.getString("FeelsLikeC"))
                out.put("desc", descOf(cur))
                out.put("hum", cur.getString("humidity"))
                out.put("tmax", today.getString("maxtempC"))
                out.put("tmin", today.getString("mintempC"))
                val fc = org.json.JSONArray()
                for (i in 0 until min(3, days.length())) {
                    val d = days.getJSONObject(i)
                    val hourly = d.getJSONArray("hourly")
                    val mid = hourly.getJSONObject(min(4, hourly.length() - 1))
                    val f = org.json.JSONObject()
                    f.put("date", d.getString("date"))
                    f.put("tmax", d.getString("maxtempC"))
                    f.put("tmin", d.getString("mintempC"))
                    f.put("desc", descOf(mid))
                    f.put("code", mid.optString("weatherCode"))
                    fc.put(f)
                }
                out.put("fc", fc)
                usage.edit()
                    .putString("weather_json", out.toString())
                    .putLong("weather_at", System.currentTimeMillis())
                    .apply()
                ok = true
            } catch (e: Exception) {
                // Offline or a bad response: keep showing the last cache.
            }
            weatherFetching = false
            if (ok) {
                runOnUiThread {
                    refreshWidgets()
                    if (!editMode && folderOverlay == null && spotlightOverlay == null &&
                        menuOverlay == null
                    ) {
                        rebuildPages()
                    }
                }
            }
        }.start()
    }

    /** Live system readout (CPU / memory / storage / battery) for the
     *  built-in system widget. CPU comes from /proc/stat deltas and
     *  degrades to "-" where the kernel file is not readable. */
    private inner class SystemInfoView(context: android.content.Context) : TextView(context) {
        private val handler = Handler(Looper.getMainLooper())
        private val cpuSampler = CpuSampler()
        private val tick = object : Runnable {
            override fun run() {
                refreshText()
                handler.postDelayed(this, 2000)
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.removeCallbacks(tick)
            handler.post(tick)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        private fun cpuPercent(): Int? = cpuSampler.sample()

        private fun gb(bytes: Long): String =
            String.format("%.1f", bytes / 1_000_000_000.0)

        private fun refreshText() {
            val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            val mem = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mem)
            val memUsed = mem.totalMem - mem.availMem
            val sf = android.os.StatFs(android.os.Environment.getDataDirectory().path)
            val stTotal = sf.totalBytes
            val stUsed = stTotal - sf.availableBytes
            val bm = getSystemService(BATTERY_SERVICE) as android.os.BatteryManager
            val batt = bm.getIntProperty(
                android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY,
            )
            val cpu = cpuPercent()
            text = listOf(
                "CPU " + (cpu?.let { "$it%" } ?: "—"),
                L("メモリ ", "Memory ") + gb(memUsed) + " / " + gb(mem.totalMem) + " GB",
                L("ストレージ ", "Storage ") + gb(stUsed) + " / " + gb(stTotal) + " GB",
                L("バッテリー ", "Battery ") + batt + "%",
            ).joinToString("\n")
        }
    }

    // ---- System / network monitor widgets ----------------------
    // CPU / memory / disk rings or text, and a network traffic
    // graph or text (the Ultra LiteDesktopStudio-style monitor).
    // Every view samples on its own 1 s ticker while attached,
    // the same pattern as SystemInfoView above.

    private fun readCpuTimes(): LongArray? = try {
        val line = java.io.File("/proc/stat").bufferedReader().use { it.readLine() }
        if (line == null) {
            null
        } else {
            val parts = line.split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size < 5) null else longArrayOf(parts.sum(), parts[3] + parts[4])
        }
    } catch (e: Exception) {
        null
    }

    /** [readBytes, writtenBytes] summed over whole disks only
     *  (partitions and dm/loop devices would double-count). */
    private fun readDiskBytes(): LongArray? = try {
        var read = 0L
        var written = 0L
        var found = false
        val whole = Regex("^(sd[a-z]|mmcblk\\d+|nvme\\d+n\\d+)$")
        java.io.File("/proc/diskstats").forEachLine { line ->
            val f = line.trim().split(Regex("\\s+"))
            if (f.size >= 14 && whole.matches(f[2])) {
                val sr = f[5].toLongOrNull() ?: 0L
                val sw = f[9].toLongOrNull() ?: 0L
                read += sr * 512L
                written += sw * 512L
                found = true
            }
        }
        if (found) longArrayOf(read, written) else null
    } catch (e: Exception) {
        null
    }

    private fun fmtRate(bps: Double): String = when {
        bps >= 1_000_000.0 -> String.format("%.1f MB/s", bps / 1_000_000.0)
        bps >= 1_000.0 -> String.format("%.0f KB/s", bps / 1_000.0)
        else -> String.format("%.0f B/s", bps)
    }

    private fun fmtBytes(b: Long): String = when {
        b >= 1_000_000_000L -> String.format("%.1f GB", b / 1_000_000_000.0)
        b >= 1_000_000L -> String.format("%.0f MB", b / 1_000_000.0)
        else -> String.format("%.0f KB", b / 1_000.0)
    }

    /** CPU busy % sampler. /proc/stat is the classic source, but
     *  some devices (Android 16) deny it to apps; there the total
     *  cpuidle time from /sys is the fallback:
     *  busy = 1 - (idle delta) / (wall delta x cpu count). */
    // ---- Direct-interaction widgets (v0.43) ----
    // Content the user edits on the home screen itself (todo /
    // memo / sticky) and live controls (calculator / volume /
    // photo frame) live in a dedicated prefs file, one data set
    // per widget type.

    private val wdata by lazy { getSharedPreferences("widget_data", MODE_PRIVATE) }

    // -- Todo --

    private fun todoItems(): MutableList<Pair<Boolean, String>> {
        val raw = wdata.getString("todo_items", "") ?: ""
        if (raw.isEmpty()) return mutableListOf()
        return raw.split("\n").mapNotNull { line ->
            if (line.length < 2) return@mapNotNull null
            (line[0] == '1') to line.substring(2)
        }.toMutableList()
    }

    private fun saveTodoItems(items: List<Pair<Boolean, String>>) {
        wdata.edit().putString(
            "todo_items",
            items.joinToString("\n") { (if (it.first) "1:" else "0:") + it.second },
        ).apply()
    }

    private inner class TodoView(context: android.content.Context) : LinearLayout(context) {
        init {
            orientation = VERTICAL
        }

        fun refreshTodo() {
            removeAllViews()
            val items = todoItems()
            if (items.isEmpty()) {
                addView(TextView(context).apply {
                    text = L("まだありません", "Nothing yet")
                    textSize = 13f
                    setTextColor(0x99FFFFFF.toInt())
                    setPadding(0, dp(6), 0, 0)
                })
            }
            items.forEachIndexed { idx, item ->
                val done = item.first
                addView(TextView(context).apply {
                    text = (if (done) "☑ " else "☐ ") + item.second
                    textSize = 14f
                    setTextColor(if (done) 0x88FFFFFF.toInt() else 0xFFFFFFFF.toInt())
                    if (done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    setPadding(0, dp(5), 0, dp(5))
                    setOnClickListener {
                        val cur = todoItems()
                        if (idx < cur.size) {
                            cur[idx] = (!cur[idx].first) to cur[idx].second
                            saveTodoItems(cur)
                            refreshTodo()
                        }
                    }
                    setOnLongClickListener {
                        val cur = todoItems()
                        if (idx < cur.size) {
                            cur.removeAt(idx)
                            saveTodoItems(cur)
                            refreshTodo()
                        }
                        true
                    }
                })
            }
            addView(TextView(context).apply {
                text = "＋ " + L("追加", "Add")
                textSize = 13f
                setTextColor(0xFF0A84FF.toInt())
                setPadding(0, dp(6), 0, 0)
                setOnClickListener { promptAdd() }
            })
        }

        private fun promptAdd() {
            val input = EditText(this@MainActivity).apply {
                hint = L("やること", "To do")
            }
            AlertDialog.Builder(this@MainActivity)
                .setTitle(L("Todoを追加", "Add Todo"))
                .setView(input)
                .setPositiveButton(L("追加", "Add")) { _, _ ->
                    val t = input.text.toString().trim()
                    if (t.isNotEmpty()) {
                        val cur = todoItems()
                        cur.add(false to t)
                        saveTodoItems(cur)
                        refreshTodo()
                    }
                }
                .setNegativeButton(L("キャンセル", "Cancel"), null)
                .show()
        }
    }

    private fun builtinTodoCard(): View {
        val box = builtinCardBase("todo")
        box.addView(monitorTitle("Todo"))
        val todo = TodoView(this)
        val scroll = android.widget.ScrollView(this)
        scroll.setOnTouchListener { _, event ->
            if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) pullLocked = true
            false
        }
        scroll.addView(todo)
        box.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ))
        todo.refreshTodo()
        return box
    }

    // -- Memo / sticky note (in-place editing) --

    private inner class NoteView(
        context: android.content.Context,
        private val prefKey: String,
        private val hintText: String,
        private val darkText: Boolean,
    ) : FrameLayout(context) {
        private val label = TextView(context)
        private val editor = EditText(context)

        init {
            val main = if (darkText) 0xFF2B2B2B.toInt() else 0xFFFFFFFF.toInt()
            val sub = if (darkText) 0x882B2B2B.toInt() else 0x88FFFFFF.toInt()
            label.apply {
                textSize = 14f
                setPadding(dp(2), dp(2), dp(2), dp(2))
                setOnClickListener { startEdit() }
            }
            editor.apply {
                textSize = 14f
                setTextColor(main)
                setHintTextColor(sub)
                hint = hintText
                visibility = View.GONE
                background = null
                gravity = Gravity.TOP or Gravity.START
                setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                        finishEdit()
                        true
                    } else {
                        false
                    }
                }
                setOnFocusChangeListener { _, hasFocus ->
                    if (!hasFocus && visibility == View.VISIBLE) finishEdit()
                }
            }
            addView(label, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            addView(editor, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            showText()
        }

        private fun showText() {
            val t = wdata.getString(prefKey, "") ?: ""
            label.text = t.ifEmpty { hintText }
            label.setTextColor(
                if (t.isEmpty()) {
                    if (darkText) 0x882B2B2B.toInt() else 0x88FFFFFF.toInt()
                } else {
                    if (darkText) 0xFF2B2B2B.toInt() else 0xFFFFFFFF.toInt()
                },
            )
        }

        private fun startEdit() {
            editor.setText(wdata.getString(prefKey, "") ?: "")
            label.visibility = View.GONE
            editor.visibility = View.VISIBLE
            editor.requestFocus()
            editor.setSelection(editor.text.length)
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as
                android.view.inputmethod.InputMethodManager
            imm.showSoftInput(editor, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }

        private fun finishEdit() {
            wdata.edit().putString(prefKey, editor.text.toString()).apply()
            editor.visibility = View.GONE
            label.visibility = View.VISIBLE
            showText()
        }
    }

    private fun builtinMemoCard(): View {
        val box = builtinCardBase("memo")
        box.addView(monitorTitle(L("メモ", "Memo")))
        box.addView(
            NoteView(this, "memo_text", L("タップして書く", "Tap to write"), darkText = false),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        return box
    }

    private fun builtinStickyCard(): View {
        val box = builtinCardBase("sticky")
        val a = 255 * widgetOpacity("sticky") / 100
        box.background = GradientDrawable().apply {
            setColor(android.graphics.Color.argb(a, 0xFF, 0xE9, 0x8A))
            cornerRadius = dp(24).toFloat()
        }
        box.addView(
            NoteView(this, "sticky_text", L("タップして書く", "Tap to write"), darkText = true),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        return box
    }

    // -- Calculator --

    private fun builtinCalcCard(): View {
        val box = builtinCardBase("calc")
        val display = TextView(this).apply {
            text = "0"
            textSize = 25f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
            setPadding(dp(4), dp(2), dp(10), dp(8))
        }
        box.addView(display)
        var acc = 0.0
        var pending: String? = null
        var entry = "0"
        var fresh = true
        fun fmt(v: Double): String {
            if (v.isNaN() || v.isInfinite()) return "Error"
            return if (kotlin.math.abs(v) < 1e15 && v == v.toLong().toDouble()) {
                v.toLong().toString()
            } else {
                String.format("%.8g", v)
            }
        }
        fun applyOp(next: String?) {
            val cur = entry.toDoubleOrNull() ?: 0.0
            acc = when (pending) {
                "+" -> acc + cur
                "−" -> acc - cur
                "×" -> acc * cur
                "÷" -> if (cur != 0.0) acc / cur else Double.NaN
                else -> cur
            }
            entry = fmt(acc)
            pending = next
            fresh = true
            display.text = entry
        }
        fun press(label: String) {
            when (label) {
                "C" -> {
                    acc = 0.0
                    pending = null
                    entry = "0"
                    fresh = true
                    display.text = entry
                }
                "⌫" -> {
                    if (!fresh) {
                        entry = if (entry.length > 1) entry.dropLast(1) else "0"
                        display.text = entry
                    }
                }
                "%" -> {
                    val cur = entry.toDoubleOrNull() ?: 0.0
                    entry = fmt(cur / 100.0)
                    display.text = entry
                }
                "+", "−", "×", "÷" -> applyOp(label)
                "=" -> applyOp(null)
                "." -> {
                    if (fresh) {
                        entry = "0."
                        fresh = false
                    } else if (!entry.contains(".")) {
                        entry += "."
                    }
                    display.text = entry
                }
                else -> {
                    if (fresh || entry == "0" || entry == "Error") {
                        entry = label
                        fresh = false
                    } else if (entry.length < 12) {
                        entry += label
                    }
                    display.text = entry
                }
            }
        }
        val rows = listOf(
            listOf("C", "⌫", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "="),
        )
        val rowsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(rowsBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ))
        for ((ri, row) in rows.withIndex()) {
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                minimumHeight = dp(41)
                setPadding(0, if (ri == 0) 0 else dp(3), 0, 0)
            }
            val keys = if (ri == rows.size - 1) {
                listOf("0" to 2f, "." to 1f, "=" to 1f)
            } else {
                row.map { it to 1f }
            }
            for ((label, weight) in keys) {
                val isOp = label in listOf("÷", "×", "−", "+", "=")
                rowView.addView(TextView(this).apply {
                    text = label
                    textSize = 17f
                    minimumHeight = dp(38)
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    background = GradientDrawable().apply {
                        setColor(if (isOp) 0xFFFF9F0A.toInt() else 0x40FFFFFF)
                        cornerRadius = dp(10).toFloat()
                    }
                    setOnClickListener { press(label) }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                })
            }
            rowsBox.addView(rowView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            ))
        }
        return box
    }

    // -- Battery --

    private inner class BatteryView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val handler = android.os.Handler(android.os.Looper.getMainLooper())
        private var pct = -1
        private var charging = false
        private var tempC = 0f
        private var voltMv = 0
        private val tick = object : Runnable {
            override fun run() {
                sample()
                invalidate()
                handler.postDelayed(this, 5000)
            }
        }

        init {
            handler.post {
                sample()
                invalidate()
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.removeCallbacks(tick)
            handler.post(tick)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        private fun sample() {
            val intent = context.registerReceiver(
                null,
                android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ) ?: return
            val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            if (level >= 0 && scale > 0) pct = level * 100 / scale
            val status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
            charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                status == android.os.BatteryManager.BATTERY_STATUS_FULL
            tempC = intent.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            voltMv = intent.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 0)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val cx = w / 2f
            val cy = (h - dp(16)) / 2f
            val r = min(w, h - dp(16)) / 2f - dp(8)
            if (r <= 0f) return
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(9).toFloat()
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = 0x33FFFFFF
            canvas.drawCircle(cx, cy, r, paint)
            if (pct >= 0) {
                paint.color = if (charging) 0xFF30D158.toInt() else 0xFF0A84FF.toInt()
                canvas.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * pct / 100f, false, paint)
            }
            textPaint.color = Color.WHITE
            textPaint.textSize = dp(21).toFloat()
            textPaint.typeface = Typeface.DEFAULT_BOLD
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(if (pct >= 0) "$pct%" else "—", cx, cy + dp(7), textPaint)
            textPaint.typeface = Typeface.DEFAULT
            textPaint.textSize = dp(11).toFloat()
            textPaint.color = 0xCCFFFFFF.toInt()
            val sub = (if (charging) L("充電中", "Charging") + "  " else "") +
                String.format("%.1f°C  %.1fV", tempC, voltMv / 1000f)
            canvas.drawText(sub, cx, h - dp(4), textPaint)
        }
    }

    private fun builtinBatteryCard(): View {
        val box = builtinCardBase("battery")
        box.addView(monitorTitle(L("バッテリー", "Battery")))
        box.addView(
            BatteryView(this).apply { minimumHeight = dp(110) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        return box
    }

    // -- Wi-Fi details --

    private inner class WifiView(context: android.content.Context) : TextView(context) {
        private val handler = android.os.Handler(android.os.Looper.getMainLooper())
        private val tick = object : Runnable {
            override fun run() {
                refreshText()
                handler.postDelayed(this, 2000)
            }
        }

        init {
            handler.post { refreshText() }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.removeCallbacks(tick)
            handler.post(tick)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        private fun dotted(v: Int): String =
            "${v and 0xFF}.${(v shr 8) and 0xFF}.${(v shr 16) and 0xFF}.${(v shr 24) and 0xFF}"

        private fun refreshText() {
            try {
                val wm = context.applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as
                    android.net.wifi.WifiManager
                @Suppress("DEPRECATION")
                val info = wm.connectionInfo
                if (info == null || info.networkId == -1) {
                    text = L("Wi-Fi 未接続", "Wi-Fi not connected")
                    return
                }
                val lines = mutableListOf<String>()
                val ssid = info.ssid?.trim('"') ?: ""
                lines.add("SSID  " + if (ssid.isEmpty() || ssid == "<unknown ssid>") "—" else ssid)
                lines.add("IP  " + dotted(info.ipAddress))
                val freq = info.frequency
                lines.add(
                    L("周波数", "Freq") + "  " + if (freq > 0) {
                        String.format("%.1f GHz (%d MHz)", freq / 1000.0, freq)
                    } else {
                        "—"
                    },
                )
                lines.add(L("速度", "Speed") + "  " + info.linkSpeed + " Mbps")
                lines.add(L("信号", "Signal") + "  " + info.rssi + " dBm")
                @Suppress("DEPRECATION")
                val gw = wm.dhcpInfo?.gateway ?: 0
                if (gw != 0) lines.add(L("ゲートウェイ", "Gateway") + "  " + dotted(gw))
                text = lines.joinToString("\n")
            } catch (e: Exception) {
                text = "—"
            }
        }
    }

    private fun builtinWifiCard(): View {
        val box = builtinCardBase("wifi")
        box.addView(monitorTitle(L("Wi-Fi", "Wi-Fi")))
        box.addView(WifiView(this).apply {
            textSize = 13.5f
            setTextColor(0xFFD8D8DE.toInt())
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(2), dp(4), dp(2), 0)
        })
        return box
    }

    // -- Volume controls --

    private inner class VolumePillView(
        context: android.content.Context,
        private val stream: Int,
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val am = context.getSystemService(android.content.Context.AUDIO_SERVICE) as
            android.media.AudioManager

        private fun level(): Float {
            val max = am.getStreamMaxVolume(stream)
            return if (max > 0) am.getStreamVolume(stream).toFloat() / max else 0f
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val radius = w / 2f
            paint.style = Paint.Style.FILL
            paint.color = 0x59000000
            canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
            val f = level()
            val fill = usage.getInt("vol_color", 0xFF7FE7DC.toInt())
            if (f > 0f) {
                canvas.save()
                canvas.clipRect(0f, h * (1f - f), w, h)
                paint.color = fill
                canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
                canvas.restore()
            }
            // Icon sits on the fill near the bottom: dark ink on
            // light fills, white on dark fills.
            val lum = 0.299 * android.graphics.Color.red(fill) +
                0.587 * android.graphics.Color.green(fill) +
                0.114 * android.graphics.Color.blue(fill)
            val iconColor = if (f > 0.16f && lum > 150) {
                0xCC202020.toInt()
            } else {
                0xDDFFFFFF.toInt()
            }
            drawIcon(canvas, w, h, f, iconColor)
        }

        private fun drawIcon(canvas: Canvas, w: Float, h: Float, levelF: Float, color: Int) {
            val cx = w / 2f
            val cy = h - w * 0.34f
            val s = w * 0.34f
            paint.color = color
            paint.style = Paint.Style.FILL
            when (stream) {
                android.media.AudioManager.STREAM_MUSIC -> {
                    val path = android.graphics.Path()
                    path.moveTo(cx - s * 0.46f, cy - s * 0.18f)
                    path.lineTo(cx - s * 0.18f, cy - s * 0.18f)
                    path.lineTo(cx + s * 0.10f, cy - s * 0.52f)
                    path.lineTo(cx + s * 0.10f, cy + s * 0.52f)
                    path.lineTo(cx - s * 0.18f, cy + s * 0.18f)
                    path.lineTo(cx - s * 0.46f, cy + s * 0.18f)
                    path.close()
                    canvas.drawPath(path, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = s * 0.12f
                    paint.strokeCap = Paint.Cap.ROUND
                    if (levelF > 0f) {
                        canvas.drawArc(
                            cx + s * 0.16f, cy - s * 0.30f, cx + s * 0.54f, cy + s * 0.30f,
                            -60f, 120f, false, paint,
                        )
                        canvas.drawArc(
                            cx + s * 0.30f, cy - s * 0.52f, cx + s * 0.84f, cy + s * 0.52f,
                            -60f, 120f, false, paint,
                        )
                    } else {
                        canvas.drawLine(cx + s * 0.24f, cy - s * 0.26f, cx + s * 0.62f, cy + s * 0.26f, paint)
                        canvas.drawLine(cx + s * 0.62f, cy - s * 0.26f, cx + s * 0.24f, cy + s * 0.26f, paint)
                    }
                }
                android.media.AudioManager.STREAM_ALARM -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = s * 0.13f
                    paint.strokeCap = Paint.Cap.ROUND
                    canvas.drawCircle(cx, cy + s * 0.08f, s * 0.36f, paint)
                    canvas.drawLine(cx, cy + s * 0.08f, cx, cy - s * 0.14f, paint)
                    canvas.drawLine(cx, cy + s * 0.08f, cx + s * 0.18f, cy + s * 0.16f, paint)
                    canvas.drawLine(cx - s * 0.32f, cy - s * 0.26f, cx - s * 0.50f, cy - s * 0.44f, paint)
                    canvas.drawLine(cx + s * 0.32f, cy - s * 0.26f, cx + s * 0.50f, cy - s * 0.44f, paint)
                }
                else -> {
                    // Bell (ring = with sound arcs, notification = plain).
                    val bp = android.graphics.Path()
                    bp.addArc(
                        android.graphics.RectF(
                            cx - s * 0.34f, cy - s * 0.40f, cx + s * 0.34f, cy + s * 0.28f,
                        ),
                        180f, 180f,
                    )
                    bp.lineTo(cx + s * 0.46f, cy + s * 0.30f)
                    bp.lineTo(cx - s * 0.46f, cy + s * 0.30f)
                    bp.close()
                    canvas.drawPath(bp, paint)
                    canvas.drawCircle(cx, cy + s * 0.46f, s * 0.11f, paint)
                    if (stream == android.media.AudioManager.STREAM_RING) {
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = s * 0.11f
                        paint.strokeCap = Paint.Cap.ROUND
                        canvas.drawArc(
                            cx - s * 0.72f, cy - s * 0.34f, cx - s * 0.38f, cy + s * 0.06f,
                            150f, 90f, false, paint,
                        )
                        canvas.drawArc(
                            cx + s * 0.38f, cy - s * 0.34f, cx + s * 0.72f, cy + s * 0.06f,
                            -60f, 90f, false, paint,
                        )
                    }
                }
            }
        }

        override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    pullLocked = true
                    val max = am.getStreamMaxVolume(stream)
                    val frac = (1f - event.y / height).coerceIn(0f, 1f)
                    try {
                        am.setStreamVolume(stream, (frac * max + 0.5f).toInt(), 0)
                    } catch (e: Exception) { }
                    invalidate()
                    return true
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    performClick()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }

    private fun builtinVolumeCard(): View {
        val box = builtinCardBase("volume")
        box.addView(monitorTitle(L("ボリューム", "Volume")))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val streams = listOf(
            android.media.AudioManager.STREAM_MUSIC to L("メディア", "Media"),
            android.media.AudioManager.STREAM_RING to L("着信音", "Ring"),
            android.media.AudioManager.STREAM_NOTIFICATION to L("通知", "Alerts"),
            android.media.AudioManager.STREAM_ALARM to L("アラーム", "Alarm"),
        )
        for ((stream, label) in streams) {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), 0, dp(4), 0)
            }
            col.addView(
                VolumePillView(this, stream).apply { minimumHeight = dp(120) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
            )
            col.addView(TextView(this).apply {
                text = label
                textSize = 10f
                setTextColor(0xCCFFFFFF.toInt())
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            })
            row.addView(col, LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f,
            ))
        }
        box.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ))
        return box
    }

    // -- Photo frame --

    private fun photoUris(): List<String> =
        (wdata.getString("photo_uris", "") ?: "").split("\n").filter { it.isNotEmpty() }

    private fun pickPhotos() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, REQ_PHOTO_PICK)
    }

    private inner class PhotoView(context: android.content.Context) : FrameLayout(context) {
        private val image = ImageView(context)
        private val emptyLabel = TextView(context)
        private val handler = android.os.Handler(android.os.Looper.getMainLooper())
        private var idx = 0
        private val tick = object : Runnable {
            override fun run() {
                val uris = photoUris()
                if (uris.size > 1) {
                    idx = (idx + 1) % uris.size
                    show()
                }
                handler.postDelayed(this, 10000)
            }
        }

        init {
            image.scaleType = ImageView.ScaleType.CENTER_CROP
            addView(image, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            emptyLabel.apply {
                text = L("タップして写真を選ぶ", "Tap to pick photos")
                textSize = 13f
                setTextColor(0xDDFFFFFF.toInt())
                gravity = Gravity.CENTER
            }
            addView(emptyLabel, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            val editBtn = TextView(context).apply {
                text = "✎"
                textSize = 15f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0x66000000)
                }
                setOnClickListener { pickPhotos() }
            }
            addView(editBtn, FrameLayout.LayoutParams(dp(30), dp(30)).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                setMargins(0, 0, dp(6), dp(6))
            })
            setOnClickListener {
                val uris = photoUris()
                if (uris.isEmpty()) {
                    pickPhotos()
                } else if (uris.size > 1) {
                    idx = (idx + 1) % uris.size
                    show()
                }
            }
            show()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.removeCallbacks(tick)
            handler.postDelayed(tick, 10000)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        private fun show() {
            val uris = photoUris()
            if (uris.isEmpty()) {
                image.setImageDrawable(null)
                emptyLabel.visibility = View.VISIBLE
                return
            }
            emptyLabel.visibility = View.GONE
            try {
                image.setImageURI(android.net.Uri.parse(uris[idx % uris.size]))
            } catch (e: Exception) {
                image.setImageDrawable(null)
            }
        }
    }

    private fun builtinPhotoCard(): View {
        val box = builtinCardBase("photo")
        box.addView(
            PhotoView(this).apply { minimumHeight = dp(140) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        return box
    }

    private inner class CpuSampler {
        private var prevStat: LongArray? = null
        private var prevIdleUs = -1L
        private var prevWallMs = 0L

        fun sample(): Int? {
            val ct = readCpuTimes()
            if (ct != null) {
                val pc = prevStat
                prevStat = ct
                if (pc != null && ct[0] > pc[0]) {
                    val dT = ct[0] - pc[0]
                    return ((dT - (ct[1] - pc[1])) * 100 / dT).toInt().coerceIn(0, 100)
                }
                return null
            }
            val idle = readIdleMicros() ?: return null
            val now = android.os.SystemClock.elapsedRealtime()
            val prevIdle = prevIdleUs
            val prevWall = prevWallMs
            prevIdleUs = idle[0]
            prevWallMs = now
            if (prevIdle < 0 || prevWall <= 0L) return null
            val dWallUs = (now - prevWall) * 1000L
            if (dWallUs <= 0L || dWallUs > 3_000_000L) return null
            val totalUs = dWallUs * idle[1]
            val dIdle = idle[0] - prevIdle
            if (totalUs <= 0L || dIdle < 0L) return null
            return (100.0 * (1.0 - dIdle.toDouble() / totalUs)).toInt().coerceIn(0, 100)
        }
    }

    /** [cpuidle microseconds summed over all CPUs, cpu count]. */
    private fun readIdleMicros(): LongArray? = try {
        val dirs = java.io.File("/sys/devices/system/cpu")
            .listFiles { f -> f.name.matches(Regex("cpu\\d+")) }
        if (dirs == null) {
            null
        } else {
            var sum = 0L
            var count = 0L
            for (d in dirs) {
                val states = java.io.File(d, "cpuidle")
                    .listFiles { f -> f.name.startsWith("state") } ?: continue
                var cpuSum = 0L
                var ok = false
                for (s in states) {
                    val t = try {
                        java.io.File(s, "time").readText().trim().toLongOrNull()
                    } catch (e: Exception) {
                        null
                    }
                    if (t != null) {
                        cpuSum += t
                        ok = true
                    }
                }
                if (ok) {
                    sum += cpuSum
                    count++
                }
            }
            if (count > 0L) longArrayOf(sum, count) else null
        }
    } catch (e: Exception) {
        null
    }

    private fun monColor(key: String, def: Int): Int = usage.getInt(key, def)

    private inner class StatsRingView(context: android.content.Context) : View(context) {
        private val handler = Handler(Looper.getMainLooper())
        private val cpuSampler = CpuSampler()
        private var cpuPct: Int? = null
        private var colCpu = 0xFF30D158.toInt()
        private var colMem = 0xFF0A84FF.toInt()
        private var colRead = 0xFF64D2FF.toInt()
        private var colWrite = 0xFFFF9F0A.toInt()
        private var memPct = 0
        private var prevDisk: LongArray? = null
        private var prevAt = 0L
        private var readRate: Double? = null
        private var writeRate: Double? = null
        private var readPeak = 1_000_000.0
        private var writePeak = 1_000_000.0
        private val tick = object : Runnable {
            override fun run() {
                sample()
                invalidate()
                handler.postDelayed(this, 1000)
            }
        }

        init {
            // First fill without waiting for the attach ticker, so
            // wrap-content hosts (the widget page) never show a
            // blank card.
            handler.post {
                sample()
                invalidate()
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.removeCallbacks(tick)
            handler.post(tick)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        private fun sample() {
            val now = android.os.SystemClock.elapsedRealtime()
            cpuSampler.sample()?.let { cpuPct = it }
            colCpu = monColor("mon_color_cpu", 0xFF30D158.toInt())
            colMem = monColor("mon_color_mem", 0xFF0A84FF.toInt())
            colRead = monColor("mon_color_read", 0xFF64D2FF.toInt())
            colWrite = monColor("mon_color_write", 0xFFFF9F0A.toInt())
            val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            val mem = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mem)
            if (mem.totalMem > 0) {
                memPct = ((mem.totalMem - mem.availMem) * 100 / mem.totalMem).toInt()
            }
            val dk = readDiskBytes()
            val pd = prevDisk
            if (dk != null && pd != null && prevAt > 0L && now > prevAt) {
                val dt = (now - prevAt) / 1000.0
                readRate = (dk[0] - pd[0]).coerceAtLeast(0) / dt
                writeRate = (dk[1] - pd[1]).coerceAtLeast(0) / dt
                readPeak = maxOf(readRate!!, readPeak * 0.97, 1_000_000.0)
                writePeak = maxOf(writeRate!!, writePeak * 0.97, 1_000_000.0)
            }
            if (dk != null) {
                prevDisk = dk
                prevAt = now
            }
        }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val cell = w / 4f
            val r = (minOf(cell, h * 0.74f) / 2f) * 0.84f
            val cyR = h * 0.44f
            data class Ring(val label: String, val frac: Float, val center: String, val color: Int)
            fun rateCenter(v: Double?): String =
                v?.let { fmtRate(it).replace(" ", "\n") } ?: "—"
            val rings = listOf(
                Ring("CPU", (cpuPct ?: 0) / 100f, cpuPct?.let { "$it%" } ?: "—", colCpu),
                Ring(L("メモリ", "MEM"), memPct / 100f, "$memPct%", colMem),
                Ring(L("読込", "READ"), ((readRate ?: 0.0) / readPeak).toFloat().coerceIn(0f, 1f),
                    rateCenter(readRate), colRead),
                Ring(L("書込", "WRITE"), ((writeRate ?: 0.0) / writePeak).toFloat().coerceIn(0f, 1f),
                    rateCenter(writeRate), colWrite),
            )
            for (i in rings.indices) {
                val ring = rings[i]
                val cx = cell * i + cell / 2f
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = r * 0.17f
                paint.strokeCap = Paint.Cap.ROUND
                paint.color = 0x33FFFFFF
                c.drawCircle(cx, cyR, r, paint)
                paint.color = ring.color
                c.drawArc(cx - r, cyR - r, cx + r, cyR + r, -90f, ring.frac.coerceIn(0f, 1f) * 360f, false, paint)
                paint.style = Paint.Style.FILL
                paint.color = 0xFFFFFFFF.toInt()
                paint.textAlign = Paint.Align.CENTER
                val lines = ring.center.split("\n")
                if (lines.size == 2) {
                    paint.textSize = r * 0.46f
                    paint.typeface = Typeface.DEFAULT_BOLD
                    c.drawText(lines[0], cx, cyR - r * 0.02f, paint)
                    paint.textSize = r * 0.30f
                    paint.typeface = Typeface.DEFAULT
                    c.drawText(lines[1], cx, cyR + r * 0.36f, paint)
                } else {
                    paint.textSize = r * 0.52f
                    paint.typeface = Typeface.DEFAULT_BOLD
                    c.drawText(lines[0], cx, cyR + r * 0.19f, paint)
                    paint.typeface = Typeface.DEFAULT
                }
                paint.color = 0x99FFFFFF.toInt()
                paint.textSize = r * 0.34f
                c.drawText(ring.label, cx, h * 0.93f, paint)
            }
        }
    }

    private inner class StatsTextView(context: android.content.Context) : TextView(context) {
        private val handler = Handler(Looper.getMainLooper())
        private val cpuSampler = CpuSampler()
        private var prevDisk: LongArray? = null
        private var prevAt = 0L
        private val tick = object : Runnable {
            override fun run() {
                refreshText()
                handler.postDelayed(this, 1000)
            }
        }

        init {
            handler.post { refreshText() }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.removeCallbacks(tick)
            handler.post(tick)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        private fun refreshText() {
            val now = android.os.SystemClock.elapsedRealtime()
            val cpu = cpuSampler.sample()
            val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            val mem = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mem)
            val memUsed = mem.totalMem - mem.availMem
            val memPct = if (mem.totalMem > 0) (memUsed * 100 / mem.totalMem).toInt() else 0
            var diskLine = L("ディスク ", "Disk ") + "—"
            val dk = readDiskBytes()
            val pd = prevDisk
            if (dk != null) {
                var rates = ""
                if (pd != null && prevAt > 0L && now > prevAt) {
                    val dt = (now - prevAt) / 1000.0
                    rates = L("読込 ", "R ") + fmtRate((dk[0] - pd[0]).coerceAtLeast(0) / dt) +
                        L(" / 書込 ", " / W ") + fmtRate((dk[1] - pd[1]).coerceAtLeast(0) / dt) + "\n"
                }
                diskLine = rates + L("ディスク累計 ", "Disk total ") +
                    L("読 ", "R ") + fmtBytes(dk[0]) + L(" / 書 ", " / W ") + fmtBytes(dk[1])
                prevDisk = dk
                prevAt = now
            }
            text = listOf(
                "CPU " + (cpu?.let { "$it%" } ?: "—"),
                L("メモリ ", "Memory ") + fmtBytes(memUsed) + " / " + fmtBytes(mem.totalMem) + " ($memPct%)",
                diskLine,
            ).joinToString("\n")
        }
    }

    private inner class NetGraphView(context: android.content.Context) : View(context) {
        private val handler = Handler(Looper.getMainLooper())
        private var prevRx = -1L
        private var prevTx = -1L
        private var prevAt = 0L
        private var curRx = 0.0
        private var curTx = 0.0
        private var colDown = 0xFF30D158.toInt()
        private var colUp = 0xFFFF9F0A.toInt()
        private val rxHist = ArrayDeque<Double>()
        private val txHist = ArrayDeque<Double>()
        private val tick = object : Runnable {
            override fun run() {
                sample()
                invalidate()
                handler.postDelayed(this, 1000)
            }
        }

        init {
            handler.post {
                sample()
                invalidate()
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.removeCallbacks(tick)
            handler.post(tick)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        private fun sample() {
            colDown = monColor("mon_color_down", 0xFF30D158.toInt())
            colUp = monColor("mon_color_up", 0xFFFF9F0A.toInt())
            val now = android.os.SystemClock.elapsedRealtime()
            val rx = android.net.TrafficStats.getTotalRxBytes()
            val tx = android.net.TrafficStats.getTotalTxBytes()
            if (rx >= 0 && prevRx >= 0 && prevAt > 0L && now > prevAt) {
                val dt = (now - prevAt) / 1000.0
                curRx = (rx - prevRx).coerceAtLeast(0) / dt
                curTx = (tx - prevTx).coerceAtLeast(0) / dt
                rxHist.addLast(curRx)
                txHist.addLast(curTx)
                while (rxHist.size > 60) {
                    rxHist.removeFirst()
                    txHist.removeFirst()
                }
            }
            if (rx >= 0) {
                prevRx = rx
                prevTx = tx
                prevAt = now
            }
        }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val pad = h * 0.06f
            paint.style = Paint.Style.FILL
            paint.textSize = h * 0.115f
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.textAlign = Paint.Align.LEFT
            paint.color = colDown
            val down = "▼ " + fmtRate(curRx)
            c.drawText(down, pad, h * 0.16f, paint)
            val downW = paint.measureText(down)
            paint.color = colUp
            c.drawText("▲ " + fmtRate(curTx), pad + downW + h * 0.10f, h * 0.16f, paint)
            paint.typeface = Typeface.DEFAULT
            val top = h * 0.26f
            val bottom = h - pad
            val left = pad
            val right = w - pad
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            paint.color = 0x22FFFFFF
            for (i in 0..3) {
                val y = top + (bottom - top) * i / 3f
                c.drawLine(left, y, right, y, paint)
            }
            if (rxHist.size < 2) return
            var scale = 10_000.0
            for (v in rxHist) if (v > scale) scale = v
            for (v in txHist) if (v > scale) scale = v
            fun drawSeries(hist: ArrayDeque<Double>, color: Int, fill: Boolean) {
                val path = android.graphics.Path()
                val n = hist.size
                val stepX = (right - left) / 59f
                val startX = right - stepX * (n - 1)
                hist.forEachIndexed { idx, v ->
                    val x = startX + stepX * idx
                    val y = bottom - ((v / scale).toFloat().coerceIn(0f, 1f)) * (bottom - top)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                if (fill) {
                    val fillPath = android.graphics.Path(path)
                    fillPath.lineTo(right, bottom)
                    fillPath.lineTo(startX, bottom)
                    fillPath.close()
                    paint.style = Paint.Style.FILL
                    paint.color = (color and 0x00FFFFFF) or 0x26000000
                    c.drawPath(fillPath, paint)
                }
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = h * 0.016f
                paint.strokeJoin = Paint.Join.ROUND
                paint.color = color or 0xFF000000.toInt()
                c.drawPath(path, paint)
            }
            drawSeries(rxHist, colDown, true)
            drawSeries(rxHist, colDown, false)
            drawSeries(txHist, colUp, false)
        }
    }

    private inner class NetTextView(context: android.content.Context) : TextView(context) {
        private val handler = Handler(Looper.getMainLooper())
        private var prevRx = -1L
        private var prevTx = -1L
        private var prevAt = 0L
        private val tick = object : Runnable {
            override fun run() {
                refreshText()
                handler.postDelayed(this, 1000)
            }
        }

        init {
            handler.post { refreshText() }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.removeCallbacks(tick)
            handler.post(tick)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        private fun refreshText() {
            val now = android.os.SystemClock.elapsedRealtime()
            val rx = android.net.TrafficStats.getTotalRxBytes()
            val tx = android.net.TrafficStats.getTotalTxBytes()
            if (rx < 0) {
                text = L("通信情報を取得できません", "Traffic unavailable")
                return
            }
            var rxRate: Double? = null
            var txRate: Double? = null
            if (prevRx >= 0 && prevAt > 0L && now > prevAt) {
                val dt = (now - prevAt) / 1000.0
                rxRate = (rx - prevRx).coerceAtLeast(0) / dt
                txRate = (tx - prevTx).coerceAtLeast(0) / dt
            }
            prevRx = rx
            prevTx = tx
            prevAt = now
            text = "▼ " + (rxRate?.let { fmtRate(it) } ?: "—") +
                L(" （累計 ", " (total ") + fmtBytes(rx) + ")\n" +
                "▲ " + (txRate?.let { fmtRate(it) } ?: "—") +
                L(" （累計 ", " (total ") + fmtBytes(tx) + ")"
        }
    }

    private fun monitorTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
    }

    private fun builtinSysRingCard(): View {
        val box = builtinCardBase("sysring")
        box.addView(monitorTitle(L("システムモニター", "System Monitor")))
        box.addView(
            StatsRingView(this).apply { minimumHeight = dp(120) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        return box
    }

    private fun builtinSysTextCard(): View {
        val box = builtinCardBase("systext")
        box.addView(monitorTitle(L("システムモニター", "System Monitor")))
        box.addView(StatsTextView(this).apply {
            textSize = 13f
            setTextColor(0xFFD8D8DE.toInt())
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(dp(3).toFloat(), 1f)
        })
        return box
    }

    private fun builtinNetGraphCard(): View {
        val box = builtinCardBase("netgraph")
        box.addView(monitorTitle(L("通信モニター", "Network Monitor")))
        box.addView(
            NetGraphView(this).apply { minimumHeight = dp(130) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        return box
    }

    private fun builtinNetTextCard(): View {
        val box = builtinCardBase("nettext")
        box.addView(monitorTitle(L("通信モニター", "Network Monitor")))
        box.addView(NetTextView(this).apply {
            textSize = 13f
            setTextColor(0xFFD8D8DE.toInt())
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(dp(3).toFloat(), 1f)
        })
        return box
    }

    /** Stocks: quotes from Yahoo Finance's chart endpoint (no key
     *  needed). Refreshed every 15 minutes while shown; the last
     *  good values are cached in widget_data and shown again when
     *  a fetch fails (unofficial endpoint, rate limits happen).
     *  Symbols are edited as one-per-line text. Japanese market
     *  colors: up is red, down is green. */
    private inner class StockView(context: android.content.Context) : LinearLayout(context) {
        private val handler = Handler(Looper.getMainLooper())
        private val rowsBox = LinearLayout(context).apply { orientation = VERTICAL }
        private var fetching = false
        private val tick = object : Runnable {
            override fun run() {
                fetchNow()
                handler.postDelayed(this, 15 * 60 * 1000L)
            }
        }

        init {
            orientation = VERTICAL
            addView(ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                addView(rowsBox)
            }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
            addView(TextView(context).apply {
                text = L("銘柄を編集", "Edit symbols")
                textSize = 12f
                setTextColor(0xFF9A9AA2.toInt())
                gravity = android.view.Gravity.END
                setPadding(0, dp(4), 0, 0)
                setOnClickListener { editSymbols() }
            })
            renderRows()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.removeCallbacks(tick)
            handler.post(tick)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        private fun symbols(): List<String> =
            (wdata.getString("stock_symbols", null) ?: "7203.T\n^N225")
                .split("\n").map { it.trim() }.filter { it.isNotEmpty() }

        private fun cache(): Map<String, Triple<String, Double, Double>> {
            val out = mutableMapOf<String, Triple<String, Double, Double>>()
            for (line in (wdata.getString("stock_cache", "") ?: "").split("\n")) {
                val parts = line.split("\t")
                if (parts.size == 4) {
                    val price = parts[2].toDoubleOrNull()
                    val prev = parts[3].toDoubleOrNull()
                    if (price != null && prev != null) out[parts[0]] = Triple(parts[1], price, prev)
                }
            }
            return out
        }

        private fun renderRows() {
            rowsBox.removeAllViews()
            val cached = cache()
            for (sym in symbols()) {
                val row = LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(0, dp(5), 0, dp(5))
                }
                val left = LinearLayout(context).apply { orientation = VERTICAL }
                val entry = cached[sym]
                left.addView(TextView(context).apply {
                    text = entry?.first?.ifEmpty { sym } ?: sym
                    textSize = 13f
                    setTextColor(0xFFF2F2F7.toInt())
                    maxLines = 1
                })
                left.addView(TextView(context).apply {
                    text = sym
                    textSize = 10f
                    setTextColor(0xFF9A9AA2.toInt())
                })
                row.addView(left, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                val right = LinearLayout(context).apply {
                    orientation = VERTICAL
                    gravity = android.view.Gravity.END
                }
                if (entry != null) {
                    val price = entry.second
                    val prev = entry.third
                    val chg = price - prev
                    val pct = if (prev != 0.0) chg / prev * 100.0 else 0.0
                    val col = when {
                        chg > 0 -> 0xFFFF453A.toInt()
                        chg < 0 -> 0xFF30D158.toInt()
                        else -> 0xFF9A9AA2.toInt()
                    }
                    val fmt = java.text.DecimalFormat("#,##0.##")
                    right.addView(TextView(context).apply {
                        text = fmt.format(price)
                        textSize = 15f
                        setTextColor(0xFFF2F2F7.toInt())
                        gravity = android.view.Gravity.END
                    })
                    right.addView(TextView(context).apply {
                        text = (if (chg >= 0) "+" else "") + fmt.format(chg) +
                            " (" + (if (pct >= 0) "+" else "") +
                            String.format(java.util.Locale.US, "%.2f", pct) + "%)"
                        textSize = 11f
                        setTextColor(col)
                        gravity = android.view.Gravity.END
                    })
                } else {
                    right.addView(TextView(context).apply {
                        text = "—"
                        textSize = 15f
                        setTextColor(0xFF9A9AA2.toInt())
                    })
                }
                row.addView(right)
                rowsBox.addView(row)
            }
        }

        private fun fetchNow() {
            if (fetching) return
            fetching = true
            val syms = symbols()
            Thread {
                val results = mutableMapOf<String, Triple<String, Double, Double>>()
                for (sym in syms) {
                    try {
                        val enc = java.net.URLEncoder.encode(sym, "UTF-8")
                        val conn = java.net.URL(
                            "https://query1.finance.yahoo.com/v8/finance/chart/$enc?range=1d&interval=1d"
                        ).openConnection() as java.net.HttpURLConnection
                        conn.connectTimeout = 10000
                        conn.readTimeout = 10000
                        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 16)")
                        val body = conn.inputStream.bufferedReader().readText()
                        val meta = org.json.JSONObject(body)
                            .getJSONObject("chart").getJSONArray("result")
                            .getJSONObject(0).getJSONObject("meta")
                        val price = meta.getDouble("regularMarketPrice")
                        val prev = if (meta.has("chartPreviousClose")) {
                            meta.getDouble("chartPreviousClose")
                        } else {
                            meta.optDouble("previousClose", price)
                        }
                        val name = meta.optString("shortName", sym)
                        results[sym] = Triple(name, price, prev)
                    } catch (e: Exception) {
                        // Keep the cached value for this symbol.
                    }
                }
                handler.post {
                    fetching = false
                    if (results.isNotEmpty()) {
                        val merged = cache().toMutableMap()
                        merged.putAll(results)
                        val text = symbols().mapNotNull { sym ->
                            merged[sym]?.let { "$sym\t${it.first}\t${it.second}\t${it.third}" }
                        }.joinToString("\n")
                        wdata.edit().putString("stock_cache", text).apply()
                    }
                    renderRows()
                }
            }.start()
        }

        private fun editSymbols() {
            val input = EditText(this@MainActivity).apply {
                setText(symbols().joinToString("\n"))
                hint = "7203.T\n^N225\nAAPL"
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = 4
            }
            AlertDialog.Builder(this@MainActivity)
                .setTitle(L("銘柄（1行に1つ）", "Symbols (one per line)"))
                .setView(input)
                .setPositiveButton(L("保存", "Save")) { _, _ ->
                    val list = input.text.toString().split("\n")
                        .map { it.trim() }.filter { it.isNotEmpty() }
                    if (list.isNotEmpty()) {
                        wdata.edit().putString("stock_symbols", list.joinToString("\n")).apply()
                        renderRows()
                        fetchNow()
                    }
                }
                .setNegativeButton(L("キャンセル", "Cancel"), null)
                .show()
        }
    }

    private fun builtinStocksCard(): View {
        val box = builtinCardBase("stocks")
        box.addView(monitorTitle(L("株価", "Stocks")))
        box.addView(StockView(this), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        return box
    }

    // ---- Media widget: a record player driven by the active media
    // session, with a spectrum feed from the global-mix Visualizer
    // (the phone counterpart of the desktop visualizer's band feed).
    private var mediaController: android.media.session.MediaController? = null
    private var mediaTitle = ""
    private var mediaArtist = ""
    private var mediaArt: Bitmap? = null
    private var mediaPlaying = false
    private var mediaDuration = 0L
    private var mediaCardsAttached = 0
    private val specBands = FloatArray(52)
    private var specSawDataAt = 0L
    private var visualizer: android.media.audiofx.Visualizer? = null
    private var specDeadSince = 0L
    private var specLastRecreateAt = 0L
    private var specControllerPkg: String? = null
    private var prevMediaPlaying = false
    private var specHealCount = 0

    private fun specLive(): Boolean =
        specSawDataAt > 0L &&
            android.os.SystemClock.uptimeMillis() - specSawDataAt < 3000L

    private fun specBass(): Float =
        (specBands[0] + specBands[1] + specBands[2] + specBands[3]) / 4f

    private fun refreshMediaController() {
        val mgr = getSystemService(android.media.session.MediaSessionManager::class.java) ?: return
        val cn = android.content.ComponentName(this, BadgeListenerService::class.java)
        val sessions = try {
            mgr.getActiveSessions(cn)
        } catch (e: Exception) {
            emptyList()
        }
        // Prefer a playing session that actually publishes a title;
        // a bare session (e.g. a system one) would leave the media
        // UI blank even while music plays elsewhere.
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
        // A different player app means a different audio path; give
        // the Visualizer a fresh attach for it.
        val pkg = mediaController?.packageName
        if (pkg != specControllerPkg) {
            val had = specControllerPkg != null
            specControllerPkg = pkg
            if (had && visualizer != null) recreateVisualizer()
        }
        pullMediaMetadata()
    }

    private fun pullMediaMetadata() {
        val c = mediaController
        if (c == null) {
            mediaPlaying = false
            prevMediaPlaying = false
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
        // Playback (re)starting is the classic moment a Visualizer
        // born earlier turns into a zombie; re-attach on the edge.
        if (mediaPlaying && !prevMediaPlaying) {
            if (visualizer != null) recreateVisualizerThrottled() else ensureVisualizer()
        }
        prevMediaPlaying = mediaPlaying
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

    private fun ensureVisualizer() {
        if (visualizer != null) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            val viz = android.media.audiofx.Visualizer(0)
            viz.captureSize = android.media.audiofx.Visualizer.getCaptureSizeRange()[1]
                .coerceAtMost(1024)
            viz.setDataCaptureListener(
                object : android.media.audiofx.Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        v: android.media.audiofx.Visualizer?,
                        data: ByteArray?,
                        rate: Int,
                    ) {
                    }

                    override fun onFftDataCapture(
                        v: android.media.audiofx.Visualizer?,
                        fft: ByteArray?,
                        rate: Int,
                    ) {
                        if (fft != null) updateSpectrum(fft)
                    }
                },
                android.media.audiofx.Visualizer.getMaxCaptureRate() / 2, false, true,
            )
            viz.enabled = true
            visualizer = viz
        } catch (e: Exception) {
            visualizer = null
        }
    }

    /** Rebuild the Visualizer from scratch. One created before
     *  playback started (or left behind by an audio-route change)
     *  can stream silence forever on some devices; a fresh instance
     *  re-attaches to the current output mix. */
    private fun recreateVisualizer() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (e: Exception) {
        }
        visualizer = null
        specLastRecreateAt = android.os.SystemClock.uptimeMillis()
        specHealCount++
        ensureVisualizer()
    }

    private fun recreateVisualizerThrottled() {
        if (android.os.SystemClock.uptimeMillis() - specLastRecreateAt > 3000L) {
            recreateVisualizer()
        }
    }

    private fun releaseVisualizerIfUnused() {
        if (mediaCardsAttached > 0) return
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (e: Exception) {
        }
        visualizer = null
    }

    /** FFT bytes -> 52 log-spaced, smoothed bands (0..1): the same
     *  shape the desktop visualizer consumes. */
    private fun updateSpectrum(fft: ByteArray) {
        val bins = fft.size / 2
        if (bins < 16) return
        val minBin = 2.0
        val ratio = bins.toDouble() / minBin
        var any = false
        for (b in 0 until 52) {
            val lo = (minBin * kotlin.math.exp(kotlin.math.ln(ratio) * b / 52.0)).toInt()
            val hi = (minBin * kotlin.math.exp(kotlin.math.ln(ratio) * (b + 1) / 52.0)).toInt()
                .coerceAtMost(bins)
            var mag = 0.0
            var k = lo
            while (k < hi) {
                val re = fft[2 * k].toDouble()
                val im = fft[2 * k + 1].toDouble()
                val m = kotlin.math.sqrt(re * re + im * im)
                if (m > mag) mag = m
                k++
            }
            val target = (mag / 120.0).toFloat().coerceIn(0f, 1f)
            if (target > 0.04f) any = true
            val cur = specBands[b]
            specBands[b] = if (target > cur) {
                cur + (target - cur) * 0.65f
            } else {
                kotlin.math.max(target, cur - 0.05f)
            }
        }
        if (any) specSawDataAt = android.os.SystemClock.uptimeMillis()
    }

    /** Full-screen ambient effects ported from LiteDesktopStudio
     *  (the Python original's rain / snow / ripples / cloud / moon /
     *  water / ice, with its numbers — the C++ port audited its
     *  values back to the Python ones, so these match the original
     *  behaviour). Sits beneath the home pages (over the
     *  wallpaper, under icons/widgets/folders); never
     *  intercepts touches. */
    /** An .ilos theme: every field optional in the file; the defaults
     *  below reproduce the shipped iOS-16 look exactly. */
    private class IlosTheme {
        var id: String = "builtin.ios16"
        var name: String = "iOS 16"
        var iconCorner: Float = 0.22f
        var iconGloss: Float = 0f
        var iconShadowAlpha: Float = 0f
        var iconShadowDy: Float = 0.04f
        var iconBorderAlpha: Float = 0f
        var iconBorderColor: Int = 0xFF000000.toInt()
        var labelColor: Int = 0xFFFFFFFF.toInt()
        var labelShadow: Float = 0.8f
        var labelBold: Boolean = false
        var dockStyle: String = "frost"
        var dockColor: Int? = null
        var dockAlpha: Int? = null
        var dockBackAlpha: Int? = null
        var dockFloor: Float = 0.5f
        var dockReflectH: Float = 0.5f
        var dockCornerDp: Int = 30
        var dockTexture: android.graphics.Bitmap? = null
        var dockFrame: Boolean = false
        var dockReflection: Float = 0f
        var folderColor: Int? = null
        var folderAlpha: Int? = null
        var folderCornerDp: Int = 36
        var folderTexture: android.graphics.Bitmap? = null
        var folderFrame: Boolean = true
        var ccStyle: String = "top"
        var dotColor: Int = 0xFFFFFFFF.toInt()
        var clockStyle: String = "flat"
        var widgetBgColor: Int? = null
        var widgetBgAlpha: Int? = null
        /** Sheen on flat surfaces (dock / folders / widgets). */
        var surfaceGloss: Float = 0f
    }

    private class FxDrop(var x: Float, var y: Float, val vx: Float, val vy: Float,
                            val size: Float, val alpha: Float, val seed: Float)
    private class FxFlake(var x: Float, var y: Float, val vx: Float, val vy: Float,
                             val size: Float, val alpha: Float, val seed: Float,
                             val crystal: Boolean = false, var rot: Float = 0f,
                             val rotSpeed: Float = 0f, val stickY: Float = -1f)
    private class FxRipple(val x: Float, val y: Float, val maxR: Float,
                            val speed: Float, var age: Float)
    private class FxCloud(val bmp: android.graphics.Bitmap, var x: Float, val y: Float,
                             val vx: Float, val alpha: Int)
    private class FxStar(val x: Float, val y: Float, val base: Int,
                            val speed: Float, val phase: Float)
    private class FxGlassDrop(var x: Float, var y: Float, var r: Float,
                              var mode: Int, var vy: Float, val seed: Float,
                              val runAt: Float, var trailAcc: Float,
                              var age: Float, val life: Float)
    private class FxStickFlake(val x: Float, val y: Float, val size: Float,
                               var age: Float, val life: Float, val seed: Float,
                               val crystal: Boolean = false, val rot: Float = 0f,
                               val front: Boolean = false)
    private class FxWeed(var x: Float, val baseY: Float, val size: Float,
                         val speed: Float, var rot: Float, val spin: Float,
                         val phase: Float, val sprite: Int)

    private inner class HomeEffectView : View(this) {
        private val rnd = java.util.Random()
        private var settingMode = "off"
        private var fRain = false
        private var fRipple = false
        private var fSnow = false
        private var fCloud = false
        private var fMoon = false
        private var fSun = false
        private var fWater = false
        private var fIce = false
        private var fMirror = false
        private var fChichi = false
        private var fPamukkale = false
        private var fSahara = false
        private var fMoonlight = false
        private var fGlassRain = false
        private var fGlassSnow = false
        private var fxGlassRainCount = 70
        private var fxGlassSnowCount = 36
        private val glassDrops = ArrayList<FxGlassDrop>()
        private val stickFlakes = ArrayList<FxStickFlake>()
        private var dropSprite: android.graphics.Bitmap? = null
        private var glassSpawnAcc = 0f
        private var stickSpawnAcc = 0f
        private var fxWaterOp = 1f
        private var fxIceOp = 1f
        private var fxCloudSizeF = 1f
        private var fxCloudHeightF = 0.20f
        private var fxMoonlightOp = 40
        private var fxMoonlightWidth = 34
        private var fxCrystalCount = 22
        private var fxCrystalSize = 1f
        private var fxCrystalSpeed = 1f
        private var fxCrystalAlphaF = 0.86f
        private var fxCrystalColor = 0xFFFFFFFF.toInt()
        private var fxCrystalEdge = 0xFFA8C8F0.toInt()
        private var sceneBmp: android.graphics.Bitmap? = null
        private val weeds = ArrayList<FxWeed>()
        private val weedBmps = ArrayList<android.graphics.Bitmap>()
        private var autoCheckAt = 0.0
        var reflectionSource: View? = null
        private var snap: android.graphics.Bitmap? = null
        private var snapCanvas: Canvas? = null
        private var lastSnapAt = 0L
        private var running = false
        private var lastMs = 0L
        private var timeS = 0.0

        private val drops = ArrayList<FxDrop>()
        private val flakes = ArrayList<FxFlake>()
        private val ripples = ArrayList<FxRipple>()
        private val clouds = ArrayList<FxCloud>()
        private val cloudBmps = ArrayList<android.graphics.Bitmap>()
        private val stars = ArrayList<FxStar>()
        private val iceCracks = ArrayList<FloatArray>()
        private val iceBubbles = ArrayList<FloatArray>()
        private var lastRippleAt = -1.0
        private var ambientAt = 0f
        private var waterPhase = 0f
        private var fxRainCount = 90
        private var fxRainSpeed = 1f
        private var fxRainColor = 0xFFBFD9E8.toInt()
        private var fxRippleChance = 0.55f
        private var fxRippleSize = 1f
        private var fxRippleColor = 0xFFCFE8F5.toInt()
        private var fxSnowCount = 90
        private var fxSnowSpeed = 1f
        private var fxSnowSize = 1f
        private var fxCloudCount = 5
        private var fxCloudSpeed = 1f
        private var fxMoonSize = 1f
        private var fxBandY = 0.80f
        private var fxRainSurface = 0.82f
        private var fxMirrorSmooth = 0.5f
        private var fxSnowSurface = 0.86f

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dens get() = resources.displayMetrics.density

        private val loop = object : Runnable {
            override fun run() {
                if (!running) return
                val now = System.currentTimeMillis()
                var dt = (now - lastMs) / 1000f
                lastMs = now
                if (dt > 0.05f) dt = 0.05f
                if (dt > 0f) {
                    step(dt)
                    invalidate()
                }
                postDelayed(this, 16)
            }
        }

        fun refreshMode() {
            settingMode = settingHomeEffect()
            if (settingMode == "auto") fetchWeather()
            applyFlags()
            fxRainCount = usage.getInt("set_fx_rain_count", 90)
            fxRainSpeed = usage.getInt("set_fx_rain_speed", 100) / 100f
            fxRainColor = usage.getInt("set_fx_rain_color", 0xFFBFD9E8.toInt())
            fxRippleChance = usage.getInt("set_fx_ripple_chance", 55) / 100f
            fxRippleSize = usage.getInt("set_fx_ripple_size", 100) / 100f
            fxRippleColor = usage.getInt("set_fx_ripple_color", 0xFFCFE8F5.toInt())
            fxSnowCount = usage.getInt("set_fx_snow_count", 90)
            fxSnowSpeed = usage.getInt("set_fx_snow_speed", 100) / 100f
            fxSnowSize = usage.getInt("set_fx_snow_size", 100) / 100f
            fxCloudCount = usage.getInt("set_fx_cloud_count", 5)
            fxCloudSpeed = usage.getInt("set_fx_cloud_speed", 100) / 100f
            fxMoonSize = usage.getInt("set_fx_moon_size", 100) / 100f
            fxBandY = usage.getInt("set_fx_band_y", 80) / 100f
            fxRainSurface = usage.getInt("set_fx_rain_surface", 82) / 100f
            fxMirrorSmooth = usage.getInt("set_fx_mirror_smooth", 50) / 100f
            fxWaterOp = usage.getInt("set_fx_water_op", 100) / 100f
            fxIceOp = usage.getInt("set_fx_ice_op", 100) / 100f
            fxCloudSizeF = usage.getInt("set_fx_cloud_size", 100) / 100f
            fxCloudHeightF = usage.getInt("set_fx_cloud_height", 20) / 100f
            fxMoonlightOp = usage.getInt("set_fx_moonlight_op", 40)
            fxMoonlightWidth = usage.getInt("set_fx_moonlight_width", 34)
            fxCrystalCount = usage.getInt("set_fx_crystal_count", 22)
            fxCrystalSize = usage.getInt("set_fx_crystal_size", 100) / 100f
            fxCrystalSpeed = usage.getInt("set_fx_crystal_speed", 100) / 100f
            fxCrystalAlphaF = usage.getInt("set_fx_crystal_alpha", 86) / 100f
            fxCrystalColor = usage.getInt("set_fx_crystal_color", 0xFFFFFFFF.toInt())
            fxCrystalEdge = usage.getInt("set_fx_crystal_edge", 0xFFA8C8F0.toInt())
            fxGlassRainCount = usage.getInt("set_fx_glassrain_count", 70)
            fxGlassSnowCount = usage.getInt("set_fx_glasssnow_count", 36)
            fxSnowSurface = usage.getInt("set_fx_snow_surface", 86) / 100f
            seed()
            updateRunning()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            refreshMode()
        }

        override fun onDetachedFromWindow() {
            running = false
            removeCallbacks(loop)
            super.onDetachedFromWindow()
        }

        override fun onWindowVisibilityChanged(v: Int) {
            super.onWindowVisibilityChanged(v)
            updateRunning()
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            seed()
        }

        private fun applyFlags() {
            val m = if (settingMode == "auto") autoEffectForWeather() else settingMode
            fRain = false
            fRipple = false
            fSnow = false
            fCloud = false
            fMoon = false
            fSun = false
            fWater = false
            fIce = false
            fMirror = false
            fChichi = false
            fPamukkale = false
            fSahara = false
            fMoonlight = false
            fGlassRain = false
            fGlassSnow = false
            when (m) {
                "rain" -> fRain = true
                "rain_ripple" -> { fRain = true; fRipple = true }
                "snow" -> fSnow = true
                "snow_ripple" -> { fSnow = true; fRipple = true }
                "ripple" -> fRipple = true
                "cloud" -> fCloud = true
                "moon" -> fMoon = true
                "sun" -> { fSun = true; fCloud = true }
                "water" -> fWater = true
                "ice" -> fIce = true
                "uyuni" -> { fWater = true; fMirror = true; fRipple = true }
                "chichibugahama" -> fChichi = true
                "pamukkale" -> fPamukkale = true
                "sahara" -> fSahara = true
                "moonlight" -> { fMoon = true; fMoonlight = true }
                "glass_rain" -> { fRain = true; fGlassRain = true }
                "glass_snow" -> { fSnow = true; fGlassSnow = true }
                "combo" -> {
                    fRain = usage.getBoolean("set_fx_c_rain", true)
                    fRipple = usage.getBoolean("set_fx_c_ripple", true)
                    fSnow = usage.getBoolean("set_fx_c_snow", false)
                    fCloud = usage.getBoolean("set_fx_c_cloud", true)
                    fMoon = usage.getBoolean("set_fx_c_moon", false)
                    fWater = usage.getBoolean("set_fx_c_water", false)
                    fIce = usage.getBoolean("set_fx_c_ice", false)
                    fMirror = usage.getBoolean("set_fx_c_mirror", false)
                fMoonlight = usage.getBoolean("set_fx_c_moonlight", false)
                fGlassRain = usage.getBoolean("set_fx_c_glassrain", false)
                fGlassSnow = usage.getBoolean("set_fx_c_glasssnow", false)
                }
            }
        }

        private fun flagSig(): String =
            "" + fRain + fRipple + fSnow + fCloud + fMoon + fSun + fWater + fIce + fMirror +
                fChichi + fPamukkale + fSahara + fMoonlight + fGlassRain + fGlassSnow

        private fun updateRunning() {
            val should = settingMode != "off" && windowVisibility == View.VISIBLE
            if (should && !running) {
                running = true
                lastMs = System.currentTimeMillis()
                post(loop)
            } else if (!should && running) {
                running = false
                removeCallbacks(loop)
            }
        }

        private fun makeDrop(seedSky: Boolean): FxDrop {
            val w = kotlin.math.max(width, 1)
            val h = kotlin.math.max(height, 1)
            return FxDrop(
                rnd.nextFloat() * w,
                if (seedSky) rnd.nextFloat() * h else -rnd.nextFloat() * 160f * dens,
                (-45f + rnd.nextFloat() * 90f) * dens,
                (260f + rnd.nextFloat() * 340f) * dens * fxRainSpeed,
                (0.8f + rnd.nextFloat() * 1.2f) * dens,
                0.25f + rnd.nextFloat() * 0.55f,
                rnd.nextFloat() * 10000f,
            )
        }

        private fun makeFlake(seedSky: Boolean): FxFlake {
            val w = kotlin.math.max(width, 1)
            val h = kotlin.math.max(height, 1)
            return FxFlake(
                rnd.nextFloat() * w,
                if (seedSky) rnd.nextFloat() * h else -rnd.nextFloat() * 60f * dens,
                (-6f + rnd.nextFloat() * 12f) * dens,
                (26f + rnd.nextFloat() * 30f) * dens * fxSnowSpeed,
                (2.5f + rnd.nextFloat() * 4f) * dens * fxSnowSize,
                0.55f + rnd.nextFloat() * 0.45f,
                rnd.nextFloat() * 10000f,
                false, 0f, 0f,
                if (fGlassSnow && rnd.nextFloat() < 0.35f)
                    (0.15f + rnd.nextFloat() * 0.77f) * h else -1f,
            )
        }

        private fun makeCrystal(seedSky: Boolean): FxFlake {
            val w = kotlin.math.max(width, 1)
            val h = kotlin.math.max(height, 1)
            return FxFlake(
                rnd.nextFloat() * w,
                if (seedSky) rnd.nextFloat() * h else -rnd.nextFloat() * 60f * dens,
                (-5f + rnd.nextFloat() * 10f) * dens * fxCrystalSpeed,
                (14f + rnd.nextFloat() * 16f) * dens * fxCrystalSpeed,
                11f * dens * fxCrystalSize * (0.75f + rnd.nextFloat() * 0.55f),
                0.60f + rnd.nextFloat() * 0.40f,
                rnd.nextFloat() * 10000f,
                true,
                rnd.nextFloat() * 6.2832f,
                (-0.5f + rnd.nextFloat()) * fxCrystalSpeed,
                if (fGlassSnow && rnd.nextFloat() < 0.35f)
                    (0.15f + rnd.nextFloat() * 0.77f) * h else -1f,
            )
        }

        private fun makeCloudBitmap(scale: Float): android.graphics.Bitmap {
            val pw = (170f * scale * dens).toInt().coerceAtLeast(8)
            val ph = (92f * scale * dens).toInt().coerceAtLeast(8)
            val bmp = android.graphics.Bitmap.createBitmap(
                pw, ph, android.graphics.Bitmap.Config.ARGB_8888,
            )
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val puffs = 7
            for (i in 0 until puffs) {
                val fx = 0.18f + 0.64f * (i + rnd.nextFloat() * 0.6f) / puffs
                val cx = pw * fx
                val cy = ph * (0.62f - 0.16f * kotlin.math.sin((fx * 3.14159f).toDouble()).toFloat())
                val r = pw * (0.13f + rnd.nextFloat() * 0.07f)
                p.shader = android.graphics.RadialGradient(
                    cx, cy, r,
                    intArrayOf(0xE8FFFFFF.toInt(), 0x9AC8D4E0.toInt(), 0x00C8D4E0),
                    floatArrayOf(0f, 0.55f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                c.drawCircle(cx, cy, r, p)
            }
            p.shader = null
            return bmp
        }

        private fun seed() {
            drops.clear()
            flakes.clear()
            ripples.clear()
            clouds.clear()
            stars.clear()
            iceCracks.clear()
            iceBubbles.clear()
            for (b in cloudBmps) b.recycle()
            cloudBmps.clear()
            weeds.clear()
            for (b in weedBmps) b.recycle()
            weedBmps.clear()
            sceneBmp?.recycle()
            sceneBmp = null
            if (width <= 0 || height <= 0) return
            val w = width
            val h = height
            if (fRain) repeat(fxRainCount) { drops.add(makeDrop(true)) }
            if (fSnow) repeat(fxSnowCount) { flakes.add(makeFlake(true)) }
            if (fSnow) repeat(fxCrystalCount) { flakes.add(makeCrystal(true)) }
            if (fCloud) {
                repeat(3) { cloudBmps.add(makeCloudBitmap(0.8f + it * 0.35f)) }
                repeat(fxCloudCount) { i ->
                    val bmp = cloudBmps[i % cloudBmps.size]
                    clouds.add(
                        FxCloud(
                            bmp,
                            rnd.nextFloat() * w * 1.2f - w * 0.1f,
                            h * (0.02f + rnd.nextFloat() *
                                kotlin.math.max(0.02f, fxCloudHeightF - 0.02f)),
                            (16f + rnd.nextFloat() * 36f) * dens * 0.7f * fxCloudSpeed,
                            150 + rnd.nextInt(90),
                        )
                    )
                }
            }
            if (fMoon) {
                val count = (w * h / (10500f * dens * dens)).toInt().coerceIn(48, 180)
                repeat(count) {
                    stars.add(
                        FxStar(
                            rnd.nextFloat(), rnd.nextFloat(),
                            78 + rnd.nextInt(113),
                            0.35f + rnd.nextFloat() * 0.85f,
                            rnd.nextFloat() * 6.2832f,
                        )
                    )
                }
            }
            if (fIce) {
                val y0 = h * fxBandY
                repeat(18) {
                    var x = rnd.nextFloat() * w
                    var y = y0 + rnd.nextFloat() * h * 0.16f
                    val pts = ArrayList<Float>()
                    repeat(4) {
                        pts.add(x)
                        pts.add(y)
                        x += (rnd.nextFloat() * 90f - 20f) * dens
                        y += (rnd.nextFloat() * 26f - 6f) * dens
                    }
                    iceCracks.add(pts.toFloatArray())
                }
                repeat(34) {
                    iceBubbles.add(
                        floatArrayOf(
                            rnd.nextFloat() * w,
                            y0 + rnd.nextFloat() * h * 0.18f,
                            (1f + rnd.nextFloat() * 2.5f) * dens,
                        )
                    )
                }
            }
            glassDrops.clear()
            stickFlakes.clear()
            glassSpawnAcc = 0f
            stickSpawnAcc = 0f
            if (fGlassRain) {
                if (dropSprite == null) dropSprite = makeDropSprite()
                repeat((fxGlassRainCount * 0.6f).toInt()) {
                    glassDrops.add(
                        FxGlassDrop(
                            rnd.nextFloat() * w, rnd.nextFloat() * h,
                            uni(rnd, 0.8f, 4.6f) * dens, 0, 0f,
                            rnd.nextFloat() * 10000f, uni(rnd, 4.2f, 6.0f) * dens,
                            0f, 0f, 0f,
                        )
                    )
                }
            }
            if (fGlassSnow) {
                repeat((fxGlassSnowCount * 0.6f).toInt()) {
                    val isCrystal = rnd.nextFloat() < 0.25f
                    val isFront = !isCrystal && rnd.nextFloat() < 0.35f
                    stickFlakes.add(
                        FxStickFlake(
                            rnd.nextFloat() * w, rnd.nextFloat() * h,
                            if (isCrystal) 11f * dens * fxCrystalSize *
                                (0.75f + rnd.nextFloat() * 0.55f)
                            else if (isFront) uni(rnd, 6.8f, 12.8f) * dens * fxSnowSize
                            else uni(rnd, 4.4f, 9.2f) * dens * fxSnowSize,
                            0f, uni(rnd, 5f, 11f), rnd.nextFloat() * 10000f,
                            isCrystal, rnd.nextFloat() * 6.2832f, isFront,
                        )
                    )
                }
                for (sf in stickFlakes) sf.age = rnd.nextFloat() * sf.life * 0.7f
            }
            if (fChichi || fPamukkale || fSahara) renderScene()
            if (fSahara) {
                weedBmps.add(makeWeedBitmap(30f * dens))
                weedBmps.add(makeWeedBitmap(44f * dens))
                weedBmps.add(makeWeedBitmap(58f * dens))
                val weedCount = (width / (210f * dens)).toInt().coerceIn(4, 9)
                repeat(weedCount) { weeds.add(makeWeed(true)) }
            }
        }

        private fun spawnRipple(x: Float, y: Float, maxR: Float, speed: Float) {
            if (ripples.size > 60) ripples.removeAt(0)
            ripples.add(FxRipple(x, y, maxR, speed, 0f))
        }

        private fun step(dt: Float) {
            timeS += dt
            val w = width.toFloat()
            val h = height.toFloat()
            if (fRain) {
                val surfaceY = h * fxRainSurface
                for (i in drops.indices) {
                    var d = drops[i]
                    val prevY = d.y
                    d.x += d.vx * dt
                    d.y += d.vy * dt
                    val hit = fRipple && prevY < surfaceY && surfaceY <= d.y
                    if (hit) {
                        if (timeS - lastRippleAt >= 0.025 && rnd.nextFloat() < fxRippleChance) {
                            val sf = (kotlin.math.abs(d.vy) / dens / 520f).coerceIn(0.2f, 2.5f)
                            spawnRipple(
                                d.x, surfaceY,
                                (24f + 68f * min(1f, sf)) * dens * fxRippleSize,
                                0.9f + sf * 0.2f,
                            )
                            lastRippleAt = timeS
                        }
                        d = makeDrop(false)
                        drops[i] = d
                        continue
                    }
                    if (d.y > h + 60f * dens || d.x < -80f * dens || d.x > w + 80f * dens) {
                        drops[i] = makeDrop(false)
                    }
                }
            }
            if (fSnow) {
                val snowY = h * fxSnowSurface
                for (i in flakes.indices) {
                    var f = flakes[i]
                    val prevY = f.y
                    f.x += (f.vx + kotlin.math.sin(timeS * 1.2 + f.seed).toFloat() * 10f * dens) * dt
                    f.y += f.vy * dt
                    if (f.crystal) f.rot += f.rotSpeed * dt
                    if (fGlassSnow && f.stickY > 0f && prevY < f.stickY &&
                        f.stickY <= f.y && stickFlakes.size < fxGlassSnowCount
                    ) {
                        stickFlakes.add(
                            FxStickFlake(
                                f.x, f.stickY, f.size, 0f,
                                uni(rnd, 5f, 11f), f.seed, f.crystal, f.rot,
                            )
                        )
                        flakes[i] = if (f.crystal) makeCrystal(false) else makeFlake(false)
                        continue
                    }
                    val hit = fRipple && prevY < snowY && snowY <= f.y
                    if (hit) {
                        if (!f.crystal && rnd.nextFloat() < 0.5f) {
                            spawnRipple(f.x, snowY, (14f + rnd.nextFloat() * 26f) * dens * fxRippleSize, 1.0f)
                        }
                        f = if (f.crystal) makeCrystal(false) else makeFlake(false)
                        flakes[i] = f
                        continue
                    }
                    if (f.y > h + 40f * dens || f.x < -60f * dens || f.x > w + 60f * dens) {
                        flakes[i] = if (f.crystal) makeCrystal(false) else makeFlake(false)
                    }
                }
            }
            if (fGlassRain) stepGlassRain(dt)
            if (fGlassSnow) stepGlassSnow(dt)
            if (fRipple && !fRain && !fSnow) {
                ambientAt += dt
                if (ambientAt >= 0.30f) {
                    ambientAt = 0f
                    spawnRipple(
                        rnd.nextFloat() * w, h * fxRainSurface,
                        (24f + rnd.nextFloat() * 68f) * dens * fxRippleSize, 1.0f,
                    )
                }
            }
            if (fWater || fMirror || fChichi) {
                waterPhase += dt * 1.6f
            }
            if (fMirror || fChichi) {
                val srcV = reflectionSource
                val nowMs = System.currentTimeMillis()
                if (srcV != null && srcV.width > 0 && srcV.height > 0 &&
                    nowMs - lastSnapAt > (950f - 700f * fxMirrorSmooth).toLong()
                ) {
                    lastSnapAt = nowMs
                    if (snap == null || snap!!.width != srcV.width ||
                        snap!!.height != srcV.height
                    ) {
                        snap?.recycle()
                        snap = android.graphics.Bitmap.createBitmap(
                            srcV.width, srcV.height,
                            android.graphics.Bitmap.Config.ARGB_8888,
                        )
                        snapCanvas = Canvas(snap!!)
                    }
                    val sc = snapCanvas
                    if (sc != null) {
                        try { srcV.draw(sc) } catch (e: Exception) { }
                    }
                }
            }
            if (settingMode == "auto" && timeS - autoCheckAt > 60.0) {
                autoCheckAt = timeS
                fetchWeather()
                val before = flagSig()
                applyFlags()
                if (flagSig() != before) seed()
            }
            if (fWater) {
                ambientAt += dt
                if (ambientAt >= 0.85f) {
                    ambientAt = 0f
                    spawnRipple(
                        rnd.nextFloat() * w, h * fxBandY + 6f * dens,
                        (14f + rnd.nextFloat() * 26f) * dens * fxRippleSize, 0.9f,
                    )
                }
            }
            if (fCloud) {
                for (c in clouds) {
                    c.x += c.vx * dt
                    if (c.x - c.bmp.width > w) c.x = -c.bmp.width.toFloat()
                }
            }
            if (fSahara) {
                for (i in weeds.indices) {
                    val wd = weeds[i]
                    wd.x += wd.speed * 3f * dens * dt
                    wd.rot += wd.spin * dt
                    if (wd.x - wd.size > width) {
                        weeds[i] = makeWeed(false)
                    }
                }
            }
            for (i in ripples.indices.reversed()) {
                val rp = ripples[i]
                rp.age += dt
                if (rp.age > 1.1f / kotlin.math.max(0.05f, rp.speed)) ripples.removeAt(i)
            }
        }

        private fun hex(s: String): Int = android.graphics.Color.parseColor(s)
        private fun opA(color: Int, f: Float): Int =
            if (f >= 0.999f) color else
                (((color ushr 24) * f).toInt() shl 24) or (color and 0x00FFFFFF)
        private fun uni(r: java.util.Random, a: Float, b: Float): Float =
            a + r.nextFloat() * (b - a)
        private fun sinf(x: Float): Float = kotlin.math.sin(x.toDouble()).toFloat()
        private fun cosf(x: Float): Float = kotlin.math.cos(x.toDouble()).toFloat()

        private fun renderScene() {
            sceneBmp?.recycle()
            sceneBmp = null
            if (width <= 0 || height <= 0) return
            val bmp = android.graphics.Bitmap.createBitmap(
                width, height, android.graphics.Bitmap.Config.ARGB_8888,
            )
            val c = Canvas(bmp)
            val w = width.toFloat()
            val h = height.toFloat()
            when {
                fChichi -> renderChichi(c, w, h)
                fPamukkale -> renderPamukkale(c, w, h)
                fSahara -> renderSahara(c, w, h)
            }
            sceneBmp = bmp
        }

        /** Chichibugahama static layer (desktop renderChichibugahamaStatic). */
        private fun renderChichi(c: Canvas, w: Float, h: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val horizon = h * 0.48f
            p.style = Paint.Style.FILL
            p.shader = android.graphics.LinearGradient(
                0f, 0f, 0f, horizon,
                intArrayOf(hex("#BFE9FF"), hex("#F2FBFF"), hex("#FFF8E8")),
                floatArrayOf(0f, 0.5f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, w, horizon + 2f, p)
            p.shader = android.graphics.LinearGradient(
                0f, horizon, 0f, h,
                intArrayOf(hex("#FFF8EA"), hex("#F0FAFF"), hex("#CFEAF5"), hex("#89AFC8")),
                floatArrayOf(0f, 0.18f, 0.54f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, horizon, w, h, p)
            p.shader = android.graphics.LinearGradient(
                0f, horizon - h * 0.035f, 0f, horizon + h * 0.16f,
                intArrayOf(0x00FFFFFF, 0x46FFFAE6, 0x00FFFFFF),
                floatArrayOf(0f, 0.34f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, horizon - h * 0.035f, w, horizon + h * 0.165f, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f
            for (i in 0 until 18) {
                val y = horizon + (h - horizon) * (i + 1) / 21f
                p.color = hex("#FFFFFF")
                p.alpha = kotlin.math.max(10, 52 - i * 2)
                c.drawLine(w * 0.035f, y, w * 0.965f, y + sinf(i * 0.7f) * 1.1f, p)
            }
            p.color = (34 shl 24) or (105 shl 16) or (116 shl 8) or 118
            p.strokeWidth = kotlin.math.max(1f, h * 0.0013f)
            c.drawLine(0f, horizon + h * 0.012f, w, horizon + h * 0.006f, p)
            p.color = hex("#FFFFFF")
            p.alpha = 34
            p.strokeWidth = 1f
            c.drawLine(0f, horizon + h * 0.021f, w, horizon + h * 0.018f, p)
            p.style = Paint.Style.FILL
            p.shader = android.graphics.RadialGradient(
                w * 0.5f, h * 0.5f, kotlin.math.max(w, h) * 0.75f,
                intArrayOf(0x00122E5A, (22 shl 24) or (20 shl 16) or (46 shl 8) or 90),
                floatArrayOf(0f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            p.alpha = 255
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
        }

        /** Sahara static layer (desktop renderSaharaStatic). */
        private fun renderSahara(c: Canvas, w: Float, h: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = java.util.Random(
                (w.toInt() * 104729L) xor (h.toInt() * 13007L) xor 0x5A484152L,
            )
            val horizon = h * 0.44f
            p.style = Paint.Style.FILL
            p.shader = android.graphics.LinearGradient(
                0f, 0f, 0f, horizon,
                intArrayOf(hex("#5EA7E8"), hex("#BBDFFF"), hex("#FFE2A6"), hex("#F9C27B")),
                floatArrayOf(0f, 0.48f, 0.82f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, w, horizon + 2f, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f
            for (i in 0 until 16) {
                val y = horizon + i * h * 0.012f
                p.color = hex("#FFF2C8")
                p.alpha = 24 - min(20, i)
                c.drawLine(
                    w * uni(rng, -0.05f, 0.12f), y,
                    w * uni(rng, 0.80f, 1.08f), y + uni(rng, -1f, 1f), p,
                )
            }
            p.style = Paint.Style.FILL
            p.shader = android.graphics.LinearGradient(
                0f, horizon, 0f, h,
                intArrayOf(hex("#E5A85D"), hex("#D58C3F"), hex("#8B4E25")),
                floatArrayOf(0f, 0.45f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, horizon, w, h, p)
            p.shader = null
            val dunes = arrayOf(
                floatArrayOf(0.50f, 0.14f), floatArrayOf(0.60f, 0.20f),
                floatArrayOf(0.73f, 0.30f), floatArrayOf(0.88f, 0.40f),
            )
            val duneHi = arrayOf("#F1BE76", "#E6A65A", "#D68A3F", "#B76632")
            val duneSh = arrayOf("#C77B36", "#B96C31", "#8F4C25", "#5B2E18")
            for (idx in dunes.indices) {
                val y0 = h * dunes[idx][0]
                val amp = dunes[idx][1]
                val path = android.graphics.Path()
                path.moveTo(0f, h)
                path.lineTo(0f, y0)
                for (s in 0..7) {
                    val x = w * s / 7f
                    val y = y0 + sinf(s * 1.25f + idx * 0.8f) * h * amp * 0.13f +
                        cosf(s * 0.53f + idx) * h * amp * 0.06f
                    path.lineTo(x, y)
                }
                path.lineTo(w, h)
                path.close()
                p.shader = android.graphics.LinearGradient(
                    0f, y0, 0f, h,
                    intArrayOf(hex(duneHi[idx]), hex(duneSh[idx])),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                p.style = Paint.Style.FILL
                c.drawPath(path, p)
                p.shader = null
                p.style = Paint.Style.STROKE
                p.color = (45 shl 24) or (255 shl 16) or (219 shl 8) or 155
                p.strokeWidth = 1f
                for (line in 0 until 5) {
                    val yy = y0 + h * (0.025f + line * 0.036f + idx * 0.01f)
                    c.drawLine(w * 0.04f, yy, w * 0.96f, yy + sinf((line + idx).toFloat()) * 2f, p)
                }
                p.style = Paint.Style.FILL
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.4f
            val grain = min(900, kotlin.math.max(120, (w * h / 9000f).toInt()))
            for (i in 0 until grain) {
                p.color = hex("#FFE0A0")
                p.alpha = 12 + rng.nextInt(34)
                val gx = rng.nextFloat() * w
                val gy = uni(rng, h * 0.50f, h * 0.98f)
                c.drawLine(gx, gy, gx + 0.6f, gy, p)
            }
            val tufts = kotlin.math.max(12, (w / (95f * dens)).toInt())
            for (i in 0 until tufts) {
                val x = uni(rng, w * 0.02f, w * 0.98f)
                val y = uni(rng, h * 0.70f, h * 0.96f)
                val size = uni(rng, 8f, 22f) * (0.75f + 0.55f * (y / h)) * dens * 0.8f
                p.color = (38 shl 24) or (50 shl 16) or (28 shl 8) or 8
                p.style = Paint.Style.FILL
                c.drawOval(
                    android.graphics.RectF(
                        x - size * 0.38f, y - size * 0.03f,
                        x + size * 0.38f, y + size * 0.09f,
                    ), p,
                )
                p.style = Paint.Style.STROKE
                p.color = (130 shl 24) or (112 shl 16) or (74 shl 8) or 33
                p.strokeWidth = kotlin.math.max(0.8f, size * 0.045f)
                for (k in 0 until 7) {
                    val a = -3.14159265f * 0.92f + k * 3.14159265f * 0.30f + uni(rng, -0.10f, 0.10f)
                    val len = size * uni(rng, 0.45f, 1.05f)
                    c.drawLine(
                        x, y,
                        x + cosf(a) * len, y - kotlin.math.abs(sinf(a)) * len, p,
                    )
                }
            }
            p.style = Paint.Style.FILL
            p.shader = android.graphics.RadialGradient(
                w * 0.5f, h * 0.48f, kotlin.math.max(w, h) * 0.76f,
                intArrayOf(
                    0x00FFDC82, (18 shl 24) or (255 shl 16) or (150 shl 8) or 55,
                    (92 shl 24) or (54 shl 16) or (23 shl 8) or 5,
                ),
                floatArrayOf(0f, 0.68f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            p.alpha = 255
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
        }

        /** Pamukkale static layer (desktop renderPamukkaleStatic). */
        private fun renderPamukkale(c: Canvas, w: Float, h: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = java.util.Random(
                (w.toInt() * 12007L) xor (h.toInt() * 27011L) xor 0x50414D74L,
            )
            val skyH = h * 0.245f
            p.style = Paint.Style.FILL
            p.color = hex("#F8FFFF")
            c.drawRect(0f, 0f, w, h, p)
            p.shader = android.graphics.LinearGradient(
                0f, 0f, 0f, skyH,
                intArrayOf(hex("#EAFBFF"), hex("#FBFEFF"), hex("#FFFFFF")),
                floatArrayOf(0f, 0.72f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, w, skyH + 2f, p)
            p.shader = android.graphics.LinearGradient(
                0f, skyH, 0f, h,
                intArrayOf(hex("#FFFFFF"), hex("#F5FCFA"), hex("#DDECEA"), hex("#FAFFFF")),
                floatArrayOf(0f, 0.48f, 0.82f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, skyH, w, h, p)
            p.shader = null
            val field = android.graphics.Path()
            field.moveTo(-w * 0.16f, skyH + h * 0.11f)
            field.cubicTo(
                w * 0.12f, skyH + h * 0.045f, w * 0.34f, skyH + h * 0.145f,
                w * 0.53f, skyH + h * 0.090f,
            )
            field.cubicTo(
                w * 0.72f, skyH + h * 0.040f, w * 0.92f, skyH + h * 0.135f,
                w * 1.16f, skyH + h * 0.080f,
            )
            field.lineTo(w * 1.18f, h * 1.12f)
            field.lineTo(-w * 0.18f, h * 1.12f)
            field.close()
            p.shader = android.graphics.LinearGradient(
                0f, skyH, 0f, h,
                intArrayOf(
                    (248 shl 24) or 0x00FFFFFF, (244 shl 24) or (247 shl 16) or (253 shl 8) or 250,
                    (242 shl 24) or (220 shl 16) or (236 shl 8) or 233,
                ),
                floatArrayOf(0f, 0.58f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawPath(field, p)
            p.shader = android.graphics.LinearGradient(
                0f, skyH, 0f, h * 0.60f,
                intArrayOf((92 shl 24) or 0x00FFFFFF, (30 shl 24) or 0x00FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.5f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, skyH, w, skyH + h * 0.50f, p)
            p.shader = null
            fun reliefBand(y: Float, bandH: Float, seed: Int): Pair<android.graphics.Path, android.graphics.Path> {
                val rr = java.util.Random(seed + 777L)
                val top = ArrayList<FloatArray>()
                val bot = ArrayList<FloatArray>()
                for (i in 0 until 28) {
                    val t = i / 27f
                    val x = w * -0.10f + w * 1.20f * t
                    top.add(
                        floatArrayOf(
                            x,
                            y + sinf(t * 6.2831853f + seed * 0.021f) * bandH * 0.045f +
                                uni(rr, -bandH * 0.045f, bandH * 0.045f),
                        )
                    )
                    bot.add(
                        floatArrayOf(
                            x,
                            y + bandH + sinf(t * 6.2831853f + seed * 0.031f) * bandH * 0.070f +
                                uni(rr, -bandH * 0.070f, bandH * 0.070f),
                        )
                    )
                }
                val band = android.graphics.Path()
                band.moveTo(top[0][0], top[0][1])
                for (i in 1 until top.size) band.lineTo(top[i][0], top[i][1])
                for (i in bot.size - 1 downTo 0) band.lineTo(bot[i][0], bot[i][1])
                band.close()
                val rim = android.graphics.Path()
                rim.moveTo(top[0][0], top[0][1])
                for (i in 1 until top.size) rim.lineTo(top[i][0], top[i][1])
                return Pair(band, rim)
            }
            fun reliefLine(
                y: Float, amp: Float, seed: Int, left: Float, right: Float, points: Int,
            ): android.graphics.Path {
                val rr = java.util.Random(seed.toLong())
                val path = android.graphics.Path()
                val x0 = w * left
                val x1 = w * right
                path.moveTo(x0, y)
                for (i in 1..points) {
                    val t = i / points.toFloat()
                    val x = x0 + (x1 - x0) * t
                    val yy = y + sinf(t * 6.2831853f + seed * 0.019f) * amp * 0.42f +
                        uni(rr, -amp, amp) * 0.30f
                    path.lineTo(x, yy)
                }
                return path
            }
            var terraceY = skyH + h * 0.045f
            var step = h * 0.030f
            var row = 0
            var prevFlows = ArrayList<FloatArray>()
            while (terraceY < h * 0.925f && row < 400) {
                val depth = ((terraceY - skyH) / kotlin.math.max(1f, h - skyH)).coerceIn(0f, 1f)
                val scale = 0.42f + Math.pow(depth.toDouble(), 1.18).toFloat()
                val bandH = h * (0.014f + 0.040f * scale)
                val seed = row * 149 + 31
                val (band, rim) = reliefBand(terraceY, bandH, seed)
                val shadowY = terraceY + h * (0.006f + 0.006f * depth)
                val shadowAlpha = (18 + 54 * depth).toInt()
                p.style = Paint.Style.FILL
                p.shader = android.graphics.LinearGradient(
                    0f, shadowY, 0f, shadowY + bandH * 2.05f,
                    intArrayOf(
                        (min(82, shadowAlpha) shl 24) or (24 shl 16) or (72 shl 8) or 78,
                        ((shadowAlpha * 0.48f).toInt() shl 24) or (24 shl 16) or (72 shl 8) or 78,
                        (24 shl 16) or (72 shl 8) or 78,
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                c.drawRect(0f, shadowY, w, shadowY + bandH * 2.10f, p)
                p.shader = android.graphics.LinearGradient(
                    0f, terraceY - bandH * 0.10f, 0f, terraceY + bandH * 1.10f,
                    intArrayOf(
                        (255 shl 24) or 0x00FFFFFF,
                        ((250 - 8 * depth).toInt() shl 24) or (250 shl 16) or (255 shl 8) or 253,
                        ((236 + 8 * depth).toInt() shl 24) or (237 shl 16) or (248 shl 8) or 245,
                        ((210 + 26 * depth).toInt() shl 24) or (215 shl 16) or (235 shl 8) or 232,
                    ),
                    floatArrayOf(0f, 0.5f, 0.82f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                c.drawPath(band, p)
                p.shader = null
                val edgeW = kotlin.math.max(1.2f, h * (0.0020f + 0.0023f * depth))
                p.style = Paint.Style.STROKE
                p.color = hex("#FFFFFF")
                p.alpha = 255
                p.strokeWidth = edgeW * 1.85f
                c.drawPath(rim, p)
                p.color = ((24 + 56 * depth).toInt() shl 24) or (156 shl 16) or (191 shl 8) or 188
                p.strokeWidth = kotlin.math.max(1f, edgeW * 0.65f)
                c.drawPath(
                    reliefLine(terraceY + bandH * 0.94f, kotlin.math.max(1f, bandH * 0.045f), seed + 61, -0.02f, 1.02f, 20),
                    p,
                )
                p.color = hex("#FFFFFF")
                p.alpha = (18 + 12 * (1f - depth)).toInt()
                p.strokeWidth = 1f
                val scratches = 6 + (8 * depth).toInt()
                for (i in 0 until scratches) {
                    val x = uni(rng, w * 0.04f, w * 0.96f)
                    val y = terraceY + uni(rng, bandH * 0.18f, bandH * 0.88f)
                    val len = w * uni(rng, 0.010f, 0.040f) * scale
                    c.drawLine(x - len * 0.5f, y, x + len * 0.5f, y + uni(rng, -1f, 1f), p)
                }
                val waterAlpha = (5 + 24 * depth).toInt()
                if (waterAlpha > 7) {
                    p.color = (waterAlpha shl 24) or (210 shl 16) or (244 shl 8) or 248
                    p.strokeWidth = kotlin.math.max(1f, h * (0.0008f + 0.0012f * depth))
                    c.drawPath(
                        reliefLine(terraceY + bandH * 0.14f, kotlin.math.max(1f, bandH * 0.030f), seed + 83, 0.06f, 0.94f, 16),
                        p,
                    )
                }
                val flowCount = if (depth < 0.50f) 2 else 3
                val flows = ArrayList<FloatArray>()
                for (i in 0 until flowCount) {
                    flows.add(
                        floatArrayOf(
                            w * (0.28f + 0.20f * i) + sinf(row * 0.66f + i) * w * 0.020f,
                            terraceY + bandH * 0.56f,
                        )
                    )
                }
                if (prevFlows.isNotEmpty()) {
                    p.color = ((7 + 22 * depth).toInt() shl 24) or (214 shl 16) or (247 shl 8) or 249
                    p.strokeWidth = kotlin.math.max(1f, h * (0.0010f + 0.0020f * depth))
                    for (i in flows.indices) {
                        val pv = prevFlows[min(prevFlows.size - 1, i)]
                        val cur = flows[i]
                        val midX = (pv[0] + cur[0]) * 0.5f + sinf((row + i).toFloat()) * w * 0.008f
                        val flow = android.graphics.Path()
                        flow.moveTo(pv[0], pv[1] + h * 0.010f)
                        flow.cubicTo(
                            midX, pv[1] + h * 0.021f, midX, cur[1] - h * 0.021f,
                            cur[0], cur[1] - h * 0.010f,
                        )
                        c.drawPath(flow, p)
                    }
                }
                prevFlows = flows
                terraceY += step * uni(rng, 0.990f, 1.035f)
                step *= 1.105f
                row++
            }
            val floorY = h * 0.860f
            p.style = Paint.Style.FILL
            p.shader = android.graphics.LinearGradient(
                0f, floorY, 0f, h,
                intArrayOf(
                    (226 shl 24) or 0x00FFFFFF,
                    (236 shl 24) or (247 shl 16) or (252 shl 8) or 250,
                    (238 shl 24) or (223 shl 16) or (238 shl 8) or 235,
                ),
                floatArrayOf(0f, 0.52f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, floorY, w, h, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.3f
            val grain = min(1200, kotlin.math.max(260, (w * h / 6800f).toInt()))
            for (i in 0 until grain) {
                val tx = rng.nextFloat() * w
                val ty = skyH + rng.nextFloat() * (h - skyH)
                if (rng.nextFloat() < 0.80f) {
                    p.color = hex("#FFFFFF")
                    p.alpha = 9 + rng.nextInt(30)
                } else {
                    p.color = (202 shl 16) or (220 shl 8) or 216
                    p.alpha = 6 + rng.nextInt(13)
                }
                c.drawLine(tx, ty, tx + 0.6f, ty, p)
            }
            p.style = Paint.Style.FILL
            p.shader = android.graphics.RadialGradient(
                w * 0.50f, h * 0.52f, kotlin.math.max(w, h) * 0.78f,
                intArrayOf((58 shl 24) or 0x00FFFFFF, (28 shl 24) or 0x00FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.58f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            p.alpha = 255
            c.drawRect(0f, skyH, w, h, p)
            p.shader = null
        }

        private fun makeWeedBitmap(radius: Float): android.graphics.Bitmap {
            val size = kotlin.math.max(8, (radius * 2).toInt())
            val bmp = android.graphics.Bitmap.createBitmap(
                size, size, android.graphics.Bitmap.Config.ARGB_8888,
            )
            val cnv = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = java.util.Random((radius * 977).toLong())
            val cx = size / 2f
            val cy = size / 2f
            p.style = Paint.Style.STROKE
            p.strokeWidth = kotlin.math.max(1f, radius * 0.05f)
            val browns = intArrayOf(
                (200 shl 24) or (122 shl 16) or (82 shl 8) or 38,
                (170 shl 24) or (150 shl 16) or (112 shl 8) or 47,
                (210 shl 24) or (91 shl 16) or (58 shl 8) or 26,
            )
            for (i in 0 until 42) {
                val a = rng.nextFloat() * 6.2832f
                val len = radius * (0.5f + rng.nextFloat() * 0.5f)
                p.color = browns[i % browns.size]
                cnv.drawLine(
                    cx + cosf(a) * radius * 0.12f, cy + sinf(a) * radius * 0.12f,
                    cx + cosf(a) * len, cy + sinf(a) * len, p,
                )
            }
            for (i in 0 until 3) {
                val inset = radius * (0.25f + i * 0.22f)
                p.color = browns[(i + 1) % browns.size]
                cnv.drawArc(
                    android.graphics.RectF(cx - inset, cy - inset, cx + inset, cy + inset),
                    rng.nextFloat() * 360f, 140f + rng.nextFloat() * 160f, false, p,
                )
            }
            return bmp
        }

        private fun makeWeed(seedSky: Boolean): FxWeed {
            val w = kotlin.math.max(width, 1)
            val h = kotlin.math.max(height, 1)
            val sprite = rnd.nextInt(weedBmps.size.coerceAtLeast(1))
            return FxWeed(
                if (seedSky) uni(rnd, -w * 0.25f, w * 0.95f) else -60f * dens,
                h * uni(rnd, 0.68f, 0.93f),
                uni(rnd, 18f, 42f) * dens * 0.55f,
                uni(rnd, 7f, 18f),
                rnd.nextFloat() * 360f,
                uni(rnd, 8f, 22f),
                rnd.nextFloat() * 10000f,
                sprite,
            )
        }

        private fun makeDropSprite(): android.graphics.Bitmap {
            val size = 96
            val bmp = android.graphics.Bitmap.createBitmap(
                size, size, android.graphics.Bitmap.Config.ARGB_8888,
            )
            val cnv = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val cx = size / 2f
            val cy = size / 2f
            val r = size / 2f - 2f
            p.style = Paint.Style.FILL
            p.shader = android.graphics.RadialGradient(
                cx - r * 0.20f, cy - r * 0.22f, r * 1.15f,
                intArrayOf(0x78FFFFFF, 0x38C8E1F5, 0x5FAACDF0, 0x82FFFFFF.toInt()),
                floatArrayOf(0f, 0.55f, 0.92f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            cnv.drawCircle(cx, cy, r, p)
            p.shader = null
            p.color = 0xD9FFFFFF.toInt()
            cnv.drawCircle(cx - r * 0.34f, cy - r * 0.38f, r * 0.16f, p)
            return bmp
        }

        /** Rain on glass: droplets condense and grow in place,
         *  then break loose and run down, absorbing the drops
         *  they pass and leaving a fading trail. */
        private fun stepGlassRain(dt: Float) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (glassDrops.size < fxGlassRainCount) {
                glassSpawnAcc += dt * fxGlassRainCount * 0.12f
                while (glassSpawnAcc >= 1f && glassDrops.size < fxGlassRainCount) {
                    glassSpawnAcc -= 1f
                    glassDrops.add(
                        FxGlassDrop(
                            rnd.nextFloat() * w, rnd.nextFloat() * h,
                            uni(rnd, 0.8f, 2.2f) * dens, 0, 0f,
                            rnd.nextFloat() * 10000f, uni(rnd, 4.2f, 6.0f) * dens,
                            0f, 0f, 0f,
                        )
                    )
                }
            }
            val trails = ArrayList<FxGlassDrop>()
            val it = glassDrops.iterator()
            while (it.hasNext()) {
                val d = it.next()
                when (d.mode) {
                    0 -> {
                        d.r += dt * 0.30f * dens
                        if (d.r >= d.runAt) {
                            d.mode = 1
                            d.vy = 26f * dens
                        }
                    }
                    1 -> {
                        d.vy = min(d.vy + 620f * dens * dt, 300f * dens)
                        d.y += d.vy * dt
                        d.x += sinf(timeS.toFloat() * 7f + d.seed) * 14f * dens * dt
                        d.r -= dt * 0.55f * dens
                        d.trailAcc += d.vy * dt
                        if (d.trailAcc > 13f * dens &&
                            glassDrops.size + trails.size < fxGlassRainCount + 60
                        ) {
                            d.trailAcc = 0f
                            trails.add(
                                FxGlassDrop(
                                    d.x + uni(rnd, -2f, 2f) * dens, d.y - d.r * 0.5f,
                                    uni(rnd, 0.7f, 1.5f) * dens, 2, 0f,
                                    rnd.nextFloat() * 10000f, 0f, 0f, 0f,
                                    uni(rnd, 3f, 6f),
                                )
                            )
                        }
                        if (d.r < 1.6f * dens) {
                            d.mode = 0
                            d.r = 1.6f * dens
                        }
                        if (d.y - d.r > h) it.remove()
                    }
                    else -> {
                        d.age += dt
                        if (d.age >= d.life) it.remove()
                    }
                }
            }
            val runners = glassDrops.filter { gd -> gd.mode == 1 }
            if (runners.isNotEmpty()) {
                val it2 = glassDrops.iterator()
                while (it2.hasNext()) {
                    val d = it2.next()
                    if (d.mode != 0) continue
                    for (r in runners) {
                        if (kotlin.math.abs(d.x - r.x) < r.r &&
                            kotlin.math.abs(d.y - r.y) < r.r * 1.2f
                        ) {
                            r.r += d.r * 0.12f
                            it2.remove()
                            break
                        }
                    }
                }
            }
            glassDrops.addAll(trails)
        }

        /** Snow stuck to the glass ages and melts away. New
         *  stuck flakes are born when falling snow or crystals
         *  hit the glass (see the flake loop in step()). */
        private fun stepGlassSnow(dt: Float) {
            val w = width.toFloat()
            val h = height.toFloat()
            val frontTarget = (fxGlassSnowCount * 0.4f).toInt()
            val frontCount = stickFlakes.count { sf -> sf.front }
            if (frontCount < frontTarget && stickFlakes.size < fxGlassSnowCount) {
                stickSpawnAcc += dt * 1.2f
                while (stickSpawnAcc >= 1f && stickFlakes.size < fxGlassSnowCount &&
                    stickFlakes.count { sf -> sf.front } < frontTarget
                ) {
                    stickSpawnAcc -= 1f
                    stickFlakes.add(
                        FxStickFlake(
                            rnd.nextFloat() * w, rnd.nextFloat() * h,
                            uni(rnd, 6.8f, 12.8f) * dens * fxSnowSize,
                            0f, uni(rnd, 6f, 12f), rnd.nextFloat() * 10000f,
                            false, 0f, true,
                        )
                    )
                }
            }
            val it = stickFlakes.iterator()
            while (it.hasNext()) {
                val sf = it.next()
                sf.age += dt
                if (sf.age >= sf.life) it.remove()
            }
        }

        private fun drawGlass(canvas: Canvas) {
            for (sf in stickFlakes) {
                val grow = min(1f, sf.age / 0.4f)
                val melt = ((sf.life - sf.age) / 2.5f).coerceIn(0f, 1f)
                val env = min(grow, melt)
                if (env <= 0f) continue
                val shrink = 0.25f + 0.75f * min(grow, melt)
                if (sf.crystal) {
                    // A stuck crystal keeps its shape and melts
                    // in place, rotation frozen at impact.
                    val size = sf.size * shrink
                    val alpha = (fxCrystalAlphaF * env * 255f).toInt()
                        .coerceIn(0, 255)
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.shader = null
                    paint.color = fxCrystalColor
                    paint.alpha = alpha
                    paint.strokeWidth = kotlin.math.max(1f, size * 0.08f)
                    for (i in 0 until 6) {
                        val a = sf.rot + i * 1.0472f
                        val ex = sf.x + cosf(a) * size
                        val ey = sf.y + sinf(a) * size
                        canvas.drawLine(sf.x, sf.y, ex, ey, paint)
                        val bx = sf.x + cosf(a) * size * 0.58f
                        val by = sf.y + sinf(a) * size * 0.58f
                        for (sgn in floatArrayOf(-1f, 1f)) {
                            val ba = a + sgn * 0.65f
                            canvas.drawLine(
                                bx, by,
                                bx + cosf(ba) * size * 0.25f,
                                by + sinf(ba) * size * 0.25f,
                                paint,
                            )
                        }
                    }
                    paint.color = fxCrystalEdge
                    paint.alpha = (alpha * 0.70f).toInt()
                    paint.strokeWidth = kotlin.math.max(1f, size * 0.045f)
                    canvas.drawCircle(
                        sf.x, sf.y, kotlin.math.max(1f, size * 0.16f), paint,
                    )
                    paint.strokeCap = Paint.Cap.BUTT
                } else if (sf.front) {
                    // Frontal splat: the flake flies at the glass,
                    // flattens with satellite droplets, then melts.
                    val approach = when {
                        sf.age < 0.35f -> 0.3f + (sf.age / 0.35f) * 0.85f
                        sf.age < 0.60f -> 1.15f - 0.15f * ((sf.age - 0.35f) / 0.25f)
                        else -> 1f
                    }
                    val r = sf.size * 0.5f * approach * shrink
                    paint.style = Paint.Style.FILL
                    paint.shader = null
                    paint.color = 0xFFFFFFFF.toInt()
                    paint.alpha = (185f * env).toInt()
                    canvas.drawOval(
                        android.graphics.RectF(
                            sf.x - r, sf.y - r * 0.82f, sf.x + r, sf.y + r * 0.82f,
                        ), paint,
                    )
                    paint.alpha = (225f * env).toInt()
                    canvas.drawOval(
                        android.graphics.RectF(
                            sf.x - r * 0.6f, sf.y - r * 0.48f,
                            sf.x + r * 0.6f, sf.y + r * 0.48f,
                        ), paint,
                    )
                    val srnd = java.util.Random(sf.seed.toLong())
                    paint.alpha = (165f * env).toInt()
                    for (k in 0 until 5) {
                        val ang = k * 1.256f + srnd.nextFloat() * 0.8f
                        val dist = r * (1.05f + srnd.nextFloat() * 0.45f)
                        val sr = r * (0.10f + srnd.nextFloat() * 0.12f)
                        canvas.drawCircle(
                            sf.x + cosf(ang) * dist, sf.y + sinf(ang) * dist * 0.82f,
                            sr, paint,
                        )
                    }
                    paint.alpha = (150f * env).toInt()
                    canvas.drawCircle(sf.x - r * 0.30f, sf.y - r * 0.30f, r * 0.18f, paint)
                } else {
                    val rr = sf.size * 0.5f * shrink
                    paint.style = Paint.Style.FILL
                    paint.shader = null
                    paint.color = 0xFFFFFFFF.toInt()
                    paint.alpha = (90f * env).toInt()
                    canvas.drawCircle(sf.x, sf.y, rr, paint)
                    paint.alpha = (215f * env).toInt()
                    canvas.drawCircle(sf.x, sf.y, rr * 0.62f, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1f
                    paint.color = 0xFFD8ECFF.toInt()
                    paint.alpha = (120f * env).toInt()
                    canvas.drawCircle(sf.x, sf.y, rr * 0.85f, paint)
                }
            }
            val spr = dropSprite
            if (spr != null) {
                paint.style = Paint.Style.FILL
                paint.shader = null
                val rect = android.graphics.RectF()
                for (d in glassDrops) {
                    paint.alpha = when (d.mode) {
                        1 -> 235
                        2 -> (200f * (1f - d.age / d.life)).toInt().coerceIn(0, 200)
                        else -> (120f + 100f * (d.r / (6f * dens))).toInt()
                            .coerceIn(0, 235)
                    }
                    rect.set(d.x - d.r, d.y - d.r, d.x + d.r, d.y + d.r)
                    canvas.drawBitmap(spr, null, rect, paint)
                }
            }
            paint.alpha = 255
        }

        /** Snow crystal (desktop _draw_snow_crystal): six arms with
         *  branchlets and an edge-coloured centre ring, rotating. */
        private fun drawCrystal(canvas: Canvas, fl: FxFlake) {
            val size = fl.size
            val alpha = (fxCrystalAlphaF * fl.alpha * 255f).toInt().coerceIn(0, 255)
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.shader = null
            paint.color = fxCrystalColor
            paint.alpha = alpha
            paint.strokeWidth = kotlin.math.max(1f, size * 0.08f)
            for (i in 0 until 6) {
                val a = fl.rot + i * 1.0472f
                val ex = fl.x + cosf(a) * size
                val ey = fl.y + sinf(a) * size
                canvas.drawLine(fl.x, fl.y, ex, ey, paint)
                val bx = fl.x + cosf(a) * size * 0.58f
                val by = fl.y + sinf(a) * size * 0.58f
                for (sgn in floatArrayOf(-1f, 1f)) {
                    val ba = a + sgn * 0.65f
                    canvas.drawLine(
                        bx, by,
                        bx + cosf(ba) * size * 0.25f, by + sinf(ba) * size * 0.25f,
                        paint,
                    )
                }
            }
            paint.color = fxCrystalEdge
            paint.alpha = (alpha * 0.70f).toInt()
            paint.strokeWidth = kotlin.math.max(1f, size * 0.045f)
            canvas.drawCircle(fl.x, fl.y, kotlin.math.max(1f, size * 0.16f), paint)
            paint.alpha = 255
            paint.strokeCap = Paint.Cap.BUTT
        }

        /** Chichibugahama dynamic layer: the home mirrored on the
         *  wet sand (0.84-compressed, like the desktop's cloud
         *  reflections) plus 2-second-tick sparkles. */
        private fun drawChichiReflection(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val horizon = h * 0.48f
            val s = snap
            if (s != null && !s.isRecycled) {
                paint.style = Paint.Style.FILL
                paint.shader = null
                val stripH = (7f - 5f * fxMirrorSmooth) * dens
                var yy = horizon
                val srcRect = android.graphics.Rect()
                val dstRect = android.graphics.RectF()
                while (yy < h) {
                    val yBot = min(yy + stripH, h)
                    val srcTop = (horizon - (yBot - horizon) / 0.84f).toInt().coerceAtLeast(0)
                    val srcBot = (horizon - (yy - horizon) / 0.84f).toInt().coerceAtLeast(0)
                    if (srcBot > srcTop) {
                        val prog = (yy - horizon) / kotlin.math.max(1f, h - horizon)
                        paint.alpha = (120f * (1f - prog) + 26f * prog).toInt()
                        val wob = kotlin.math.sin(
                            waterPhase * 1.3 + yy * 0.045,
                        ).toFloat() * (4.7f * (1f - fxMirrorSmooth) + 0.3f) * dens
                        srcRect.set(0, srcTop, s.width, srcBot)
                        dstRect.set(wob, yy, w + wob, yBot)
                        canvas.drawBitmap(s, srcRect, dstRect, paint)
                    }
                    yy += stripH
                }
                paint.alpha = 255
                paint.shader = android.graphics.LinearGradient(
                    0f, horizon, 0f, h,
                    intArrayOf((44 shl 24) or (255 shl 16) or (170 shl 8) or 80, (30 shl 24) or (70 shl 16) or (90 shl 8) or 140),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, horizon, w, h, paint)
                paint.shader = null
            }
            val tick = (timeS / 2.0).toInt()
            val rng = java.util.Random(tick * 37L xor 0x434849L)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            paint.color = hex("#FFFFFF")
            for (i in 0 until 26) {
                val x = rng.nextFloat() * w
                val y = h * uni(rng, 0.38f, 0.92f)
                paint.alpha = (24f + rng.nextFloat() * 48f).toInt()
                canvas.drawLine(
                    x - 6f * dens, y, x + 6f * dens, y + uni(rng, -1.5f, 1.5f), paint,
                )
            }
            paint.alpha = 255
        }

        /** Pamukkale dynamic layer: faint terrace sparkles that
         *  re-roll every 2 seconds (desktop drawPamukkaleDynamic). */
        private fun drawPamukkaleSparkles(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val tick = (timeS / 2.0).toInt()
            val rng = java.util.Random(tick * 37L xor 0x50414DL)
            var terraceY = h * 0.315f
            var step = h * 0.064f
            paint.style = Paint.Style.FILL
            paint.shader = null
            paint.color = hex("#FFFFFF")
            for (row in 0 until 8) {
                val count = 2 + if (row % 2 == 0) 1 else 0
                for (col in 0 until count) {
                    val cx = w * (0.25f + col * 0.225f + uni(rng, -0.018f, 0.018f))
                    val cy = terraceY + uni(rng, -h * 0.002f, h * 0.002f)
                    val ww = w * uni(rng, 0.034f, 0.080f)
                    val hh = kotlin.math.max(1.4f, h * uni(rng, 0.0022f, 0.0040f))
                    paint.alpha = 7 + rng.nextInt(11)
                    canvas.drawRoundRect(
                        android.graphics.RectF(cx - ww * 0.42f, cy - hh * 0.5f, cx + ww * 0.58f, cy + hh * 0.5f),
                        hh, hh, paint,
                    )
                }
                terraceY += step * uni(rng, 0.95f, 1.05f)
                step *= 1.025f
            }
            paint.alpha = 255
        }

        private fun drawWeeds(canvas: Canvas) {
            for (wd in weeds) {
                if (weedBmps.isEmpty()) break
                val bmp = weedBmps[wd.sprite % weedBmps.size]
                val bounceY = wd.baseY -
                    kotlin.math.abs(kotlin.math.sin(timeS * 2.4 + wd.phase)).toFloat() * wd.size * 0.30f
                paint.style = Paint.Style.FILL
                paint.shader = null
                paint.alpha = 46
                paint.color = (50 shl 16) or (28 shl 8) or 8
                canvas.drawOval(
                    android.graphics.RectF(
                        wd.x - wd.size * 0.8f, wd.baseY + wd.size * 0.55f,
                        wd.x + wd.size * 0.8f, wd.baseY + wd.size * 0.75f,
                    ), paint,
                )
                paint.alpha = 255
                canvas.save()
                canvas.translate(wd.x, bounceY)
                canvas.rotate(wd.rot)
                canvas.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, paint)
                canvas.restore()
            }
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            // Scenic static layer + its dynamic elements.
            val sb = sceneBmp
            if (sb != null && !sb.isRecycled) {
                paint.style = Paint.Style.FILL
                paint.shader = null
                paint.alpha = 255
                canvas.drawBitmap(sb, 0f, 0f, paint)
            }
            if (fChichi) drawChichiReflection(canvas)
            if (fPamukkale) drawPamukkaleSparkles(canvas)
            if (fSahara) drawWeeds(canvas)
            // Snow (Python _draw_snow_dot: filled circles).
            if (flakes.isNotEmpty()) {
                paint.style = Paint.Style.FILL
                paint.shader = null
                for (f in flakes) {
                    if (f.crystal) {
                        drawCrystal(canvas, f)
                    } else {
                        paint.style = Paint.Style.FILL
                        paint.color = 0xFFFFFFFF.toInt()
                        paint.alpha = (210f * f.alpha).toInt()
                        canvas.drawCircle(f.x, f.y, f.size * 0.5f, paint)
                    }
                }
            }
            // Rain (Python _draw_rain: thickness ~ size, alpha 190*a,
            // length varies with |sin(seed)|, slant = vx*0.035).
            if (drops.isNotEmpty()) {
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.shader = null
                for (d in drops) {
                    paint.color = fxRainColor
                    paint.alpha = (190f * d.alpha).toInt()
                    paint.strokeWidth = kotlin.math.max(1f, d.size)
                    val variance = 1f - 0.55f * 0.5f +
                        kotlin.math.abs(kotlin.math.sin(d.seed.toDouble())).toFloat() * 0.55f
                    val length = 16f * dens * variance
                    val slant = d.vx * 0.035f
                    canvas.drawLine(d.x, d.y, d.x - slant, d.y - length, paint)
                }
            }
            // Sun (desktop Uyuni): warm sky wash, a wide glare and a
            // soft white core disc, breathing very slowly. The sun
            // rides the real day: it climbs from the sunrise side to
            // the sunset side, high at noon and low at both ends,
            // from today's actual sunrise and sunset times.
            if (fSun) {
                val (riseMs, setMs) = sunTimesToday()
                val dayP = ((System.currentTimeMillis() - riseMs).toFloat() /
                    (setMs - riseMs).toFloat()).coerceIn(0f, 1f)
                val arc = kotlin.math.sin(dayP.toDouble() * Math.PI).toFloat()
                val cx = w * (0.14f + 0.72f * dayP)
                val cy = h * (0.44f - 0.30f * arc)
                val breathe = 1.0 + 0.02 * kotlin.math.sin(timeS * 0.5)
                val coreR = (min(w, h) * 0.16 * breathe).toFloat()
                paint.style = Paint.Style.FILL
                paint.alpha = 255
                paint.shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, h * 0.75f,
                    intArrayOf(0x33FFB37A.toInt(), 0x14FFD9A0.toInt(), 0),
                    floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h * 0.75f, paint)
                val glareR = kotlin.math.max(w, h) * 0.50f
                paint.shader = android.graphics.RadialGradient(
                    cx, cy, glareR,
                    intArrayOf(0x40FFE9C4.toInt(), 0x1AFFD9A0.toInt(), 0),
                    floatArrayOf(0f, 0.5f, 1f), android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(cx, cy, glareR, paint)
                paint.shader = android.graphics.RadialGradient(
                    cx, cy, coreR,
                    intArrayOf(0xF2FFFFFF.toInt(), 0xD9FFF6DE.toInt(), 0x73FFE9C4.toInt(), 0),
                    floatArrayOf(0f, 0.55f, 0.85f, 1f), android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(cx, cy, coreR, paint)
                paint.shader = null
            }
            // Clouds: pre-rendered soft sprites drifting.
            for (c in clouds) {
                paint.style = Paint.Style.FILL
                paint.shader = null
                paint.alpha = c.alpha
                canvas.drawBitmap(
                    c.bmp, null,
                    android.graphics.RectF(
                        c.x, c.y,
                        c.x + c.bmp.width * fxCloudSizeF,
                        c.y + c.bmp.height * fxCloudSizeF,
                    ),
                    paint,
                )
            }
            paint.alpha = 255
            // Moon + twinkling stars.
            if (fMoon || fMoonlight) {
                paint.style = Paint.Style.FILL
                paint.shader = null
                for (s in stars) {
                    val tw = 0.5f + 0.5f * kotlin.math.sin(timeS * s.speed * 6.2832 + s.phase)
                    paint.color = 0xFFFFFFFF.toInt()
                    paint.alpha = (s.base * (0.35f + 0.65f * tw)).toInt().coerceIn(0, 255)
                    canvas.drawCircle(s.x * w, s.y * h, 1.3f * dens, paint)
                }
                // The moon rides the real night the same way, from
                // sunset to the next sunrise.
                val (riseMs, setMs) = sunTimesToday()
                val nowMs = System.currentTimeMillis()
                val nightFrom = if (nowMs >= setMs) setMs else setMs - 86400000L
                val nightTo = if (nowMs >= setMs) riseMs + 86400000L else riseMs
                val nightP = ((nowMs - nightFrom).toFloat() /
                    (nightTo - nightFrom).toFloat()).coerceIn(0f, 1f)
                val arcM = kotlin.math.sin(nightP.toDouble() * Math.PI).toFloat()
                val cx = w * (0.14f + 0.72f * nightP)
                val cy = h * (0.38f - 0.26f * arcM)
                val r = 34f * dens * fxMoonSize
                // Soft halo, so the moon feels radiant like the sun.
                paint.shader = android.graphics.RadialGradient(
                    cx, cy, r * 3.1f,
                    intArrayOf(0x4DFFF3D0.toInt(), 0x21FFF3D0, 0),
                    floatArrayOf(0f, 0.45f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                paint.alpha = 255
                canvas.drawCircle(cx, cy, r * 3.1f, paint)
                paint.shader = null
                if (fMoonlight) {
                    // Moonlight (desktop _draw_moonlight): a breathing
                    // radial glow plus a thin curtain beam widening
                    // downward from the moon.
                    val opF = fxMoonlightOp / 100f
                    val mlRgb = 0xFFDCEEFF.toInt() and 0x00FFFFFF
                    val baseR = kotlin.math.max(r * 1.2f, w * 0.30f)
                    val lightR = baseR *
                        (0.92f + 0.08f * kotlin.math.sin(timeS * 0.85).toFloat())
                    val glowA = (opF * 205f).toInt().coerceIn(0, 255)
                    paint.shader = android.graphics.RadialGradient(
                        cx, cy, lightR,
                        intArrayOf(
                            (glowA shl 24) or mlRgb,
                            ((glowA * 0.30f).toInt() shl 24) or mlRgb,
                            ((glowA * 0.10f).toInt() shl 24) or mlRgb,
                            mlRgb,
                        ),
                        floatArrayOf(0f, 0.38f, 0.65f, 1f),
                        android.graphics.Shader.TileMode.CLAMP,
                    )
                    paint.alpha = 255
                    canvas.drawCircle(cx, cy, lightR, paint)
                    val bw = (fxMoonlightWidth / 100f).coerceIn(0.05f, 1f)
                    val topW = r * (0.35f + bw)
                    val bottomW = kotlin.math.max(topW * 1.4f, kotlin.math.max(w, h) * bw)
                    var reach = 0f
                    for (cnr in arrayOf(
                        floatArrayOf(0f, 0f), floatArrayOf(w, 0f),
                        floatArrayOf(0f, h), floatArrayOf(w, h),
                    )) {
                        val d = Math.hypot(
                            (cx - cnr[0]).toDouble(), (cy - cnr[1]).toDouble(),
                        ).toFloat()
                        if (d > reach) reach = d
                    }
                    reach += r * 0.8f
                    val startY = cy + r * 0.22f
                    val endY = cy + reach
                    val beamA = (opF * 110f).toInt().coerceIn(0, 255)
                    val beam = android.graphics.Path()
                    beam.moveTo(cx - topW, startY)
                    beam.cubicTo(
                        cx - bottomW * 0.22f, cy + lightR * 0.34f,
                        cx - bottomW * 0.48f, endY - r * 0.4f,
                        cx - bottomW, endY,
                    )
                    beam.lineTo(cx + bottomW, endY)
                    beam.cubicTo(
                        cx + bottomW * 0.48f, endY - r * 0.4f,
                        cx + bottomW * 0.22f, cy + lightR * 0.34f,
                        cx + topW, startY,
                    )
                    beam.close()
                    paint.shader = android.graphics.LinearGradient(
                        0f, cy, 0f, endY,
                        intArrayOf(
                            (beamA shl 24) or mlRgb,
                            ((beamA * 0.20f).toInt() shl 24) or mlRgb,
                            mlRgb,
                        ),
                        floatArrayOf(0f, 0.58f, 1f),
                        android.graphics.Shader.TileMode.CLAMP,
                    )
                    canvas.drawPath(beam, paint)
                    paint.shader = null
                }
                val breathe = 1f + 0.05f * kotlin.math.sin(timeS * 0.7).toFloat()
                paint.shader = android.graphics.RadialGradient(
                    cx, cy, r * 3.2f * breathe,
                    intArrayOf(0x6BFFF3C4, 0x00FFF3C4),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                paint.alpha = 255
                canvas.drawCircle(cx, cy, r * 3.2f * breathe, paint)
                paint.shader = null
                // Disc: a feathered limb and large soft maria keep
                // it photographic; a hard edge and flat fill are
                // what made it look like an illustration.
                paint.shader = android.graphics.RadialGradient(
                    cx, cy, r,
                    intArrayOf(
                        0xFFFFFDF4.toInt(), 0xFFF5EFD8.toInt(),
                        0xFFE0D5B8.toInt(), 0x00E0D5B8,
                    ),
                    floatArrayOf(0f, 0.55f, 0.93f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                paint.alpha = 255
                canvas.drawCircle(cx, cy, r, paint)
                paint.shader = null
                // Maria: big, very soft dark patches (the moon's seas).
                val maria = arrayOf(
                    floatArrayOf(-0.28f, -0.30f, 0.52f, 0.16f),
                    floatArrayOf(0.30f, -0.05f, 0.44f, 0.13f),
                    floatArrayOf(-0.05f, 0.30f, 0.48f, 0.11f),
                    floatArrayOf(0.12f, 0.42f, 0.30f, 0.09f),
                    floatArrayOf(-0.48f, 0.08f, 0.30f, 0.10f),
                )
                for (m in maria) {
                    val mx = cx + m[0] * r
                    val my = cy + m[1] * r
                    val mr = m[2] * r
                    val ma = (m[3] * 255f).toInt()
                    paint.shader = android.graphics.RadialGradient(
                        mx, my, mr,
                        intArrayOf((ma shl 24) or 0x6E6250, 0x006E6250),
                        floatArrayOf(0f, 1f),
                        android.graphics.Shader.TileMode.CLAMP,
                    )
                    canvas.drawCircle(mx, my, mr, paint)
                }
                paint.shader = null
                // A soft highlight toward the upper left.
                paint.shader = android.graphics.RadialGradient(
                    cx - r * 0.38f, cy - r * 0.38f, r * 0.85f,
                    intArrayOf(0x2EFFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(cx, cy, r, paint)
                paint.shader = null
                // Craters: feathered radial spots, no hard edges.
                val craters = arrayOf(
                    floatArrayOf(-0.30f, -0.18f, 0.20f),
                    floatArrayOf(0.24f, 0.10f, 0.15f),
                    floatArrayOf(-0.05f, 0.34f, 0.12f),
                    floatArrayOf(0.38f, -0.30f, 0.10f),
                )
                for (cr in craters) {
                    val ccx = cx + cr[0] * r
                    val ccy = cy + cr[1] * r
                    val ccr = cr[2] * r
                    paint.shader = android.graphics.RadialGradient(
                        ccx, ccy, ccr,
                        intArrayOf(0x2E8A7A5A, 0x008A7A5A),
                        floatArrayOf(0f, 1f),
                        android.graphics.Shader.TileMode.CLAMP,
                    )
                    canvas.drawCircle(ccx, ccy, ccr, paint)
                }
                paint.shader = null
            }
            // Uyuni-style mirror: the home itself flipped into the
            // surface band, wobbling with the water phase.
            if (fMirror) {
                val y0 = h * fxBandY
                val s = snap
                if (s != null && !s.isRecycled) {
                    paint.style = Paint.Style.FILL
                    paint.shader = null
                    val stripH = (7f - 5f * fxMirrorSmooth) * dens
                    var yy = y0
                    val srcRect = android.graphics.Rect()
                    val dstRect = android.graphics.RectF()
                    while (yy < h) {
                        val yBot = min(yy + stripH, h)
                        val srcTop = (2f * y0 - yBot).toInt().coerceAtLeast(0)
                        val srcBot = (2f * y0 - yy).toInt().coerceAtLeast(0)
                        if (srcBot > srcTop) {
                            val prog = (yy - y0) / kotlin.math.max(1f, h - y0)
                            paint.alpha = (165f * (1f - prog) + 30f * prog).toInt()
                            val wob = kotlin.math.sin(
                                waterPhase * 1.3 + yy * 0.045,
                            ).toFloat() * (4.7f * (1f - fxMirrorSmooth) + 0.3f) * dens
                            srcRect.set(0, srcTop, s.width, srcBot)
                            dstRect.set(wob, yy, w + wob, yBot)
                            canvas.drawBitmap(s, srcRect, dstRect, paint)
                        }
                        yy += stripH
                    }
                    paint.alpha = 255
                    paint.shader = android.graphics.LinearGradient(
                        0f, y0, 0f, h,
                        intArrayOf(0x2E4078A0, 0x704078A0),
                        floatArrayOf(0f, 1f),
                        android.graphics.Shader.TileMode.CLAMP,
                    )
                    canvas.drawRect(0f, y0, w, h, paint)
                    paint.shader = null
                }
            }
            // Water surface band with animated wave rows.
            if (fWater) {
                val y0 = h * fxBandY
                paint.style = Paint.Style.FILL
                paint.shader = android.graphics.LinearGradient(
                    0f, y0, 0f, h,
                    intArrayOf(opA(0x474078A0, fxWaterOp), opA(0xC24078A0.toInt(), fxWaterOp), opA(0x704078A0, fxWaterOp)),
                    floatArrayOf(0f, 0.45f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                paint.alpha = 255
                canvas.drawRect(0f, y0, w, h, paint)
                paint.shader = null
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = kotlin.math.max(1f, 1.4f * dens)
                val rows = 4
                for (i in 0 until rows) {
                    val ry = y0 + (i + 1) * (h - y0) / (rows + 1)
                    val amp = (2f + i * 1.8f) * dens
                    paint.color = 0xFFCFE8F5.toInt()
                    paint.alpha = ((120 - i * 22) * fxWaterOp).toInt()
                    val path = android.graphics.Path()
                    var x = 0f
                    path.moveTo(0f, ry + kotlin.math.sin((waterPhase + i * 1.3f).toDouble()).toFloat() * amp)
                    while (x < w) {
                        x += 18f * dens
                        val yy = ry + kotlin.math.sin(
                            (waterPhase + i * 1.3f + x / (46f * dens)).toDouble(),
                        ).toFloat() * amp
                        path.lineTo(min(x, w), yy)
                    }
                    canvas.drawPath(path, paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = 0xFFCFE8F5.toInt()
                paint.alpha = (150f * fxWaterOp).toInt()
                canvas.drawRect(0f, y0, w, y0 + 1.2f * dens, paint)
            }
            // Ice band: pale fill, fog at its top, cracks and bubbles.
            if (fIce) {
                val y0 = h * fxBandY
                paint.style = Paint.Style.FILL
                paint.shader = android.graphics.LinearGradient(
                    0f, y0, 0f, h,
                    intArrayOf(opA(0xCCEAF6FB.toInt(), fxIceOp), opA(0x99B9D9EA.toInt(), fxIceOp)),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                paint.alpha = 255
                canvas.drawRect(0f, y0, w, h, paint)
                paint.shader = android.graphics.LinearGradient(
                    0f, y0, 0f, y0 + (h - y0) * 0.4f,
                    intArrayOf(opA(0x50FFFFFF, fxIceOp), 0x00FFFFFF),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, y0, w, y0 + (h - y0) * 0.4f, paint)
                paint.shader = null
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = kotlin.math.max(1f, 1.1f * dens)
                paint.color = 0xFFFFFFFF.toInt()
                paint.alpha = (90f * fxIceOp).toInt()
                for (pts in iceCracks) {
                    val path = android.graphics.Path()
                    path.moveTo(pts[0], pts[1])
                    var k = 2
                    while (k + 1 < pts.size) {
                        path.lineTo(pts[k], pts[k + 1])
                        k += 2
                    }
                    canvas.drawPath(path, paint)
                }
                paint.style = Paint.Style.FILL
                paint.alpha = (64f * fxIceOp).toInt()
                for (b in iceBubbles) {
                    canvas.drawCircle(b[0], b[1], b[2], paint)
                }
            }
            // Ripples (Python _draw_ripples: easeOutCubic circles,
            // alpha 210*(1-t), pen 3*(1-t)+1).
            if (ripples.isNotEmpty()) {
                paint.style = Paint.Style.STROKE
                paint.shader = null
                paint.color = fxRippleColor
                for (rp in ripples) {
                    val duration = 1.1f / kotlin.math.max(0.05f, rp.speed)
                    val t = (rp.age / duration).coerceIn(0f, 1f)
                    val e = 1f - (1f - t) * (1f - t) * (1f - t)
                    paint.alpha = (210f * (1f - t)).toInt()
                    paint.strokeWidth = kotlin.math.max(1f, (3f * (1f - t) + 1f) * dens * 0.7f)
                    canvas.drawCircle(rp.x, rp.y, rp.maxR * e, paint)
                }
            }
            // On-glass effects sit on the pane itself: drawn last.
            if (fGlassRain || fGlassSnow) drawGlass(canvas)
            paint.alpha = 255
        }
    }

    private inner class MediaCardView(context: android.content.Context) : View(context) {
        private val frameHandler = Handler(Looper.getMainLooper())
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val textPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
        private var effect = "ring_ripple"
        private val peaks = FloatArray(52)
        private val dispBands = FloatArray(52)
        private var frameIntervalMs = 16L
        private var flatSmooth = FloatArray(104)
        private var flatGate = 0f
        private var flatPrevEnergy = 0f
        private var packedRight = 0f
        private var electroSmooth = FloatArray(0)
        private var electroPrev = 0f
        private var electroBurst = 0f
        private var electroBurstVel = 0f

        /** One radial capsule (rounded bar pointing outward). */
        private fun capsule(
            canvas: Canvas, cx: Float, cy: Float, angle: Double,
            rIn: Float, len: Float, width: Float, color: Int,
        ) {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(Math.toDegrees(angle).toFloat())
            paint.style = Paint.Style.FILL
            paint.color = color
            val rect = android.graphics.RectF(rIn, -width / 2f, rIn + len, width / 2f)
            canvas.drawRoundRect(rect, width / 2f, width / 2f, paint)
            canvas.restore()
        }
        private var rotation = 0f
        private var rotSpeed = 0f
        private var lastFrameAt = 0L
        private var lastRippleAt = 0L
        private val ripples = mutableListOf<FloatArray>()
        private var looping = false
        private var discCx = 0f
        private var discCy = 0f
        private var discR = 0f
        private var prevRect: android.graphics.RectF? = null
        private var playRect: android.graphics.RectF? = null
        private var nextRect: android.graphics.RectF? = null
        private var seekRect: android.graphics.RectF? = null
        private var seekDragMs: Long? = null
        private var callbackController: android.media.session.MediaController? = null

        private val controllerCallback = object : android.media.session.MediaController.Callback() {
            override fun onPlaybackStateChanged(state: android.media.session.PlaybackState?) {
                pullMediaMetadata()
                ensureLoop()
                invalidate()
            }

            override fun onMetadataChanged(metadata: android.media.MediaMetadata?) {
                pullMediaMetadata()
                invalidate()
            }

            override fun onSessionDestroyed() {
                refreshMediaController()
                registerCallback()
                invalidate()
            }
        }
        private val sessionsListener =
            android.media.session.MediaSessionManager.OnActiveSessionsChangedListener {
                refreshMediaController()
                registerCallback()
                ensureLoop()
                invalidate()
            }

        private val frame = object : Runnable {
            override fun run() {
                val now = android.os.SystemClock.uptimeMillis()
                val dt = if (lastFrameAt == 0L) {
                    0.033f
                } else {
                    ((now - lastFrameAt) / 1000f).coerceIn(0f, 0.1f)
                }
                lastFrameAt = now
                val target = if (mediaPlaying) 36f else 0f
                rotSpeed += (target - rotSpeed) * kotlin.math.min(1f, dt * 3.2f)
                if (target == 0f && kotlin.math.abs(rotSpeed) < 0.02f) rotSpeed = 0f
                rotation = (rotation + rotSpeed * dt) % 360f
                // Display bands chase the captured bands every frame,
                // so higher frame rates read as smoother motion. Peak
                // caps follow the desktop rule (fall 1.15/s).
                for (b in 0 until 52) {
                    val targetBand = specBands[b]
                    val cur = dispBands[b]
                    val k = if (targetBand > cur) {
                        kotlin.math.min(1f, dt * 20f)
                    } else {
                        kotlin.math.min(1f, dt * 8f)
                    }
                    dispBands[b] = cur + (targetBand - cur) * k
                    peaks[b] = kotlin.math.max(dispBands[b], peaks[b] - 1.15f * dt)
                }
                // Self-heal: music is playing but no real FFT energy
                // has arrived for a while — the Visualizer instance
                // is likely a zombie (or failed to be created at
                // all); rebuild / create it (throttled).
                if (mediaPlaying && !specLive()) {
                    val nowMs2 = android.os.SystemClock.uptimeMillis()
                    if (specDeadSince == 0L) specDeadSince = nowMs2
                    if (nowMs2 - specDeadSince > 3000L &&
                        nowMs2 - specLastRecreateAt > 5000L
                    ) {
                        specDeadSince = 0L
                        specLastRecreateAt = nowMs2
                        if (visualizer != null) {
                            recreateVisualizer()
                        } else {
                            ensureVisualizer()
                        }
                    }
                } else if (specLive()) {
                    specDeadSince = 0L
                }
                val dispBass = (dispBands[0] + dispBands[1] + dispBands[2] + dispBands[3]) / 4f
                if (mediaPlaying && (effect == "ripple" || effect == "ring_ripple")) {
                    val interval = if (specLive()) {
                        (1150f * (1.15f - dispBass * 0.55f)).toLong()
                    } else {
                        1150L
                    }
                    if (now - lastRippleAt >= interval) {
                        lastRippleAt = now
                        val strength = if (specLive()) 0.45f + dispBass * 0.55f else 0.75f
                        ripples.add(
                            floatArrayOf(
                                now.toFloat(), strength,
                                kotlin.random.Random.nextFloat() * 6.2832f,
                            ),
                        )
                    }
                }
                ripples.removeAll { now - it[0] > 2200f }
                invalidate()
                val keepGoing = mediaPlaying || rotSpeed > 0.05f ||
                    ripples.isNotEmpty() || seekDragMs != null
                if (keepGoing) {
                    frameHandler.postDelayed(this, frameIntervalMs)
                } else {
                    looping = false
                    lastFrameAt = 0L
                }
            }
        }

        init {
            background = GradientDrawable().apply {
                val base = settingMediaBg()
                setColor((base and 0x00FFFFFF) or
                    ((settingMediaBgOp() * 255 / 100).coerceIn(0, 255) shl 24))
                cornerRadius = dp(24).toFloat()
            }
        }

        private fun ensureLoop() {
            if (!looping) {
                looping = true
                lastFrameAt = 0L
                frameHandler.post(frame)
            }
        }

        private fun registerCallback() {
            val c = mediaController
            if (callbackController == c) return
            try {
                callbackController?.unregisterCallback(controllerCallback)
            } catch (e: Exception) {
            }
            callbackController = c
            try {
                c?.registerCallback(controllerCallback)
            } catch (e: Exception) {
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            effect = settingMediaEffect()
            frameIntervalMs = (1000 / settingMediaFps()).toLong().coerceAtLeast(8L)
            mediaCardsAttached++
            refreshMediaController()
            registerCallback()
            val mgr = getSystemService(android.media.session.MediaSessionManager::class.java)
            try {
                mgr?.addOnActiveSessionsChangedListener(
                    sessionsListener,
                    android.content.ComponentName(this@MainActivity, BadgeListenerService::class.java),
                )
            } catch (e: Exception) {
            }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                val prefs = getSharedPreferences("usage", MODE_PRIVATE)
                if (!prefs.getBoolean("media_perm_asked", false)) {
                    prefs.edit().putBoolean("media_perm_asked", true).apply()
                    post {
                        requestPermissions(
                            arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MEDIA_AUDIO,
                        )
                    }
                }
            }
            ensureVisualizer()
            ensureLoop()
        }

        override fun onDetachedFromWindow() {
            frameHandler.removeCallbacks(frame)
            looping = false
            try {
                callbackController?.unregisterCallback(controllerCallback)
            } catch (e: Exception) {
            }
            callbackController = null
            val mgr = getSystemService(android.media.session.MediaSessionManager::class.java)
            try {
                mgr?.removeOnActiveSessionsChangedListener(sessionsListener)
            } catch (e: Exception) {
            }
            mediaCardsAttached--
            releaseVisualizerIfUnused()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = dp(12).toFloat()
            val wide = w > h * 1.25f
            val hasSession = mediaController != null
            prevRect = null
            playRect = null
            nextRect = null
            seekRect = null
            if (effect.startsWith("viz_")) {
                // Visualizer family: the whole card is the visualizer
                // (the desktop styles), with a compact info overlay.
                drawViz(canvas, w, h, pad)
                drawVizOverlay(canvas, w, h, pad, hasSession)
                return
            }
            if (wide) {
                discR = h / 2f - pad
                discCx = pad + discR
                discCy = h / 2f
            } else {
                val infoH = if (h > dp(230)) dp(150).toFloat() else 0f
                discR = kotlin.math.min(w - pad * 2, h - infoH - pad * 2) / 2f
                discCx = w / 2f
                discCy = pad + discR
            }
            if (effect == "halo") drawHalo(canvas)
            if (effect == "ripple" || effect == "ring_ripple") drawRipples(canvas)
            drawDisc(canvas)
            if (effect == "ring" || effect == "ring_ripple") drawSpectrumRing(canvas)
            if (effect == "bars" || effect == "bars_rainbow") drawBars(canvas)
            if (wide) {
                drawWideInfo(canvas, w, h, pad, hasSession)
            } else if (h > dp(230)) {
                drawTallInfo(canvas, w, h, pad, hasSession)
            } else if (!mediaPlaying && hasSession) {
                drawPausedBadge(canvas)
            }
        }

        private fun rainbowColor(t: Double, alpha: Int): Int {
            val hue = (((t % 1.0) + 1.0) % 1.0 * 360.0).toFloat()
            return Color.HSVToColor(alpha.coerceIn(0, 255), floatArrayOf(hue, 0.72f, 1f))
        }

        /** Width the bar-family styles may use: when a cover is
         *  shown, a fixed square on the right is reserved for it
         *  and the bars live in what remains. */
        private fun barAreaWidth(w: Float, h: Float): Float {
            if (mediaArt == null) return w
            // Cover square (0.48h) + its left pad (12dp) + a hair
            // (1.5px) of breathing room: bars run right up to it.
            val reserved = h * 0.48f + dp(12) + 1.5f
            return kotlin.math.max(w * 0.35f, w - reserved)
        }

        private fun drawViz(canvas: Canvas, w: Float, h: Float, pad: Float) {
            val now = android.os.SystemClock.uptimeMillis() / 1000.0
            when (effect) {
                "viz_classic" -> drawVizClassic(canvas, w, h)
                "viz_rainbow" -> drawVizRainbow(canvas, w, h, now)
                "viz_cyber" -> drawVizCyber(canvas, w, h, now)
                "viz_aurora" -> drawVizAurora(canvas, w, h, now)
                "viz_ellipse" -> drawVizEllipse(canvas, w, h)
                "viz_wave" -> drawVizWave(canvas, w, h, now)
                "viz_minimal" -> drawVizMinimal(canvas, w, h)
                "viz_space" -> drawVizSpace(canvas, w, h, now)
                "viz_flat" -> drawVizFlat(canvas, w, h)
                "viz_hud" -> drawVizHud(canvas, w, h, now)
                "viz_glowbeat" -> drawVizGlowBeat(canvas, w, h, now)
                "viz_cosmic" -> drawVizCosmic(canvas, w, h, now)
                "viz_beatwall" -> drawVizBeatWall(canvas, w, h)
                "viz_enigmatic" -> drawVizEnigmatic(canvas, w, h)
                "viz_luminance" -> drawVizLuminance(canvas, w, h)
                "viz_spotlight" -> drawVizSpotlight(canvas, w, h, now)
                "viz_hologram" -> drawVizHologram(canvas, w, h)
                "viz_reactive" -> drawVizReactive(canvas, w, h, now)
                "viz_electro" -> drawVizElectro(canvas, w, h)
                "viz_minbeat" -> drawVizMinBeat(canvas, w, h)
                "viz_roundbase" -> drawVizRoundBase(canvas, w, h)
            }
        }

        /** The album art as a filled circle (or a note fallback). */
        private fun drawCoverArt(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val art = mediaArt
            if (art != null) {
                canvas.save()
                val clip = android.graphics.Path().apply {
                    addCircle(cx, cy, r, android.graphics.Path.Direction.CW)
                }
                canvas.clipPath(clip)
                val scale = kotlin.math.max(2f * r / art.width, 2f * r / art.height)
                val dw = art.width * scale
                val dh = art.height * scale
                canvas.drawBitmap(
                    art, null,
                    android.graphics.RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f),
                    bitmapPaint,
                )
                canvas.restore()
            } else {
                paint.style = Paint.Style.FILL
                paint.color = 0xFF3A3A3E.toInt()
                canvas.drawCircle(cx, cy, r, paint)
                textPaint.color = Color.WHITE
                textPaint.textSize = r * 0.9f
                textPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("♪", cx, cy + r * 0.32f, textPaint)
                textPaint.textAlign = Paint.Align.LEFT
            }
        }

        /** Desktop "minimal": thin accent bars centered vertically. */
        private fun drawVizMinimal(canvas: Canvas, w: Float, h: Float) {
            val n = 52
            val slot = barAreaWidth(w, h) / n
            val barW = slot * 0.44f
            val cy = h * 0.54f
            val accent = settingMediaAccent()
            paint.style = Paint.Style.FILL
            paint.color = (accent and 0x00FFFFFF) or (195 shl 24)
            var j = 0
            for (i in 0 until n) {
                val v = dispBands[i]
                if (v < 0.015f) continue
                val bh = h * (0.025f + v * 0.46f)
                val x = j * slot + slot * 0.28f
                j++
                val rect = android.graphics.RectF(x, cy - bh / 2, x + barW, cy + bh / 2)
                canvas.drawRoundRect(rect, dp(2).toFloat(), dp(2).toFloat(), paint)
            }
            paint.color = (accent and 0x00FFFFFF) or (70 shl 24)
            for (s in j until n) {
                val sx = s * slot + slot * 0.28f
                val srect = android.graphics.RectF(
                    sx, cy - h * 0.0125f, sx + barW, cy + h * 0.0125f,
                )
                canvas.drawRoundRect(srect, dp(2).toFloat(), dp(2).toFloat(), paint)
            }
        }

        /** Desktop "space": a drifting starfield with thin centered
         *  white bars. */
        private fun drawVizSpace(canvas: Canvas, w: Float, h: Float, now: Double) {
            val cy = h * 0.54f
            paint.style = Paint.Style.FILL
            val wi = kotlin.math.max(1, w.toInt())
            val hi = kotlin.math.max(1, h.toInt())
            for (i in 0 until 54) {
                val x = ((i * 73 + (now * 20).toInt()) % wi).toFloat()
                val y = ((i * 41 + (now * 8).toInt()) % hi).toFloat()
                paint.color = (0x0096B4FF) or ((34 + (i % 4) * 14) shl 24)
                canvas.drawCircle(x, y, dp(1).toFloat(), paint)
            }
            val n = 52
            val slot = barAreaWidth(w, h) / n
            var j = 0
            for (i in 0 until n) {
                val v = dispBands[i]
                if (v < 0.015f) continue
                val bh = h * (0.03f + v * 0.34f)
                paint.color = 0x00FFFFFF or ((145 + (v * 80).toInt()).coerceIn(0, 255) shl 24)
                val x = j * slot + slot * 0.5f
                j++
                val rect = android.graphics.RectF(x - dp(1), cy - bh, x + dp(1), cy + bh)
                canvas.drawRoundRect(rect, dp(1).toFloat(), dp(1).toFloat(), paint)
            }
            for (s in j until n) {
                val sx = s * slot + slot * 0.5f
                paint.color = 0x00FFFFFF or (55 shl 24)
                val srect = android.graphics.RectF(sx - dp(1), cy - h * 0.03f, sx + dp(1), cy + h * 0.03f)
                canvas.drawRoundRect(srect, dp(1).toFloat(), dp(1).toFloat(), paint)
            }
        }

        /** Desktop "flat_spectrum": the cover as a side-view disc
         *  (squashed), rim capsules, and an outer wavy ring driven by
         *  focused, mirrored mid bands behind an energy gate. */
        private fun drawVizFlat(canvas: Canvas, w: Float, h: Float) {
            val cx = w / 2f
            val cy = h * 0.56f
            val shortS = kotlin.math.min(w, h)
            val maxR = shortS * 0.46f
            val accent = settingMediaAccent()
            val n = 52
            val s104 = 104
            val half = s104 / 2
            val bass = (dispBands[0] + dispBands[1] + dispBands[2] + dispBands[3]) / 4f
            val focused = FloatArray(s104)
            for (s in 0 until half) {
                val pos = s / (half - 1).toDouble()
                val src = (n * 0.18 + pos * (n * 0.64 - n * 0.18)).toInt().coerceIn(0, n - 1)
                val cw = 1.0 - kotlin.math.min(1.0, kotlin.math.abs(pos - 0.45) / 0.45)
                val fv = ((dispBands[src] - bass * 0.18f) * (0.36 + cw * 0.64) * 1.58).toFloat()
                focused[s] = fv.coerceIn(0f, 1f)
                focused[s104 - 1 - s] = focused[s]
            }
            var fPeak = 0f
            var fSum = 0f
            for (v in focused) {
                if (v > fPeak) fPeak = v
                fSum += v
            }
            val energy = fPeak * 0.68f + (fSum / s104) * 0.32f
            var target = kotlin.math.max(
                ((energy - 0.08f) / 0.57f).coerceIn(0f, 1f),
                ((energy - flatPrevEnergy) / 0.18f).coerceIn(0f, 1f) * 0.80f,
            )
            if (target < 0.055f) target = 0f
            flatGate = if (target >= flatGate) {
                flatGate * 0.54f + target * 0.46f
            } else {
                flatGate * 0.88f + target * 0.12f
            }
            if (flatGate < 0.035f) flatGate = 0f
            flatPrevEnergy = energy
            val sm = FloatArray(s104)
            for (s in 0 until s104) {
                val cur = focused[s] * flatGate
                sm[s] = if (cur >= flatSmooth[s]) {
                    flatSmooth[s] * 0.70f + cur * 0.30f
                } else {
                    flatSmooth[s] * 0.90f + cur * 0.10f
                }
            }
            flatSmooth = sm
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(0.5f)
            canvas.scale(1f, 0.47f)
            canvas.translate(-cx, -cy)
            drawCoverArt(canvas, cx, cy, maxR * 0.62f)
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            for (i in 0 until n) {
                val v = dispBands[i]
                val a = i / n.toDouble() * 2.0 * Math.PI - Math.PI / 2.0
                val r0 = maxR * 0.62f
                val len = shortS * (0.02f + v * 0.10f)
                paint.strokeWidth = kotlin.math.max(
                    dp(2).toFloat(),
                    (2f + v * 3f) * resources.displayMetrics.density * 0.7f,
                )
                paint.color = (accent and 0x00FFFFFF) or
                    ((160 + (v * 60).toInt()).coerceIn(0, 255) shl 24)
                canvas.drawLine(
                    cx + (kotlin.math.cos(a) * r0).toFloat(),
                    cy + (kotlin.math.sin(a) * r0).toFloat(),
                    cx + (kotlin.math.cos(a) * (r0 + len)).toFloat(),
                    cy + (kotlin.math.sin(a) * (r0 + len)).toFloat(),
                    paint,
                )
            }
            for (pass in 0 until 2) {
                val path = android.graphics.Path()
                for (s in 0..s104) {
                    val idx = s % s104
                    val blurred = sm[(idx + s104 - 2) % s104] * 0.10f +
                        sm[(idx + s104 - 1) % s104] * 0.20f + sm[idx] * 0.40f +
                        sm[(idx + 1) % s104] * 0.20f + sm[(idx + 2) % s104] * 0.10f
                    val r = kotlin.math.max(maxR * 0.54f, maxR * (0.70f + blurred * 0.22f)) -
                        pass * dp(2)
                    val a = idx / s104.toDouble() * 2.0 * Math.PI - Math.PI / 2.0
                    val px = cx + (kotlin.math.cos(a) * r).toFloat()
                    val py = cy + (kotlin.math.sin(a) * r).toFloat()
                    if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = (if (pass == 0) 1.5f else 1.0f) *
                    resources.displayMetrics.density * 0.7f
                paint.color = if (pass == 0) {
                    (accent and 0x00FFFFFF) or (200 shl 24)
                } else {
                    0x5AFFFFFF
                }
                canvas.drawPath(path, paint)
            }
            paint.strokeCap = Paint.Cap.BUTT
            canvas.restore()
        }

        /** Desktop "hud_equalizer": rotating frosted arcs, dashed
         *  inner rings, and 112 accent ticks on an ellipse. */
        private fun drawVizHud(canvas: Canvas, w: Float, h: Float, now: Double) {
            val cx = w / 2f
            val cy = h * 0.56f
            val shortS = kotlin.math.min(w, h)
            val rx = w * 0.44f
            val ry = h * 0.40f
            val accent = settingMediaAccent()
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = kotlin.math.max(dp(3).toFloat(), h * 0.085f)
            paint.color = 0x78AEE6FF.toInt()
            val gapPhase = (now * 7.0) % 360.0
            for (seg in 0 until 4) {
                val a0 = Math.toRadians(seg * 90.0 + gapPhase)
                val sweep = Math.toRadians(68.0)
                val path = android.graphics.Path()
                for (s in 0..16) {
                    val a = a0 + sweep * s / 16.0
                    val px = cx + (kotlin.math.cos(a) * rx * 0.86f).toFloat()
                    val py = cy + (kotlin.math.sin(a) * ry * 0.86f).toFloat()
                    if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                canvas.drawPath(path, paint)
            }
            val ringCols = intArrayOf(0x9650FFE6.toInt(), 0x8278FF96.toInt(), 0x82BE78FF.toInt())
            for (k in 0 until 3) {
                paint.color = ringCols[k]
                paint.strokeWidth = 1.4f * resources.displayMetrics.density * 0.7f
                val dir = if (k % 2 == 1) -1f else 1f
                paint.pathEffect = android.graphics.DashPathEffect(
                    floatArrayOf(10f, 6f), (now * 20.0 * dir * (k + 1)).toFloat(),
                )
                val fx = rx * (0.72f - k * 0.13f)
                val fy = ry * (0.72f - k * 0.13f)
                canvas.drawOval(
                    android.graphics.RectF(cx - fx, cy - fy, cx + fx, cy + fy), paint,
                )
            }
            paint.pathEffect = null
            paint.strokeWidth = kotlin.math.max(
                dp(1).toFloat(), 1.8f * resources.displayMetrics.density * 0.7f,
            )
            paint.color = accent
            val n = 52
            for (i in 0 until 112) {
                val v = dispBands[i * n / 112]
                val a = i / 112.0 * 2.0 * Math.PI - Math.PI / 2.0
                val len = shortS * (0.02f + v * 0.11f)
                val x0 = cx + (kotlin.math.cos(a) * rx).toFloat()
                val y0 = cy + (kotlin.math.sin(a) * ry).toFloat()
                val x1 = cx + (kotlin.math.cos(a) * (rx + len)).toFloat()
                val y1 = cy + (kotlin.math.sin(a) *
                    (ry + len * (ry / kotlin.math.max(1f, rx)))).toFloat()
                canvas.drawLine(x0, y0, x1, y1, paint)
            }
            paint.strokeCap = Paint.Cap.BUTT
            paint.style = Paint.Style.FILL
            paint.color = 0xB4FFFFFF.toInt()
            for (d in -2..2) {
                canvas.drawCircle(cx + d * dp(9), cy, dp(2).toFloat(), paint)
            }
        }

        /** Desktop "glow_beat_music": cover art, a golden-angle
         *  spiral of particles, and white capsules around the art. */
        private fun drawVizGlowBeat(canvas: Canvas, w: Float, h: Float, now: Double) {
            val cx = w / 2f
            val cy = h * 0.56f
            val shortS = kotlin.math.min(w, h)
            val maxR = shortS * 0.46f
            val coverR = maxR * 0.46f
            drawCoverArt(canvas, cx, cy, coverR)
            paint.style = Paint.Style.FILL
            for (k in 0 until 60) {
                val ph = (k * 0.618 + now * 0.9) % 1.0
                val a = k * 2.399 + now * 0.3
                val rr = maxR * 0.08f + (ph * maxR * 0.55).toFloat()
                val alpha = ((1.0 - ph) * 140).toInt().coerceIn(0, 255)
                paint.color = (alpha shl 24) or 0x00FFFFFF
                val rad = (1.1 + ph * 1.4).toFloat() * resources.displayMetrics.density * 0.7f
                canvas.drawCircle(
                    cx + (kotlin.math.cos(a) * rr).toFloat(),
                    cy + (kotlin.math.sin(a) * rr).toFloat(),
                    rad, paint,
                )
            }
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            val n = 52
            for (i in 0 until n) {
                val v = dispBands[i]
                val a = i / n.toDouble() * 2.0 * Math.PI - Math.PI / 2.0
                val len = shortS * (0.04f + v * 0.23f)
                paint.strokeWidth = kotlin.math.max(
                    dp(2).toFloat(),
                    (2.5f + v * 5f) * resources.displayMetrics.density * 0.7f,
                )
                paint.color = 0x00FFFFFF or ((82 + (v * 120).toInt()).coerceIn(0, 255) shl 24)
                canvas.drawLine(
                    cx + (kotlin.math.cos(a) * coverR).toFloat(),
                    cy + (kotlin.math.sin(a) * coverR).toFloat(),
                    cx + (kotlin.math.cos(a) * (coverR + len)).toFloat(),
                    cy + (kotlin.math.sin(a) * (coverR + len)).toFloat(),
                    paint,
                )
                paint.style = Paint.Style.FILL
                paint.color = 0x00FFFFFF or ((70 + (v * 80).toInt()).coerceIn(0, 255) shl 24)
                canvas.drawCircle(
                    cx + (kotlin.math.cos(a) * (coverR - dp(5))).toFloat(),
                    cy + (kotlin.math.sin(a) * (coverR - dp(5))).toFloat(),
                    dp(2).toFloat(), paint,
                )
                paint.style = Paint.Style.STROKE
            }
            paint.strokeCap = Paint.Cap.BUTT
        }

        /** Desktop "cosmic_fusion": a halo, the cover, a sweep of
         *  thin rainbow bars, and 7 thick solid rainbow bars. */
        private fun drawVizCosmic(canvas: Canvas, w: Float, h: Float, now: Double) {
            val cx = w / 2f
            val cy = h * 0.56f
            val shortS = kotlin.math.min(w, h)
            val maxR = shortS * 0.46f
            val accent = settingMediaAccent()
            val avg = dispBands.average().toFloat()
            val bass = (dispBands[0] + dispBands[1] + dispBands[2] + dispBands[3]) / 4f
            paint.style = Paint.Style.FILL
            paint.shader = android.graphics.RadialGradient(
                cx, cy, maxR * 1.10f,
                intArrayOf(
                    0x1AFFFFFF,
                    (accent and 0x00FFFFFF) or ((20 + (avg * 22).toInt()).coerceIn(0, 255) shl 24),
                    0x009640FF or ((10 + (bass * 16).toInt()).coerceIn(0, 255) shl 24),
                    0x00000000,
                ),
                floatArrayOf(0f, 0.35f, 0.74f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, maxR * 1.10f, paint)
            paint.shader = null
            val coverR = shortS * 0.245f
            drawCoverArt(canvas, cx, cy, coverR)
            val ringInner = coverR + kotlin.math.max(dp(4).toFloat(), shortS * 0.026f)
            val maxBarLen = kotlin.math.max(dp(8).toFloat(), maxR * 1.08f - ringInner)
            val thinCount = 48
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            for (j in 0 until thinCount) {
                val t = j / (thinCount - 1).toDouble()
                val a = Math.toRadians(225.0 + 230.0 * t)
                val v = dispBands[(t * 51).toInt().coerceIn(0, 51)]
                val len = maxBarLen * (0.08f + v * 0.85f)
                paint.strokeWidth = kotlin.math.max(dp(1).toFloat(), shortS * 0.0105f)
                paint.color = rainbowColor(now * 0.085 + t * 0.6, 217)
                canvas.drawLine(
                    cx + (kotlin.math.cos(a) * ringInner).toFloat(),
                    cy + (kotlin.math.sin(a) * ringInner).toFloat(),
                    cx + (kotlin.math.cos(a) * (ringInner + len)).toFloat(),
                    cy + (kotlin.math.sin(a) * (ringInner + len)).toFloat(),
                    paint,
                )
            }
            val thickW = kotlin.math.max(dp(7).toFloat(), shortS * 0.055f)
            val stepDeg = (thickW + dp(14)) / ringInner * 180.0 / Math.PI
            val clusterStart = (45.0 + 90.0 + 22.0) - stepDeg * 3.0
            for (j2 in 0 until 7) {
                val t = j2 / 6.0
                val a = Math.toRadians(clusterStart + stepDeg * j2)
                val v = dispBands[(t * 51).toInt().coerceIn(0, 51)]
                val len = maxBarLen * (0.10f + v * 0.90f)
                paint.strokeWidth = thickW
                paint.color = rainbowColor(t * 0.83, 217)
                canvas.drawLine(
                    cx + (kotlin.math.cos(a) * ringInner).toFloat(),
                    cy + (kotlin.math.sin(a) * ringInner).toFloat(),
                    cx + (kotlin.math.cos(a) * (ringInner + len)).toFloat(),
                    cy + (kotlin.math.sin(a) * (ringInner + len)).toFloat(),
                    paint,
                )
            }
            paint.strokeCap = Paint.Cap.BUTT
        }

        /** Desktop "classic": full-height bars in the accent color
         *  (white-tipped gradient) with peak caps. */
        private fun drawVizClassic(canvas: Canvas, w: Float, h: Float) {
            val baseY = h - dp(10)
            val topY = dp(46).toFloat()
            val maxH = baseY - topY
            val n = 52
            val slot = barAreaWidth(w, h) / n
            val barW = slot * 0.70f
            val accent = settingMediaAccent()
            paint.style = Paint.Style.FILL
            paint.shader = android.graphics.LinearGradient(
                0f, topY, 0f, baseY,
                intArrayOf(0x6EFFFFFF, accent, (accent and 0x00FFFFFF) or (0xA6 shl 24)),
                floatArrayOf(0f, 0.35f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            // Sounding bars pack to the left (peak caps follow);
            // the slots left over on the right get spacer stubs.
            val px = IntArray(n) { -1 }
            var j = 0
            for (i in 0 until n) {
                val v = dispBands[i]
                if (v < 0.015f && peaks[i] <= 0.02f) continue
                px[i] = j
                j++
                if (v < 0.015f) continue
                val bh = kotlin.math.max(dp(2).toFloat(), maxH * v)
                val x = px[i] * slot + (slot - barW) / 2f
                val rect = android.graphics.RectF(x, baseY - bh, x + barW, baseY)
                canvas.drawRoundRect(rect, dp(2).toFloat(), dp(2).toFloat(), paint)
            }
            paint.shader = null
            paint.color = accent
            for (i in 0 until n) {
                val pk = peaks[i]
                if (pk <= 0.02f || px[i] < 0) continue
                val x = px[i] * slot + (slot - barW) / 2f
                val py = baseY - kotlin.math.max(dp(2).toFloat(), maxH * pk) - dp(4)
                canvas.drawRect(x - dp(1), py, x + barW + dp(1), py + dp(2).toFloat(), paint)
            }
            paint.color = (accent and 0x00FFFFFF) or (70 shl 24)
            for (s in j until n) {
                val x = s * slot + (slot - barW) / 2f
                val rect = android.graphics.RectF(x, baseY - dp(3), x + barW, baseY)
                canvas.drawRoundRect(rect, dp(2).toFloat(), dp(2).toFloat(), paint)
            }
        }

        /** Desktop "rainbow": center-anchored bars whose heights mix
         *  the low/mid/high bands, rainbow-scrolled, with a reflection. */
        private fun drawVizRainbow(canvas: Canvas, w: Float, h: Float, now: Double) {
            val n = 52
            val cy = h * 0.54f
            val avg = dispBands.average().toFloat()
            val tones = FloatArray(n)
            var count = 0
            for (i in 0 until n) {
                val t = i / (n - 1).toDouble()
                fun clampIdx(f: Double): Int = (f * (n - 1)).toInt().coerceIn(0, n - 1)
                val lowV = dispBands[clampIdx(0.05 + 0.11 * t)]
                val midV = dispBands[clampIdx(0.42 + 0.18 * t)]
                val highV = dispBands[clampIdx(0.74 + 0.10 * (1.0 - kotlin.math.abs(t - 0.5) * 2.0))]
                val lw = Math.pow(1.0 - t, 8.55)
                val mw = Math.pow(t, 0.85)
                val hw = Math.pow(
                    kotlin.math.max(0.0, 1.0 - kotlin.math.abs(t - 0.5) * 2.0), 1.80,
                ) * 1.65
                val tone = ((lowV * lw + midV * mw + highV * hw +
                    dispBands[i] * 0.012 + avg * 0.0008) /
                    (lw + mw + hw + 0.012 + 0.0008)).toFloat().coerceIn(0f, 1f)
                tones[i] = tone
                if (tone >= 0.015f) count++
            }
            val slot = barAreaWidth(w, h) / n
            val barW = slot * 0.38f
            paint.style = Paint.Style.FILL
            // Owner's fix for the sideways shimmer: mirror the tone
            // row and drop the rightmost slots entirely.
            val keep = n - 8
            var j = 0
            for (i in 0 until keep) {
                val srcI = n - 1 - i
                val t = srcI / (n - 1).toDouble()
                val tone = tones[srcI]
                if (tone < 0.015f) continue
                val bh = h * (0.030f + tone * 0.340f)
                val x = j * slot + slot * 0.31f
                j++
                paint.color = rainbowColor(t + now * 0.050, 230)
                val rect = android.graphics.RectF(x, cy - bh, x + barW, cy)
                canvas.drawRoundRect(rect, dp(2).toFloat(), dp(2).toFloat(), paint)
                paint.color = rainbowColor(t + now * 0.050, (14 + tone * 22).toInt())
                val ref = android.graphics.RectF(x, cy + dp(2), x + barW, cy + dp(2) + bh * 0.12f)
                canvas.drawRoundRect(ref, dp(2).toFloat(), dp(2).toFloat(), paint)
            }
            for (s in j until keep) {
                val sx = s * slot + slot * 0.31f
                paint.color = rainbowColor(
                    (n - 1 - s) / (n - 1).toDouble() + now * 0.050, 60,
                )
                val srect = android.graphics.RectF(sx, cy - h * 0.030f, sx + barW, cy)
                canvas.drawRoundRect(srect, dp(2).toFloat(), dp(2).toFloat(), paint)
            }
        }

        /** Desktop "cyber": bars hanging from a line at 30% height in
         *  cycling rainbow colors, with dots falling from their ends. */
        private fun drawVizCyber(canvas: Canvas, w: Float, h: Float, now: Double) {
            val n = 52
            val slot = barAreaWidth(w, h) / n
            val barW = slot * 0.5f
            val baseY = h * 0.30f
            val lens = FloatArray(n)
            val packedX = FloatArray(n) { -1f }
            paint.style = Paint.Style.FILL
            var cyberJ = 0
            for (i in 0 until n) {
                val v = dispBands[i]
                val len = h * (0.04f + v * 0.50f)
                lens[i] = len
                if (v < 0.015f) continue
                packedX[i] = cyberJ * slot + slot / 2f
                paint.color = rainbowColor(
                    i / n.toDouble() * 0.85 + now * 0.035, (150 + v * 80).toInt(),
                )
                val x = cyberJ * slot + (slot - barW) / 2f
                cyberJ++
                val rect = android.graphics.RectF(x, baseY, x + barW, baseY + len)
                canvas.drawRoundRect(rect, dp(2).toFloat(), dp(2).toFloat(), paint)
            }
            for (s in cyberJ until n) {
                val sx = s * slot + (slot - barW) / 2f
                paint.color = rainbowColor(
                    s / n.toDouble() * 0.85 + now * 0.035, 70,
                )
                val srect = android.graphics.RectF(sx, baseY, sx + barW, baseY + h * 0.04f)
                canvas.drawRoundRect(srect, dp(2).toFloat(), dp(2).toFloat(), paint)
            }
            for (k in 0 until 36) {
                val i = (k * n / 36.0).toInt()
                val x = packedX[i]
                if (x < 0f) continue
                val age = (now * 0.65 + i * 0.021) % 1.0
                val y = baseY + lens[i] + (age * h * 0.30).toFloat()
                paint.color = rainbowColor(
                    i / n.toDouble() * 0.85 + now * 0.035, ((1.0 - age) * 190).toInt(),
                )
                canvas.drawCircle(x, y, dp(2).toFloat(), paint)
            }
        }

        /** Desktop "aurora": two gradient curtains whose lower edge
         *  is modulated by (band - average), plus a faint spectrum. */
        private fun drawVizAurora(canvas: Canvas, w: Float, h: Float, now: Double) {
            val cols = 56
            val avg = dispBands.average().toFloat()
            for (layer in 1 downTo 0) {
                val phase = layer * 1.7
                val alphaScale = if (layer == 0) 0.42f else 0.20f
                val path = android.graphics.Path()
                val topBase = h * 0.105f
                path.moveTo(
                    0f,
                    topBase + (kotlin.math.sin(now * 0.8 + phase) * h * 0.018).toFloat(),
                )
                for (j in 1..cols) {
                    val x = w * j / cols
                    path.lineTo(
                        x,
                        topBase + (kotlin.math.sin(j * 0.35 + now * 0.8 + phase) * h * 0.018).toFloat(),
                    )
                }
                for (j in cols downTo 0) {
                    val x = w * j / cols
                    val v = dispBands[(j.toDouble() / cols * 51).toInt().coerceIn(0, 51)]
                    val y = h * 0.825f +
                        (kotlin.math.sin(j * 0.30 - now * 1.1 + phase) * h * 0.03).toFloat() +
                        (v - avg) * h * 0.38f
                    path.lineTo(x, y)
                }
                path.close()
                fun ac(color: Int, a: Float): Int =
                    ((255f * a * alphaScale).toInt().coerceIn(0, 255) shl 24) or
                        (color and 0x00FFFFFF)
                paint.style = Paint.Style.FILL
                paint.shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        ac(0xFF50FFAA.toInt(), 1.0f), ac(0xFF3CE6DC.toInt(), 0.95f),
                        ac(0xFF508CFF.toInt(), 0.9f), ac(0xFFAA5AFF.toInt(), 0.85f),
                    ),
                    floatArrayOf(0f, 0.35f, 0.65f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawPath(path, paint)
                paint.shader = null
            }
            val n = 52
            val slot = w / n
            val cy = h / 2f
            paint.style = Paint.Style.FILL
            var j = 0
            for (i in 0 until n) {
                if (dispBands[i] < 0.015f) continue
                val bh = h * (0.025f + dispBands[i] * 0.30f)
                paint.color = rainbowColor(i / n.toDouble(), 90)
                val x = j * slot + slot * 0.42f
                j++
                val rect = android.graphics.RectF(x, cy - bh / 2, x + dp(2).toFloat(), cy + bh / 2)
                canvas.drawRoundRect(rect, dp(1).toFloat(), dp(1).toFloat(), paint)
            }
            for (s in j until n) {
                val sbh = h * 0.025f
                paint.color = rainbowColor(s / n.toDouble(), 45)
                val sx = s * slot + slot * 0.42f
                val srect = android.graphics.RectF(sx, cy - sbh / 2, sx + dp(2).toFloat(), cy + sbh / 2)
                canvas.drawRoundRect(srect, dp(1).toFloat(), dp(1).toFloat(), paint)
            }
        }

        /** Desktop "ellipse": capsules arranged on an ellipse. */
        private fun drawVizEllipse(canvas: Canvas, w: Float, h: Float) {
            val cx = w / 2f
            val cy = h * 0.56f
            val rxPx = w * 0.42f
            val ryPx = h * 0.30f
            val shortS = kotlin.math.min(w, h)
            val accent = settingMediaAccent()
            paint.style = Paint.Style.FILL
            val n = 52
            for (i in 0 until n) {
                val v = dispBands[i]
                val a = i / n.toDouble() * 2.0 * Math.PI - Math.PI / 2.0
                canvas.save()
                canvas.translate(
                    cx + (kotlin.math.cos(a) * rxPx).toFloat(),
                    cy + (kotlin.math.sin(a) * ryPx).toFloat(),
                )
                canvas.rotate(Math.toDegrees(a).toFloat())
                paint.color = (accent and 0x00FFFFFF) or
                    ((130 + (v * 110).toInt()).coerceIn(0, 255) shl 24)
                val len = shortS * (0.035f + v * 0.16f)
                val thick = dp(2) + v * dp(4)
                val rect = android.graphics.RectF(0f, -thick / 2, len, thick / 2)
                canvas.drawRoundRect(rect, dp(2).toFloat(), dp(2).toFloat(), paint)
                canvas.restore()
            }
        }

        /** Desktop "neon_soundwave": faint rings and rotating
         *  capsules around the (static) cover art. */
        private fun drawVizWave(canvas: Canvas, w: Float, h: Float, now: Double) {
            val cx = w / 2f
            val cy = h * 0.56f
            val shortS = kotlin.math.min(w, h)
            val maxR = shortS * 0.46f
            val accent = settingMediaAccent()
            paint.style = Paint.Style.STROKE
            for (k in 0 until 3) {
                val rr = maxR * (0.26f + k * 0.15f)
                paint.strokeWidth = (2f - k * 0.25f) * resources.displayMetrics.density * 0.6f
                paint.color = (accent and 0x00FFFFFF) or (68 shl 24)
                canvas.drawCircle(cx, cy, rr, paint)
            }
            val art = mediaArt
            val lr = maxR * 0.53f
            if (art != null) {
                canvas.save()
                val clip = android.graphics.Path().apply {
                    addCircle(cx, cy, lr, android.graphics.Path.Direction.CW)
                }
                canvas.clipPath(clip)
                val scale = kotlin.math.max(2f * lr / art.width, 2f * lr / art.height)
                val dw = art.width * scale
                val dh = art.height * scale
                canvas.drawBitmap(
                    art, null,
                    android.graphics.RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f),
                    bitmapPaint,
                )
                canvas.restore()
            } else {
                paint.style = Paint.Style.FILL
                paint.color = 0xFF3A3A3E.toInt()
                canvas.drawCircle(cx, cy, lr, paint)
                textPaint.color = Color.WHITE
                textPaint.textSize = lr * 0.9f
                textPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("♪", cx, cy + lr * 0.32f, textPaint)
            }
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            val n = 52
            for (i in 0 until n) {
                val v = dispBands[i]
                val a = i / n.toDouble() * 2.0 * Math.PI - Math.PI / 2.0 + now * 0.38
                val r0 = maxR * 0.53f
                val len = shortS * (0.035f + v * 0.17f)
                paint.strokeWidth = kotlin.math.max(
                    dp(2).toFloat(),
                    (2f + v * 4f) * resources.displayMetrics.density * 0.7f,
                )
                paint.color = (accent and 0x00FFFFFF) or
                    ((100 + (v * 70).toInt()).coerceIn(0, 255) shl 24)
                canvas.drawLine(
                    cx + (kotlin.math.cos(a) * r0).toFloat(),
                    cy + (kotlin.math.sin(a) * r0).toFloat(),
                    cx + (kotlin.math.cos(a) * (r0 + len)).toFloat(),
                    cy + (kotlin.math.sin(a) * (r0 + len)).toFloat(),
                    paint,
                )
                paint.style = Paint.Style.FILL
                paint.color = (accent and 0x00FFFFFF) or (70 shl 24)
                canvas.drawCircle(
                    cx + (kotlin.math.cos(a) * maxR * 0.73f).toFloat(),
                    cy + (kotlin.math.sin(a) * maxR * 0.73f).toFloat(),
                    dp(2).toFloat(), paint,
                )
                paint.style = Paint.Style.STROKE
            }
            paint.strokeCap = Paint.Cap.BUTT
        }

        /** Desktop "music_beat_wall": tall bottom-anchored bars
         *  whose alpha follows the band. Packed + spacer tail. */
        private fun drawVizBeatWall(canvas: Canvas, w: Float, h: Float) {
            val n = 52
            val slot = barAreaWidth(w, h) / n
            val barW = slot * 0.64f
            val baseY = h - dp(4)
            val accent = settingMediaAccent()
            paint.style = Paint.Style.FILL
            var j = 0
            for (i in 0 until n) {
                val v = dispBands[i]
                if (v < 0.015f) continue
                val bh = h * (0.06f + v * 0.76f)
                paint.color = (accent and 0x00FFFFFF) or
                    ((102 + v * 55).toInt().coerceIn(0, 255) shl 24)
                val x = j * slot + slot * 0.16f
                j++
                val rect = android.graphics.RectF(x, baseY - bh, x + barW, baseY)
                canvas.drawRoundRect(rect, dp(3).toFloat(), dp(3).toFloat(), paint)
            }
            paint.color = (accent and 0x00FFFFFF) or (60 shl 24)
            for (s in j until n) {
                val x = s * slot + slot * 0.16f
                val rect = android.graphics.RectF(x, baseY - h * 0.06f, x + barW, baseY)
                canvas.drawRoundRect(rect, dp(3).toFloat(), dp(3).toFloat(), paint)
            }
        }

        /** Desktop "enigmatic_echo_sound": fixed-width white bars
         *  centered vertically, edges boosted. Packed + tail. */
        private fun drawVizEnigmatic(canvas: Canvas, w: Float, h: Float) {
            val n = 52
            val slot = barAreaWidth(w, h) / n
            val bw = kotlin.math.max(dp(2).toFloat(), slot * 0.30f)
            val cy = h * 0.54f
            paint.style = Paint.Style.FILL
            var j = 0
            for (i in 0 until n) {
                val v = dispBands[i]
                if (v < 0.015f) continue
                val boost = if (i < n * 0.22f || i > n * 0.78f) 1.35f else 0.82f
                val bh = h * (0.05f + v * 0.74f * boost)
                paint.color = 0xD1FFFFFF.toInt()
                val x = j * slot + slot * 0.5f - bw / 2f
                j++
                val rect = android.graphics.RectF(x, cy - bh / 2, x + bw, cy + bh / 2)
                canvas.drawRoundRect(rect, dp(3).toFloat(), dp(3).toFloat(), paint)
            }
            paint.color = 0x3CFFFFFF
            for (s in j until n) {
                val x = s * slot + slot * 0.5f - bw / 2f
                val rect = android.graphics.RectF(x, cy - h * 0.025f, x + bw, cy + h * 0.025f)
                canvas.drawRoundRect(rect, dp(3).toFloat(), dp(3).toFloat(), paint)
            }
        }

        /** Desktop "luminance": a smoothed ribbon in three layers
         *  (near-white core, two accent ghosts above and below). */
        private fun drawVizLuminance(canvas: Canvas, w: Float, h: Float) {
            val n = 52
            val cy = h * 0.54f
            val sm = FloatArray(n)
            var run = dispBands.average().toFloat()
            for (i in 0 until n) {
                run = run * 0.45f + dispBands[i] * 0.55f
                sm[i] = run
            }
            val accent = settingMediaAccent()
            paint.style = Paint.Style.FILL
            for (layer in 2 downTo 0) {
                val s = if (layer == 0) 1.0f else 0.82f
                val yOff = when (layer) {
                    0 -> 0f
                    1 -> -h * 0.055f
                    else -> h * 0.055f
                }
                paint.color = when (layer) {
                    0 -> 0xD7F6F9FF.toInt()
                    1 -> (accent and 0x00FFFFFF) or (60 shl 24)
                    else -> (accent and 0x00FFFFFF) or (45 shl 24)
                }
                val path = android.graphics.Path()
                for (i in 0 until n) {
                    val x = w * i / (n - 1)
                    val thick = (h * 0.04f + sm[i] * h * 0.52f) * s * (1f - 0.25f * i / n)
                    val y = cy + yOff - thick / 2f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                for (i in n - 1 downTo 0) {
                    val x = w * i / (n - 1)
                    val thick = (h * 0.04f + sm[i] * h * 0.52f) * s * (1f - 0.25f * i / n)
                    path.lineTo(x, cy + yOff + thick / 2f)
                }
                path.close()
                canvas.drawPath(path, paint)
            }
        }

        /** Desktop "spotlight_beat": two elliptical rings of orbs
         *  (glow circle + bar) pulsing with the bass. */
        private fun drawVizSpotlight(canvas: Canvas, w: Float, h: Float, now: Double) {
            val n = 52
            val cx = w / 2f
            val cy = h / 2f
            val maxR = kotlin.math.min(w, h) / 2f * 0.92f
            val bass = (0 until 8).map { dispBands[it] }.average().toFloat()
            val accent = settingMediaAccent()
            paint.style = Paint.Style.FILL
            for (ring in 0 until 2) {
                val pulse = 1f + bass * (0.025f + ring * 0.012f)
                val rx = maxR * (0.54f + ring * 0.22f) * pulse
                val ry = rx * (0.45f + bass * 0.018f)
                val phase = now * (if (ring == 0) 0.36 else -0.32)
                for (k in 0 until 42) {
                    val v = dispBands[k * n / 42]
                    val a = k / 42.0 * 2.0 * Math.PI + phase +
                        kotlin.math.sin(now * 1.2 + k * 0.17) * v * 0.05
                    val px = cx + (kotlin.math.cos(a) * rx).toFloat()
                    val py = cy + (kotlin.math.sin(a) * ry *
                        (if (ring == 1) -1f else 1f)).toFloat()
                    val baseCol = if (ring == 1) accent else 0xFFF5F8FF.toInt()
                    paint.color = (baseCol and 0x00FFFFFF) or
                        ((30 + v * 78).toInt().coerceIn(0, 255) shl 24)
                    val gr = maxR * (0.017f + v * 0.053f)
                    canvas.drawCircle(px, py, gr, paint)
                    paint.color = (baseCol and 0x00FFFFFF) or
                        ((72 + v * 175).toInt().coerceIn(0, 255) shl 24)
                    val bw = kotlin.math.max(dp(2).toFloat(), maxR * 0.0165f)
                    val bh = bw * (1f + v * 4.85f + bass * 0.90f)
                    val rect = android.graphics.RectF(
                        px - bw / 2f, py - bh / 2f, px + bw / 2f, py + bh / 2f,
                    )
                    canvas.drawRoundRect(rect, dp(3).toFloat(), dp(3).toFloat(), paint)
                }
            }
        }

        /** Desktop "hologram": cover disc with white scanlines
         *  clipped inside, an accent ring, and outer capsules. */
        private fun drawVizHologram(canvas: Canvas, w: Float, h: Float) {
            val n = 52
            val cx = w / 2f
            val cy = h / 2f
            val maxR = kotlin.math.min(w, h) / 2f * 0.92f
            val shortS = kotlin.math.min(w, h)
            val r0 = maxR * 0.53f
            val accent = settingMediaAccent()
            drawCoverArt(canvas, cx, cy, r0)
            canvas.save()
            val clip = android.graphics.Path().apply {
                addCircle(cx, cy, r0, android.graphics.Path.Direction.CW)
            }
            canvas.clipPath(clip)
            paint.style = Paint.Style.FILL
            var i = 0
            while (i < n) {
                val x = cx - r0 + (i / n.toFloat()) * 2f * r0
                val dx = x - cx
                val chord = kotlin.math.sqrt(kotlin.math.max(0f, r0 * r0 - dx * dx))
                val hh = chord * 2f * (0.25f + dispBands[i] * 0.55f)
                paint.color = 0x00FFFFFF or
                    ((46 + dispBands[i] * 50).toInt().coerceIn(0, 255) shl 24)
                canvas.drawRect(x - dp(1), cy - hh / 2f, x + dp(1), cy + hh / 2f, paint)
                i += 2
            }
            canvas.restore()
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(3).toFloat()
            paint.color = (accent and 0x00FFFFFF) or (90 shl 24)
            canvas.drawCircle(cx, cy, r0 + dp(2), paint)
            val step = kotlin.math.max(1, n / 64)
            var j = 0
            while (j < n) {
                val v = dispBands[j]
                capsule(
                    canvas, cx, cy, j / n.toDouble() * 2.0 * Math.PI,
                    r0 + dp(3), shortS * (0.05f + v * 0.20f),
                    kotlin.math.max(dp(2).toFloat(), dp(2) + v * dp(5)),
                    (accent and 0x00FFFFFF) or (205 shl 24),
                )
                j += step
            }
        }

        /** Desktop "reactive_lights": glowing center cover, 17
         *  rotating capsules, and four faint outer rings. */
        private fun drawVizReactive(canvas: Canvas, w: Float, h: Float, now: Double) {
            val n = 52
            val cx = w / 2f
            val cy = h / 2f
            val maxR = kotlin.math.min(w, h) / 2f * 0.92f
            val shortS = kotlin.math.min(w, h)
            val accent = settingMediaAccent()
            val glow = android.graphics.RadialGradient(
                cx, cy, maxR * 0.28f,
                intArrayOf(0x78FFFFFF, 0x14FFFFFF),
                floatArrayOf(0f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            paint.style = Paint.Style.FILL
            paint.shader = glow
            canvas.drawCircle(cx, cy, maxR * 0.25f, paint)
            paint.shader = null
            drawCoverArt(canvas, cx, cy, maxR * 0.25f)
            for (k in 0 until 17) {
                val v = dispBands[k * n / 17]
                capsule(
                    canvas, cx, cy,
                    k / 17.0 * 2.0 * Math.PI - Math.PI / 2.0 + now * 0.08,
                    maxR * 0.30f, shortS * (0.04f + v * 0.22f),
                    kotlin.math.max(dp(2).toFloat(), dp(1) + v * dp(3)),
                    (accent and 0x00FFFFFF) or
                        ((120 + v * 100).toInt().coerceIn(0, 255) shl 24),
                )
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1).toFloat()
            for (ri in 0 until 4) {
                paint.color = (accent and 0x00FFFFFF) or ((52 - ri * 7) shl 24)
                canvas.drawCircle(cx, cy, maxR * (0.86f + ri * 0.035f), paint)
            }
        }

        /** Desktop "electro_dubstep": a polar wireframe mesh with
         *  cardinals pinned, diagonals sprung by a burst spring. */
        private fun drawVizElectro(canvas: Canvas, w: Float, h: Float) {
            val n = 52
            val cx = w / 2f
            val cy = h / 2f
            val maxR = kotlin.math.min(w, h) / 2f * 0.92f
            val accent = settingMediaAccent()
            val sCount = 176
            var raw = FloatArray(sCount)
            for (s in 0 until sCount) {
                val pos = s / (sCount - 1).toFloat()
                val src = (n * 0.20f + pos * (n * 0.66f - n * 0.20f)).toInt()
                    .coerceIn(0, n - 1)
                val cw = 1f - kotlin.math.min(1f, kotlin.math.abs(pos - 0.50f) / 0.50f)
                raw[s] = dispBands[src] * (0.62f + cw * 0.38f)
            }
            repeat(3) {
                val next = FloatArray(sCount)
                for (s in 0 until sCount) {
                    next[s] = raw[(s + sCount - 3) % sCount] * 0.04f +
                        raw[(s + sCount - 2) % sCount] * 0.09f +
                        raw[(s + sCount - 1) % sCount] * 0.22f +
                        raw[s] * 0.30f +
                        raw[(s + 1) % sCount] * 0.22f +
                        raw[(s + 2) % sCount] * 0.09f +
                        raw[(s + 3) % sCount] * 0.04f
                }
                raw = next
            }
            if (electroSmooth.size != sCount) electroSmooth = raw.copyOf()
            var peak = 0f
            var sum = 0f
            for (s in 0 until sCount) {
                val cur = raw[s]
                val prev = electroSmooth[s]
                electroSmooth[s] = if (cur >= prev) {
                    prev * 0.40f + cur * 0.60f
                } else {
                    prev * 0.60f + cur * 0.40f
                }
                peak = kotlin.math.max(peak, electroSmooth[s])
                sum += electroSmooth[s]
            }
            val energy = (peak * 0.64f + (sum / sCount) * 0.56f).coerceIn(0f, 1f)
            val onset = ((energy - electroPrev) / 0.13f).coerceIn(0f, 1f)
            electroPrev = energy
            var target = (onset * 1.82f +
                ((energy - 0.07f) / 0.55f).coerceIn(0f, 1f) * 0.18f).coerceIn(0f, 1f)
            if (onset < 0.08f) target *= 0.28f
            if (target < 0.035f) target = 0f
            electroBurstVel += (target - electroBurst) * 0.800f
            electroBurstVel *= 0.455f
            electroBurst += electroBurstVel
            if (target <= 0.02f) {
                electroBurst *= 0.735f
                electroBurstVel *= 0.620f
            }
            electroBurst = electroBurst.coerceIn(0f, 1f)
            fun meshR(s: Int, layerScale: Float): Float {
                val a = s / sCount.toDouble() * 2.0 * Math.PI
                val pin = kotlin.math.abs(kotlin.math.sin(2.0 * a)).toFloat()
                return maxR * 0.86f * layerScale *
                    (1f + electroSmooth[s] * 0.30f * (0.30f + electroBurst) *
                        (0.25f + 0.75f * pin))
            }
            drawCoverArt(canvas, cx, cy, maxR * 0.46f * (1f + electroBurst * 0.05f))
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f * resources.displayMetrics.density
            val aR = accent shr 16 and 0xFF
            val aG = accent shr 8 and 0xFF
            val aB = accent and 0xFF
            for (layer in 0 until 5) {
                val ls = 0.80f + layer * 0.05f
                val fr = layer / 4f
                val rC = (aR + (80 - aR) * fr).toInt()
                val gC = (aG + (140 - aG) * fr).toInt()
                val bC = (aB + (255 - aB) * fr).toInt()
                paint.color = (170 shl 24) or (rC shl 16) or (gC shl 8) or bC
                val path = android.graphics.Path()
                for (s in 0..sCount) {
                    val idx = s % sCount
                    val a = idx / sCount.toDouble() * 2.0 * Math.PI
                    val r = meshR(idx, ls)
                    val px = cx + (kotlin.math.cos(a) * r).toFloat()
                    val py = cy + (kotlin.math.sin(a) * r).toFloat()
                    if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                canvas.drawPath(path, paint)
            }
            paint.strokeWidth = dp(1).toFloat()
            paint.color = (accent and 0x00FFFFFF) or (90 shl 24)
            var s = 0
            while (s < sCount) {
                val a = s / sCount.toDouble() * 2.0 * Math.PI
                val r1 = meshR(s, 0.80f)
                val r2 = meshR(s, 1.0f)
                canvas.drawLine(
                    cx + (kotlin.math.cos(a) * r1).toFloat(),
                    cy + (kotlin.math.sin(a) * r1).toFloat(),
                    cx + (kotlin.math.cos(a) * r2).toFloat(),
                    cy + (kotlin.math.sin(a) * r2).toFloat(),
                    paint,
                )
                s += 12
            }
            paint.style = Paint.Style.FILL
            paint.color = 0x78FFFFFF
            s = 0
            while (s < sCount) {
                val a = s / sCount.toDouble() * 2.0 * Math.PI
                val r = meshR(s, 1.0f)
                canvas.drawCircle(
                    cx + (kotlin.math.cos(a) * r).toFloat(),
                    cy + (kotlin.math.sin(a) * r).toFloat(),
                    dp(1).toFloat(), paint,
                )
                s += 6
            }
            if (electroBurst > 0.25f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.5f * resources.displayMetrics.density
                paint.color = 0x00FFFFFF or
                    ((electroBurst * 110).toInt().coerceIn(0, 255) shl 24)
                canvas.drawCircle(
                    cx, cy, maxR * (0.52f + (1f - electroBurst) * 0.45f), paint,
                )
            }
        }

        /** Desktop "minimal_beat": two thin rings, a dotted orbit,
         *  a dark center disc with the cover, and capsules. */
        private fun drawVizMinBeat(canvas: Canvas, w: Float, h: Float) {
            val n = 52
            val cx = w / 2f
            val cy = h / 2f
            val maxR = kotlin.math.min(w, h) / 2f * 0.92f
            val shortS = kotlin.math.min(w, h)
            val accent = settingMediaAccent()
            val outer = maxR * 0.82f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1).toFloat()
            paint.color = (accent and 0x00FFFFFF) or (90 shl 24)
            canvas.drawCircle(cx, cy, outer, paint)
            canvas.drawCircle(cx, cy, outer - dp(5), paint)
            paint.style = Paint.Style.FILL
            paint.color = (accent and 0x00FFFFFF) or (105 shl 24)
            for (s in 0 until 96) {
                val v = dispBands[s * n / 96]
                val a = s / 96.0 * 2.0 * Math.PI
                val rr = outer - dp(2) +
                    (if (s % 2 == 1) -1f else 1f) * shortS * (0.006f + v * 0.025f)
                canvas.drawCircle(
                    cx + (kotlin.math.cos(a) * rr).toFloat(),
                    cy + (kotlin.math.sin(a) * rr).toFloat(),
                    dp(1).toFloat(), paint,
                )
            }
            val innerR = maxR * 0.32f
            paint.color = 0x52000000
            canvas.drawCircle(cx, cy, innerR, paint)
            drawCoverArt(canvas, cx, cy, innerR - dp(2))
            val step = kotlin.math.max(1, n / 80)
            var i = 0
            while (i < n) {
                val v = dispBands[i]
                capsule(
                    canvas, cx, cy, i / n.toDouble() * 2.0 * Math.PI,
                    maxR * 0.38f, shortS * (0.035f + v * 0.19f),
                    kotlin.math.max(dp(1).toFloat(), dp(1) + v * dp(3)),
                    (accent and 0x00FFFFFF) or (205 shl 24),
                )
                i += step
            }
        }

        /** Desktop "round_base_audio": the cover on a thick base
         *  ring, capsules around it, and a white arc highlight. */
        private fun drawVizRoundBase(canvas: Canvas, w: Float, h: Float) {
            val n = 52
            val cx = w / 2f
            val cy = h / 2f
            val maxR = kotlin.math.min(w, h) / 2f * 0.92f
            val shortS = kotlin.math.min(w, h)
            val accent = settingMediaAccent()
            val r0 = maxR * 0.56f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(7).toFloat()
            paint.color = android.graphics.Color.rgb(
                (android.graphics.Color.red(accent) * 0.6f).toInt(),
                (android.graphics.Color.green(accent) * 0.6f).toInt(),
                (android.graphics.Color.blue(accent) * 0.6f).toInt(),
            )
            canvas.drawCircle(cx, cy, r0 + dp(4), paint)
            drawCoverArt(canvas, cx, cy, maxR * 0.50f)
            val step = kotlin.math.max(1, n / 72)
            var i = 0
            while (i < n) {
                val v = dispBands[i]
                capsule(
                    canvas, cx, cy, i / n.toDouble() * 2.0 * Math.PI,
                    r0 + dp(6), shortS * (0.03f + v * 0.15f),
                    kotlin.math.max(dp(2).toFloat(), dp(1) + v * dp(3)),
                    (accent and 0x00FFFFFF) or (190 shl 24),
                )
                i += step
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(2).toFloat()
            paint.color = 0x3CFFFFFF
            canvas.drawArc(
                android.graphics.RectF(
                    cx - r0 - dp(9), cy - r0 - dp(9), cx + r0 + dp(9), cy + r0 + dp(9),
                ),
                200f, 140f, false, paint,
            )
        }

        /** Compact overlay for the visualizer family: title/artist
         *  top-left, small transport controls bottom-right. A tap
         *  anywhere else toggles play/pause. */
        private fun drawVizOverlay(
            canvas: Canvas,
            w: Float,
            h: Float,
            pad: Float,
            hasSession: Boolean,
        ) {
            textPaint.textAlign = Paint.Align.LEFT
            val title = if (hasSession || mediaTitle.isNotEmpty()) {
                mediaTitle
            } else {
                L("再生中のメディアがありません", "No media playing")
            }
            textPaint.typeface = Typeface.DEFAULT_BOLD
            textPaint.textSize = dp(13).toFloat()
            textPaint.color = Color.WHITE
            val t = android.text.TextUtils.ellipsize(
                title, textPaint, w * 0.66f, android.text.TextUtils.TruncateAt.END,
            )
            canvas.drawText(t, 0, t.length, pad, pad + dp(13), textPaint)
            textPaint.typeface = Typeface.DEFAULT
            textPaint.textSize = dp(11).toFloat()
            textPaint.color = 0xB3FFFFFF.toInt()
            val a = android.text.TextUtils.ellipsize(
                mediaArtist, textPaint, w * 0.66f, android.text.TextUtils.TruncateAt.END,
            )
            canvas.drawText(a, 0, a.length, pad, pad + dp(13) + dp(16), textPaint)
            // Bar-family styles reserve a fixed square on the
            // right for the cover; their bars live in the rest.
            val art = mediaArt
            val barStyle = effect == "viz_classic" || effect == "viz_rainbow" ||
                effect == "viz_cyber" || effect == "viz_minimal" || effect == "viz_space" ||
                effect == "viz_beatwall" || effect == "viz_enigmatic"
            if (art != null && barStyle) {
                val size = h * 0.48f
                if (size >= dp(40)) {
                    val left = w - pad - size
                    val top = h * 0.50f - size / 2f
                    canvas.save()
                    val clip = android.graphics.Path().apply {
                        addRoundRect(
                            android.graphics.RectF(left, top, left + size, top + size),
                            dp(10).toFloat(), dp(10).toFloat(),
                            android.graphics.Path.Direction.CW,
                        )
                    }
                    canvas.clipPath(clip)
                    val scale = kotlin.math.max(size / art.width, size / art.height)
                    val dw = art.width * scale
                    val dh = art.height * scale
                    val ccx = left + size / 2f
                    val ccy = top + size / 2f
                    canvas.drawBitmap(
                        art, null,
                        android.graphics.RectF(
                            ccx - dw / 2f, ccy - dh / 2f, ccx + dw / 2f, ccy + dh / 2f,
                        ),
                        bitmapPaint,
                    )
                    canvas.restore()
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = dp(1).toFloat()
                    paint.color = 0x33FFFFFF
                    canvas.drawRoundRect(
                        android.graphics.RectF(left, top, left + size, top + size),
                        dp(10).toFloat(), dp(10).toFloat(), paint,
                    )
                }
            }
            val playR = dp(17).toFloat()
            val btnR = dp(13).toFloat()
            val by = h - pad - playR
            val nextCx = w - pad - btnR
            val playCx = nextCx - btnR - dp(10) - playR
            val prevCx = playCx - playR - dp(10) - btnR
            nextRect = android.graphics.RectF(nextCx - btnR, by - btnR, nextCx + btnR, by + btnR)
            playRect = android.graphics.RectF(playCx - playR, by - playR, playCx + playR, by + playR)
            prevRect = android.graphics.RectF(prevCx - btnR, by - btnR, prevCx + btnR, by + btnR)
            drawButton(canvas, prevRect!!, 0)
            drawButton(canvas, playRect!!, if (mediaPlaying) 1 else 2)
            drawButton(canvas, nextRect!!, 3)
        }

        private fun drawDisc(canvas: Canvas) {
            val art = mediaArt
            canvas.save()
            canvas.translate(discCx, discCy)
            canvas.rotate(rotation)
            paint.style = Paint.Style.FILL
            paint.color = 0xFF0A0A0C.toInt()
            canvas.drawCircle(0f, 0f, discR, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1).toFloat()
            paint.color = 0x14FFFFFF
            for (i in 0 until 5) {
                canvas.drawCircle(0f, 0f, discR * (0.60f + i * 0.085f), paint)
            }
            val lr = discR * 0.42f
            if (art != null) {
                canvas.save()
                val clip = android.graphics.Path().apply {
                    addCircle(0f, 0f, lr, android.graphics.Path.Direction.CW)
                }
                canvas.clipPath(clip)
                val scale = kotlin.math.max(2f * lr / art.width, 2f * lr / art.height)
                val dw = art.width * scale
                val dh = art.height * scale
                // A dedicated paint: the shared paint's alpha is left
                // at the grooves' 0x14, which drew the art at ~8%.
                canvas.drawBitmap(
                    art, null,
                    android.graphics.RectF(-dw / 2f, -dh / 2f, dw / 2f, dh / 2f),
                    bitmapPaint,
                )
                canvas.restore()
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(1).toFloat()
                paint.color = 0x33FFFFFF
                canvas.drawCircle(0f, 0f, lr, paint)
            } else {
                paint.style = Paint.Style.FILL
                paint.color = 0xFF3A3A3E.toInt()
                canvas.drawCircle(0f, 0f, lr, paint)
                textPaint.color = Color.WHITE
                textPaint.textSize = lr * 0.9f
                textPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("♪", 0f, lr * 0.32f, textPaint)
            }
            canvas.restore()
            paint.style = Paint.Style.FILL
            paint.color = 0xFF1B1B1E.toInt()
            canvas.drawCircle(discCx, discCy, 3.5f * resources.displayMetrics.density, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1).toFloat()
            paint.color = 0x2EFFFFFF
            canvas.drawCircle(discCx, discCy, discR - 0.5f * resources.displayMetrics.density, paint)
        }

        /** Water-like ripples in the style of the reference video:
         *  thin broken arcs born near the label, swelling across the
         *  disc's face and past its rim as they fade. */
        private fun drawRipples(canvas: Canvas) {
            val now = android.os.SystemClock.uptimeMillis()
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * resources.displayMetrics.density
            val oval = android.graphics.RectF()
            for (rp in ripples) {
                val t = (now - rp[0]) / 2200f
                if (t < 0f || t > 1f) continue
                val seed = rp[2]
                val radius = discR * (0.30f + t * 1.18f)
                val alpha = ((1f - t) * 130f * rp[1]).toInt().coerceIn(0, 255)
                paint.color = (alpha shl 24) or 0x00FFFFFF
                for (seg in 0 until 3) {
                    val wobble = 1f + 0.022f * kotlin.math.sin(seed * 7f + seg * 2.1f + t * 3f)
                    val r = radius * wobble
                    oval.set(discCx - r, discCy - r, discCx + r, discCy + r)
                    val start = seed * 57.3f + seg * 120f + t * 24f
                    val sweep = 92f + ((seed * 131f + seg * 47f) % 55f)
                    canvas.drawArc(oval, start, sweep, false, paint)
                }
            }
        }

        /** A soft glow behind the record, pulsing with the overall
         *  level (the desktop's glow_beat style, simplified). */
        private fun drawHalo(canvas: Canvas) {
            val level = if (specLive()) {
                dispBands.average().toFloat()
            } else if (mediaPlaying) {
                0.25f
            } else {
                0f
            }
            val alpha = (level * 200f).toInt().coerceIn(0, 110)
            if (alpha <= 0) return
            val r = discR * 1.45f
            paint.style = Paint.Style.FILL
            paint.shader = android.graphics.RadialGradient(
                discCx, discCy, r,
                (alpha shl 24) or 0x00FFFFFF, 0x00FFFFFF,
                android.graphics.Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(discCx, discCy, r, paint)
            paint.shader = null
        }

        /** Classic spectrum bars along the card's bottom edge, with
         *  peak caps (the desktop's classic style). */
        private fun drawBars(canvas: Canvas) {
            val baseY = height - dp(6).toFloat()
            val maxH = dp(34).toFloat()
            val n = 32
            val slotW = width.toFloat() / n
            val barW = slotW * 0.55f
            val rainbow = effect == "bars_rainbow"
            val nowSec = android.os.SystemClock.uptimeMillis() / 1000.0
            paint.style = Paint.Style.FILL
            // Sounding bars pack to the left; the remaining slots
            // on the right are filled with spacer stubs, so the
            // row always spans the full width.
            val keep = if (rainbow) n - 5 else n
            var j = 0
            for (i in 0 until keep) {
                val si = if (rainbow) n - 1 - i else i
                val band = dispBands[si * 52 / n]
                val pk = peaks[si * 52 / n]
                if (band < 0.015f && pk <= 0.02f) continue
                val x = j * slotW + (slotW - barW) / 2f
                j++
                if (band >= 0.015f) {
                    val bh = dp(2) + band * maxH
                    val a = (90 + band * 165).toInt().coerceIn(0, 255)
                    paint.color = if (rainbow) {
                        rainbowColor(si / n.toDouble() * 0.85 + nowSec * 0.035, a)
                    } else {
                        (a shl 24) or 0x00FFFFFF
                    }
                    canvas.drawRect(x, baseY - bh, x + barW, baseY, paint)
                }
                if (pk > 0.02f) {
                    val py = baseY - (dp(2) + pk * maxH) - dp(3)
                    paint.color = if (rainbow) {
                        rainbowColor(si / n.toDouble() * 0.85 + nowSec * 0.035, 230)
                    } else {
                        0xE6FFFFFF.toInt()
                    }
                    canvas.drawRect(x, py, x + barW, py + 1.5f * resources.displayMetrics.density, paint)
                }
            }
            for (s in j until keep) {
                val x = s * slotW + (slotW - barW) / 2f
                paint.color = if (rainbow) {
                    val ss = if (rainbow) n - 1 - s else s
                    rainbowColor(ss / n.toDouble() * 0.85 + nowSec * 0.035, 60)
                } else {
                    0x3CFFFFFF
                }
                canvas.drawRect(x, baseY - dp(2), x + barW, baseY, paint)
            }
        }

        private fun drawSpectrumRing(canvas: Canvas) {
            if (!specLive()) return
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f * resources.displayMetrics.density
            paint.strokeCap = Paint.Cap.ROUND
            val bars = 48
            for (i in 0 until bars) {
                val band = dispBands[i * 52 / bars]
                val ang = Math.toRadians(i * 360.0 / bars - 90.0)
                val inner = discR + dp(5)
                val len = dp(3) + band * dp(15)
                val a = (60 + band * 180).toInt().coerceIn(0, 255)
                paint.color = (a shl 24) or 0x00FFFFFF
                canvas.drawLine(
                    discCx + (inner * kotlin.math.cos(ang)).toFloat(),
                    discCy + (inner * kotlin.math.sin(ang)).toFloat(),
                    discCx + ((inner + len) * kotlin.math.cos(ang)).toFloat(),
                    discCy + ((inner + len) * kotlin.math.sin(ang)).toFloat(),
                    paint,
                )
            }
            paint.strokeCap = Paint.Cap.BUTT
        }

        private fun drawButton(canvas: Canvas, rect: android.graphics.RectF, kind: Int) {
            paint.style = Paint.Style.FILL
            paint.color = 0x00FFFFFF or
                ((settingMediaBtnOp() * 255 / 100).coerceIn(0, 255) shl 24)
            canvas.drawCircle(rect.centerX(), rect.centerY(), rect.width() / 2f, paint)
            paint.color = Color.WHITE
            val cx = rect.centerX()
            val cy = rect.centerY()
            val s = rect.width() * 0.20f
            when (kind) {
                2 -> {
                    val path = android.graphics.Path().apply {
                        moveTo(cx - s * 0.7f, cy - s)
                        lineTo(cx - s * 0.7f, cy + s)
                        lineTo(cx + s * 0.9f, cy)
                        close()
                    }
                    canvas.drawPath(path, paint)
                }
                1 -> {
                    val bw = s * 0.42f
                    canvas.drawRect(cx - s * 0.85f, cy - s, cx - s * 0.85f + bw, cy + s, paint)
                    canvas.drawRect(cx + s * 0.85f - bw, cy - s, cx + s * 0.85f, cy + s, paint)
                }
                0, 3 -> {
                    val dir = if (kind == 3) 1f else -1f
                    val path = android.graphics.Path().apply {
                        moveTo(cx - dir * s * 0.9f, cy - s)
                        lineTo(cx - dir * s * 0.9f, cy + s)
                        lineTo(cx + dir * s * 0.55f, cy)
                        close()
                    }
                    canvas.drawPath(path, paint)
                    val barLeft = if (dir > 0) cx + s * 0.62f else cx - s * 0.92f
                    canvas.drawRect(barLeft, cy - s, barLeft + s * 0.30f, cy + s, paint)
                }
            }
        }

        private fun drawSeek(canvas: Canvas, x0: Float, x1: Float, cy: Float) {
            val pos = seekDragMs ?: mediaPositionMs()
            val frac = if (mediaDuration > 0) {
                (pos.toFloat() / mediaDuration).coerceIn(0f, 1f)
            } else {
                0f
            }
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = dp(3).toFloat()
            paint.color = 0x40FFFFFF
            canvas.drawLine(x0, cy, x1, cy, paint)
            val kx = x0 + (x1 - x0) * frac
            if (frac > 0f) {
                paint.color = Color.WHITE
                canvas.drawLine(x0, cy, kx, cy, paint)
            }
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            canvas.drawCircle(kx, cy, dp(5).toFloat(), paint)
            paint.strokeCap = Paint.Cap.BUTT
        }

        private fun drawWideInfo(
            canvas: Canvas,
            w: Float,
            h: Float,
            pad: Float,
            hasSession: Boolean,
        ) {
            val x0 = discCx + discR + dp(14)
            val x1 = w - pad
            val avail = x1 - x0
            if (avail < dp(60)) return
            textPaint.textAlign = Paint.Align.LEFT
            val title = if (hasSession || mediaTitle.isNotEmpty()) {
                mediaTitle
            } else {
                L("再生中のメディアがありません", "No media playing")
            }
            textPaint.typeface = Typeface.DEFAULT_BOLD
            textPaint.textSize = dp(15).toFloat()
            textPaint.color = Color.WHITE
            val t = android.text.TextUtils.ellipsize(
                title, textPaint, avail, android.text.TextUtils.TruncateAt.END,
            )
            canvas.drawText(t, 0, t.length, x0, h * 0.30f, textPaint)
            textPaint.typeface = Typeface.DEFAULT
            textPaint.textSize = dp(12).toFloat()
            textPaint.color = 0xB3FFFFFF.toInt()
            val a = android.text.TextUtils.ellipsize(
                mediaArtist, textPaint, avail, android.text.TextUtils.TruncateAt.END,
            )
            canvas.drawText(a, 0, a.length, x0, h * 0.30f + dp(19), textPaint)
            if (mediaDuration > 0) {
                val sy = h * 0.54f
                seekRect = android.graphics.RectF(x0, sy - dp(7), x1, sy + dp(7))
                drawSeek(canvas, x0, x1, sy)
            }
            val by = h * 0.76f
            val playR = dp(21).toFloat()
            val btnR = dp(16).toFloat()
            val playCx = x0 + avail / 2f
            playRect = android.graphics.RectF(playCx - playR, by - playR, playCx + playR, by + playR)
            prevRect = android.graphics.RectF(
                playCx - dp(52) - btnR, by - btnR, playCx - dp(52) + btnR, by + btnR,
            )
            nextRect = android.graphics.RectF(
                playCx + dp(52) - btnR, by - btnR, playCx + dp(52) + btnR, by + btnR,
            )
            drawButton(canvas, prevRect!!, 0)
            drawButton(canvas, playRect!!, if (mediaPlaying) 1 else 2)
            drawButton(canvas, nextRect!!, 3)
        }

        private fun drawTallInfo(
            canvas: Canvas,
            w: Float,
            h: Float,
            pad: Float,
            hasSession: Boolean,
        ) {
            var y = discCy + discR + dp(26)
            textPaint.textAlign = Paint.Align.CENTER
            val title = if (hasSession || mediaTitle.isNotEmpty()) {
                mediaTitle
            } else {
                L("再生中のメディアがありません", "No media playing")
            }
            textPaint.typeface = Typeface.DEFAULT_BOLD
            textPaint.textSize = dp(15).toFloat()
            textPaint.color = Color.WHITE
            val t = android.text.TextUtils.ellipsize(
                title, textPaint, w - pad * 2, android.text.TextUtils.TruncateAt.END,
            )
            canvas.drawText(t, 0, t.length, w / 2f, y, textPaint)
            y += dp(19)
            textPaint.typeface = Typeface.DEFAULT
            textPaint.textSize = dp(12).toFloat()
            textPaint.color = 0xB3FFFFFF.toInt()
            val a = android.text.TextUtils.ellipsize(
                mediaArtist, textPaint, w - pad * 2, android.text.TextUtils.TruncateAt.END,
            )
            canvas.drawText(a, 0, a.length, w / 2f, y, textPaint)
            if (mediaDuration > 0) {
                val sy = y + dp(16)
                seekRect = android.graphics.RectF(pad + dp(4), sy - dp(7), w - pad - dp(4), sy + dp(7))
                drawSeek(canvas, pad + dp(4), w - pad - dp(4), sy)
            }
            val by = h - pad - dp(22)
            val playR = dp(21).toFloat()
            val btnR = dp(16).toFloat()
            val cx = w / 2f
            playRect = android.graphics.RectF(cx - playR, by - playR, cx + playR, by + playR)
            prevRect = android.graphics.RectF(
                cx - dp(56) - btnR, by - btnR, cx - dp(56) + btnR, by + btnR,
            )
            nextRect = android.graphics.RectF(
                cx + dp(56) - btnR, by - btnR, cx + dp(56) + btnR, by + btnR,
            )
            drawButton(canvas, prevRect!!, 0)
            drawButton(canvas, playRect!!, if (mediaPlaying) 1 else 2)
            drawButton(canvas, nextRect!!, 3)
        }

        private fun drawPausedBadge(canvas: Canvas) {
            paint.style = Paint.Style.FILL
            paint.color = 0x73000000
            canvas.drawCircle(discCx, discCy, discR * 0.34f, paint)
            paint.color = Color.WHITE
            val s = discR * 0.16f
            val path = android.graphics.Path().apply {
                moveTo(discCx - s * 0.6f, discCy - s)
                lineTo(discCx - s * 0.6f, discCy + s)
                lineTo(discCx + s * 0.85f, discCy)
                close()
            }
            canvas.drawPath(path, paint)
        }

        private fun inDisc(x: Float, y: Float): Boolean {
            val dx = x - discCx
            val dy = y - discCy
            return dx * dx + dy * dy <= discR * discR
        }

        private fun seekPosForX(x: Float, sr: android.graphics.RectF): Long {
            val frac = ((x - sr.left) / sr.width()).coerceIn(0f, 1f)
            return (frac * mediaDuration).toLong()
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (editMode) return false
            val x = ev.x
            val y = ev.y
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    val sr = seekRect
                    if (sr != null && sr.contains(x, y) && mediaDuration > 0) {
                        seekDragMs = seekPosForX(x, sr)
                        ensureLoop()
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val sr = seekRect
                    if (seekDragMs != null && sr != null) {
                        seekDragMs = seekPosForX(x, sr)
                        invalidate()
                        return true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val dragPos = seekDragMs
                    if (dragPos != null) {
                        seekDragMs = null
                        mediaController?.transportControls?.seekTo(dragPos)
                        invalidate()
                        return true
                    }
                    pullMediaMetadata()
                    val tc = mediaController?.transportControls
                    when {
                        prevRect?.contains(x, y) == true -> tc?.skipToPrevious()
                        nextRect?.contains(x, y) == true -> tc?.skipToNext()
                        playRect?.contains(x, y) == true || inDisc(x, y) ||
                            effect.startsWith("viz_") -> {
                            if (tc != null) {
                                if (mediaPlaying) tc.pause() else tc.play()
                            }
                        }
                    }
                    ensureLoop()
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    seekDragMs = null
                    invalidate()
                    return true
                }
            }
            return super.onTouchEvent(ev)
        }
    }

    private fun builtinSystemCard(): View {
        val box = builtinCardBase("system")
        box.addView(TextView(this).apply {
            text = L("システム", "System")
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        box.addView(SystemInfoView(this).apply {
            textSize = 13f
            setTextColor(0xFFD8D8DE.toInt())
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(dp(3).toFloat(), 1f)
        })
        return box
    }

    private fun builtinWeatherCard(cols: Int = 4): View {
        // Ask once for approximate location so the weather can use the
        // real position instead of the timezone's city.
        if (!hasLocationPermission() &&
            !usage.getBoolean("weather_loc_asked", false)
        ) {
            usage.edit().putBoolean("weather_loc_asked", true).apply()
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOCATION,
            )
        }
        fetchWeather()
        val box = builtinCardBase("weather")
        val raw = usage.getString("weather_json", null)
        val w = raw?.let {
            try { org.json.JSONObject(it) } catch (e: Exception) { null }
        }
        if (w == null) {
            box.addView(TextView(this).apply {
                text = L("天気", "Weather")
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            box.addView(TextView(this).apply {
                text = L("取得中…", "Loading...")
                textSize = 13f
                setTextColor(0x99FFFFFF.toInt())
                setPadding(0, dp(4), 0, 0)
            })
            return box
        }
        box.addView(TextView(this).apply {
            text = w.optString("city")
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        val tempRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tempRow.addView(TextView(this).apply {
            text = w.optString("temp") + "°"
            textSize = 38f
            setTextColor(Color.WHITE)
        })
        tempRow.addView(TextView(this).apply {
            val mapped = weatherLabel(w.optString("code"))
            text = if (mapped != null) {
                mapped.first + " " + mapped.second
            } else {
                w.optString("desc")
            }
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(10), 0, 0, 0)
        })
        box.addView(tempRow)
        box.addView(TextView(this).apply {
            text = L("最高 ", "H ") + w.optString("tmax") + "° " + L("最低 ", "L ") + w.optString("tmin") +
                "° " + L("体感 ", "Feels ") + w.optString("feels") + "° " + L("湿度 ", "Humidity ") + w.optString("hum") + "%"
            textSize = 12f
            setTextColor(0x99FFFFFF.toInt())
        })
        val fc = w.optJSONArray("fc")
        if (cols >= 4 && fc != null && fc.length() > 0) {
            val strip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(10), 0, 0)
            }
            val weekNames = arrayOf(L("日", "Sun"), L("月", "Mon"), L("火", "Tue"), L("水", "Wed"), L("木", "Thu"), L("金", "Fri"), L("土", "Sat"))
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            for (i in 0 until fc.length()) {
                val d = fc.getJSONObject(i)
                val parsed = try { fmt.parse(d.optString("date")) } catch (e: Exception) { null }
                val dateLabel = if (parsed != null) {
                    val cal = java.util.Calendar.getInstance()
                    cal.time = parsed
                    (cal.get(java.util.Calendar.MONTH) + 1).toString() + "/" +
                        cal.get(java.util.Calendar.DAY_OF_MONTH) +
                        "（" + weekNames[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1] + "）"
                } else {
                    d.optString("date")
                }
                val dayCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                dayCol.addView(TextView(this).apply {
                    text = dateLabel
                    textSize = 12f
                    setTextColor(0x99FFFFFF.toInt())
                    gravity = Gravity.CENTER
                })
                val dayMapped = weatherLabel(d.optString("code"))
                if (dayMapped != null) {
                    dayCol.addView(TextView(this).apply {
                        text = dayMapped.first
                        textSize = 17f
                        gravity = Gravity.CENTER
                    })
                }
                dayCol.addView(TextView(this).apply {
                    text = dayMapped?.second ?: d.optString("desc")
                    textSize = 11f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    maxLines = 1
                })
                dayCol.addView(TextView(this).apply {
                    text = d.optString("tmax") + "° / " + d.optString("tmin") + "°"
                    textSize = 12f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                })
                strip.addView(dayCol, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
                ))
            }
            box.addView(strip)
        }
        return box
    }

    /**
     * Hand-drawn analog clock. The face follows the hour in the shown
     * timezone: daytime (6:00-17:59) is a white face with black hands,
     * night is a black face with white hands; the second hand is
     * yellow in both. Ticks once a second while attached.
     */
    private inner class AnalogClockView(context: android.content.Context) : View(context) {
        private val handler = Handler(Looper.getMainLooper())
        private val tick = object : Runnable {
            override fun run() {
                invalidate()
                handler.postDelayed(this, 1000L - (System.currentTimeMillis() % 1000L))
            }
        }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            handler.post(tick)
        }

        override fun onDetachedFromWindow() {
            handler.removeCallbacks(tick)
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val tz = clockTimeZone()
            val cal = Calendar.getInstance(tz)
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val minute = cal.get(Calendar.MINUTE)
            val second = cal.get(Calendar.SECOND)
            val day = hour in 6..17
            val faceColor = if (day) 0xFFF5F5F7.toInt() else 0xFF000000.toInt()
            val handColor = if (day) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
            val tickColor = if (day) 0x66111111 else 0x66FFFFFF
            val cx = width / 2f
            val cy = height / 2f
            val r = min(width, height) / 2f - dp(2)
            val skeuo = theme.clockStyle == "skeuo"
            paint.style = Paint.Style.FILL
            if (skeuo) {
                paint.shader = android.graphics.RadialGradient(
                    cx, cy - r * 0.35f, r * 1.3f,
                    intArrayOf(
                        if (day) 0xFFFFFFFF.toInt() else 0xFF2A2A2E.toInt(),
                        faceColor,
                        if (day) 0xFFD9D9DE.toInt() else 0xFF000000.toInt(),
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            paint.color = faceColor
            canvas.drawCircle(cx, cy, r, paint)
            paint.shader = null
            // A subtle rim ring around the dial's edge.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(2).toFloat()
            paint.color = if (day) 0xFFC9C9CE.toInt() else 0xFF3A3A3E.toInt()
            canvas.drawCircle(cx, cy, r - dp(1), paint)
            if (skeuo) {
                paint.strokeWidth = dp(1).toFloat()
                paint.color = if (day) 0x8CFFFFFF.toInt() else 0x40FFFFFF
                canvas.drawCircle(cx, cy, r - dp(3), paint)
            }
            paint.style = Paint.Style.FILL
            paint.color = tickColor.toInt()
            for (i in 0 until 60) {
                val ang = Math.toRadians(i * 6.0)
                val long = i % 5 == 0
                val inner = r - if (long) dp(11) else dp(6)
                paint.strokeWidth = if (long) dp(2).toFloat() else dp(1).toFloat()
                canvas.drawLine(
                    cx + (inner * kotlin.math.sin(ang)).toFloat(),
                    cy - (inner * kotlin.math.cos(ang)).toFloat(),
                    cx + ((r - dp(3)) * kotlin.math.sin(ang)).toFloat(),
                    cy - ((r - dp(3)) * kotlin.math.cos(ang)).toFloat(),
                    paint,
                )
            }
            // Hour numerals inside the tick ring (owner's request).
            // Big dials get all twelve; small ones only 12/3/6/9;
            // tiny ones none.
            val numbers = when {
                r >= dp(64) -> (1..12).toList()
                r >= dp(36) -> listOf(12, 3, 6, 9)
                else -> emptyList()
            }
            if (numbers.isNotEmpty()) {
                paint.style = Paint.Style.FILL
                paint.color = handColor
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = r * if (numbers.size == 12) 0.20f else 0.26f
                paint.typeface = Typeface.DEFAULT_BOLD
                val dist = r - dp(11) - paint.textSize * 0.62f
                val fm = paint.fontMetrics
                val yOff = -(fm.ascent + fm.descent) / 2f
                for (h in numbers) {
                    val ang = Math.toRadians((h % 12) * 30.0)
                    canvas.drawText(
                        h.toString(),
                        cx + (dist * kotlin.math.sin(ang)).toFloat(),
                        cy - (dist * kotlin.math.cos(ang)).toFloat() + yOff,
                        paint,
                    )
                }
                paint.typeface = Typeface.DEFAULT
            }
            fun hand(angleDeg: Double, length: Float, widthDp: Int, color: Int) {
                val ang = Math.toRadians(angleDeg)
                paint.color = color
                paint.strokeWidth = dp(widthDp).toFloat()
                paint.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(
                    cx, cy,
                    cx + (length * kotlin.math.sin(ang)).toFloat(),
                    cy - (length * kotlin.math.cos(ang)).toFloat(),
                    paint,
                )
            }
            if (skeuo) {
                canvas.save()
                canvas.translate(dp(1).toFloat(), dp(2).toFloat())
                hand((hour % 12 + minute / 60.0) * 30.0, r * 0.52f, 6, 0x59000000)
                hand((minute + second / 60.0) * 6.0, r * 0.78f, 4, 0x59000000)
                canvas.restore()
            }
            hand((hour % 12 + minute / 60.0) * 30.0, r * 0.52f, 6, handColor)
            hand((minute + second / 60.0) * 6.0, r * 0.78f, 4, handColor)
            hand(second * 6.0, r * 0.86f, 2, settingSecondColor())
            paint.style = Paint.Style.FILL
            paint.color = settingSecondColor()
            canvas.drawCircle(cx, cy, dp(4).toFloat(), paint)
            if (skeuo) {
                paint.shader = android.graphics.LinearGradient(
                    0f, cy - r, 0f, cy + r * 0.1f,
                    intArrayOf(0x38FFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                paint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(cx, cy, r - dp(2), paint)
                paint.shader = null
            }
        }
    }

    /** Japan's national holidays for [year] as (month*100+day) -> name,
     *  including substitute holidays (振替休日) and citizens' holidays
     *  (国民の休日). Equinox days use the standard approximation
     *  (valid 1980-2099). */
    private fun japaneseHolidays(year: Int): Map<Int, String> {
        val byDoy = HashMap<Int, String>()
        fun calOfYear(doyValue: Int): Calendar = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.DAY_OF_YEAR, doyValue)
        }
        fun doyOf(month: Int, day: Int): Int {
            val c = Calendar.getInstance()
            c.set(year, month - 1, day)
            return c.get(Calendar.DAY_OF_YEAR)
        }
        fun nthMonday(month: Int, n: Int): Int {
            val c = Calendar.getInstance()
            c.set(year, month - 1, 1)
            val firstDow = c.get(Calendar.DAY_OF_WEEK)
            return 1 + (Calendar.MONDAY - firstDow + 7) % 7 + (n - 1) * 7
        }
        fun add(month: Int, day: Int, name: String) {
            byDoy[doyOf(month, day)] = name
        }
        add(1, 1, "元日")
        add(1, nthMonday(1, 2), "成人の日")
        add(2, 11, "建国記念の日")
        add(2, 23, "天皇誕生日")
        add(3, (20.8431 + 0.242194 * (year - 1980)).toInt() - (year - 1980) / 4, "春分の日")
        add(4, 29, "昭和の日")
        add(5, 3, "憲法記念日")
        add(5, 4, "みどりの日")
        add(5, 5, "こどもの日")
        add(7, nthMonday(7, 3), "海の日")
        add(8, 11, "山の日")
        add(9, nthMonday(9, 3), "敬老の日")
        add(9, (23.2488 + 0.242194 * (year - 1980)).toInt() - (year - 1980) / 4, "秋分の日")
        add(10, nthMonday(10, 2), "スポーツの日")
        add(11, 3, "文化の日")
        add(11, 23, "勤労感謝の日")
        // Substitute holidays: a holiday on a Sunday moves to the next
        // day that is not itself a holiday.
        for (d in byDoy.keys.toList()) {
            if (calOfYear(d).get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
                var sub = d + 1
                while (byDoy.containsKey(sub)) sub++
                byDoy[sub] = "振替休日"
            }
        }
        // Citizens' holidays: a weekday sandwiched by two holidays.
        val snapshot = byDoy.keys.toSet()
        for (d in snapshot) {
            val mid = d + 1
            if (!snapshot.contains(mid) && snapshot.contains(d + 2)) {
                val dow = calOfYear(mid).get(Calendar.DAY_OF_WEEK)
                if (dow != Calendar.SATURDAY && dow != Calendar.SUNDAY) {
                    byDoy[mid] = "国民の休日"
                }
            }
        }
        val out = HashMap<Int, String>()
        for ((d, name) in byDoy) {
            val c = calOfYear(d)
            out[(c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)] = name
        }
        return out
    }

    private fun builtinCalendarCard(compact: Boolean = false, fill: Boolean = false): View {
        // The calendar follows the system theme: dark mode gets the
        // black-based card, light mode a white-based one. Compact mode
        // shrinks the type and rows so a 2x2 home placement still fits
        // the whole month.
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val box = if (dark) {
            builtinCardBase("calendar")
        } else {
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(0x00FFFFFF or ((0xE6 * widgetOpacity("calendar") / 100) shl 24))
                    cornerRadius = dp(24).toFloat()
                }
                setPadding(dp(18), dp(14), dp(18), dp(14))
            }
        }
        if (compact) box.setPadding(dp(10), dp(8), dp(10), dp(8))
        val titleColor = if (dark) Color.WHITE else 0xFF1B1B1E.toInt()
        val sunColor = if (dark) 0xFFFF6B60.toInt() else 0xFFD70015.toInt()
        val satColor = if (dark) 0xFF6CB4FF.toInt() else 0xFF0066CC.toInt()
        val dimColor = if (dark) 0x99FFFFFF.toInt() else 0x991B1B1E.toInt()
        val dayColor = if (dark) 0xDDFFFFFF.toInt() else 0xDD1B1B1E.toInt()
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        val today = cal.get(Calendar.DAY_OF_MONTH)
        val holidays = japaneseHolidays(year)
        box.addView(TextView(this).apply {
            text = "${year}年${month + 1}月"
            textSize = if (compact) 13f else 15f
            setTextColor(titleColor)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, if (compact) dp(3) else dp(6))
        })
        val todayHoliday = holidays[(month + 1) * 100 + today]
        if (!compact && todayHoliday != null) {
            box.addView(TextView(this).apply {
                text = todayHoliday
                textSize = 11f
                setTextColor(sunColor)
                setPadding(0, 0, 0, dp(4))
            })
        }
        val grid = GridLayout(this).apply { columnCount = 7 }
        val weekNames = listOf(L("日", "Sun"), L("月", "Mon"), L("火", "Tue"), L("水", "Wed"), L("木", "Thu"), L("金", "Fri"), L("土", "Sat"))
        for ((i, w) in weekNames.withIndex()) {
            grid.addView(TextView(this).apply {
                text = w
                textSize = if (compact) 9f else 11f
                gravity = Gravity.CENTER
                setTextColor(when (i) {
                    0 -> sunColor
                    6 -> satColor
                    else -> dimColor
                })
            }, GridLayout.LayoutParams().apply {
                width = 0
                height = if (fill) 0 else if (compact) dp(15) else dp(22)
                if (fill) rowSpec = GridLayout.spec(0, 0.7f)
                columnSpec = GridLayout.spec(i, 1f)
            })
        }
        cal.set(year, month, 1)
        val firstDow = cal.get(Calendar.DAY_OF_WEEK) - 1
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        var cellIndex = 0
        fun addDayCell(label: String, isToday: Boolean, isHoliday: Boolean) {
            val colIdx = cellIndex % 7
            val tv = TextView(this).apply {
                text = label
                textSize = if (compact) 11f else 13f
                gravity = Gravity.CENTER
                setTextColor(when {
                    isToday -> Color.WHITE
                    isHoliday -> sunColor
                    colIdx == 0 -> sunColor
                    colIdx == 6 -> satColor
                    else -> dayColor
                })
                if (isToday) {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(0xFF0A84FF.toInt())
                    }
                    typeface = Typeface.DEFAULT_BOLD
                }
            }
            grid.addView(tv, GridLayout.LayoutParams().apply {
                width = 0
                height = if (fill) 0 else if (compact) dp(19) else dp(30)
                if (fill) rowSpec = GridLayout.spec(cellIndex / 7 + 1, 1f)
                columnSpec = GridLayout.spec(colIdx, 1f)
            })
            cellIndex++
        }
        repeat(firstDow) { addDayCell("", false, false) }
        for (d in 1..daysInMonth) {
            addDayCell(d.toString(), d == today, holidays.containsKey((month + 1) * 100 + d))
        }
        box.addView(grid, if (fill) {
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0,
            ).apply { weight = 1f }
        } else {
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        })
        return box
    }

    private fun confirmRemoveBuiltin(type: String) {
        AlertDialog.Builder(this)
            .setTitle(L("ウィジェットを削除", "Remove Widget"))
            .setMessage(L("このウィジェットをページから外します", "Remove this widget from this page"))
            .setPositiveButton(L("削除", "Delete")) { _, _ ->
                builtinWidgets.remove(type)
                saveBuiltinWidgets()
                refreshWidgets()
            }
            .setNegativeButton(L("キャンセル", "Cancel"), null)
            .show()
    }

    /** A 2.5 s hold on a widget-page widget grabs it into height-resize
     *  mode (replacing the old long-press delete; the resize frame has
     *  its own delete pill). */
    private fun attachPageWidgetHold(view: View, id: Int, wrap: View) {
        val handler = Handler(Looper.getMainLooper())
        var stillDown = false
        var downX = 0f
        var downY = 0f
        val slop = dp(14).toFloat()
        view.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    stillDown = true
                    downX = ev.x
                    downY = ev.y
                    handler.postDelayed({
                        if (stillDown && resizeOverlay == null) {
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            enterPageWidgetResize(id, wrap)
                        }
                    }, 2500)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) {
                        stillDown = false
                        handler.removeCallbacksAndMessages(null)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    stillDown = false
                    handler.removeCallbacksAndMessages(null)
                }
            }
            false
        }
    }

    /** Height resize for a widget-page widget: drag the bottom bar in
     *  90 dp steps; the pills inside commit or delete. */
    private fun enterPageWidgetResize(id: Int, wrap: View) {
        if (resizeOverlay != null) return
        val wrapLoc = IntArray(2)
        wrap.getLocationOnScreen(wrapLoc)
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val startX = wrapLoc[0] - rootLoc[0]
        val startY = wrapLoc[1] - rootLoc[1]
        val width = wrap.width
        val density = resources.displayMetrics.density
        var heightDp = ((wrap.height / density).roundToInt() / 90 * 90).coerceIn(90, 540)
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x33000000)
            isClickable = true
            setOnClickListener { exitResizeMode() }
        }
        val frame = FrameLayout(this).apply {
            isClickable = true
            background = GradientDrawable().apply {
                setColor(0x00000000)
                setStroke(dp(2), 0xFF0A84FF.toInt())
                cornerRadius = dp(12).toFloat()
            }
        }
        val frameParams = FrameLayout.LayoutParams(width, dp(heightDp)).apply {
            leftMargin = startX
            topMargin = startY
        }
        overlay.addView(frame, frameParams)
        val label = TextView(this).apply {
            text = L("高さ ${heightDp}dp", "Height ${heightDp}dp")
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(0xCC0A84FF.toInt())
                cornerRadius = dp(12).toFloat()
            }
        }
        frame.addView(label, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { gravity = Gravity.CENTER })
        fun pill(text: String, gravityFlag: Int, action: () -> Unit) {
            val tv = TextView(this).apply {
                this.text = text
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = GradientDrawable().apply {
                    setColor(0xE63A3A3E.toInt())
                    cornerRadius = dp(14).toFloat()
                }
                setOnClickListener { action() }
            }
            frame.addView(tv, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = gravityFlag
                setMargins(dp(6), dp(6), dp(6), dp(6))
            })
        }
        pill(L("削除", "Delete"), Gravity.TOP or Gravity.START) {
            exitResizeMode()
            widgetHost.deleteAppWidgetId(id)
            saveWidgetIds(loadWidgetIds().apply { remove(id) })
            usage.edit().remove("widget_h:$id").apply()
            refreshWidgets()
        }
        pill(L("完了", "Done"), Gravity.TOP or Gravity.END) {
            usage.edit().putInt("widget_h:$id", heightDp).apply()
            exitResizeMode()
            refreshWidgets()
        }
        // The resize bar itself: a full-width grip along the bottom edge.
        val bar = TextView(this).apply {
            text = "↕"
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(0xCC0A84FF.toInt())
                cornerRadius = dp(10).toFloat()
            }
        }
        frame.addView(bar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(28),
        ).apply {
            gravity = Gravity.BOTTOM
            setMargins(dp(10), 0, dp(10), dp(6))
        })
        bar.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_MOVE -> {
                    val want = ((ev.rawY - rootLoc[1] - startY) / density).roundToInt()
                    heightDp = (want / 90 * 90).coerceIn(90, 540)
                    frameParams.height = dp(heightDp)
                    frame.layoutParams = frameParams
                    label.text = L("高さ ${heightDp}dp", "Height ${heightDp}dp")
                }
            }
            true
        }
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        resizeOverlay = overlay
    }

    private fun confirmRemoveWidget(id: Int) {
        AlertDialog.Builder(this)
            .setTitle(L("ウィジェットを削除", "Remove Widget"))
            .setMessage(L("このウィジェットをページから外します", "Remove this widget from this page"))
            .setPositiveButton(L("削除", "Delete")) { _, _ ->
                widgetHost.deleteAppWidgetId(id)
                saveWidgetIds(loadWidgetIds().apply { remove(id) })
                refreshWidgets()
            }
            .setNegativeButton(L("キャンセル", "Cancel"), null)
            .show()
    }

    // ---- pages --------------------------------------------------------------

    private fun buildPages() {
        val inner = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pager.addView(inner, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        pagerInner = inner
        rebuildPages()
    }

    // ---- home layout (apps & folders, persisted) ------------------------------

    private fun entryFor(pkg: String): AppEntry? = apps.firstOrNull { it.packageName == pkg }

    // The dock holds four slots of the same item kinds as the home layout
    // (apps and folders), persisted alongside it; its packages are claimed
    // first so the home layout never duplicates them.
    private var dockItems: MutableList<HomeItem?> = mutableListOf(null, null, null, null)
    private var dockPkgs: Set<String> = emptySet()
    private var dockBox: LinearLayout? = null
    private var dockReflectView: DockReflectView? = null
    private var dockFloorView: View? = null

    private fun loadDock() {
        val byPkg = apps.associateBy { it.packageName }
        val items = MutableList<HomeItem?>(4) { null }
        val raw = usage.getString("dock_v1", null)
        if (raw.isNullOrEmpty()) {
            val defaults = dockEntries()
            for (i in defaults.indices) {
                if (i < 4) items[i] = HomeItem.AppItem(defaults[i])
            }
        } else {
            val seenLocal = mutableSetOf<String>()
            val parts = raw.split(";")
            for (i in 0 until 4) {
                val part = parts.getOrNull(i) ?: continue
                when {
                    part.startsWith("a:") -> {
                        val e = byPkg[part.substring(2)]
                        if (e != null && seenLocal.add(e.packageName)) {
                            items[i] = HomeItem.AppItem(e)
                        }
                    }
                    part.startsWith("f:") -> {
                        val bits = part.split(":", limit = 4)
                        if (bits.size == 4) {
                            val name = try {
                                String(Base64.decode(bits[2], Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
                            } catch (e: Exception) { L("フォルダ", "Folder") }
                            val members = bits[3].split(",").mapNotNull { byPkg[it] }
                                .filter { seenLocal.add(it.packageName) }
                            if (members.size >= 2) {
                                items[i] = HomeItem.FolderItem(
                                    bits[1], name,
                                    members.map { it.packageName }.toMutableList(),
                                )
                            } else {
                                members.firstOrNull()?.let { items[i] = HomeItem.AppItem(it) }
                            }
                        }
                    }
                }
            }
        }
        dockItems = items
        val pkgs = mutableSetOf<String>()
        for (item in items) {
            when (item) {
                is HomeItem.AppItem -> pkgs.add(item.entry.packageName)
                is HomeItem.FolderItem -> pkgs.addAll(item.pkgs)
                else -> { }
            }
        }
        dockPkgs = pkgs
    }

    private fun saveDock() {
        val sb = StringBuilder()
        for (i in 0 until 4) {
            if (i > 0) sb.append(";")
            when (val item = dockItems.getOrNull(i)) {
                is HomeItem.AppItem -> sb.append("a:").append(item.entry.packageName)
                is HomeItem.FolderItem -> {
                    val nameB64 = Base64.encodeToString(
                        item.name.toByteArray(Charsets.UTF_8),
                        Base64.URL_SAFE or Base64.NO_WRAP,
                    )
                    sb.append("f:").append(item.id).append(":").append(nameB64)
                        .append(":").append(item.pkgs.joinToString(","))
                }
                else -> sb.append("-")
            }
        }
        usage.edit().putString("dock_v1", sb.toString()).apply()
    }

    /** Folder definitions live in whichever list holds the folder, so
     *  layout mutations persist both stores. */
    private fun persistLayout() {
        saveLayout()
        saveDock()
    }

    private fun loadLayout() {
        layout = mutableListOf()
        layoutSlots = mutableMapOf()
        val byPkg = apps.associateBy { it.packageName }
        val seen = mutableSetOf<String>()
        seen.addAll(dockPkgs)
        val raw = usage.getString("layout_v1", null)
        if (raw.isNullOrEmpty()) {
            for (e in apps) {
                val item = HomeItem.AppItem(e)
                layout.add(item)
                setSlot(item, appendedSlot())
            }
            return
        }
        // Items may carry an "@<slot>" suffix (free placement). Older
        // saves and backups have none: they take sequential slots in
        // file order, which reproduces the packed layout they came from.
        var nextSeq = 0
        fun claimSlot(wanted: Int?): Int {
            var s = wanted ?: nextSeq
            if (s < 0 || layoutSlots.values.contains(s)) s = firstFreeSlot(maxOf(s, 0))
            nextSeq = maxOf(nextSeq, s + 1)
            return s
        }
        for (part in raw.split(";")) {
            val atIdx = part.lastIndexOf('@')
            val body = if (atIdx > 0) part.substring(0, atIdx) else part
            val slot = if (atIdx > 0) part.substring(atIdx + 1).toIntOrNull() else null
            when {
                body.startsWith("a:") -> {
                    val e = byPkg[body.substring(2)]
                    if (e != null && seen.add(e.packageName)) {
                        val item = HomeItem.AppItem(e)
                        layout.add(item)
                        setSlot(item, claimSlot(slot))
                    }
                }
                body.startsWith("w:") -> {
                    val bits = body.split(":")
                    if (bits.size == 3) {
                        val wid = bits[1].toIntOrNull()
                        val dims = bits[2].split("x")
                        val cols = dims.getOrNull(0)?.toIntOrNull()?.coerceIn(1, COLUMNS) ?: 2
                        val rows = dims.getOrNull(1)?.toIntOrNull()?.coerceIn(1, ROWS) ?: 2
                        if (wid != null &&
                            layout.none { it is HomeItem.WidgetItem && it.widgetId == wid } &&
                            widgetManager.getAppWidgetInfo(wid) != null
                        ) {
                            val item = HomeItem.WidgetItem(wid, cols, rows)
                            layout.add(item)
                            setSlot(item, claimSlot(slot))
                        }
                    }
                }
                body.startsWith("b:") -> {
                    val bits = body.split(":")
                    if (bits.size == 3) {
                        val type = bits[1]
                        val dims = bits[2].split("x")
                        val cols = dims.getOrNull(0)?.toIntOrNull()?.coerceIn(1, COLUMNS) ?: 2
                        val rows = dims.getOrNull(1)?.toIntOrNull()?.coerceIn(1, ROWS) ?: 2
                        if ((type == "clock" || type == "aclock" || type == "calendar" || type == "weather" || type == "system" || type == "media" || type == "sysring" || type == "systext" || type == "netgraph" || type == "nettext" || type == "todo" || type == "memo" || type == "sticky" || type == "calc" || type == "battery" || type == "wifi" || type == "volume" || type == "photo" || type == "stocks") &&
                            layout.none { it is HomeItem.BuiltinItem && it.type == type }
                        ) {
                            val item = HomeItem.BuiltinItem(type, cols, rows)
                            layout.add(item)
                            setSlot(item, claimSlot(slot))
                        }
                    }
                }
                body.startsWith("f:") -> {
                    val bits = body.split(":", limit = 4)
                    if (bits.size == 4) {
                        val name = try {
                            String(Base64.decode(bits[2], Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
                        } catch (e: Exception) { L("フォルダ", "Folder") }
                        val members = bits[3].split(",").mapNotNull { byPkg[it] }
                            .filter { seen.add(it.packageName) }
                        if (members.size >= 2) {
                            val item = HomeItem.FolderItem(bits[1], name, members.map { it.packageName }.toMutableList())
                            layout.add(item)
                            setSlot(item, claimSlot(slot))
                        } else {
                            members.forEach { e ->
                                val item = HomeItem.AppItem(e)
                                layout.add(item)
                                setSlot(item, claimSlot(null))
                            }
                        }
                    }
                }
            }
        }
        // Apps installed since the layout was saved join at the end.
        for (e in apps) {
            if (seen.add(e.packageName)) {
                val item = HomeItem.AppItem(e)
                layout.add(item)
                setSlot(item, appendedSlot())
            }
        }
        // The launcher's own shortcut always has a place on the
        // layout (tapping it opens the settings page). Hiding it is
        // a separate display filter, so this never fights the user.
        val selfEntry = byPkg[packageName]
        if (selfEntry != null && packageName !in dockPkgs &&
            layout.none { it is HomeItem.AppItem && it.entry.packageName == packageName } &&
            layout.none { it is HomeItem.FolderItem && packageName in it.pkgs }) {
            val item = HomeItem.AppItem(selfEntry)
            layout.add(item)
            setSlot(item, appendedSlot())
            saveLayout()
        }
    }

    private fun saveLayout() {
        val sb = StringBuilder()
        for (item in layout.sortedBy { slotOf(it) }) {
            if (sb.isNotEmpty()) sb.append(";")
            when (item) {
                is HomeItem.AppItem -> sb.append("a:").append(item.entry.packageName)
                is HomeItem.FolderItem -> {
                    val nameB64 = Base64.encodeToString(
                        item.name.toByteArray(Charsets.UTF_8),
                        Base64.URL_SAFE or Base64.NO_WRAP,
                    )
                    sb.append("f:").append(item.id).append(":").append(nameB64)
                        .append(":").append(item.pkgs.joinToString(","))
                }
                is HomeItem.WidgetItem -> {
                    sb.append("w:").append(item.widgetId).append(":")
                        .append(item.cols).append("x").append(item.rows)
                }
                is HomeItem.BuiltinItem -> {
                    sb.append("b:").append(item.type).append(":")
                        .append(item.cols).append("x").append(item.rows)
                }
            }
            sb.append("@").append(slotOf(item))
        }
        usage.edit().putString("layout_v1", sb.toString()).apply()
    }

    private fun nextFolderId(): String {
        val n = usage.getInt("folder_seq", 0) + 1
        usage.edit().putInt("folder_seq", n).apply()
        return "f$n"
    }

    /** Layout items as rendered, in slot order: hidden apps drop out
     *  (also inside folders). */
    private fun visibleItems(): List<HomeItem> {
        val sorted = layout.sortedBy { slotOf(it) }
        val hidden = loadHidden()
        if (hidden.isEmpty() || settingShowHidden()) return sorted
        return sorted.filter { item ->
            when (item) {
                is HomeItem.AppItem -> item.entry.packageName !in hidden
                is HomeItem.FolderItem -> item.pkgs.any { it !in hidden }
                is HomeItem.WidgetItem -> true
                is HomeItem.BuiltinItem -> true
            }
        }
    }

    /** (Re)builds widget page + grid pages + library. Grid pages follow the
     *  saved layout; the library and search keep the full app list so hidden
     *  apps can be found and unhidden from their long-press menu. */
    /** Clears view animations on a whole subtree, whatever view they were
     *  started on. The tag-based jiggle walk can miss a cell whose
     *  animation outlived the walk (the dock kept jiggling after edit
     *  mode ended), so state changes also sweep the dock directly. */
    private fun clearAnimationsDeep(v: View?) {
        if (v == null) return
        v.clearAnimation()
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) clearAnimationsDeep(v.getChildAt(i))
        }
    }

    /** Records uncaught exceptions into prefs so the next launch can
     *  show the stack trace (a launcher crash otherwise leaves no
     *  user-visible evidence at all). */
    private fun installCrashReporter() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                getSharedPreferences("usage", MODE_PRIVATE).edit()
                    .putString("last_crash", android.util.Log.getStackTraceString(error))
                    .commit()
            } catch (e: Exception) { }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun rebuildPages() {
        if (::pager.isInitialized && pager.height > 0) {
            rowHeightPx = pager.height / ROWS
        }
        val inner = pagerInner ?: return
        // Every cell is about to be recreated, so the count-badge
        // registry starts over (new cells re-register themselves).
        countBadges.clear()
        // Self-heal: an item that somehow reached the grid without a
        // slot would otherwise read as Int.MAX_VALUE and explode the
        // page count.
        for (item in layout) {
            if (itemKey(item) !in layoutSlots) {
                val span = spanOf(item)
                setSlot(item, if (span != null) {
                    firstFreeRect(span.first, span.second)
                } else {
                    appendedSlot()
                })
            }
        }
        // A finished drag always clears its snapshot via cancelDrag, but
        // if one ever lingers it renders as an untouchable ghost icon;
        // a rebuild with no drag active is the safe moment to sweep it.
        if (dragView == null) dragLayer?.removeAllViews()
        // The widget and library pages are reused as-is: rebuilding them on
        // every drop (AppWidgetHostViews, all library cards) made the whole
        // home visibly blink out for a moment. Only the grid pages change.
        val widget = widgetPageView ?: buildWidgetPage().also { widgetPageView = it }
        val library = libraryPageView ?: buildLibraryPage().also { libraryPageView = it }
        inner.removeAllViews()
        // Badge registries keep stale (detached) views after a rebuild; the
        // consumers filter by isAttachedToWindow, and the dock's badges are
        // registered once and must survive grid rebuilds.
        val visible = visibleItems()
        val bySlot = visible.associateBy { slotOf(it) }
        val perPage = COLUMNS * ROWS
        // Pages follow the furthest placed item, not the item count:
        // free placement can leave a sparse last page.
        val maxSlot = visible.maxOfOrNull { lastSlotOf(it) } ?: -1
        gridPages = maxOf(1, maxSlot / perPage + 1)
        inner.addView(widget)
        for (p in 0 until gridPages) {
            val grid = GridLayout(this).apply {
                columnCount = COLUMNS
                rowCount = ROWS
                layoutParams = LinearLayout.LayoutParams(pageWidthPx, ViewGroup.LayoutParams.MATCH_PARENT)
                // Empty-space hold enters edit mode. A custom timer,
                // slower than the system long-press: a control-center
                // swipe that dwells at its start must not trip editing.
                val holdHandler = Handler(Looper.getMainLooper())
                var holdDown = false
                var holdFired = false
                var holdX = 0f
                var holdY = 0f
                setOnTouchListener { v, ev ->
                    when (ev.action) {
                        MotionEvent.ACTION_DOWN -> {
                            holdDown = true
                            holdFired = false
                            holdX = ev.x
                            holdY = ev.y
                            holdHandler.postDelayed({
                                if (holdDown && !editMode) {
                                    holdFired = true
                                    v.performHapticFeedback(
                                        HapticFeedbackConstants.LONG_PRESS)
                                    enterEditMode()
                                }
                            }, 800)
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (abs(ev.x - holdX) > dp(14) || abs(ev.y - holdY) > dp(14)) {
                                holdDown = false
                                holdHandler.removeCallbacksAndMessages(null)
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            holdDown = false
                            holdHandler.removeCallbacksAndMessages(null)
                        }
                    }
                    false
                }
                // Tapping empty home space leaves edit mode — except
                // the click that belongs to the hold which just opened
                // it (a custom timer, unlike a long-click, does not
                // consume the gesture, so the UP would exit at once).
                setOnClickListener {
                    if (holdFired) holdFired = false
                    else if (editMode) exitEditMode()
                }
            }
            // Every position gets a view — the item at its slot, or an
            // inert spacer — so rows and columns keep their geometry
            // (and child index == slot in page) wherever gaps are.
            for (i in 0 until perPage) {
                val item = bySlot[p * perPage + i]
                val cell: View = when (item) {
                    is HomeItem.AppItem -> appCell(item.entry, withLabel = true, iconDp = settingIconDp(), homeCell = true, gridCell = true)
                    is HomeItem.FolderItem -> folderCell(item)
                    is HomeItem.WidgetItem -> homeWidgetCell(item)
                    is HomeItem.BuiltinItem -> homeBuiltinCell(item)
                    null -> View(this)
                }
                val span = item?.let { spanOf(it) }
                cell.layoutParams = if (span != null) {
                    GridLayout.LayoutParams(
                        GridLayout.spec(i / COLUMNS, span.second),
                        GridLayout.spec(i % COLUMNS, span.first),
                    ).apply {
                        width = (pageWidthPx / COLUMNS) * span.first
                        height = rowH() * span.second
                    }
                } else {
                    GridLayout.LayoutParams(
                        GridLayout.spec(i / COLUMNS), GridLayout.spec(i % COLUMNS),
                    ).apply {
                        width = pageWidthPx / COLUMNS
                        height = rowH()
                    }
                }
                grid.addView(cell)
            }
            inner.addView(grid)
        }
        inner.addView(library)
        pager.pageWidthPx = pageWidthPx
        pager.pageCount = gridPages + 2
        // The dots must follow the page count of THIS rebuild; they used
        // to be built once at startup and went stale (10 dots for a
        // 7-page layout after an import).
        buildDots(gridPages)
        updateDots(
            ((pager.scrollX.toFloat() / pageWidthPx).roundToInt() - FIRST_GRID_PAGE)
                .coerceIn(0, gridPages - 1),
        )
        // If items shrank away, never leave the pager parked past the end.
        val maxPage = gridPages + 1
        val curPage = (pager.scrollX.toFloat() / pageWidthPx).roundToInt()
        if (curPage > maxPage) pager.goToPage(maxPage, smooth = false)
        fillDock()
        if (editMode) {
            applyEditVisuals()
        } else if (::dockView.isInitialized) {
            // Fresh dock cells carry no animation, but never let a stale
            // one keep the dock jiggling outside edit mode.
            clearAnimationsDeep(dockView)
        }
    }

    /** A home-grid widget: the host view fills its rectangle; in edit
     *  mode it jiggles with the other cells, its − badge removes it,
     *  and a hold picks it up to move (only onto a fully free rectangle). */
    private fun homeWidgetCell(item: HomeItem.WidgetItem): View {
        val frame = FrameLayout(this)
        frame.tag = "appcell"
        // Clickable so an edit-mode tap on the widget is consumed here
        // (resize) instead of falling through to the grid's exit-edit tap.
        frame.isClickable = true
        val info = widgetManager.getAppWidgetInfo(item.widgetId)
        if (info != null) {
            val hostView = widgetHost.createView(this, item.widgetId, info)
            hostView.setAppWidget(item.widgetId, info)
            frame.addView(hostView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }
        val badge = TextView(this).apply {
            text = "−"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xE64A4A4E.toInt())
            }
            setOnClickListener { confirmRemoveHomeWidget(item) }
        }
        frame.addView(badge, FrameLayout.LayoutParams(dp(21), dp(21)).apply {
            gravity = Gravity.START or Gravity.TOP
            setMargins(dp(2), dp(2), 0, 0)
        })
        homeBadges.add(badge)
        attachWidgetPressTiming(frame, item)
        return frame
    }

    /** A built-in widget placed on the home grid (same span, badge,
     *  drag and resize treatment as an app widget). */
    private fun homeBuiltinCell(item: HomeItem.BuiltinItem): View {
        val frame = FrameLayout(this)
        frame.tag = "appcell"
        frame.isClickable = true
        val card = when (item.type) {
            "clock" -> builtinClockCard()
            "aclock" -> builtinAnalogClockCard(
                analogSizeForSpan(item.cols, item.rows),
            )
            "weather" -> builtinWeatherCard(cols = item.cols)
            "system" -> builtinSystemCard()
            "media" -> MediaCardView(this)
            "sysring" -> builtinSysRingCard()
            "systext" -> builtinSysTextCard()
            "netgraph" -> builtinNetGraphCard()
                        "nettext" -> builtinNetTextCard()
            "todo" -> builtinTodoCard()
            "memo" -> builtinMemoCard()
            "sticky" -> builtinStickyCard()
            "calc" -> builtinCalcCard()
            "battery" -> builtinBatteryCard()
            "wifi" -> builtinWifiCard()
            "volume" -> builtinVolumeCard()
            "photo" -> builtinPhotoCard()
            "stocks" -> builtinStocksCard()
            else -> builtinCalendarCard(compact = item.cols <= 2 || item.rows <= 2, fill = true)
        }
        frame.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        val badge = TextView(this).apply {
            text = "−"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xE64A4A4E.toInt())
            }
            setOnClickListener { confirmRemoveHomeBuiltin(item) }
        }
        frame.addView(badge, FrameLayout.LayoutParams(dp(21), dp(21)).apply {
            gravity = Gravity.START or Gravity.TOP
            setMargins(dp(2), dp(2), 0, 0)
        })
        homeBadges.add(badge)
        attachWidgetPressTiming(frame, item)
        return frame
    }

    private fun analogSizeForSpan(cols: Int, rows: Int): Int {
        val cellDpW = (pageWidthPx / COLUMNS) / resources.displayMetrics.density
        val w = (cols * cellDpW - 36).toInt()
        // No caption under the dial anymore, so every size gets the room.
        val h = rows * 88 - 30
        return min(w, h).coerceAtLeast(24)
    }

    private fun confirmRemoveHomeBuiltin(item: HomeItem.BuiltinItem) {
        AlertDialog.Builder(this)
            .setTitle(L("ウィジェットを削除", "Remove Widget"))
            .setMessage(L("このウィジェットをホームから外します", "Remove this widget from the home screen"))
            .setPositiveButton(L("削除", "Delete")) { _, _ ->
                layout.removeAll { isSameItem(it, item) }
                clearSlot(item)
                saveLayout()
                rebuildPages()
            }
            .setNegativeButton(L("キャンセル", "Cancel"), null)
            .show()
    }

    /** Press handling for home-grid widgets, per the owner's split:
     *  in edit mode a single tap opens resize mode, while a hold
     *  (350 ms) picks the widget up to move it — the two never fight.
     *  Outside edit mode the widget's own touches pass through.
     *  Touches the widget's content consumes never reach here. */
    private fun attachWidgetPressTiming(frame: View, item: HomeItem) {
        val handler = Handler(Looper.getMainLooper())
        var stillDown = false
        var dragging = false
        var downTime = 0L
        var downX = 0f
        var downY = 0f
        var lastRawX = 0f
        var lastRawY = 0f
        val slop = dp(14).toFloat()
        frame.setOnTouchListener { v, ev ->
            lastRawX = ev.rawX
            lastRawY = ev.rawY
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    stillDown = true
                    dragging = false
                    downTime = ev.eventTime
                    downX = ev.x
                    downY = ev.y
                    if (editMode) {
                        handler.postDelayed({
                            if (stillDown && !dragging && resizeOverlay == null) {
                                dragging = true
                                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                beginDrag(frame, item, lastRawX, lastRawY)
                            }
                        }, 350)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) {
                        moveDrag(ev.rawX, ev.rawY)
                    } else if (editMode && resizeOverlay == null &&
                        (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop)
                    ) {
                        // Edit mode: a deliberate move picks the widget
                        // up at once (it used to cancel the pickup, so
                        // the widget only moved after an exaggerated
                        // hold-and-move).
                        dragging = true
                        handler.removeCallbacksAndMessages(null)
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        beginDrag(frame, item, lastRawX, lastRawY)
                        moveDrag(ev.rawX, ev.rawY)
                    } else if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) {
                        stillDown = false
                        handler.removeCallbacksAndMessages(null)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val wasDragging = dragging
                    val heldMs = ev.eventTime - downTime
                    stillDown = false
                    handler.removeCallbacksAndMessages(null)
                    if (wasDragging) {
                        dragging = false
                        endDrag(ev.rawX, ev.rawY)
                    } else if (editMode && heldMs < 350 && resizeOverlay == null) {
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        enterResizeMode(item, frame)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    stillDown = false
                    handler.removeCallbacksAndMessages(null)
                    if (dragging) {
                        dragging = false
                        cancelDrag()
                    }
                }
            }
            false
        }
    }

    // ---- widget resize -------------------------------------------------------

    private var resizeOverlay: View? = null
    private var resizeItem: HomeItem? = null

    private fun exitResizeMode() {
        resizeOverlay?.let { if (::root.isInitialized) root.removeView(it) }
        resizeOverlay = null
        resizeItem = null
    }

    private fun minSpanOf(item: HomeItem): Pair<Int, Int> = when (item) {
        is HomeItem.BuiltinItem -> when (item.type) {
            "clock" -> 2 to 1
            "aclock" -> 1 to 1
            "calendar" -> 2 to 2
            "weather" -> 2 to 2
            "system" -> 2 to 2
            "media" -> 2 to 2
            "sysring" -> 2 to 2
            "systext" -> 2 to 1
            "netgraph" -> 2 to 2
            "nettext" -> 2 to 1
            "todo" -> 2 to 2
            "memo" -> 2 to 1
            "sticky" -> 2 to 1
            "calc" -> 3 to 3
            "battery" -> 2 to 2
            "wifi" -> 2 to 1
            "volume" -> 2 to 2
            "photo" -> 2 to 2
            "stocks" -> 2 to 2
            else -> 3 to 2
        }
        is HomeItem.WidgetItem -> {
            val info = widgetManager.getAppWidgetInfo(item.widgetId)
            if (info == null) {
                1 to 1
            } else {
                val cellDpW = (pageWidthPx / COLUMNS) / resources.displayMetrics.density
                val mc = if (info.minWidth > 0) {
                    ceil(info.minWidth / cellDpW).toInt().coerceIn(1, COLUMNS)
                } else {
                    1
                }
                val mr = if (info.minHeight > 0) {
                    ceil(info.minHeight / (rowH() / resources.displayMetrics.density).toDouble())
                        .toInt().coerceIn(1, ROWS)
                } else {
                    1
                }
                mc to mr
            }
        }
        else -> 1 to 1
    }

    private fun rectFits(item: HomeItem, anchor: Int, cols: Int, rows: Int): Boolean {
        val col = anchor % COLUMNS
        val row = (anchor / COLUMNS) % ROWS
        if (col + cols > COLUMNS || row + rows > ROWS) return false
        val own = coveredSlots(item).toSet() + slotOf(item)
        val occupied = occupiedSlots()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val s = anchor + r * COLUMNS + c
                if (s in occupied && s !in own) return false
            }
        }
        return true
    }

    private fun setSpan(item: HomeItem, cols: Int, rows: Int) {
        val idx = layout.indexOfFirst { isSameItem(it, item) }
        if (idx < 0) return
        layout[idx] = when (item) {
            is HomeItem.WidgetItem -> item.copy(cols = cols, rows = rows)
            is HomeItem.BuiltinItem -> item.copy(cols = cols, rows = rows)
            else -> item
        }
    }

    /** Resize mode for a home-grid widget: a frame with a corner grip.
     *  Dragging the grip resizes in cell steps (clamped to what fits);
     *  the pills inside commit or delete. */
    private fun enterResizeMode(item: HomeItem, cell: View) {
        if (resizeOverlay != null) return
        val span = spanOf(item) ?: return
        val anchor = slotOf(item)
        if (anchor == Int.MAX_VALUE) return
        val anchorCol = anchor % COLUMNS
        val anchorRow = (anchor / COLUMNS) % ROWS
        val (minCols, minRows) = minSpanOf(item)
        var cols = span.first
        var rows = span.second
        val cellLoc = IntArray(2)
        cell.getLocationOnScreen(cellLoc)
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val startX = cellLoc[0] - rootLoc[0]
        val startY = cellLoc[1] - rootLoc[1]
        val cellW = pageWidthPx / COLUMNS
        val cellH = rowH()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x33000000)
            isClickable = true
            setOnClickListener { exitResizeMode() }
        }
        val frame = FrameLayout(this).apply {
            isClickable = true
            background = GradientDrawable().apply {
                setColor(0x00000000)
                setStroke(dp(2), 0xFF0A84FF.toInt())
                cornerRadius = dp(12).toFloat()
            }
        }
        val frameParams = FrameLayout.LayoutParams(cols * cellW, rows * cellH).apply {
            leftMargin = startX
            topMargin = startY
        }
        overlay.addView(frame, frameParams)
        val label = TextView(this).apply {
            text = "$cols × $rows"
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(0xCC0A84FF.toInt())
                cornerRadius = dp(12).toFloat()
            }
        }
        frame.addView(label, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { gravity = Gravity.CENTER })
        fun pill(text: String, gravityFlag: Int, action: () -> Unit): TextView =
            TextView(this).apply {
                this.text = text
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = GradientDrawable().apply {
                    setColor(0xE63A3A3E.toInt())
                    cornerRadius = dp(14).toFloat()
                }
                setOnClickListener { action() }
                frame.addView(this, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    gravity = gravityFlag
                    setMargins(dp(6), dp(6), dp(6), dp(6))
                })
            }
        pill(L("削除", "Delete"), Gravity.TOP or Gravity.START) {
            exitResizeMode()
            when (item) {
                is HomeItem.WidgetItem -> confirmRemoveHomeWidget(item)
                is HomeItem.BuiltinItem -> confirmRemoveHomeBuiltin(item)
                else -> {}
            }
        }
        pill(L("完了", "Done"), Gravity.TOP or Gravity.END) {
            setSpan(item, cols, rows)
            saveLayout()
            exitResizeMode()
            rebuildPages()
        }
        val handle = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF0A84FF.toInt())
            }
        }
        val handleBox = FrameLayout(this).apply {
            addView(handle, FrameLayout.LayoutParams(dp(22), dp(22)).apply {
                gravity = Gravity.CENTER
            })
        }
        frame.addView(handleBox, FrameLayout.LayoutParams(dp(46), dp(46)).apply {
            gravity = Gravity.BOTTOM or Gravity.END
        })
        handleBox.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_MOVE -> {
                    val wantCols = ((ev.rawX - rootLoc[0] - startX) / cellW).roundToInt()
                        .coerceIn(minCols, COLUMNS - anchorCol)
                    val wantRows = ((ev.rawY - rootLoc[1] - startY) / cellH).roundToInt()
                        .coerceIn(minRows, ROWS - anchorRow)
                    var nc = wantCols
                    while (nc > minCols && !rectFits(item, anchor, nc, wantRows)) nc--
                    var nr = wantRows
                    while (nr > minRows && !rectFits(item, anchor, nc, nr)) nr--
                    if (!rectFits(item, anchor, nc, nr)) {
                        nc = span.first
                        nr = span.second
                    }
                    cols = nc
                    rows = nr
                    frameParams.width = cols * cellW
                    frameParams.height = rows * cellH
                    frame.layoutParams = frameParams
                    label.text = "$cols × $rows"
                }
            }
            true
        }
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        resizeOverlay = overlay
        resizeItem = item
    }

    private fun confirmRemoveHomeWidget(item: HomeItem.WidgetItem) {
        AlertDialog.Builder(this)
            .setTitle(L("ウィジェットを削除", "Remove Widget"))
            .setMessage(L("このウィジェットをホームから外します", "Remove this widget from the home screen"))
            .setPositiveButton(L("削除", "Delete")) { _, _ ->
                widgetHost.deleteAppWidgetId(item.widgetId)
                layout.remove(item)
                clearSlot(item)
                saveLayout()
                rebuildPages()
            }
            .setNegativeButton(L("キャンセル", "Cancel"), null)
            .show()
    }

    private fun appCell(entry: AppEntry, withLabel: Boolean, iconDp: Int, homeCell: Boolean = false, gridCell: Boolean = false, folderContext: HomeItem.FolderItem? = null, dockIndex: Int? = null): View {
        val frame = FrameLayout(this)
        frame.tag = "appcell"
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(2))
            isClickable = true
            isFocusable = true
        }
        val icon = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(iconFor(entry))
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, view.width * theme.iconCorner)
                }
            }
        }
        // The icon sits in a wrap so the notification count badge can
        // hug its top-right corner in every cell context (grid, dock,
        // folder, library) without per-context positioning math. The
        // badge overhangs the wrap by a few dp, so clipping is off for
        // the whole cell chain (otherwise the badge's top-right gets
        // sliced off at the wrap's edge — seen on the real device).
        val iconWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(iconDp), dp(iconDp))
            clipChildren = false
            clipToPadding = false
        }
        cell.clipChildren = false
        cell.clipToPadding = false
        frame.clipChildren = false
        frame.clipToPadding = false
        if (theme.iconShadowAlpha > 0f) {
            iconWrap.addView(View(this).apply {
                background = GradientDrawable().apply {
                    setColor(0xFF000000.toInt())
                    cornerRadius = dp(iconDp) * theme.iconCorner
                }
                alpha = theme.iconShadowAlpha * 0.85f
                translationY = dp(iconDp) * theme.iconShadowDy
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }
        iconWrap.addView(icon, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        if (theme.iconGloss > 0f) {
            iconWrap.addView(View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(
                        android.graphics.Color.argb((theme.iconGloss * 0.62f * 255).toInt(), 255, 255, 255),
                        android.graphics.Color.argb((theme.iconGloss * 0.16f * 255).toInt(), 255, 255, 255),
                        android.graphics.Color.argb(0, 255, 255, 255),
                    ),
                )
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, view.width * theme.iconCorner)
                    }
                }
                isClickable = false
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }
        if (theme.iconBorderAlpha > 0f) {
            iconWrap.addView(View(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(iconDp) * theme.iconCorner
                    setColor(0x00000000)
                    setStroke(
                        kotlin.math.max(1, dp(1)),
                        (theme.iconBorderColor and 0x00FFFFFF) or
                            ((theme.iconBorderAlpha * 255).toInt() shl 24),
                    )
                }
                isClickable = false
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }
        iconWrap.addView(
            makeCountBadge { badgeCountFor(entry.packageName) },
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(19),
            ).apply {
                gravity = Gravity.END or Gravity.TOP
                setMargins(0, -dp(4), -dp(4), 0)
            },
        )
        cell.addView(iconWrap)
        if (withLabel && settingLabelSp() > 0) {
            cell.addView(TextView(this).apply {
                text = entry.label
                textSize = settingLabelSp().toFloat()
                setTextColor(theme.labelColor)
                if (theme.labelBold) typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 2
                setShadowLayer(4f, 0f, 1f, android.graphics.Color.argb((theme.labelShadow * 255).toInt(), 0, 0, 0))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(3) }
            })
        }
        val pressState = PressState()
        cell.setOnClickListener {
            when {
                pressState.suppressClick -> pressState.suppressClick = false
                editMode -> if (gridCell) toggleCheck(entry)
                else -> launch(entry, cell)
            }
        }
        attachPressTiming(cell, HomeItem.AppItem(entry), pressState, frame, gridCell || folderContext != null || dockIndex != null, folderContext, dockIndex) {
            showAppMenu(entry, folderContext)
        }
        frame.addView(cell, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        if (gridCell) {
            val check = TextView(this).apply {
                text = "✓"
                textSize = 13f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                visibility = View.GONE
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xFF0A84FF.toInt())
                }
            }
            frame.addView(check, FrameLayout.LayoutParams(dp(21), dp(21)).apply {
                gravity = Gravity.END or Gravity.TOP
                setMargins(0, dp(2), dp(2), 0)
            })
            checkBadges.add(check to entry.packageName)
        }
        if (homeCell && entry.packageName != packageName) {
            val badge = TextView(this).apply {
                text = "−"
                textSize = 15f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                visibility = View.GONE
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xE64A4A4E.toInt())
                }
                setOnClickListener { uninstall(entry) }
                // Belt and braces: also fire on the raw touch-up, in case
                // the click is being swallowed somewhere in dispatch.
                setOnTouchListener { _, ev ->
                    if (ev.action == MotionEvent.ACTION_UP) {
                        uninstall(entry)
                        true
                    } else {
                        true
                    }
                }
            }
            frame.addView(badge, FrameLayout.LayoutParams(dp(21), dp(21)).apply {
                gravity = Gravity.START or Gravity.TOP
                setMargins(dp(2), dp(2), 0, 0)
            })
            homeBadges.add(badge)
        }
        if (folderContext != null) {
            // In the folder's edit view, the badge takes the app out instead
            // of uninstalling it.
            val badge = TextView(this).apply {
                tag = "folderbadge"
                text = "−"
                textSize = 15f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                visibility = if (editMode) View.VISIBLE else View.GONE
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xE64A4A4E.toInt())
                }
                setOnClickListener { removeFromFolder(folderContext, entry) }
            }
            frame.addView(badge, FrameLayout.LayoutParams(dp(21), dp(21)).apply {
                gravity = Gravity.START or Gravity.TOP
                setMargins(dp(2), dp(2), 0, 0)
            })
        }
        if (settingShowHidden() && entry.packageName in loadHidden()) {
            frame.alpha = 0.45f
        }
        return frame
    }

    /** Shared state between a cell's touch listener and its click listener. */
    private class PressState {
        var suppressClick = false
    }

    /** Press timing, per the owner's feel:
     *  - a hold released after ~0.6 s opens the context menu (on release, so
     *    a longer hold never flashes the menu first),
     *  - holding for 2 s goes straight into edit (jiggle) mode, no menu,
     *  - in edit mode, a short hold picks the cell up for drag & drop. */
    private fun attachPressTiming(cell: View, item: HomeItem, state: PressState, frame: View, draggable: Boolean, folderCtx: HomeItem.FolderItem? = null, dockCtx: Int? = null, onMenu: () -> Unit) {
        val handler = Handler(Looper.getMainLooper())
        var stillDown = false
        var downTime = 0L
        var downX = 0f
        var downY = 0f
        var lastRawX = 0f
        var lastRawY = 0f
        var dragging = false
        val slop = dp(14).toFloat()

        fun tryPickup() {
            if (stillDown && editMode && draggable && !dragging) {
                dragging = true
                state.suppressClick = true
                cell.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                beginDrag(frame, item, lastRawX, lastRawY, folderCtx, dockCtx)
            }
        }

        cell.setOnTouchListener { v, ev ->
            lastRawX = ev.rawX
            lastRawY = ev.rawY
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    stillDown = true
                    downTime = ev.eventTime
                    downX = ev.x
                    downY = ev.y
                    dragging = false
                    if (editMode) {
                        if (draggable) handler.postDelayed({ tryPickup() }, 350)
                    } else {
                        handler.postDelayed({
                            if (stillDown && !editMode) {
                                state.suppressClick = true
                                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                // From inside a folder, keep the folder open
                                // and turn it into its edit view; from the
                                // search/library overlays, close them instead.
                                if (folderCtx == null) closeOverlays()
                                enterEditMode()
                                if (folderCtx != null) applyFolderEditPresentation()
                                // Keep holding once it jiggles -> pick the app up.
                                handler.postDelayed({ tryPickup() }, 350)
                            }
                        }, 2000)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) {
                        moveDrag(ev.rawX, ev.rawY)
                    } else if (editMode && draggable &&
                        (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop)
                    ) {
                        dragging = true
                        state.suppressClick = true
                        handler.removeCallbacksAndMessages(null)
                        cell.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        beginDrag(frame, item, lastRawX, lastRawY, folderCtx, dockCtx)
                        moveDrag(ev.rawX, ev.rawY)
                    } else if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) {
                        stillDown = false
                        handler.removeCallbacksAndMessages(null)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val heldMs = ev.eventTime - downTime
                    val wasDown = stillDown
                    stillDown = false
                    handler.removeCallbacksAndMessages(null)
                    if (dragging) {
                        dragging = false
                        endDrag(ev.rawX, ev.rawY)
                    } else if (wasDown && !editMode && heldMs >= 550) {
                        state.suppressClick = true
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onMenu()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    stillDown = false
                    handler.removeCallbacksAndMessages(null)
                    if (dragging) {
                        dragging = false
                        cancelDrag()
                    }
                }
            }
            false
        }
    }

    // ---- drag & drop (edit mode) ----------------------------------------------

    private var dragView: View? = null
    private var dragSource: View? = null
    private var dragItem: HomeItem? = null
    private var dragFolder: HomeItem.FolderItem? = null
    private var dragDockIndex: Int? = null
    private var dragGrabDX = 0f
    private var dragGrabDY = 0f
    private var dragW = 0
    private var dragH = 0
    private var dragCenterX = 0f
    private var dragCenterY = 0f
    private var edgeTurnArmed = 0
    private val dragHandler = Handler(Looper.getMainLooper())
    private var folderGridView: GridLayout? = null
    private var folderScrollView: ViewGroup? = null
    private var folderPagerView: SnapPager? = null
    private var folderPageIndex = 0
    private var hoverView: View? = null
    private var hoverFolder: HomeItem.FolderItem? = null
    private var dropIntoFolder: HomeItem.FolderItem? = null
    private val hoverHandler = Handler(Looper.getMainLooper())

    private fun beginDrag(frame: View, item: HomeItem, rawX: Float, rawY: Float, folderCtx: HomeItem.FolderItem? = null, dockCtx: Int? = null) {
        val layer = dragLayer ?: return
        if (frame.width == 0 || dragView != null) return
        val bmp = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
        frame.draw(Canvas(bmp))
        val loc = IntArray(2)
        frame.getLocationOnScreen(loc)
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val img = ImageView(this).apply {
            setImageBitmap(bmp)
            alpha = 0.92f
            scaleX = 1.08f
            scaleY = 1.08f
        }
        layer.addView(img, FrameLayout.LayoutParams(frame.width, frame.height))
        img.x = (loc[0] - rootLoc[0]).toFloat()
        img.y = (loc[1] - rootLoc[1]).toFloat()
        dragGrabDX = rawX - loc[0]
        dragGrabDY = rawY - loc[1]
        dragW = frame.width
        dragH = frame.height
        // Drops are judged by the icon's center, not the fingertip: users aim
        // with the icon they see, and the grab point sits anywhere in a cell.
        dragCenterX = rawX - dragGrabDX + dragW / 2f
        dragCenterY = rawY - dragGrabDY + dragH / 2f
        frame.visibility = View.INVISIBLE
        dragView = img
        dragSource = frame
        dragItem = item
        dragFolder = folderCtx
        dragDockIndex = dockCtx
        pager.requestDisallowInterceptTouchEvent(true)
        if (folderCtx != null) folderScrollView?.requestDisallowInterceptTouchEvent(true)
    }

    private fun moveDrag(rawX: Float, rawY: Float) {
        val img = dragView ?: return
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        img.x = rawX - dragGrabDX - rootLoc[0]
        img.y = rawY - dragGrabDY - rootLoc[1]
        dragCenterX = rawX - dragGrabDX + dragW / 2f
        dragCenterY = rawY - dragGrabDY + dragH / 2f
        if (dragFolder == null && dropIntoFolder == null && dragDockIndex == null &&
            dragItem?.let { spanOf(it) } == null
        ) {
            updateDropHover()
        }
        // Dwelling at an edge turns the page mid-drag: the screen edges on
        // the home grid, the folder card's edges inside a folder, so folder
        // members can be reordered across the folder's pages too.
        val fp = folderPagerView
        val dir = when {
            dragFolder != null && fp != null -> {
                val loc = IntArray(2)
                fp.getLocationOnScreen(loc)
                when {
                    dragCenterX < loc[0] + dp(36) -> -1
                    dragCenterX > loc[0] + fp.width - dp(36) -> 1
                    else -> 0
                }
            }
            dragFolder != null -> 0
            rawX < dp(40) -> -1
            rawX > resources.displayMetrics.widthPixels - dp(40) -> 1
            else -> 0
        }
        if (dir != edgeTurnArmed) {
            edgeTurnArmed = dir
            dragHandler.removeCallbacksAndMessages(null)
            if (dir != 0) {
                dragHandler.postDelayed({
                    if (dragView != null && edgeTurnArmed == dir) {
                        if (dragFolder != null) {
                            folderPagerView?.goToPage(folderPageIndex + dir)
                        } else {
                            val cur = (pager.scrollX.toFloat() / pageWidthPx).roundToInt()
                            pager.goToPage(cur + dir)
                        }
                        edgeTurnArmed = 0
                    }
                }, 650)
            }
        }
    }

    /** While dragging over the home grid: highlight the cell that would
     *  receive the drop, and spring-open a folder hovered for 1.5 s. */
    private fun updateDropHover() {
        val slot = slotIndexAt(dragCenterX, dragCenterY)
        val item = itemAtSlot(slot)
        val dragNow = dragItem
        val view = if (item != null && (dragNow == null || !isSameItem(item, dragNow))) {
            cellViewAt(slot)
        } else {
            null
        }
        if (view !== hoverView) {
            hoverView?.let { it.scaleX = 1f; it.scaleY = 1f }
            hoverView = view
            if (view != null) {
                view.scaleX = 1.12f
                view.scaleY = 1.12f
            }
        }
        val folder = item as? HomeItem.FolderItem
        if (folder !== hoverFolder) {
            hoverFolder = folder
            hoverHandler.removeCallbacksAndMessages(null)
            if (folder != null && dragItem is HomeItem.AppItem) {
                hoverHandler.postDelayed({
                    if (dragView != null && dropIntoFolder == null && hoverFolder === folder) {
                        dropIntoFolder = folder
                        openFolder(folder)
                    }
                }, 1500)
            }
        }
    }

    private fun cancelDrag() {
        dragSource?.visibility = View.VISIBLE
        dragLayer?.removeAllViews()
        dragView = null
        dragSource = null
        dragItem = null
        dragFolder = null
        dragDockIndex = null
        dropIntoFolder = null
        hoverView?.let { it.scaleX = 1f; it.scaleY = 1f }
        hoverView = null
        hoverFolder = null
        edgeTurnArmed = 0
        dragHandler.removeCallbacksAndMessages(null)
        hoverHandler.removeCallbacksAndMessages(null)
        pager.requestDisallowInterceptTouchEvent(false)
        folderScrollView?.requestDisallowInterceptTouchEvent(false)
    }

    private fun endDrag(rawX: Float, rawY: Float) {
        val item = dragItem ?: return
        // Spanned items only ever move within the grid: no folders, no dock.
        val folder = if (spanOf(item) != null) null else dragFolder
        val into = if (spanOf(item) != null) null else dropIntoFolder
        val fromDock = dragDockIndex
        val cx = dragCenterX
        val cy = dragCenterY
        cancelDrag()
        val dockSlot = if (folder == null && into == null && spanOf(item) == null) {
            dockSlotAt(cx, cy)
        } else {
            null
        }
        when {
            folder != null -> applyFolderDrop(folder, item, cx, cy)
            into != null -> {
                // The folder was spring-opened mid-drag: drop inside it,
                // at the hovered member position when over its grid.
                if (item is HomeItem.AppItem) {
                    val hidden = loadHidden()
                    if (hidden.remove(item.entry.packageName)) {
                        saveHidden(hidden)
                        Toast.makeText(
                            this, L("ホームに表示しました", "Shown on the Home Screen"),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                val moving = movingSetFor(item, visibleItems())
                if (moving.isNotEmpty()) {
                    val pkgs = moving.map { it.entry.packageName }
                    layout.removeAll { it is HomeItem.AppItem && it.entry.packageName in pkgs }
                    clearAppSlots(pkgs)
                    var idx = into.pkgs.size
                    val at = folderIndexAt(cx, cy)
                    if (at != null) idx = at.coerceIn(0, into.pkgs.size)
                    into.pkgs.addAll(idx, pkgs.filter { it !in into.pkgs })
                    checkedPkgs.clear()
                }
                saveLayout()
                closeOverlays()
                rebuildPages()
            }
            fromDock != null -> {
                applyDockOriginDrop(fromDock, item, dockSlot, cx, cy)
                persistLayout()
                rebuildPages()
            }
            dockSlot != null -> {
                val slotItem = dockItems[dockSlot]
                if (slotItem is HomeItem.FolderItem && item is HomeItem.AppItem) {
                    // Dropping a home app on a dock folder puts it INTO
                    // the folder, like dropping on a home folder; it must
                    // not swap places with the folder.
                    val moving = movingSetFor(item, visibleItems())
                    val pkgs = (if (moving.isNotEmpty()) moving else listOf(item))
                        .map { it.entry.packageName }
                    layout.removeAll {
                        it is HomeItem.AppItem && it.entry.packageName in pkgs
                    }
                    clearAppSlots(pkgs)
                    for (pkg in pkgs) {
                        if (pkg !in slotItem.pkgs) slotItem.pkgs.add(pkg)
                    }
                    checkedPkgs.clear()
                    persistLayout()
                    rebuildPages()
                } else {
                    applyHomeToDockSwap(item, dockSlot)
                    persistLayout()
                    rebuildPages()
                }
            }
            else -> {
                val span = spanOf(item)
                if (span != null) {
                    applyDrop(item, spanAnchorSlot(cx, cy, span.first, span.second))
                } else {
                    applyDrop(item, slotIndexAt(cx, cy))
                }
                saveLayout()
                rebuildPages()
            }
        }
    }

    /** Which dock slot (0-3) a drop point falls on, if any. The judged
     *  point is the dragged icon's center, so the dock gets a fat target
     *  that also covers the dots row just above it: a drop aimed at the
     *  dock must not fall through to the grid's last row instead. (A
     *  last-row drop's center sits ~60dp above the dock's top edge, well
     *  clear of this margin.) */
    private fun dockSlotAt(cx: Float, cy: Float): Int? {
        if (!::dockView.isInitialized || dockView.visibility != View.VISIBLE) return null
        val loc = IntArray(2)
        dockView.getLocationOnScreen(loc)
        if (cy < loc[1] - dp(28) || cy > loc[1] + dockView.height + dp(10)) return null
        if (cx < loc[0] || cx >= loc[0] + dockView.width) return null
        return ((cx - loc[0]) / (dockView.width / 4)).toInt().coerceIn(0, 3)
    }

    /** A home item dropped on the dock swaps with the dock slot's item,
     *  which takes the dragged item's exact slot on the home grid. */
    private fun applyHomeToDockSwap(item: HomeItem, slot: Int) {
        val idx = layout.indexOf(item)
        if (idx < 0) return
        val displaced = dockItems[slot]
        val itemSlot = slotOf(item)
        layout.removeAt(idx)
        clearSlot(item)
        if (displaced != null) {
            layout.add(displaced)
            setSlot(displaced, itemSlot)
        }
        dockItems[slot] = item
        if (item is HomeItem.AppItem) checkedPkgs.remove(item.entry.packageName)
    }

    /** A dock item dropped elsewhere: on the dock it swaps slots; on a
     *  home item it swaps places with it; on empty home space it simply
     *  moves there, leaving its dock slot empty. */
    private fun applyDockOriginDrop(fromSlot: Int, item: HomeItem, dockSlot: Int?, cx: Float, cy: Float) {
        if (dockSlot != null) {
            if (dockSlot != fromSlot) {
                val other = dockItems[dockSlot]
                dockItems[dockSlot] = item
                dockItems[fromSlot] = other
            }
            return
        }
        val rawSlot = rawSlotIndexAt(cx, cy)
        val target = if (rawSlot >= 0) itemAtSlot(rawSlot) else null
        if (target != null && !isSameItem(target, item) && spanOf(target) == null) {
            val tSlot = slotOf(target)
            layout.remove(target)
            clearSlot(target)
            layout.add(item)
            setSlot(item, tSlot)
            dockItems[fromSlot] = target
            unhideIfHidden(item)
            return
        }
        dockItems[fromSlot] = null
        layout.add(item)
        // A hidden item may own the target slot invisibly; it yields
        // the slot (moving to the next free one) so the drop lands
        // exactly where it was released. A widget's covered cell cannot
        // be yielded, so the drop slides to the next free slot instead.
        val dest = when {
            rawSlot < 0 -> appendedSlot()
            rawSlot in occupiedSlots() -> {
                val squatter = layout.firstOrNull {
                    spanOf(it) == null && slotOf(it) == rawSlot
                }
                if (squatter != null) {
                    setSlot(squatter, firstFreeSlot(rawSlot))
                    rawSlot
                } else {
                    firstFreeSlot(rawSlot)
                }
            }
            else -> rawSlot
        }
        setSlot(item, dest)
        unhideIfHidden(item)
    }

    /** An app dragged out of the dock onto the grid must show up there;
     *  if it was hidden (the dock shows hidden apps too), the drop is the
     *  owner's clear "I want it here", so the hide is lifted. */
    private fun unhideIfHidden(item: HomeItem) {
        val pkg = (item as? HomeItem.AppItem)?.entry?.packageName ?: return
        val hidden = loadHidden()
        if (hidden.remove(pkg)) saveHidden(hidden)
    }

    /** What travels with a drag: the dragged app alone, or the whole
     *  checked group when the dragged app is one of the checked ones. */
    private fun movingSetFor(dragged: HomeItem, visible: List<HomeItem>): List<HomeItem.AppItem> =
        when {
            dragged is HomeItem.AppItem && dragged.entry.packageName in checkedPkgs &&
                checkedPkgs.size > 1 ->
                visible.filterIsInstance<HomeItem.AppItem>()
                    .filter { it.entry.packageName in checkedPkgs }
            dragged is HomeItem.AppItem -> listOf(dragged)
            else -> emptyList()
        }

    private fun slotIndexAt(rawX: Float, rawY: Float): Int {
        val pagerLoc = IntArray(2)
        pager.getLocationOnScreen(pagerLoc)
        val xInPager = rawX - pagerLoc[0] + pager.scrollX
        // The pager's page 0 is the widget page; grid slots count from the
        // first grid page. (Forgetting this offset made every drop land one
        // page too far: folders formed with a different app, or not at all.)
        val pagerPage = (xInPager / pageWidthPx).toInt()
        val page = (pagerPage - FIRST_GRID_PAGE).coerceIn(0, gridPages - 1)
        val xInPage = xInPager - pagerPage * pageWidthPx
        val col = (xInPage / (pageWidthPx / COLUMNS)).toInt().coerceIn(0, COLUMNS - 1)
        val row = ((rawY - pagerLoc[1]) / rowH()).toInt().coerceIn(0, ROWS - 1)
        return page * COLUMNS * ROWS + row * COLUMNS + col
    }

    /** Anchor (top-left) slot for dropping a spanned item: the
     *  item's center tracks the finger, so the anchor is the
     *  center minus half the span, rounded to the nearest cell.
     *  (Using the center's own cell as the anchor made a big
     *  widget land half a span below where it looked like it was:
     *  it had to be dragged a row too far to sit in place.) */
    private fun spanAnchorSlot(rawX: Float, rawY: Float, spanCols: Int, spanRows: Int): Int {
        val pagerLoc = IntArray(2)
        pager.getLocationOnScreen(pagerLoc)
        val xInPager = rawX - pagerLoc[0] + pager.scrollX
        val pagerPage = (xInPager / pageWidthPx).toInt()
        val page = (pagerPage - FIRST_GRID_PAGE).coerceIn(0, gridPages - 1)
        val xInPage = xInPager - pagerPage * pageWidthPx
        val centerColF = xInPage / (pageWidthPx / COLUMNS)
        val centerRowF = (rawY - pagerLoc[1]) / rowH()
        val col = kotlin.math.floor(centerColF - spanCols / 2f + 0.5f).toInt()
            .coerceIn(0, COLUMNS - spanCols)
        val row = kotlin.math.floor(centerRowF - spanRows / 2f + 0.5f).toInt()
            .coerceIn(0, ROWS - spanRows)
        return page * COLUMNS * ROWS + row * COLUMNS + col
    }

    /** slotIndexAt without clamping the row into the grid: a drop in the
     *  empty band below a full page's last row yields a slot past the end
     *  of the items, which callers read as "empty space" (a move), not as
     *  the last row's app (a swap). Returns -1 above the grid / on the
     *  widget page. */
    private fun rawSlotIndexAt(rawX: Float, rawY: Float): Int {
        val pagerLoc = IntArray(2)
        pager.getLocationOnScreen(pagerLoc)
        val xInPager = rawX - pagerLoc[0] + pager.scrollX
        val pagerPage = (xInPager / pageWidthPx).toInt()
        if (pagerPage < FIRST_GRID_PAGE) return -1
        val page = pagerPage - FIRST_GRID_PAGE
        val xInPage = xInPager - pagerPage * pageWidthPx
        val col = (xInPage / (pageWidthPx / COLUMNS)).toInt().coerceIn(0, COLUMNS - 1)
        val row = ((rawY - pagerLoc[1]) / rowH()).toInt()
        if (row < 0) return -1
        return page * COLUMNS * ROWS + row * COLUMNS + col
    }

    private fun cellViewAt(slot: Int): View? {
        val inner = pagerInner ?: return null
        val perPage = COLUMNS * ROWS
        val page = slot / perPage
        if (page < 0 || page >= gridPages) return null
        val grid = inner.getChildAt(FIRST_GRID_PAGE + page) as? GridLayout ?: return null
        return grid.getChildAt(slot % perPage)
    }

    /** Same home item? App cells rebuild their AppItem wrapper on every
     *  render, so identity (===) misses self-drops; compare by package/id. */
    private fun isSameItem(a: HomeItem, b: HomeItem): Boolean = when {
        a is HomeItem.AppItem && b is HomeItem.AppItem ->
            a.entry.packageName == b.entry.packageName
        a is HomeItem.FolderItem && b is HomeItem.FolderItem -> a.id == b.id
        a is HomeItem.WidgetItem && b is HomeItem.WidgetItem -> a.widgetId == b.widgetId
        a is HomeItem.BuiltinItem && b is HomeItem.BuiltinItem -> a.type == b.type
        else -> false
    }

    /** Drop resolution on the free-placement grid: an empty slot takes
     *  the dragged item as-is (gaps are allowed), app onto app makes a
     *  folder at that slot, app onto folder joins it, a checked group
     *  travels together, and a folder dropped on an occupied slot swaps
     *  places with it. */
    private fun applyDrop(dragged: HomeItem, targetSlot: Int) {
        // Dropping an app on the home grid is also how a hidden app is
        // restored (dragged out of the App Library): a completed drop
        // always makes the dragged apps visible again.
        if (dragged is HomeItem.AppItem) {
            val hidden = loadHidden()
            val moving = movingSetFor(dragged, visibleItems())
            val pkgs = (if (moving.isNotEmpty()) moving else listOf(dragged))
                .map { it.entry.packageName }
            if (hidden.removeAll(pkgs)) {
                saveHidden(hidden)
                Toast.makeText(
                    this, L("ホームに表示しました", "Shown on the Home Screen"),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
        val visible = visibleItems()
        val dragSpan = spanOf(dragged)
        if (dragSpan != null) {
            // A spanned item (app widget / built-in) moves only onto a
            // rectangle that is fully free (its own cells aside). The
            // anchor is clamped so the rectangle fits the page: dropping
            // a 2-wide widget by its center onto the rightmost column
            // anchors it one cell left instead of refusing the drop.
            val pageBase = (targetSlot / (COLUMNS * ROWS)) * (COLUMNS * ROWS)
            val col = min(targetSlot % COLUMNS, COLUMNS - dragSpan.first)
            val row = min((targetSlot / COLUMNS) % ROWS, ROWS - dragSpan.second)
            val anchorSlot = pageBase + row * COLUMNS + col
            val own = coveredSlots(dragged).toSet() + slotOf(dragged)
            val occupied = occupiedSlots()
            val rect = mutableSetOf<Int>()
            for (r in 0 until dragSpan.second) {
                for (c in 0 until dragSpan.first) {
                    rect.add(anchorSlot + r * COLUMNS + c)
                }
            }
            // Cells owned by items that are not currently visible
            // (hidden apps, all-hidden folders) look empty, so they
            // must not silently block the drop: like the single-cell
            // yield, those owners move aside. Only a visible item in
            // the way refuses the drop.
            val visibleKeys = visibleItems().map { itemKey(it) }.toSet()
            val blockers = mutableListOf<HomeItem>()
            var blockedByVisible = false
            for (s in rect) {
                if (s !in occupied || s in own) continue
                val owner = layout.firstOrNull {
                    it !== dragged && (slotOf(it) == s || s in coveredSlots(it))
                } ?: continue
                if (spanOf(owner) != null || itemKey(owner) in visibleKeys) {
                    blockedByVisible = true
                } else if (owner !in blockers) {
                    blockers.add(owner)
                }
            }
            if (!blockedByVisible) {
                for (blocker in blockers) {
                    val usedNow = occupiedSlots()
                    var dest = 0
                    while (dest in usedNow || dest in rect) dest++
                    setSlot(blocker, dest)
                }
                setSlot(dragged, anchorSlot)
            }
            return
        }
        val target = itemAtSlot(targetSlot)
        if (target != null && spanOf(target) != null) return
        if (target == null) {
            if (dragged in layout) {
                // A hidden item may own this slot invisibly. It yields
                // the slot to the drop and moves to the next free one,
                // instead of the drop being silently nudged elsewhere
                // (the cell looks empty, so it must accept the drop).
                val squatter = layout.firstOrNull {
                    it !== dragged && slotOf(it) == targetSlot
                }
                if (squatter != null) setSlot(squatter, firstFreeSlot(targetSlot))
                setSlot(dragged, targetSlot)
            }
            return
        }
        if (isSameItem(target, dragged)) return
        val movingApps = movingSetFor(dragged, visible)
        if (movingApps.isNotEmpty() && target is HomeItem.AppItem) {
            val memberPkgs = mutableListOf(target.entry.packageName)
            for (app in movingApps) {
                if (app.entry.packageName != target.entry.packageName) {
                    memberPkgs.add(app.entry.packageName)
                }
            }
            // Never mint a folder out of a single app (a self-drop in
            // disguise); leave the checks untouched in that case too.
            if (memberPkgs.size < 2) return
            val movingPkgs = memberPkgs.filter { it != target.entry.packageName }
            layout.removeAll { item ->
                item is HomeItem.AppItem && item.entry.packageName in movingPkgs
            }
            clearAppSlots(movingPkgs)
            val idx = layout.indexOf(target)
            if (idx >= 0) {
                val tSlot = slotOf(target)
                val folderItem = HomeItem.FolderItem(
                    nextFolderId(), folderDefaultName(target.entry), memberPkgs,
                )
                layout[idx] = folderItem
                clearSlot(target)
                setSlot(folderItem, tSlot)
            }
            checkedPkgs.clear()
            return
        }
        if (movingApps.isNotEmpty() && target is HomeItem.FolderItem) {
            val movingPkgs = movingApps.map { it.entry.packageName }.toSet()
            layout.removeAll { item -> item is HomeItem.AppItem && item.entry.packageName in movingPkgs }
            clearAppSlots(movingPkgs)
            for (app in movingApps) {
                if (app.entry.packageName !in target.pkgs) target.pkgs.add(app.entry.packageName)
            }
            checkedPkgs.clear()
            return
        }
        // A folder dropped on an occupied slot swaps places with it.
        val dSlot = slotOf(dragged)
        val tSlot = slotOf(target)
        setSlot(dragged, tSlot)
        setSlot(target, dSlot)
    }

    /** A folder left with a single app dissolves back into that app. */
    private fun dissolveFolderIfNeeded(folder: HomeItem.FolderItem) {
        if (folder.pkgs.size > 1) return
        val rest = folder.pkgs.mapNotNull { entryFor(it) }
        val idx = layout.indexOf(folder)
        if (idx >= 0) {
            val fSlot = slotOf(folder)
            layout.removeAt(idx)
            clearSlot(folder)
            rest.forEachIndexed { i, e ->
                val item = HomeItem.AppItem(e)
                layout.add(item)
                setSlot(item, if (i == 0) fSlot else appendedSlot())
            }
            return
        }
        val dockIdx = dockItems.indexOfFirst { it === folder }
        if (dockIdx >= 0) {
            dockItems[dockIdx] = rest.firstOrNull()?.let { HomeItem.AppItem(it) }
        }
    }

    /** Takes an app out of its folder and puts it back on the home grid,
     *  right after the folder itself. (Dropping it from the layout entirely
     *  made it vanish until the next app start, when it resurfaced exiled
     *  on the last page.) */
    private fun takeOutOfFolder(folder: HomeItem.FolderItem, entry: AppEntry) {
        val inLayout = layout.contains(folder)
        val fSlot = slotOf(folder)
        folder.pkgs.remove(entry.packageName)
        dissolveFolderIfNeeded(folder)
        val item = HomeItem.AppItem(entry)
        layout.add(item)
        // Lands in the first free slot after the folder's own (or at the
        // end when the folder lives in the dock).
        setSlot(item, if (inLayout) firstFreeSlot(fSlot + 1) else appendedSlot())
    }

    private fun removeFromFolder(folder: HomeItem.FolderItem, entry: AppEntry) {
        takeOutOfFolder(folder, entry)
        persistLayout()
        closeOverlays()
        rebuildPages()
    }

    /** Drop inside the folder view: over the grid it reorders the members;
     *  anywhere outside the grid, the app leaves the folder to the home end. */
    private fun applyFolderDrop(folder: HomeItem.FolderItem, item: HomeItem, cx: Float, cy: Float) {
        val entry = (item as? HomeItem.AppItem)?.entry ?: return
        val dropPage = folderPageIndex
        val at = folderIndexAt(cx, cy)
        if (at != null) {
            val targetIdx = at.coerceIn(0, folder.pkgs.size - 1)
            val fromIdx = folder.pkgs.indexOf(entry.packageName)
            if (fromIdx >= 0 && targetIdx != fromIdx) {
                folder.pkgs.removeAt(fromIdx)
                folder.pkgs.add(targetIdx, entry.packageName)
            }
        } else {
            takeOutOfFolder(folder, entry)
        }
        persistLayout()
        rebuildPages()
        if ((layout.contains(folder) || dockItems.any { it === folder }) && folder.pkgs.size >= 2) {
            // Reopen on the page the drop landed on, not back at page one.
            openFolder(folder, dropPage)
        } else {
            closeOverlays()
        }
    }

    private fun folderDefaultName(entry: AppEntry): String =
        if (entry.category == ApplicationInfo.CATEGORY_UNDEFINED) L("フォルダ", "Folder")
        else categoryTitle(entry.category)

    private fun toggleCheck(entry: AppEntry) {
        val pkg = entry.packageName
        if (!checkedPkgs.add(pkg)) checkedPkgs.remove(pkg)
        refreshCheckBadges()
    }

    private fun refreshCheckBadges() {
        for ((badge, pkg) in checkBadges) {
            badge.visibility =
                if (badge.isAttachedToWindow && editMode && pkg in checkedPkgs) View.VISIBLE
                else View.GONE
        }
    }

    // ---- folders ----------------------------------------------------------------

    /** A folder on the home grid: a frosted mini-grid of its first 9 icons. */
    /** System dark mode, for theme-following surfaces. */
    private fun isDarkMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun folderCell(folder: HomeItem.FolderItem, dockIndex: Int? = null): View {
        val frame = FrameLayout(this)
        frame.tag = "appcell"
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(2))
            isClickable = true
            isFocusable = true
        }
        val hidden = loadHidden()
        val members = folder.pkgs.mapNotNull { entryFor(it) }
            .filter { it.packageName !in hidden }
        val preview = GridLayout(this).apply {
            columnCount = 3
            rowCount = 3
            setPadding(dp(6), dp(6), dp(6), dp(6))
            val tilePanel = folderPanel(14)
            if (tilePanel != null) {
                background = tilePanel
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(14).toFloat())
                    }
                }
            } else {
                background = GradientDrawable().apply {
                    // Dark mode: a blacker tile (owner's call); light keeps white.
                    setColor(if (isDarkMode()) 0x46000000 else 0x46FFFFFF)
                    cornerRadius = dp(14).toFloat()
                }
            }
        }
        // Wrapped like the app icons so the folder's badge (the sum of
        // its members' counts) hugs the preview's top-right corner.
        // Clipping off, same as the app cells, so the badge's overhang
        // is not sliced at the wrap's edge.
        val previewWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                dp(settingFolderIconDp()), dp(settingFolderIconDp()),
            )
            clipChildren = false
            clipToPadding = false
        }
        cell.clipChildren = false
        cell.clipToPadding = false
        frame.clipChildren = false
        frame.clipToPadding = false
        previewWrap.addView(preview, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        previewWrap.addView(
            makeCountBadge { folder.pkgs.sumOf { p -> badgeCountFor(p) } },
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(19),
            ).apply {
                gravity = Gravity.END or Gravity.TOP
                setMargins(0, -dp(4), -dp(4), 0)
            },
        )
        // Mini icons scale with the folder tile: (tile - padding 12 -
        // margins 6) / 3, which reproduces the original 13dp at 58dp.
        val miniDp = ((settingFolderIconDp() - 18) / 3).coerceAtLeast(9)
        for (m in members.take(9)) {
            preview.addView(ImageView(this).apply {
                setImageDrawable(iconFor(m))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = dp(miniDp)
                    height = dp(miniDp)
                    setMargins(dp(1), dp(1), dp(1), dp(1))
                }
            })
        }
        cell.addView(previewWrap)
        if (dockIndex == null && settingLabelSp() > 0) {
            cell.addView(TextView(this).apply {
                text = folder.name
                textSize = settingLabelSp().toFloat()
                setTextColor(theme.labelColor)
                if (theme.labelBold) typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 2
                setShadowLayer(4f, 0f, 1f, android.graphics.Color.argb((theme.labelShadow * 255).toInt(), 0, 0, 0))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(3) }
            })
        }
        val pressState = PressState()
        cell.setOnClickListener {
            if (pressState.suppressClick) {
                pressState.suppressClick = false
            } else {
                // In edit mode this opens the folder's edit view instead.
                openFolder(folder)
            }
        }
        attachPressTiming(cell, folder, pressState, frame, true, dockCtx = dockIndex) {
            showFolderMenu(folder, dockIndex)
        }
        frame.addView(cell, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        return frame
    }

    private fun showFolderMenu(folder: HomeItem.FolderItem, dockIndex: Int? = null) {
        closeMenu()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x40000000)
            isClickable = true
            setOnClickListener { closeMenu() }
        }
        val cardWidth = min(pageWidthPx - dp(56), dp(320))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xF22C2C2E.toInt())
                cornerRadius = dp(24).toFloat()
            }
            setPadding(0, dp(8), 0, dp(8))
            isClickable = true
        }
        overlay.addView(card, FrameLayout.LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })
        card.addView(menuRow("フォルダを開く", Color.WHITE, null) {
            closeMenu()
            openFolder(folder)
        })
        card.addView(menuRow("フォルダを解散する", 0xFFFF453A.toInt(), null) {
            closeMenu()
            val rest = folder.pkgs.mapNotNull { entryFor(it) }
            if (dockIndex != null) {
                // A dock folder dissolves into its first member (which keeps
                // the slot); the rest join the home layout at the end.
                dockItems[dockIndex] = rest.firstOrNull()?.let { HomeItem.AppItem(it) }
                rest.drop(1).forEach { e ->
                    val item = HomeItem.AppItem(e)
                    layout.add(item)
                    setSlot(item, appendedSlot())
                }
                persistLayout()
                rebuildPages()
            } else {
                val idx = layout.indexOf(folder)
                if (idx >= 0) {
                    val fSlot = slotOf(folder)
                    layout.removeAt(idx)
                    clearSlot(folder)
                    rest.forEachIndexed { i, e ->
                        val item = HomeItem.AppItem(e)
                        layout.add(item)
                        setSlot(item, if (i == 0) fSlot else appendedSlot())
                    }
                    persistLayout()
                    rebuildPages()
                }
            }
        })
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        menuOverlay = overlay
    }

    /** Switches the open folder view to its edit presentation: its icons
     *  jiggle, the take-out badges appear, and drags float above it. */
    private fun applyFolderEditPresentation() {
        val grid = folderGridView ?: return
        dragLayer?.let { root.bringChildToFront(it) }
        val cells = mutableListOf<View>()
        for (i in 0 until grid.childCount) cells.add(grid.getChildAt(i))
        animateCells(cells, true)
        for (cell in cells) {
            if (cell is ViewGroup) {
                for (j in 0 until cell.childCount) {
                    val child = cell.getChildAt(j)
                    if (child.tag == "folderbadge") child.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun clearFolderEditPresentation() {
        val grid = folderGridView ?: return
        val cells = mutableListOf<View>()
        for (i in 0 until grid.childCount) cells.add(grid.getChildAt(i))
        animateCells(cells, false)
        for (cell in cells) {
            if (cell is ViewGroup) {
                for (j in 0 until cell.childCount) {
                    val child = cell.getChildAt(j)
                    if (child.tag == "folderbadge") child.visibility = View.GONE
                }
            }
        }
    }

    /** Empty space inside a folder: while editing it just leaves edit mode
     *  (the folder stays open, back to its normal face); otherwise it
     *  closes the folder. */
    private fun onFolderEmptyTap() {
        if (editMode) exitEditMode() else closeOverlays()
    }

    /** Member index under a point inside the open folder's current 3x3
     *  page grid, or null when the point is outside that grid. The grid
     *  carries padding around the 3x3 group, and the padding ring counts
     *  as outside (a drop there takes the app out of the folder). */
    private fun folderIndexAt(cx: Float, cy: Float): Int? {
        val grid = folderGridView ?: return null
        val innerW = grid.width - grid.paddingLeft - grid.paddingRight
        val innerH = grid.height - grid.paddingTop - grid.paddingBottom
        if (innerW <= 0 || innerH <= 0) return null
        val loc = IntArray(2)
        grid.getLocationOnScreen(loc)
        val x = cx - loc[0] - grid.paddingLeft
        val y = cy - loc[1] - grid.paddingTop
        if (x < 0 || x >= innerW || y < 0 || y >= innerH) return null
        val col = (x / (innerW / 3)).toInt().coerceIn(0, 2)
        val row = (y / (innerH / 3)).toInt().coerceIn(0, 2)
        return folderPageIndex * 9 + row * 3 + col
    }

    private var blurredViews = mutableListOf<View>()

    /** Strong backdrop blur while a folder is open (API 31+): the home
     *  content behind the card melts away. The wallpaper sits behind the
     *  window where a render effect cannot reach it, so the overlay's
     *  darker scrim handles that layer. */
    private fun applyBackdropBlur() {
        clearBackdropBlur()
        // Plain-translucency style: no backdrop blur at all.
        if (!settingLiquidGlass()) return
        if (Build.VERSION.SDK_INT < 31) return
        val radius = settingBlur()
        if (radius <= 0) return
        val effect = android.graphics.RenderEffect.createBlurEffect(
            radius.toFloat(), radius.toFloat(), android.graphics.Shader.TileMode.CLAMP,
        )
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child === dragLayer || child === menuOverlay) continue
            child.setRenderEffect(effect)
            blurredViews.add(child)
        }
        // The wallpaper lives behind the window, beyond render effects:
        // blur it through the window itself so everything outside the
        // folder card melts, dock included (it rides the blurred column).
        val params = window.attributes
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        params.blurBehindRadius = dp(radius + 4)
        window.attributes = params
    }

    private fun clearBackdropBlur() {
        for (v in blurredViews) v.setRenderEffect(null)
        blurredViews.clear()
        if (Build.VERSION.SDK_INT >= 31) {
            val params = window.attributes
            if (params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND != 0) {
                params.flags = params.flags and
                    WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
                params.blurBehindRadius = 0
                window.attributes = params
            }
        }
    }

    /** The folder's contents, Launcher-OS style: a big title over a dark
     *  rounded card holding 3x3 pages of large icons; overflow spills onto
     *  further pages with dots underneath. The title is an editable field
     *  (iOS-style); renaming saves as you type. */
    private fun openFolder(folder: HomeItem.FolderItem, startPage: Int = 0) {
        closeOverlays()
        folderDirty = false
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { onFolderEmptyTap() }
        }
        val cardW = min(pageWidthPx - dp(56), dp(344))
        val cardH = dp(336)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.CENTER }
        }
        overlay.addView(col)
        if (theme.id == "builtin.rose") {
            val decor = RoseDecorView()
            decor.isClickable = false
            decor.isFocusable = false
            overlay.addView(decor, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            col.post {
                // Roses bloom ON the card's rim: measure the card
                // itself (the column also holds the title above it).
                val card = if (col.childCount > 1) col.getChildAt(1) else col
                val cl = IntArray(2)
                card.getLocationInWindow(cl)
                val ol = IntArray(2)
                overlay.getLocationInWindow(ol)
                val cx0 = (cl[0] - ol[0]).toFloat()
                val cy0 = (cl[1] - ol[1]).toFloat()
                val cw = card.width.toFloat()
                val ch = card.height.toFloat()
                decor.roses = listOf(
                    floatArrayOf(cx0, cy0, dp(22).toFloat()),
                    floatArrayOf(cx0 + cw * 0.72f, cy0, dp(16).toFloat()),
                    floatArrayOf(cx0 + cw, cy0 + ch * 0.5f, dp(15).toFloat()),
                    floatArrayOf(cx0, cy0 + ch, dp(18).toFloat()),
                )
                decor.invalidate()
            }
        }
        val nameEdit = EditText(this).apply {
            setText(folder.name)
            setSelection(text.length)
            textSize = 30f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setShadowLayer(8f, 0f, 2f, 0x90000000.toInt())
            gravity = Gravity.START
            background = null
            isSingleLine = true
            setPadding(dp(6), 0, dp(6), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val t = s?.toString()?.trim().orEmpty()
                    if (t.isNotEmpty() && t != folder.name) {
                        folder.name = t
                        persistLayout()
                        folderDirty = true
                    }
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            })
        }
        col.addView(nameEdit)
        val card = FrameLayout(this).apply {
            val cardPanel = folderPanel(theme.folderCornerDp)
            if (cardPanel != null) {
                background = cardPanel
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(theme.folderCornerDp).toFloat())
                    }
                }
            } else {
                background = GradientDrawable().apply {
                    // Dark mode: a bit blacker than the usual dark gray
                    // (owner's call); light mode keeps the current color.
                    setColor(if (isDarkMode()) 0xDB141419.toInt() else 0xDB26262B.toInt())
                    cornerRadius = dp(theme.folderCornerDp).toFloat()
                    setStroke(dp(1), 0x30FFFFFF)
                }
            }
            layoutParams = LinearLayout.LayoutParams(cardW, cardH)
        }
        col.addView(card)
        val fPager = SnapPager(this)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fPager.addView(row)
        card.addView(fPager, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        val pages = (folder.pkgs.size + 8) / 9
        val grids = mutableListOf<GridLayout>()
        for (p in 0 until pages) {
            val grid = GridLayout(this).apply {
                columnCount = 3
                rowCount = 3
                isClickable = true
                setOnClickListener { onFolderEmptyTap() }
                // Breathing room around the 3x3 group inside the card.
                setPadding(dp(22), dp(18), dp(22), dp(18))
                layoutParams = LinearLayout.LayoutParams(cardW, cardH)
            }
            for (pkg in folder.pkgs.drop(p * 9).take(9)) {
                val e = entryFor(pkg) ?: continue
                val cell = appCell(e, withLabel = true, iconDp = settingIconDp() + 2, folderContext = folder)
                cell.layoutParams = GridLayout.LayoutParams().apply {
                    width = (cardW - dp(44)) / 3
                    height = (cardH - dp(36)) / 3
                }
                grid.addView(cell)
            }
            grids.add(grid)
            row.addView(grid)
        }
        fPager.pageWidthPx = cardW
        fPager.pageCount = pages
        folderPageIndex = startPage.coerceIn(0, pages - 1)
        folderGridView = grids.getOrNull(folderPageIndex)
        folderScrollView = fPager
        folderPagerView = fPager
        val dotsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        }
        val dots = mutableListOf<TextView>()
        if (pages > 1) {
            for (p in 0 until pages) {
                val dot = TextView(this).apply {
                    text = "●"
                    textSize = 8f
                    setTextColor(if (p == folderPageIndex) Color.WHITE else 0x55FFFFFF)
                    setPadding(dp(4), 0, dp(4), 0)
                }
                dots.add(dot)
                dotsRow.addView(dot)
            }
        }
        col.addView(dotsRow)
        fPager.onPageChanged = { page ->
            folderPageIndex = page
            applyPageAnimTo(fPager)
            folderGridView = grids.getOrNull(page) ?: folderGridView
            for ((i, dot) in dots.withIndex()) {
                dot.setTextColor(if (i == page) Color.WHITE else 0x55FFFFFF)
            }
            if (editMode) applyFolderEditPresentation()
        }
        applyBackdropBlur()
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        folderOverlay = overlay
        // Gentle open (owner asked for slower / smoother): the scrim
        // fades in while the card zooms up a touch with a soft overshoot.
        val speed = settingAnimSpeed().coerceIn(0.25f, 4f)
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration((200 / speed).toLong()).start()
        col.scaleX = 0.86f
        col.scaleY = 0.86f
        col.alpha = 0f
        col.animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration((300 / speed).toLong())
            .setInterpolator(android.view.animation.OvershootInterpolator(0.7f))
            .start()
        if (folderPageIndex > 0) {
            overlay.post { fPager.goToPage(folderPageIndex, smooth = false) }
        }
        if (editMode) {
            // Edit view of the folder: icons jiggle here too, and drags must
            // float above this overlay, so the drag layer comes to the front.
            overlay.post { applyFolderEditPresentation() }
        }
    }

    private fun uninstall(entry: AppEntry) {
        if (entry.packageName == packageName) {
            // iLauncher itself is never uninstalled from its own
            // home; the only removal offered for it is hiding.
            val set = loadHidden().toMutableSet()
            set.add(entry.packageName)
            usage.edit().putString("hidden_pkgs", set.joinToString(",")).apply()
            rebuildPages()
            return
        }
        // The entry toast doubles as proof the tap reached here at all
        // (two builds shipped with a "dead" delete button whose cause —
        // tap delivery vs. intent handling — was indistinguishable).
        Toast.makeText(this, "削除画面を開きます: " + entry.label, Toast.LENGTH_SHORT).show()
        // Try the standard uninstall routes in order; the old code used
        // only ACTION_DELETE inside an empty catch, so on devices whose
        // installer does not handle it the button silently did nothing.
        // Last resort: the app's system details page (uninstall lives
        // there too). A failure now says so instead of staying silent.
        val uri = Uri.parse("package:" + entry.packageName)
        val attempts = listOf(
            Intent(Intent.ACTION_DELETE).apply {
                data = uri
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Intent.ACTION_UNINSTALL_PACKAGE).apply {
                data = uri
                putExtra(Intent.EXTRA_RETURN_RESULT, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = uri
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        var firstError: String? = null
        for (intent in attempts) {
            // Skip routes nothing on this device claims to handle.
            if (packageManager.resolveActivity(intent, 0) == null) continue
            try {
                startActivity(intent)
                return
            } catch (e: Exception) {
                if (firstError == null) firstError = e.javaClass.simpleName
                // fall through to the next route
            }
        }
        Toast.makeText(
            this,
            L("削除画面を開けませんでした", "Could not open the uninstall screen") + (firstError?.let { " ($it)" } ?: " (対応する画面がありません)"),
            Toast.LENGTH_LONG,
        ).show()
    }

    private fun roundedIcon(entry: AppEntry, sizeDp: Int): ImageView =
        roundedIconPx(entry, dp(sizeDp))

    private fun roundedIconPx(entry: AppEntry, sizePx: Int): ImageView =
        ImageView(this).apply {
            layoutParams = ViewGroup.LayoutParams(sizePx, sizePx)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(iconFor(entry))
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, view.width * theme.iconCorner)
                }
            }
        }

    // ---- dock ---------------------------------------------------------------

    /** Mirror strip under the dock icons (iOS 6 style): draws the
     *  bottom of a snapshot of the dock row, flipped and fading out.
     *  Slice-based like the Uyuni mirror — no layer tricks. */
    private inner class DockReflectView(context: android.content.Context) : View(context) {
        private var snap: android.graphics.Bitmap? = null
        private var dirty = true

        fun refresh() {
            dirty = true
            invalidate()
        }

        private fun capture() {
            val box = dockBox ?: return
            if (box.width <= 0 || box.height <= 0) return
            val bmp = android.graphics.Bitmap.createBitmap(
                box.width, box.height, android.graphics.Bitmap.Config.ARGB_8888,
            )
            box.draw(android.graphics.Canvas(bmp))
            snap = bmp
            dirty = false
        }

        private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            if (dirty) capture()
            val strength = theme.dockReflection
            if (strength <= 0f || width <= 0 || height <= 0) return
            // The shelf's front face: a darker plane under a bright edge
            // line, so the icons read as standing on a slab.
            if (theme.dockStyle == "plate") {
                val c = theme.dockColor ?: 0xFF8A8A92.toInt()
                val a = theme.dockAlpha ?: 255
                fun plateShade(f: Float): Int {
                    val r = (android.graphics.Color.red(c) * f).toInt().coerceIn(0, 255)
                    val g = (android.graphics.Color.green(c) * f).toInt().coerceIn(0, 255)
                    val b = (android.graphics.Color.blue(c) * f).toInt().coerceIn(0, 255)
                    return (r shl 16) or (g shl 8) or b or (a shl 24)
                }
                val rad = dp(theme.dockCornerDp).toFloat()
                val facePath = android.graphics.Path().apply {
                    moveTo(0f, 0f)
                    lineTo(width.toFloat(), 0f)
                    lineTo(width.toFloat(), height - rad)
                    quadTo(width.toFloat(), height.toFloat(), width - rad, height.toFloat())
                    lineTo(rad, height.toFloat())
                    quadTo(0f, height.toFloat(), 0f, height - rad)
                    close()
                }
                facePaint.shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, height.toFloat(),
                    plateShade(0.72f), plateShade(0.42f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawPath(facePath, facePaint)
                facePaint.shader = null
                facePaint.color = 0x59FFFFFF
                canvas.drawRect(0f, 0f, width.toFloat(), dp(1).toFloat(), facePaint)
            }
            val bmp = snap ?: return
            val stripH = height
            val slices = 12
            val sliceH = kotlin.math.max(1, stripH / slices)
            val scale = min(bmp.height, stripH).toFloat() / stripH
            val p = Paint()
            for (s in 0 until slices) {
                val dstTop = s * sliceH
                if (dstTop >= stripH) break
                val srcBottom = bmp.height - (dstTop * scale).toInt()
                var srcTop = bmp.height - ((dstTop + sliceH) * scale).toInt()
                if (srcTop < 0) srcTop = 0
                if (srcBottom <= srcTop) break
                val fade = 1f - s.toFloat() / slices
                p.alpha = (strength * 255f * fade).toInt().coerceIn(0, 255)
                val src = android.graphics.Rect(0, srcTop, bmp.width, srcBottom)
                val dst = android.graphics.RectF(
                    0f, dstTop.toFloat(), width.toFloat(), (dstTop + sliceH).toFloat(),
                )
                canvas.drawBitmap(bmp, src, dst, p)
            }
        }
    }

    private fun folderPanel(radiusDp: Int): android.graphics.drawable.Drawable? {
        val tex = theme.folderTexture
        val fc = theme.folderColor ?: if (tex != null) 0xFF333338.toInt() else null
        fc ?: return null
        val a = theme.folderAlpha ?: 0xDB
        fun withAlpha(c: Int) = (c and 0x00FFFFFF) or (a shl 24)
        fun shade(c: Int, f: Float): Int {
            val r = (android.graphics.Color.red(c) * f).toInt().coerceIn(0, 255)
            val g = (android.graphics.Color.green(c) * f).toInt().coerceIn(0, 255)
            val b = (android.graphics.Color.blue(c) * f).toInt().coerceIn(0, 255)
            return (r shl 16) or (g shl 8) or b
        }
        if (!theme.folderFrame) {
            return if (tex != null) {
                android.graphics.drawable.BitmapDrawable(resources, tex).apply {
                    tileModeX = android.graphics.Shader.TileMode.REPEAT
                    tileModeY = android.graphics.Shader.TileMode.REPEAT
                }
            } else if (theme.surfaceGloss > 0f) {
                GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    glossGradient(fc, a, theme.surfaceGloss),
                ).apply {
                    cornerRadius = dp(radiusDp).toFloat()
                    val sa = (110 + 120 * theme.surfaceGloss).toInt().coerceAtMost(255)
                    setStroke(dp(1), (0x00FFFFFF) or (sa shl 24))
                }
            } else {
                GradientDrawable().apply {
                    setColor(withAlpha(fc))
                    cornerRadius = dp(radiusDp).toFloat()
                }
            }
        }
        val framed = tex != null
        val bezel: android.graphics.drawable.Drawable = if (framed) {
            android.graphics.drawable.BitmapDrawable(resources, tex!!).apply {
                tileModeX = android.graphics.Shader.TileMode.REPEAT
                tileModeY = android.graphics.Shader.TileMode.REPEAT
            }
        } else {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(withAlpha(shade(fc, 1.65f)), withAlpha(shade(fc, 0.85f))),
            ).apply { cornerRadius = dp(radiusDp).toFloat() }
        }
        val frameW = if (framed) 4 else 2
        val innerR = kotlin.math.max(0, radiusDp - frameW)
        val inner: android.graphics.drawable.Drawable = GradientDrawable().apply {
            setColor(withAlpha(fc))
            cornerRadius = dp(innerR).toFloat()
        }
        val seam = GradientDrawable().apply {
            setColor(0x00000000)
            cornerRadius = dp(innerR).toFloat()
            setStroke(dp(1), 0x59000000)
        }
        val inset = dp(frameW)
        if (theme.surfaceGloss > 0f) {
            val sa = (120 * theme.surfaceGloss).toInt().coerceIn(0, 255)
            val sheen = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf((0x00FFFFFF) or (sa shl 24), 0x00FFFFFF, 0x00FFFFFF),
            ).apply { cornerRadius = dp(innerR).toFloat() }
            val layers = android.graphics.drawable.LayerDrawable(
                arrayOf(bezel, inner, sheen, seam),
            )
            layers.setLayerInset(1, inset, inset, inset, inset + dp(1))
            layers.setLayerInset(2, inset, inset, inset, inset + dp(1))
            layers.setLayerInset(3, inset, inset, inset, inset + dp(1))
            return layers
        }
        val layers = android.graphics.drawable.LayerDrawable(arrayOf(bezel, inner, seam))
        layers.setLayerInset(1, inset, inset, inset, inset + dp(1))
        layers.setLayerInset(2, inset, inset, inset, inset + dp(1))
        return layers
    }

    private fun reflectHeightPx(): Int =
        if (theme.dockReflection > 0f) (dp(settingIconDp()) * (theme.dockFloor + theme.dockReflectH)).toInt() else 0

    private fun updateReflectVisibility() {
        val rv = dockReflectView ?: return
        val h = reflectHeightPx()
        dockView?.setPadding(dp(8), dp(5), dp(8), if (h > 0) dp(2) else dp(10))
        val fv = dockFloorView
        if (fv != null) {
            val fh = if (theme.dockStyle == "plate" && theme.dockReflection <= 0f) (dp(settingIconDp()) * theme.dockFloor).toInt() else 0
            fv.visibility = if (fh > 0) View.VISIBLE else View.GONE
            val flp = fv.layoutParams
            if (flp != null && flp.height != fh) {
                flp.height = fh
                fv.layoutParams = flp
            }
        }
        rv.visibility = if (h > 0) View.VISIBLE else View.GONE
        val lp = rv.layoutParams
        if (lp != null && lp.height != h) {
            lp.height = h
            rv.layoutParams = lp
        }
        if (h > 0) rv.post { rv.refresh() }
    }

    /** Dock background from the active theme: a tiled texture when the
     *  theme ships one, a "plate" shelf gradient, no background for
     *  "none", and the shipped frost glass otherwise (a theme color, when
     *  set, replaces the dark/light glass tint). */
    /** Vertical sheen gradient for glossy theme surfaces. */
    private fun glossGradient(base: Int, alpha: Int, gloss: Float): IntArray {
        fun mixWhite(c: Int, f: Float): Int {
            val r = (android.graphics.Color.red(c) +
                (255 - android.graphics.Color.red(c)) * f).toInt()
            val g = (android.graphics.Color.green(c) +
                (255 - android.graphics.Color.green(c)) * f).toInt()
            val b = (android.graphics.Color.blue(c) +
                (255 - android.graphics.Color.blue(c)) * f).toInt()
            return (r shl 16) or (g shl 8) or b
        }
        fun shade(c: Int, f: Float): Int {
            val r = (android.graphics.Color.red(c) * f).toInt().coerceIn(0, 255)
            val g = (android.graphics.Color.green(c) * f).toInt().coerceIn(0, 255)
            val b = (android.graphics.Color.blue(c) * f).toInt().coerceIn(0, 255)
            return (r shl 16) or (g shl 8) or b
        }
        fun wa(c: Int) = (c and 0x00FFFFFF) or (alpha shl 24)
        return intArrayOf(
            wa(mixWhite(base, 0.5f * gloss)),
            wa(base),
            wa(shade(base, 1f - 0.18f * gloss)),
        )
    }

    private fun dockBackground(): android.graphics.drawable.Drawable? {
        theme.dockTexture?.let { bmp ->
            val tiled = android.graphics.drawable.BitmapDrawable(resources, bmp).apply {
                tileModeX = android.graphics.Shader.TileMode.REPEAT
                tileModeY = android.graphics.Shader.TileMode.REPEAT
            }
            if (!theme.dockFrame) return tiled
            // Framed dock (like the folders): texture rim, shaded
            // plate face inset inside it, and a seam stroke.
            val a = theme.dockBackAlpha ?: theme.dockAlpha ?: 255
            val c = theme.dockColor ?: 0xFF4A3220.toInt()
            val top = (c and 0x00FFFFFF) or (a shl 24)
            val rr = (android.graphics.Color.red(c) * 0.66f).toInt()
            val gg = (android.graphics.Color.green(c) * 0.66f).toInt()
            val bb = (android.graphics.Color.blue(c) * 0.66f).toInt()
            val bottom = (rr shl 16) or (gg shl 8) or bb or (a shl 24)
            val faceR = dp(kotlin.math.max(2, theme.dockCornerDp - 2)).toFloat()
            val face = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, top, bottom),
            ).apply { cornerRadius = faceR }
            val seam = GradientDrawable().apply {
                setColor(0)
                cornerRadius = faceR
                setStroke(dp(1), 0x59000000)
            }
            val fw = dp(4)
            if (theme.surfaceGloss > 0f) {
                val sa = (120 * theme.surfaceGloss).toInt().coerceIn(0, 255)
                val sheen = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf((0x00FFFFFF) or (sa shl 24), 0x00FFFFFF, 0x00FFFFFF),
                ).apply { cornerRadius = faceR }
                val layers = android.graphics.drawable.LayerDrawable(
                    arrayOf(tiled, face, sheen, seam),
                )
                layers.setLayerInset(1, fw, fw, fw, fw + dp(1))
                layers.setLayerInset(2, fw, fw, fw, fw + dp(1))
                layers.setLayerInset(3, fw, fw, fw, fw + dp(1))
                return layers
            }
            val layers = android.graphics.drawable.LayerDrawable(arrayOf(tiled, face, seam))
            layers.setLayerInset(1, fw, fw, fw, fw + dp(1))
            layers.setLayerInset(2, fw, fw, fw, fw + dp(1))
            return layers
        }
        return when (theme.dockStyle) {
            "none" -> null
            "plate" -> {
                val top: Int
                val bottom: Int
                val a = theme.dockBackAlpha ?: theme.dockAlpha ?: 255
                val c = theme.dockColor
                if (c != null) {
                    top = (c and 0x00FFFFFF) or (a shl 24)
                    val r = (android.graphics.Color.red(c) * 0.66f).toInt()
                    val g = (android.graphics.Color.green(c) * 0.66f).toInt()
                    val b = (android.graphics.Color.blue(c) * 0.66f).toInt()
                    bottom = (r shl 16) or (g shl 8) or b or (a shl 24)
                } else {
                    top = 0x00F2F2F5 or (a shl 24)
                    bottom = 0x00B9B9C2 or (a shl 24)
                }
                val mid = (top and 0x00FFFFFF) or (a shl 24)
                GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, mid, bottom),
                ).apply { cornerRadius = dp(theme.dockCornerDp).toFloat() }
            }
            else -> if (settingDockGlass()) {
                val c = theme.dockColor
                val gloss = theme.surfaceGloss
                if (c != null && gloss > 0f) {
                    val a = theme.dockAlpha ?: 0x46
                    GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        glossGradient(c, a, gloss),
                    ).apply {
                        cornerRadius = dp(theme.dockCornerDp).toFloat()
                        val sa = (110 + 120 * gloss).toInt().coerceAtMost(255)
                        setStroke(dp(1), (0x00FFFFFF) or (sa shl 24))
                    }
                } else {
                    GradientDrawable().apply {
                        if (c != null) {
                            val a = theme.dockAlpha ?: 0x46
                            setColor((c and 0x00FFFFFF) or (a shl 24))
                        } else {
                            // Dark mode: a blacker glass (owner's call).
                            setColor(if (isDarkMode()) 0x46000000 else 0x46FFFFFF)
                        }
                        cornerRadius = dp(theme.dockCornerDp).toFloat()
                        setStroke(1, if (isDarkMode()) 0x20FFFFFF else 0x30FFFFFF)
                    }
                }
            } else null
        }
    }

    private fun dockFloorBackground(): android.graphics.drawable.Drawable? {
        if (theme.dockStyle != "plate") return null
        val c = theme.dockColor ?: 0xFF8A8A92.toInt()
        val a = theme.dockAlpha ?: 255
        fun fShade(f: Float): Int {
            val r = (android.graphics.Color.red(c) * f).toInt().coerceIn(0, 255)
            val g = (android.graphics.Color.green(c) * f).toInt().coerceIn(0, 255)
            val b = (android.graphics.Color.blue(c) * f).toInt().coerceIn(0, 255)
            return (r shl 16) or (g shl 8) or b or (a shl 24)
        }
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(fShade(0.98f), fShade(1.10f)),
        )
    }

    private fun applyDockBackground() {
        if (!::dockView.isInitialized) return
        dockView.background = dockBackground()
        refreshRoseDecor()
        dockFloorView?.background = dockFloorBackground()
        val tex = theme.dockTexture != null
        dockView.clipToOutline = tex
        if (tex) {
            dockView.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(theme.dockCornerDp).toFloat())
                }
            }
        }
    }

    private fun buildDock(): View {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { if (editMode) exitEditMode() }
            setPadding(dp(8), dp(5), dp(8), dp(10))
            background = dockBackground()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { setMargins(dp(10), 0, dp(10), dp(4)) }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        outer.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        val floor = View(this)
        val fh0 = if (theme.dockStyle == "plate" && theme.dockReflection <= 0f) (dp(settingIconDp()) * theme.dockFloor).toInt() else 0
        floor.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, fh0,
        )
        floor.visibility = if (fh0 > 0) View.VISIBLE else View.GONE
        floor.background = dockFloorBackground()
        dockFloorView = floor
        outer.addView(floor)
        val reflect = DockReflectView(this)
        dockReflectView = reflect
        outer.addView(reflect, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, reflectHeightPx(),
        ).apply { topMargin = dp(2) })
        reflect.visibility = if (theme.dockReflection > 0f) View.VISIBLE else View.GONE
        dockBox = row
        fillDock()
        return outer
    }

    /** (Re)fills the dock from the saved dock items: apps and folders,
     *  four slots, empty slots left blank. Runs on every pages rebuild so
     *  swaps and folder edits show up immediately. */
    private fun fillDock() {
        val dock = dockBox ?: return
        dock.removeAllViews()
        val cellWidth = (pageWidthPx - dp(20) - dp(16)) / 4
        for (i in 0 until 4) {
            when (val item = dockItems.getOrNull(i)) {
                is HomeItem.AppItem -> {
                    val cell = appCell(
                        item.entry, withLabel = false, iconDp = settingIconDp() + 2,
                        homeCell = true, dockIndex = i,
                    )
                    cell.layoutParams = LinearLayout.LayoutParams(
                        cellWidth, ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    dock.addView(cell)
                }
                is HomeItem.FolderItem -> {
                    val cell = folderCell(item, dockIndex = i)
                    cell.layoutParams = LinearLayout.LayoutParams(
                        cellWidth, ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    dock.addView(cell)
                }
                else -> dock.addView(
                    View(this),
                    LinearLayout.LayoutParams(cellWidth, 1),
                )
            }
        }
        dock.post { dockReflectView?.refresh() }
    }

    /** Phone / Browser / Messages / Camera from the device defaults; topped up if a role is missing. */
    private fun dockEntries(): List<AppEntry> {
        val roleIntents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        )
        val result = mutableListOf<AppEntry>()
        for (intent in roleIntents) {
            AppLoader.resolveDefault(this, intent)?.let { e ->
                if (result.none { it.packageName == e.packageName }) result.add(e)
            }
        }
        for (e in apps) {
            if (result.size >= 4) break
            if (result.none { it.packageName == e.packageName }) result.add(e)
        }
        return result.take(4)
    }

    // ---- dots ---------------------------------------------------------------

    private fun buildDots(pageCount: Int) {
        // rebuildPages can run before dotsBox exists (the pager is built
        // before the dots row in onCreate); onCreate calls this again
        // once the row is ready.
        if (!::dotsBox.isInitialized) return
        dotsBox.removeAllViews()
        for (i in 0 until pageCount) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(theme.dotColor)
                }
                alpha = 0.35f
                layoutParams = LinearLayout.LayoutParams(dp(7), dp(7)).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
            }
            dotsBox.addView(dot)
        }
        dotsBox.visibility = if (pageCount > 1) View.VISIBLE else View.GONE
    }

    private fun updateDots(current: Int) {
        if (!::dotsBox.isInitialized) return
        val lit = min(current, dotsBox.childCount - 1)
        for (i in 0 until dotsBox.childCount) {
            dotsBox.getChildAt(i).alpha = if (i == lit) 1f else 0.35f
        }
    }

    // ---- long-press menu & edit mode -----------------------------------------

    // ---- .ilos themes ----------------------------------------------------------
    // External theme files: a zip named *.ilos holding theme.json plus
    // optional texture PNGs. Imported themes live in filesDir/themes/<id>/.
    // The built-in theme (all defaults) is the shipped iOS-16 look, so
    // applying it changes nothing — that parity is the engine's contract.

    private var theme = IlosTheme()

    private fun themesDir(): java.io.File =
        java.io.File(filesDir, "themes").apply { mkdirs() }

    private fun themeRegistry(): org.json.JSONArray {
        val raw = usage.getString("themes_registry", null)
        return try {
            if (raw.isNullOrEmpty()) org.json.JSONArray() else org.json.JSONArray(raw)
        } catch (e: Exception) {
            org.json.JSONArray()
        }
    }

    private fun importedThemes(): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val reg = themeRegistry()
        for (i in 0 until reg.length()) {
            val o = reg.optJSONObject(i) ?: continue
            out.add(o.optString("id") to o.optString("name"))
        }
        return out
    }

    private fun parseColor(s: String?, fallback: Int): Int {
        if (s.isNullOrEmpty()) return fallback
        return try {
            android.graphics.Color.parseColor(s)
        } catch (e: Exception) {
            fallback
        }
    }

    private fun parseThemeJson(json: org.json.JSONObject, dir: java.io.File?): IlosTheme {
        val t = IlosTheme()
        when (json.optString("controlCenter", "")) {
            "bottom", "top" -> t.ccStyle = json.optString("controlCenter")
        }
        if (json.has("gloss")) {
            t.surfaceGloss = json.optDouble("gloss", 0.0).toFloat().coerceIn(0f, 1f)
        }
        t.id = json.optString("id", t.id)
        t.name = json.optString("name", t.name)
        json.optJSONObject("icon")?.let { o ->
            t.iconCorner = o.optDouble("corner", t.iconCorner.toDouble()).toFloat()
                .coerceIn(0f, 0.5f)
            t.iconGloss = o.optDouble("gloss", 0.0).toFloat().coerceIn(0f, 1f)
            t.iconShadowAlpha = o.optDouble("shadowAlpha", 0.0).toFloat().coerceIn(0f, 1f)
            t.iconShadowDy = o.optDouble("shadowDy", t.iconShadowDy.toDouble()).toFloat()
                .coerceIn(0f, 0.12f)
            t.iconBorderAlpha = o.optDouble("borderAlpha", 0.0).toFloat().coerceIn(0f, 1f)
            t.iconBorderColor = parseColor(o.optString("borderColor", ""), t.iconBorderColor)
        }
        json.optJSONObject("label")?.let { o ->
            t.labelColor = parseColor(o.optString("color", ""), t.labelColor)
            t.labelShadow = o.optDouble("shadow", t.labelShadow.toDouble()).toFloat()
                .coerceIn(0f, 1f)
            t.labelBold = o.optBoolean("bold", false)
        }
        json.optJSONObject("dock")?.let { o ->
            t.dockStyle = o.optString("style", "frost")
            if (o.has("color")) t.dockColor = parseColor(o.optString("color"), 0xFF888888.toInt())
            if (o.has("alpha")) t.dockAlpha = o.optInt("alpha", 255).coerceIn(0, 255)
            if (o.has("backAlpha")) t.dockBackAlpha = o.optInt("backAlpha", 255).coerceIn(0, 255)
            if (o.has("floor")) t.dockFloor = o.optDouble("floor", 0.5).toFloat().coerceIn(0f, 2f)
            if (o.has("reflectH")) t.dockReflectH = o.optDouble("reflectH", 0.5).toFloat().coerceIn(0f, 2f)
            if (o.has("frame")) t.dockFrame = o.optBoolean("frame", false)
            t.dockCornerDp = o.optInt("cornerDp", t.dockCornerDp).coerceIn(0, 40)
            t.dockReflection = o.optDouble("reflection", 0.0).toFloat().coerceIn(0f, 1f)
            val tex = o.optString("texture", "")
            if (tex.isNotEmpty() && dir != null) {
                val f = java.io.File(dir, tex)
                if (f.exists()) t.dockTexture =
                    android.graphics.BitmapFactory.decodeFile(f.absolutePath)
            }
        }
        json.optJSONObject("folder")?.let { o ->
            if (o.has("color")) t.folderColor = parseColor(o.optString("color"), 0xFF222228.toInt())
            if (o.has("frame")) t.folderFrame = o.optBoolean("frame", true)
            if (o.has("alpha")) t.folderAlpha = o.optInt("alpha", 255).coerceIn(0, 255)
            t.folderCornerDp = o.optInt("cornerDp", t.folderCornerDp).coerceIn(0, 44)
            val tex = o.optString("texture", "")
            if (tex.isNotEmpty() && dir != null) {
                val f = java.io.File(dir, tex)
                if (f.exists()) t.folderTexture =
                    android.graphics.BitmapFactory.decodeFile(f.absolutePath)
            }
        }
        json.optJSONObject("dots")?.let { o ->
            t.dotColor = parseColor(o.optString("color", ""), t.dotColor)
        }
        json.optJSONObject("widget")?.let { o ->
            if (o.has("bgColor")) t.widgetBgColor =
                parseColor(o.optString("bgColor"), 0xFF1B1B1E.toInt())
            if (o.has("bgAlpha")) t.widgetBgAlpha = o.optInt("bgAlpha", 255).coerceIn(0, 255)
            t.clockStyle = o.optString("clockStyle", "flat")
        }
        return t
    }

    /** Original design #1: frosted glass. */
    private fun glassTheme(): IlosTheme {
        val t = IlosTheme()
        t.id = "builtin.glass"
        t.name = L("ガラス", "Glass")
        t.iconCorner = 0.26f
        t.iconGloss = 0.62f
        t.surfaceGloss = 0.8f
        t.iconShadowAlpha = 0.25f
        t.iconShadowDy = 0.03f
        t.iconBorderAlpha = 0.55f
        t.iconBorderColor = 0xFFFFFFFF.toInt()
        t.labelShadow = 0.7f
        t.dockStyle = "frost"
        t.dockColor = 0xFFEAF4F8.toInt()
        t.dockAlpha = 105
        t.dockCornerDp = 26
        t.folderColor = 0xFFEAF4F8.toInt()
        t.folderAlpha = 88
        t.folderCornerDp = 30
        t.folderFrame = false
        t.widgetBgColor = 0xFFEAF4F8.toInt()
        t.widgetBgAlpha = 80
        return t
    }

    private var woodTex: android.graphics.Bitmap? = null

    /** Procedural wood grain (grain waves, knots, plank seams). */
    private fun makeWoodTexture(): android.graphics.Bitmap {
        woodTex?.let { return it }
        val size = 256
        val bmp = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888,
        )
        val px = IntArray(size * size)
        val rnd = java.util.Random(20261123L)
        val knots = Array(5) {
            floatArrayOf(
                rnd.nextFloat() * size, rnd.nextFloat() * size,
                14f + rnd.nextFloat() * 22f,
            )
        }
        for (y in 0 until size) {
            val seam = y % 64 == 0 || y % 64 == 1
            for (x in 0 until size) {
                val grain = kotlin.math.sin(
                    y * 0.32 + kotlin.math.sin(x * 0.021) * 3.0 +
                        kotlin.math.sin(x * 0.11 + y * 0.013) * 1.2,
                )
                var v = 0.72 + 0.28 * (0.5 + 0.5 * grain)
                var r = (138 * v).toInt()
                var g = (90 * v).toInt()
                var b = (51 * v).toInt()
                for (k in knots) {
                    val dx = x - k[0]
                    val dy = y - k[1]
                    val d = kotlin.math.sqrt(dx * dx + dy * dy)
                    if (d < k[2]) {
                        val ring = 0.5 + 0.5 * kotlin.math.sin(d * 0.9)
                        val f = (1.0 - d / k[2]) * (0.25 + 0.20 * ring)
                        r = (r * (1 - f) + 70 * f).toInt()
                        g = (g * (1 - f) + 44 * f).toInt()
                        b = (b * (1 - f) + 24 * f).toInt()
                    }
                }
                if (seam) {
                    r = (r * 0.55).toInt()
                    g = (g * 0.55).toInt()
                    b = (b * 0.55).toInt()
                }
                px[y * size + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        woodTex = bmp
        return bmp
    }

    private val texCache = HashMap<String, android.graphics.Bitmap>()

    private fun texOf(key: String, make: () -> android.graphics.Bitmap): android.graphics.Bitmap =
        texCache.getOrPut(key) { make() }

    /** Brushed metal: fine horizontal lines, column noise, a sheen. */
    private fun makeMetalTexture(base: Int, seed: Long): android.graphics.Bitmap {
        val size = 256
        val bmp = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888,
        )
        val px = IntArray(size * size)
        val rnd = java.util.Random(seed)
        val colNoise = FloatArray(size) { 0.92f + rnd.nextFloat() * 0.16f }
        val br = android.graphics.Color.red(base)
        val bg = android.graphics.Color.green(base)
        val bb = android.graphics.Color.blue(base)
        for (y in 0 until size) {
            val seam = y % 64 == 0 || y % 64 == 1
            val line = 0.94 + 0.06 * kotlin.math.sin(y * 2.3)
            for (x in 0 until size) {
                val sheen = 0.86 + 0.28 * (0.5 + 0.5 * kotlin.math.sin(x * 0.016 + 1.2))
                var v = line * colNoise[x] * sheen
                if (seam) v *= 0.55f
                px[y * size + x] = (0xFF shl 24) or
                    ((br * v).toInt().coerceIn(0, 255) shl 16) or
                    ((bg * v).toInt().coerceIn(0, 255) shl 8) or
                    (bb * v).toInt().coerceIn(0, 255)
            }
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        return bmp
    }

    /** Rainbow metal: hue sweeps across, brushed like the others. */
    private fun makeRainbowMetalTexture(): android.graphics.Bitmap {
        val size = 256
        val bmp = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888,
        )
        val px = IntArray(size * size)
        for (y in 0 until size) {
            val line = 0.82 + 0.18 * kotlin.math.sin(y * 2.3)
            val seam = y % 64 == 0 || y % 64 == 1
            for (x in 0 until size) {
                val hue = ((x * 300f / size) + y * 0.15f) % 360f
                val v = if (seam) line * 0.55 else line
                px[y * size + x] = android.graphics.Color.HSVToColor(
                    floatArrayOf(hue, 0.75f, (0.88 * v).toFloat()),
                )
            }
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        return bmp
    }

    /** Mottled deep-green forest texture. */
    private fun makeForestTexture(): android.graphics.Bitmap {
        val size = 256
        val bmp = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888,
        )
        val px = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val n = kotlin.math.sin(x * 0.05 + kotlin.math.sin(y * 0.04) * 2.0) *
                    kotlin.math.sin(y * 0.045 + kotlin.math.sin(x * 0.05) * 2.0)
                val v = 0.55 + 0.45 * (0.5 + 0.5 * n)
                var r = (54 * v).toInt()
                var g = (96 * v).toInt()
                var b = (44 * v).toInt()
                val vine1 = kotlin.math.sin(x * 0.028 + kotlin.math.sin(y * 0.045) * 3.0)
                val vine2 = kotlin.math.sin(y * 0.024 + kotlin.math.sin(x * 0.04) * 3.0)
                if (kotlin.math.abs(vine1) < 0.16) {
                    val vv = 0.75 + 0.25 * (0.5 + 0.5 * n)
                    r = (74 * vv).toInt()
                    g = (124 * vv).toInt()
                    b = (54 * vv).toInt()
                } else if (kotlin.math.abs(vine2) < 0.13) {
                    val vv = 0.7 + 0.3 * (0.5 + 0.5 * n)
                    r = (58 * vv).toInt()
                    g = (102 * vv).toInt()
                    b = (44 * vv).toInt()
                }
                val leaf = kotlin.math.sin(x * 0.21 + y * 0.13) *
                    kotlin.math.sin(y * 0.19 - x * 0.11)
                if (leaf > 0.86 && kotlin.math.abs(vine1) < 0.55) {
                    r = 98
                    g = 156
                    b = 66
                }
                val h = ((x * 73856093) xor (y * 19349663)) % 997
                if (h in 0..5) {
                    r = (r * 1.7).toInt().coerceAtMost(255)
                    g = (g * 1.7).toInt().coerceAtMost(255)
                    b = (b * 1.5).toInt().coerceAtMost(255)
                }
                px[y * size + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        return bmp
    }

    /** Magma: black crust split by glowing orange cracks. */
    private fun makeMagmaTexture(): android.graphics.Bitmap {
        val size = 256
        val bmp = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888,
        )
        val px = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val c1 = kotlin.math.sin(x * 0.055 + kotlin.math.sin(y * 0.06) * 2.2)
                val c2 = kotlin.math.sin(y * 0.05 + kotlin.math.sin(x * 0.05) * 2.2)
                val crack = kotlin.math.abs(c1 * c2)
                val cv = 0.5 + 0.5 * crack
                var r = (40 * cv + 13).toInt()
                var g = (23 * cv + 8).toInt()
                var b = (17 * cv + 6).toInt()
                if (crack < 0.16) {
                    val t = 1.0 - crack / 0.16
                    val gr = (255 * t).toInt()
                    val gg = ((90 + 130 * t * t) * t).toInt()
                    val gb = (30 * t * t).toInt()
                    r = kotlin.math.min(255, r + gr)
                    g = kotlin.math.min(255, g + gg)
                    b = kotlin.math.min(255, b + gb)
                }
                px[y * size + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        return bmp
    }

    /** Thorn vines: winding green vines and shaded 3D roses. */
    private fun makeVineTexture(): android.graphics.Bitmap {
        val size = 256
        val bmp = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888,
        )
        val px = IntArray(size * size)
        val rnd = java.util.Random(777L)
        // (cx, cy, radius) — big wine-coloured blooms.
        val roses = Array(7) {
            floatArrayOf(
                rnd.nextFloat() * size, rnd.nextFloat() * size,
                15f + rnd.nextFloat() * 15f,
            )
        }
        for (y in 0 until size) {
            for (x in 0 until size) {
                val mottle = 0.8 + 0.2 * kotlin.math.sin(x * 0.07 + y * 0.05)
                var r = (34 * mottle).toInt()
                var g = (27 * mottle).toInt()
                var b = (23 * mottle).toInt()
                val vine = kotlin.math.sin(x * 0.03 + kotlin.math.sin(y * 0.05) * 3.0)
                if (kotlin.math.abs(vine) < 0.20) {
                    val vv = 0.8 + 0.2 * kotlin.math.sin(y * 0.3)
                    r = (46 * vv).toInt()
                    g = (76 * vv).toInt()
                    b = (36 * vv).toInt()
                }
                // Soft shadow under each rose, then the bloom itself:
                // petal folds from the angle, a colour ramp from the
                // bright centre out to the deep-red rim.
                for (rose in roses) {
                    val dx = x - rose[0]
                    val dy = y - rose[1]
                    val d = kotlin.math.sqrt(dx * dx + dy * dy)
                    val rad = rose[2]
                    if (d < rad * 1.10f) {
                        val sx = x - (rose[0] + 2f)
                        val sy = y - (rose[1] + 3f)
                        if (kotlin.math.sqrt(sx * sx + sy * sy) < rad * 1.05f && d >= rad) {
                            r = (r * 0.55).toInt()
                            g = (g * 0.55).toInt()
                            b = (b * 0.55).toInt()
                        }
                    }
                    if (d < rad) {
                        val ang = kotlin.math.atan2(dy.toDouble(), dx.toDouble())
                        val t = d / rad
                        val fold = 0.82 + 0.18 * kotlin.math.sin(ang * 5 + d * 0.9)
                        var cr: Int
                        var cg: Int
                        var cb: Int
                        if (t < 0.35f) {
                            cr = 176; cg = 58; cb = 82
                        } else if (t < 0.7f) {
                            cr = 126; cg = 31; cb = 53
                        } else {
                            cr = 87; cg = 18; cb = 38
                        }
                        if (t < 0.18f) {
                            val swirl = 0.85 + 0.15 * kotlin.math.sin(ang * 2 - d * 2.2)
                            cr = (cr * swirl).toInt()
                            cg = (cg * swirl).toInt()
                            cb = (cb * swirl).toInt()
                        }
                        r = (cr * fold).toInt()
                        g = (cg * fold).toInt()
                        b = (cb * fold).toInt()
                    }
                }
                px[y * size + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        return bmp
    }

    /** Original design #2: warm wood. */
    private fun woodTheme(): IlosTheme {
        val t = IlosTheme()
        t.id = "builtin.wood"
        t.name = L("木目", "Wood")
        t.iconCorner = 0.18f
        t.iconGloss = 0.15f
        t.iconShadowAlpha = 0.5f
        t.iconShadowDy = 0.06f
        t.iconBorderAlpha = 0.4f
        t.iconBorderColor = 0xFF3A2415.toInt()
        t.labelColor = 0xFFFFF6E8.toInt()
        t.labelShadow = 0.9f
        t.dockStyle = "plate"
        t.dockColor = 0xFF4A3220.toInt()
        t.dockFrame = true
        t.dockAlpha = 255
        t.dockCornerDp = 10
        t.dockTexture = makeWoodTexture()
        t.dockReflection = 0f
        t.dockFloor = 0.25f
        t.dockReflectH = 0.4f
        t.folderColor = 0xFF4A3220.toInt()
        t.folderAlpha = 235
        t.folderCornerDp = 14
        t.folderTexture = makeWoodTexture()
        t.folderFrame = true
        t.dotColor = 0xFFFFE9C4.toInt()
        t.widgetBgColor = 0xFF3E2A18.toInt()
        t.widgetBgAlpha = 225
        t.clockStyle = "skeuo"
        t.ccStyle = "bottom"
        return t
    }

    private fun baseTheme(id: String, name: String): IlosTheme {
        val t = IlosTheme()
        t.id = id
        t.name = name
        return t
    }

    /** Shared skeleton for the metallic family (the wood structure). */
    private fun metalTheme(
        id: String, name: String, rim: android.graphics.Bitmap,
        face: Int, folder: Int, label: Int, dots: Int, border: Int,
        clock: String, gloss: Float = 0f,
    ): IlosTheme {
        val t = baseTheme(id, name)
        t.iconCorner = 0.18f
        t.iconGloss = 0.32f
        t.iconShadowAlpha = 0.5f
        t.iconShadowDy = 0.06f
        t.iconBorderAlpha = 0.45f
        t.iconBorderColor = border
        t.labelColor = label
        t.labelShadow = 0.9f
        t.dockStyle = "plate"
        t.dockColor = face
        t.dockAlpha = 255
        t.dockCornerDp = 10
        t.dockTexture = rim
        t.dockFrame = true
        t.dockReflection = 0f
        t.dockFloor = 0.25f
        t.dockReflectH = 0.4f
        t.folderColor = folder
        t.folderAlpha = 240
        t.folderCornerDp = 14
        t.folderTexture = rim
        t.folderFrame = true
        t.dotColor = dots
        t.widgetBgColor = face
        t.widgetBgAlpha = 232
        t.clockStyle = clock
        t.surfaceGloss = gloss
        t.ccStyle = "bottom"
        return t
    }

    private fun waterTheme(): IlosTheme {
        val t = baseTheme("builtin.water", L("水々しい", "Water"))
        t.iconCorner = 0.28f
        t.iconGloss = 0.4f
        t.iconShadowAlpha = 0.2f
        t.iconShadowDy = 0.03f
        t.iconBorderAlpha = 0.3f
        t.iconBorderColor = 0xFFFFFFFF.toInt()
        t.labelShadow = 0.6f
        t.dockStyle = "frost"
        t.dockColor = 0xFF7FD4F2.toInt()
        t.dockAlpha = 110
        t.dockCornerDp = 26
        t.folderColor = 0xFFAEE6F9.toInt()
        t.folderAlpha = 95
        t.folderCornerDp = 30
        t.folderFrame = false
        t.widgetBgColor = 0xFF9FDFF5.toInt()
        t.widgetBgAlpha = 85
        return t
    }

    private fun forestTheme(): IlosTheme {
        val tex = texOf("forest") { makeForestTexture() }
        val t = baseTheme("builtin.forest", L("森", "Forest"))
        t.iconCorner = 0.2f
        t.iconGloss = 0.2f
        t.iconShadowAlpha = 0.5f
        t.iconShadowDy = 0.06f
        t.iconBorderAlpha = 0.45f
        t.iconBorderColor = 0xFF1C3010.toInt()
        t.labelColor = 0xFFEAF7DC.toInt()
        t.labelShadow = 0.9f
        t.dockStyle = "plate"
        t.dockColor = 0xFF2A421C.toInt()
        t.dockAlpha = 255
        t.dockCornerDp = 10
        t.dockTexture = tex
        t.dockFrame = true
        t.dockReflection = 0f
        t.dockFloor = 0.25f
        t.dockReflectH = 0.4f
        t.folderColor = 0xFF31491F.toInt()
        t.folderAlpha = 238
        t.folderCornerDp = 14
        t.folderTexture = tex
        t.folderFrame = true
        t.dotColor = 0xFFD8F0BE.toInt()
        t.widgetBgColor = 0xFF2A421C.toInt()
        t.widgetBgAlpha = 232
        t.clockStyle = "skeuo"
        t.ccStyle = "bottom"
        return t
    }

    private fun iceTheme(): IlosTheme {
        val t = baseTheme("builtin.ice", L("氷", "Ice"))
        t.iconCorner = 0.16f
        t.iconGloss = 0.5f
        t.iconShadowAlpha = 0.25f
        t.iconShadowDy = 0.03f
        t.iconBorderAlpha = 0.55f
        t.iconBorderColor = 0xFFFFFFFF.toInt()
        t.labelShadow = 0.55f
        t.dockStyle = "frost"
        t.dockColor = 0xFFDFF6FF.toInt()
        t.dockAlpha = 135
        t.dockCornerDp = 18
        t.folderColor = 0xFFE8FAFF.toInt()
        t.folderAlpha = 120
        t.folderCornerDp = 20
        t.folderFrame = false
        t.widgetBgColor = 0xFFE2F7FF.toInt()
        t.widgetBgAlpha = 110
        return t
    }

    private fun snowTheme(): IlosTheme {
        val t = baseTheme("builtin.snow", L("雪", "Snow"))
        t.iconCorner = 0.3f
        t.iconGloss = 0.2f
        t.iconShadowAlpha = 0.2f
        t.iconShadowDy = 0.04f
        t.iconBorderAlpha = 0.4f
        t.iconBorderColor = 0xFFFFFFFF.toInt()
        t.labelShadow = 0.85f
        t.dockStyle = "frost"
        t.dockColor = 0xFFFFFFFF.toInt()
        t.dockAlpha = 170
        t.dockCornerDp = 30
        t.folderColor = 0xFFFFFFFF.toInt()
        t.folderAlpha = 155
        t.folderCornerDp = 34
        t.folderFrame = false
        t.widgetBgColor = 0xFFFFFFFF.toInt()
        t.widgetBgAlpha = 150
        return t
    }

    private fun magmaTheme(): IlosTheme {
        val tex = texOf("magma") { makeMagmaTexture() }
        val t = baseTheme("builtin.magma", L("マグマ", "Magma"))
        t.iconCorner = 0.16f
        t.iconGloss = 0.25f
        t.iconShadowAlpha = 0.55f
        t.iconShadowDy = 0.06f
        t.iconBorderAlpha = 0.5f
        t.iconBorderColor = 0xFF2A0800.toInt()
        t.labelColor = 0xFFFFE3C8.toInt()
        t.labelShadow = 0.9f
        t.dockStyle = "plate"
        t.dockColor = 0xFF2C0E07.toInt()
        t.dockAlpha = 255
        t.dockCornerDp = 10
        t.dockTexture = tex
        t.dockFrame = true
        t.dockReflection = 0f
        t.dockFloor = 0.25f
        t.dockReflectH = 0.4f
        t.folderColor = 0xFF38130A.toInt()
        t.folderAlpha = 240
        t.folderCornerDp = 14
        t.folderTexture = tex
        t.folderFrame = true
        t.dotColor = 0xFFFFC98A.toInt()
        t.widgetBgColor = 0xFF2C0E07.toInt()
        t.widgetBgAlpha = 235
        t.clockStyle = "skeuo"
        t.ccStyle = "bottom"
        return t
    }

    private fun roseTheme(): IlosTheme {
        val tex = texOf("vine") { makeVineTexture() }
        val t = baseTheme("builtin.rose", L("バラとイバラ", "Rose & Thorns"))
        t.iconCorner = 0.22f
        t.iconGloss = 0.3f
        t.iconShadowAlpha = 0.5f
        t.iconShadowDy = 0.05f
        t.iconBorderAlpha = 0.5f
        t.iconBorderColor = 0xFF5A1020.toInt()
        t.labelColor = 0xFFFFE4EC.toInt()
        t.labelShadow = 0.9f
        t.dockStyle = "plate"
        t.dockColor = 0xFF2A121C.toInt()
        t.dockAlpha = 255
        t.dockCornerDp = 10
        t.dockTexture = tex
        t.dockFrame = true
        t.dockReflection = 0f
        t.dockFloor = 0.25f
        t.dockReflectH = 0.4f
        t.folderColor = 0xFF331824.toInt()
        t.folderAlpha = 240
        t.folderCornerDp = 16
        t.folderTexture = tex
        t.folderFrame = true
        t.dotColor = 0xFFFFB3C1.toInt()
        t.widgetBgColor = 0xFF2A121C.toInt()
        t.widgetBgAlpha = 235
        t.clockStyle = "skeuo"
        t.ccStyle = "bottom"
        return t
    }

    /** iOS 6, bundled (the owner's tuned values + linen texture). */
    private fun ios6Theme(): IlosTheme {
        val t = baseTheme("builtin.ios6", "iOS 6")
        t.iconCorner = 0.24f
        t.iconGloss = 0.55f
        t.iconShadowAlpha = 0.55f
        t.iconShadowDy = 0.05f
        t.iconBorderAlpha = 0.28f
        t.iconBorderColor = 0xFF101014.toInt()
        t.labelShadow = 0.95f
        t.dockStyle = "plate"
        t.dockColor = 0xFF4A5563.toInt()
        t.dockAlpha = 255
        t.dockBackAlpha = 0
        t.dockCornerDp = 6
        t.dockTexture = texOf("linen") {
            android.graphics.BitmapFactory.decodeResource(resources, R.drawable.linen)
        }
        t.dockReflection = 0.7f
        t.dockFloor = 0.001f
        t.dockReflectH = 0.56f
        t.folderColor = 0xFF333338.toInt()
        t.folderAlpha = 242
        t.folderCornerDp = 16
        t.folderFrame = true
        t.widgetBgColor = 0xFF2C2C31.toInt()
        t.widgetBgAlpha = 238
        t.clockStyle = "skeuo"
        t.ccStyle = "bottom"
        return t
    }

    /** iOS 10, bundled. */
    private fun ios10Theme(): IlosTheme {
        val t = baseTheme("builtin.ios10", "iOS 10")
        t.iconCorner = 0.235f
        t.iconGloss = 0f
        t.iconShadowAlpha = 0.28f
        t.iconShadowDy = 0.035f
        t.labelShadow = 0.65f
        t.dockStyle = "frost"
        t.dockColor = 0xFFEDEEF0.toInt()
        t.dockAlpha = 150
        t.dockCornerDp = 8
        t.folderColor = 0xFF3A3A3E.toInt()
        t.folderAlpha = 205
        t.folderCornerDp = 22
        t.folderFrame = false
        t.widgetBgColor = 0xFF26262B.toInt()
        t.widgetBgAlpha = 235
        t.clockStyle = "flat"
        t.ccStyle = "bottom"
        return t
    }

    private fun builtinTheme(id: String): IlosTheme? = when (id) {
        "builtin.ios16" -> IlosTheme()
        "builtin.ios6" -> ios6Theme()
        "builtin.ios10" -> ios10Theme()
        "builtin.glass" -> glassTheme()
        "builtin.wood" -> woodTheme()
        "builtin.water" -> waterTheme()
        "builtin.forest" -> forestTheme()
        "builtin.ice" -> iceTheme()
        "builtin.snow" -> snowTheme()
        "builtin.magma" -> magmaTheme()
        "builtin.rose" -> roseTheme()
        "builtin.metalred" -> metalTheme(
            "builtin.metalred", L("赤黒メタリック", "Red Metal"),
            texOf("metalred") { makeMetalTexture(0xFF8A1414.toInt(), 111L) },
            0xFF1D0606.toInt(), 0xFF240808.toInt(), 0xFFFFE9E4.toInt(),
            0xFFFFC9C0.toInt(), 0xFF300404.toInt(), "skeuo",
        )
        "builtin.metalgold" -> metalTheme(
            "builtin.metalgold", L("金黒メタリック", "Gold Metal"),
            texOf("metalgold") { makeMetalTexture(0xFFC9A227.toInt(), 222L) },
            0xFF161106.toInt(), 0xFF1E1808.toInt(), 0xFFFFF3D0.toInt(),
            0xFFFFE9A8.toInt(), 0xFF3A2C08.toInt(), "skeuo",
        )
        "builtin.metalcyber" -> metalTheme(
            "builtin.metalcyber", L("サイバーメタリック", "Cyber Metal"),
            texOf("metalcyber") { makeMetalTexture(0xFF4E86A8.toInt(), 333L) },
            0xFF070B0F.toInt(), 0xFF0A1016.toInt(), 0xFFD9F7FF.toInt(),
            0xFFBFF0FF.toInt(), 0xFF0B2A3A.toInt(), "flat",
        )
        "builtin.metalrainbow" -> metalTheme(
            "builtin.metalrainbow", L("レインボーメタリック", "Rainbow Metal"),
            texOf("metalrainbow") { makeRainbowMetalTexture() },
            0xFF101014.toInt(), 0xFF141419.toInt(), 0xFFFFFFFF.toInt(),
            0xFFFFFFFF.toInt(), 0xFF000000.toInt(), "flat", gloss = 0.7f,
        )
        else -> null
    }

    private fun loadTheme() {
        val id = usage.getString("set_theme_id", "builtin.ios16") ?: "builtin.ios16"
        val b = builtinTheme(id)
        if (b != null) {
            theme = b
            return
        }
        val dir = java.io.File(themesDir(), id)
        val jsonFile = java.io.File(dir, "theme.json")
        if (!jsonFile.exists()) {
            theme = IlosTheme()
            return
        }
        theme = try {
            parseThemeJson(org.json.JSONObject(jsonFile.readText()), dir)
        } catch (e: Exception) {
            IlosTheme()
        }
        theme.id = id
    }

    private fun applyTheme(id: String) {
        usage.edit().putString("set_theme_id", id).apply()
        loadTheme()
        usage.edit().putString("cc_style_cache", theme.ccStyle).apply()
        // The library page is normally reused as-is, but its category
        // cards wear the theme: drop the cached page so it rebuilds.
        libraryPageView = null
        rebuildPages()
        if (::dockView.isInitialized) {
            applyDockBackground()
            updateReflectVisibility()
            fillDock()
        }
        refreshWidgets()
        refreshRoseDecor()
        Toast.makeText(this, theme.name, Toast.LENGTH_SHORT).show()
    }

    private fun deleteTheme(id: String) {
        val reg = themeRegistry()
        val kept = org.json.JSONArray()
        for (i in 0 until reg.length()) {
            val o = reg.optJSONObject(i) ?: continue
            if (o.optString("id") != id) kept.put(o)
        }
        usage.edit().putString("themes_registry", kept.toString()).apply()
        java.io.File(themesDir(), id).deleteRecursively()
        if (usage.getString("set_theme_id", "") == id) applyTheme("builtin.ios16")
    }

    /** Imports an .ilos zip from a content URI. Returns an error key or
     *  null on success. Theme files are small (JSON plus a few textures). */
    private fun importTheme(uri: Uri): String? {
        val bytes = try {
            contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            null
        } ?: return "read"
        if (bytes.size > 16 * 1024 * 1024) return "size"
        var jsonText: String? = null
        val assets = mutableMapOf<String, ByteArray>()
        try {
            val zis = java.util.zip.ZipInputStream(bytes.inputStream())
            var entry = zis.nextEntry
            var count = 0
            while (entry != null && count < 40) {
                count++
                val name = entry.name.substringAfterLast('/')
                if (!entry.isDirectory && name.isNotEmpty() && !name.contains("..")) {
                    val data = zis.readBytes()
                    if (name.equals("theme.json", ignoreCase = true)) {
                        if (data.size <= 256 * 1024) jsonText = data.decodeToString()
                    } else if (name.endsWith(".png", true) || name.endsWith(".jpg", true) ||
                        name.endsWith(".webp", true)
                    ) {
                        if (data.size <= 4 * 1024 * 1024) assets[name] = data
                    }
                }
                entry = zis.nextEntry
            }
            zis.close()
        } catch (e: Exception) {
            return "zip"
        }
        val jt = jsonText ?: return "nojson"
        val parsed = try {
            org.json.JSONObject(jt)
        } catch (e: Exception) {
            return "badjson"
        }
        if (parsed.optInt("format", 0) != 1) return "format"
        val rawId = parsed.optString("id", "")
        val id = rawId.filter { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }
        if (id.isEmpty() || id == "builtin.ios16") return "badid"
        val dir = java.io.File(themesDir(), id)
        dir.mkdirs()
        java.io.File(dir, "theme.json").writeText(jt)
        for ((name, data) in assets) java.io.File(dir, name).writeBytes(data)
        val name = parsed.optString("name", id)
        val reg = themeRegistry()
        val kept = org.json.JSONArray()
        for (i in 0 until reg.length()) {
            val o = reg.optJSONObject(i) ?: continue
            if (o.optString("id") != id) kept.put(o)
        }
        kept.put(org.json.JSONObject().put("id", id).put("name", name))
        usage.edit().putString("themes_registry", kept.toString()).apply()
        applyTheme(id)
        return null
    }


    // ---- launcher settings (Phase 5) ---------------------------------------
    // Display values the owner can tune from the settings screen; the
    // defaults are exactly the values the launcher shipped with.
    private fun settingIconDp(): Int = usage.getInt("set_icon_dp", 58)
    /** Folder tile size, independent of the app icon size (owner's ask). */
    private fun settingFolderIconDp(): Int = usage.getInt("set_folder_icon_dp", 58)
    private fun settingLabelSp(): Int = usage.getInt("set_label_sp", 11)
    private fun settingBlur(): Int = usage.getInt("set_blur", 22)
    /** Transparency (%) of the analog clock's card background — the
     *  area outside the dial. 30 reproduces the shipped 0xB3 alpha. */
    private fun settingAclockBg(): Int = usage.getInt("set_aclock_bg", 30)
    private fun settingDockGlass(): Boolean = usage.getBoolean("set_dock_glass", true)
    /** Animation speed (%) for the launcher's own animations. */
    private fun settingAnimSpeed(): Float = usage.getInt("set_anim_speed", 100) / 100f
    /** Liquid Glass (backdrop blur) vs plain translucency. */
    private fun settingLiquidGlass(): Boolean = usage.getBoolean("set_glass_liquid", true)
    /** Analog clock second-hand color. */
    private fun settingSecondColor(): Int =
        usage.getInt("set_second_color", 0xFFFFCC00.toInt())
    /** Built-in widgets' translucent card color. */
    private fun settingWidgetBg(): Int =
        usage.getInt("set_widget_bg", 0xB31B1B1E.toInt())
    /** Page-turn animation style key. */
    private fun settingPageAnim(): String =
        usage.getString("set_page_anim", "slide") ?: "slide"
    /** Media widget effect style key (the desktop visualizer's
     *  styles, ported): ring_ripple / ring / ripple / bars / halo / off. */
    private fun settingMediaEffect(): String =
        usage.getString("set_media_effect", "ring_ripple") ?: "ring_ripple"

    /** Media widget animation frame rate (30 / 60 / 120). */
    private fun settingMediaFps(): Int =
        usage.getInt("set_media_fps", 60)

    /** Opacity (%) of the media transport buttons' background
     *  circles; 14 matches the original frosted look. */
    private fun settingMediaBtnOp(): Int =
        usage.getInt("set_media_btn_op", 14)

    /** Opacity (%) of the media card's own background fill;
     *  70 matches the shared widget background's default alpha. */
    private fun settingMediaBgOp(): Int =
        usage.getInt("set_media_bg_op", 70)

    /** The media widget's accent (base) color: spectrum bars,
     *  rings, capsules. Desktop default is cyan. */
    private fun settingMediaAccent(): Int =
        usage.getInt("set_media_accent", 0xFF5BE7FF.toInt())

    /** The media card's own background color (RGB; the media
     *  background opacity supplies the alpha). */
    private fun settingMediaBg(): Int =
        usage.getInt("set_media_bg", 0xFF1B1B1E.toInt())

    /** Control Center panel background color (RGB part; the CC
     *  opacity setting supplies the alpha). Default is the frosted
     *  near-white the panel shipped with. */
    private fun settingCcBg(): Int =
        usage.getInt("set_cc_bg", 0xFFEDF0F3.toInt())

    /** Control Center panel opacity, percent. 91% reproduces the
     *  original 0xE8 alpha of the stock panel color. */
    private fun settingCcAlpha(): Int =
        usage.getInt("set_cc_alpha", 91)

    /** Home-screen ambient effect, ported from Ultra Lite Desktop
     *  Studio's effects overlay (the kept water/ice/snow/cloud/
     *  moon/rain families). */
    private fun settingHomeEffect(): String =
        usage.getString("set_home_effect", "off") ?: "off"

    /** Maps the cached wttr.in weather code (the weather widget's
     *  cache) to a home-effect preset for the auto mode. */
    private fun autoEffectForWeather(): String {
        val code = try {
            org.json.JSONObject(usage.getString("weather_json", null) ?: "")
                .optString("code")
        } catch (e: Exception) {
            ""
        }
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val day = hour in 6..17
        return when (code) {
            "113" -> if (day) "sun" else "moon"
            "116", "119", "122", "143", "248", "260" -> "cloud"
            "179", "182", "227", "230", "323", "326", "329", "332", "335",
            "338", "350", "368", "371", "374", "377", "395" -> "snow_ripple"
            "" -> "cloud"
            else -> "rain_ripple"
        }
    }

    private fun homeEffectName(key: String): String = when (key) {
        "auto" -> L("天気に連動", "Auto (Weather)")
        "uyuni" -> L("ウユニ（鏡面）", "Uyuni Mirror")
        "chichibugahama" -> L("父母ヶ浜", "Chichibugahama")
        "pamukkale" -> L("パムッカレ", "Pamukkale")
        "sahara" -> L("サハラ", "Sahara")
        "moonlight" -> L("月光", "Moonlight")
        "glass_rain" -> L("ガラスの雨", "Rain on Glass")
        "glass_snow" -> L("張り付く雪", "Sticking Snow")
        "combo" -> L("組み合わせ", "Custom Combo")
        "rain_ripple" -> L("雨＋波紋", "Rain + Ripples")
        "snow_ripple" -> L("雪＋波紋", "Snow + Ripples")
        "rain" -> L("雨", "Rain")
        "snow" -> L("雪", "Snow")
        "ripple" -> L("波紋", "Ripples")
        "cloud" -> L("雲", "Clouds")
        "moon" -> L("月", "Moon")
        "sun" -> L("太陽", "Sun")
        "water" -> L("水面", "Water")
        "ice" -> L("氷", "Ice")
        else -> L("なし", "Off")
    }

    private fun settingFxRainCount(): Int = usage.getInt("set_fx_rain_count", 90)
    private fun settingFxRainSpeed(): Int = usage.getInt("set_fx_rain_speed", 100)
    private fun settingFxRainColor(): Int =
        usage.getInt("set_fx_rain_color", 0xFFBFD9E8.toInt())
    private fun settingFxRainSurface(): Int = usage.getInt("set_fx_rain_surface", 82)
    private fun settingFxRippleChance(): Int = usage.getInt("set_fx_ripple_chance", 55)
    private fun settingFxRippleSize(): Int = usage.getInt("set_fx_ripple_size", 100)
    private fun settingFxRippleColor(): Int =
        usage.getInt("set_fx_ripple_color", 0xFFCFE8F5.toInt())
    private fun settingFxSnowCount(): Int = usage.getInt("set_fx_snow_count", 90)
    private fun settingFxSnowSpeed(): Int = usage.getInt("set_fx_snow_speed", 100)
    private fun settingFxSnowSize(): Int = usage.getInt("set_fx_snow_size", 100)
    private fun settingFxSnowSurface(): Int = usage.getInt("set_fx_snow_surface", 86)
    private fun settingFxCloudCount(): Int = usage.getInt("set_fx_cloud_count", 5)
    private fun settingFxCloudSpeed(): Int = usage.getInt("set_fx_cloud_speed", 100)
    private fun settingFxMoonSize(): Int = usage.getInt("set_fx_moon_size", 100)
    private fun settingFxBandY(): Int = usage.getInt("set_fx_band_y", 80)
    private fun settingFxMirrorSmooth(): Int = usage.getInt("set_fx_mirror_smooth", 50)
    private fun settingFxWaterOp(): Int = usage.getInt("set_fx_water_op", 100)
    private fun settingFxIceOp(): Int = usage.getInt("set_fx_ice_op", 100)
    private fun settingFxCloudSize(): Int = usage.getInt("set_fx_cloud_size", 100)
    private fun settingFxCloudHeight(): Int = usage.getInt("set_fx_cloud_height", 20)
    private fun settingFxMoonlightOp(): Int = usage.getInt("set_fx_moonlight_op", 40)
    private fun settingFxMoonlightWidth(): Int = usage.getInt("set_fx_moonlight_width", 34)
    private fun settingFxCrystalCount(): Int = usage.getInt("set_fx_crystal_count", 22)
    private fun settingFxCrystalSize(): Int = usage.getInt("set_fx_crystal_size", 100)
    private fun settingFxCrystalSpeed(): Int = usage.getInt("set_fx_crystal_speed", 100)
    private fun settingFxCrystalAlpha(): Int = usage.getInt("set_fx_crystal_alpha", 86)
    private fun settingFxCrystalColor(): Int =
        usage.getInt("set_fx_crystal_color", 0xFFFFFFFF.toInt())
    private fun settingFxCrystalEdge(): Int =
        usage.getInt("set_fx_crystal_edge", 0xFFA8C8F0.toInt())
    private fun settingFxGlassRainCount(): Int =
        usage.getInt("set_fx_glassrain_count", 70)
    private fun settingFxGlassSnowCount(): Int =
        usage.getInt("set_fx_glasssnow_count", 36)

    private fun mediaEffectName(key: String): String = when (key) {
        "ring" -> L("リングスペクトラム", "Ring Spectrum")
        "ripple" -> L("波紋", "Ripples")
        "bars" -> L("バースペクトラム", "Bar Spectrum")
        "bars_rainbow" -> L("バースペクトラム（レインボー）", "Bar Spectrum (Rainbow)")
        "halo" -> L("グロー", "Glow")
        "off" -> L("なし", "None")
        "viz_classic" -> L("クラシック", "Classic")
        "viz_rainbow" -> L("虹", "Rainbow")
        "viz_cyber" -> L("Cyber", "Cyber")
        "viz_aurora" -> L("オーロラ", "Aurora")
        "viz_ellipse" -> L("楕円形", "Ellipse")
        "viz_wave" -> L("ネオン音波", "Neon Soundwave")
        "viz_minimal" -> L("ミニマル", "Minimal")
        "viz_space" -> L("Space", "Space")
        "viz_flat" -> L("フラットスペクトラム", "Flat Spectrum")
        "viz_hud" -> L("HUDイコライザ", "HUD Equalizer")
        "viz_glowbeat" -> L("光彩ビート", "Glow Beat")
        "viz_cosmic" -> L("コズミックフュージョン", "Cosmic Fusion")
        "viz_beatwall" -> L("ビートウォール", "Beat Wall")
        "viz_enigmatic" -> L("エニグマティック", "Enigmatic Echo")
        "viz_luminance" -> L("ルミナンス", "Luminance")
        "viz_spotlight" -> L("スポットライト", "Spotlight Beat")
        "viz_hologram" -> L("ホログラム", "Hologram")
        "viz_reactive" -> L("リアクティブライト", "Reactive Lights")
        "viz_electro" -> L("エレクトロ", "Electro Dubstep")
        "viz_minbeat" -> L("ミニマルビート", "Minimal Beat")
        "viz_roundbase" -> L("ラウンドベース", "Round Base")
        else -> L("リング＋波紋", "Ring + Ripples")
    }
    /** UI language: "ja" or "en". */
    private fun settingLang(): String =
        usage.getString("set_lang", null)
            ?: if (Locale.getDefault().language == "ja") "ja" else "en"

    /** Picks the UI string for the selected language. */
    private fun L(ja: String, en: String): String =
        if (settingLang() == "en") en else ja

    private fun pageAnimName(key: String): String = when (key) {
        "fade" -> L("クロスフェード", "Crossfade")
        "zoom" -> L("しまい込む", "Zoom In")
        "rotate" -> L("回転", "Rotate")
        "paper" -> L("紙のようにめくる", "Page Curl")
        "scatter" -> L("散らばる", "Scatter")
        "iconspin" -> L("アイコンが回転", "Spinning Icons")
        "orbit" -> L("円を描いて回転", "Orbit & Spin")
        "backspin" -> L("逆回転", "Reverse Spin")
        "mist" -> L("霧散フェード", "Mist Fade")
        "ring" -> L("リングを描く", "Ring")
        "vscroll" -> L("縦スクロール", "Vertical Scroll")
        "condense" -> L("中心に凝縮", "Condense to Center")
        "shrink3d" -> L("立体的に縮小", "3D Shrink")
        else -> L("スライド（標準）", "Slide (Standard)")
    }

    /** Deterministic pseudo-random in -1..1 from a cell index. */
    private fun prand(seed: Int, salt: Int): Float {
        val x = kotlin.math.sin((seed * 31 + salt * 101).toDouble() * 12.9898) * 43758.5453
        return ((x - kotlin.math.floor(x)) * 2.0 - 1.0).toFloat()
    }

    private fun resetPageTransform(page: View) {
        page.alpha = 1f
        page.scaleX = 1f
        page.scaleY = 1f
        page.rotation = 0f
        page.rotationY = 0f
        page.translationX = 0f
        page.translationY = 0f
        if (page.width > 0) page.pivotX = page.width / 2f
        if (page.height > 0) page.pivotY = page.height / 2f
        val tag = page.tag as? String
        if (tag == "cells") {
            page.tag = null
            val grid = pageGridOf(page)
            if (grid != null) {
                for (j in 0 until grid.childCount) {
                    val c = grid.getChildAt(j)
                    c.alpha = 1f
                    c.rotation = 0f
                    c.rotationY = 0f
                    c.translationX = 0f
                    c.translationY = 0f
                    c.scaleX = 1f
                    c.scaleY = 1f
                    if (Build.VERSION.SDK_INT >= 31) c.setRenderEffect(null)
                }
            }
        }
    }

    /** The grid inside a page view: home pages wrap one in a frame,
     *  folder pages ARE the grid. */
    private fun pageGridOf(page: View): GridLayout? {
        if (page is GridLayout) return page
        val g = page as? ViewGroup ?: return null
        return (0 until g.childCount).map { g.getChildAt(it) }
            .filterIsInstance<GridLayout>().firstOrNull()
    }

    /** Drives the selected page-turn effect from the pager's scroll
     *  position. Pages are side by side, so effects are approximations:
     *  transforms are a function of each page's distance from the
     *  settled position (-1..1 while on screen). Applies to the home
     *  pager and the folder pager alike. */
    private fun applyPageAnim() {
        if (!::pager.isInitialized) return
        applyPageAnimTo(pager)
    }

    private fun applyPageAnimTo(target: SnapPager) {
        val row = target.getChildAt(0) as? ViewGroup ?: return
        val w = target.pageWidthPx
        if (w <= 0) return
        val effect = settingPageAnim()
        val sx = target.scrollX
        for (i in 0 until row.childCount) {
            val page = row.getChildAt(i)
            val p = (sx - i * w).toFloat() / w
            if (p <= -1f || p >= 1f || effect == "slide") {
                resetPageTransform(page)
                continue
            }
            val a = kotlin.math.abs(p)
            when (effect) {
                "fade" -> {
                    resetPageTransform(page)
                    page.alpha = 1f - a
                }
                "zoom" -> {
                    resetPageTransform(page)
                    val s = 1f - 0.18f * a
                    page.scaleX = s
                    page.scaleY = s
                    page.alpha = 1f - 0.35f * a
                }
                "rotate" -> {
                    resetPageTransform(page)
                    page.cameraDistance = 9000f
                    page.rotationY = p * 38f
                }
                "paper" -> {
                    resetPageTransform(page)
                    page.cameraDistance = 9000f
                    page.pivotX = if (p > 0) 0f else page.width.toFloat()
                    page.rotationY = p * 55f
                }
                "vscroll" -> {
                    // The turn reads as a vertical scroll: the leaving
                    // page rises away, the entering one rises into place.
                    resetPageTransform(page)
                    page.translationY = -p * page.height * 0.9f
                    page.alpha = 1f - 0.25f * a
                }
                "scatter", "iconspin", "orbit", "backspin", "mist", "ring", "condense", "shrink3d" -> {
                    val grid = pageGridOf(page)
                    if (grid == null) {
                        // Widget / library pages fall back to fading.
                        resetPageTransform(page)
                        page.alpha = 1f - a
                    } else {
                        page.tag = "cells"
                        page.alpha = 1f
                        // For the ring, only real cells take part: the
                        // grid also holds inert spacers for empty slots,
                        // and counting them left gaps in the circle.
                        val ringOrd = mutableMapOf<Int, Int>()
                        if (effect == "ring") {
                            var n = 0
                            for (idx in 0 until grid.childCount) {
                                if (grid.getChildAt(idx).tag == "appcell") {
                                    ringOrd[idx] = n++
                                }
                            }
                        }
                        for (j in 0 until grid.childCount) {
                            val c = grid.getChildAt(j)
                            when (effect) {
                                "scatter" -> {
                                    c.translationX = p * prand(j, 1) * dp(150)
                                    c.translationY = p * prand(j, 2) * dp(150)
                                    c.rotation = p * prand(j, 3) * 55f
                                    c.alpha = 1f - a * 0.85f
                                }
                                "iconspin" -> {
                                    c.rotation = p * 170f
                                    val s = 1f - 0.15f * a
                                    c.scaleX = s
                                    c.scaleY = s
                                }
                                "backspin" -> {
                                    c.rotation = p * -170f
                                    val s = 1f - 0.15f * a
                                    c.scaleX = s
                                    c.scaleY = s
                                }
                                "orbit" -> {
                                    // Each icon sweeps along its own arc
                                    // while spinning.
                                    val theta = p * Math.PI
                                    val r = dp(46 + ((prand(j, 4) + 1f) * 26f).toInt())
                                    c.translationX =
                                        (kotlin.math.sin(theta) * r * (if (prand(j, 5) > 0) 1 else -1)).toFloat()
                                    c.translationY =
                                        (-(1.0 - kotlin.math.cos(theta)) * r * (if (prand(j, 6) > 0) 1 else -1)).toFloat()
                                    c.rotation = p * 300f * (if (prand(j, 7) > 0) 1 else -1)
                                    c.alpha = 1f - a * 0.25f
                                }
                                "ring" -> {
                                    // Real cells gather onto a complete
                                    // ring around the page's center, fully
                                    // formed early in the turn, and the
                                    // ring itself rotates while moving
                                    // (icons may overlap - fine). Spacers
                                    // (empty slots) stay put.
                                    val ord = ringOrd[j]
                                    if (ord == null) {
                                        c.translationX = 0f
                                        c.translationY = 0f
                                        c.rotation = 0f
                                    } else {
                                        val cx = c.left + c.width / 2f
                                        val cy = c.top + c.height / 2f
                                        val gx = grid.width / 2f
                                        val gy = grid.height / 2f
                                        val total = kotlin.math.max(ringOrd.size, 1)
                                        val spin = p * Math.PI * 0.9
                                        val ang = (ord.toDouble() / total) * 2.0 * Math.PI + spin
                                        val rr = kotlin.math.min(grid.width, grid.height) * 0.32f
                                        val rx = gx + (kotlin.math.cos(ang) * rr).toFloat()
                                        val ry = gy + (kotlin.math.sin(ang) * rr).toFloat()
                                        val k = kotlin.math.min(a * 2.2f, 1f)
                                        c.translationX = (rx - cx) * k
                                        c.translationY = (ry - cy) * k
                                        c.rotation = p * 200f
                                    }
                                }
                                "condense" -> {
                                    // Icons condense toward the center.
                                    val cx = c.left + c.width / 2f
                                    val cy = c.top + c.height / 2f
                                    c.translationX = (grid.width / 2f - cx) * a * 0.88f
                                    c.translationY = (grid.height / 2f - cy) * a * 0.88f
                                    val s = 1f - 0.35f * a
                                    c.scaleX = s
                                    c.scaleY = s
                                    c.alpha = 1f - a * 0.3f
                                }
                                "shrink3d" -> {
                                    // Icons tilt in 3D while shrinking away.
                                    c.cameraDistance = 8000f
                                    c.rotationY = p * 58f
                                    c.rotation = p * 8f
                                    val s = 1f - 0.38f * a
                                    c.scaleX = s
                                    c.scaleY = s
                                    c.alpha = 1f - a * 0.25f
                                }
                                "mist" -> {
                                    // Icons swell, drift up and dissolve
                                    // at staggered rates, blurred like mist.
                                    val rate = 0.55f + (prand(j, 8) + 1f) * 0.45f
                                    c.alpha = (1f - a * rate).coerceIn(0f, 1f)
                                    val s = 1f + 0.22f * a
                                    c.scaleX = s
                                    c.scaleY = s
                                    c.translationY = -a * dp(12) * (prand(j, 9) + 1f)
                                    if (Build.VERSION.SDK_INT >= 31) {
                                        if (a > 0.02f) {
                                            c.setRenderEffect(
                                                android.graphics.RenderEffect.createBlurEffect(
                                                    a * 9f, a * 9f,
                                                    android.graphics.Shader.TileMode.CLAMP,
                                                ),
                                            )
                                        } else {
                                            c.setRenderEffect(null)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private var launcherSettingsOverlay: View? = null
    private var settingsBackAction: (() -> Unit)? = null
    private var menuBackAction: (() -> Unit)? = null
    private var menuBackTarget: View? = null
    private var settingsPreviewBox: LinearLayout? = null

    /** Fades the settings page out gently (used when leaving Settings
     *  altogether, not for page-to-page moves). */
    private fun closeSettingsAnimated() {
        val ov = launcherSettingsOverlay ?: return
        launcherSettingsOverlay = null
        settingsBackAction = null
        settingsPreviewBox = null
        ov.animate().alpha(0f).scaleX(0.97f).scaleY(0.97f)
            .translationY(dp(8).toFloat())
            .setDuration(220)
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction { root.removeView(ov) }
            .start()
    }

    private fun closeLauncherSettings() {
        launcherSettingsOverlay?.let { root.removeView(it) }
        launcherSettingsOverlay = null
        settingsBackAction = null
        settingsPreviewBox = null
    }

    /** The launcher settings screen: display sliders with a live preview,
     *  the dock-glass toggle, and backup export/import. Slider changes
     *  save and apply immediately. */
    private fun settingsSectionHeader(text: String): View {
        return TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(0xFF9E9EA7.toInt())
            setPadding(0, dp(14), 0, dp(2))
        }
    }

    /** Dedicated home-effect settings screen (the owner's ask):
     *  the mode picker plus LiteDesktopStudio-style detailed
     *  parameters per effect family. */
    private fun openEffectSettings() {
        closeLauncherSettings()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0xFF101012.toInt())
            isClickable = true
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xFF1C1C1F.toInt())
                cornerRadius = 0f
            }
            setPadding(dp(18), currentTopInset() + dp(14), dp(18), dp(12))
            isClickable = true
        }
        overlay.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        card.addView(settingsPageHeader(L("エフェクト設定", "Effect Settings")) {
            closeLauncherSettings()
            openLauncherSettings()
        })
        val settingsScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        settingsScroll.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        card.addView(settingsScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ))
        fun fxSlider(
            label: String, minV: Int, maxV: Int, cur: Int, unit: String, key: String,
        ) {
            content.addView(settingsSliderRow(label, minV, maxV, cur, unit) { v ->
                usage.edit().putInt(key, v).apply()
                homeEffectView?.refreshMode()
            })
        }
        content.addView(settingsActionRow(
            L("エフェクトの種類", "Effect") + ": " + homeEffectName(settingHomeEffect()),
        ) {
            closeLauncherSettings()
            openHomeEffectPicker()
            menuBackAction = { openEffectSettings() }
            menuBackTarget = menuOverlay
        })
        content.addView(settingsSectionHeader(L("雨", "Rain")))
        fxSlider(L("雨の本数", "Rain Count"), 10, 200, settingFxRainCount(), "", "set_fx_rain_count")
        fxSlider(L("雨の速さ", "Rain Speed"), 20, 300, settingFxRainSpeed(), "%", "set_fx_rain_speed")
        fxSlider(L("雨の波紋の高さ", "Rain Ripple Height"), 60, 95, settingFxRainSurface(), "%", "set_fx_rain_surface")
        content.addView(settingsColorRow(
            L("雨の色", "Rain Color"),
            listOf(
                0xFFBFD9E8.toInt(), 0xFFFFFFFF.toInt(), 0xFF5BE7FF.toInt(),
                0xFF8FB4D9.toInt(), 0xFF5B8CFF.toInt(),
            ),
            settingFxRainColor(),
        ) { c ->
            usage.edit().putInt("set_fx_rain_color", c).apply()
            homeEffectView?.refreshMode()
            closeLauncherSettings()
            openEffectSettings()
        })
        fxSlider(L("ガラスの雨の量", "Glass Rain Amount"), 10, 150, settingFxGlassRainCount(), "", "set_fx_glassrain_count")
        content.addView(settingsSectionHeader(L("波紋", "Ripples")))
        fxSlider(L("波紋の出やすさ", "Ripple Chance"), 0, 100, settingFxRippleChance(), "%", "set_fx_ripple_chance")
        fxSlider(L("波紋の大きさ", "Ripple Size"), 30, 200, settingFxRippleSize(), "%", "set_fx_ripple_size")
        content.addView(settingsColorRow(
            L("波紋の色", "Ripple Color"),
            listOf(
                0xFFCFE8F5.toInt(), 0xFFFFFFFF.toInt(), 0xFF5BE7FF.toInt(),
                0xFF8FD4F5.toInt(),
            ),
            settingFxRippleColor(),
        ) { c ->
            usage.edit().putInt("set_fx_ripple_color", c).apply()
            homeEffectView?.refreshMode()
            closeLauncherSettings()
            openEffectSettings()
        })
        content.addView(settingsSectionHeader(L("雪", "Snow")))
        fxSlider(L("雪の本数", "Snow Count"), 10, 200, settingFxSnowCount(), "", "set_fx_snow_count")
        fxSlider(L("雪の速さ", "Snow Speed"), 20, 300, settingFxSnowSpeed(), "%", "set_fx_snow_speed")
        fxSlider(L("雪の大きさ", "Snow Size"), 50, 200, settingFxSnowSize(), "%", "set_fx_snow_size")
        fxSlider(L("雪の着地点", "Snow Landing Height"), 60, 95, settingFxSnowSurface(), "%", "set_fx_snow_surface")
        fxSlider(L("張り付く雪の量", "Sticking Snow Amount"), 0, 80, settingFxGlassSnowCount(), "", "set_fx_glasssnow_count")
        content.addView(settingsSectionHeader(L("雪の結晶", "Snow Crystals")))
        fxSlider(L("結晶の数", "Crystal Count"), 0, 60, settingFxCrystalCount(), "", "set_fx_crystal_count")
        fxSlider(L("結晶の大きさ", "Crystal Size"), 50, 200, settingFxCrystalSize(), "%", "set_fx_crystal_size")
        fxSlider(L("結晶の速さ", "Crystal Speed"), 20, 300, settingFxCrystalSpeed(), "%", "set_fx_crystal_speed")
        fxSlider(L("結晶の濃さ", "Crystal Opacity"), 20, 100, settingFxCrystalAlpha(), "%", "set_fx_crystal_alpha")
        content.addView(
            settingsColorRow(
                L("結晶の色", "Crystal Color"),
                listOf(
                    0xFFFFFFFF.toInt(), 0xFFD8ECFF.toInt(), 0xFFFFD8EC.toInt(),
                    0xFFD2F7F7.toInt(), 0xFFE4DCFF.toInt(),
                ),
                settingFxCrystalColor(),
            ) { c ->
                usage.edit().putInt("set_fx_crystal_color", c).apply()
                homeEffectView?.refreshMode()
            }
        )
        content.addView(
            settingsColorRow(
                L("結晶の縁の色", "Crystal Edge"),
                listOf(
                    0xFFA8C8F0.toInt(), 0xFFFFFFFF.toInt(), 0xFFB9A8E8.toInt(),
                    0xFFF0A8C8.toInt(), 0xFF8FA8C8.toInt(),
                ),
                settingFxCrystalEdge(),
            ) { c ->
                usage.edit().putInt("set_fx_crystal_edge", c).apply()
                homeEffectView?.refreshMode()
            }
        )
        content.addView(settingsSectionHeader(L("雲", "Clouds")))
        fxSlider(L("雲の数", "Cloud Count"), 1, 12, settingFxCloudCount(), "", "set_fx_cloud_count")
        fxSlider(L("雲の速さ", "Cloud Speed"), 20, 300, settingFxCloudSpeed(), "%", "set_fx_cloud_speed")
        fxSlider(L("雲の大きさ", "Cloud Size"), 50, 200, settingFxCloudSize(), "%", "set_fx_cloud_size")
        fxSlider(L("雲の高さ", "Cloud Height"), 5, 60, settingFxCloudHeight(), "%", "set_fx_cloud_height")
        content.addView(settingsSectionHeader(L("月", "Moon")))
        fxSlider(L("月の大きさ", "Moon Size"), 50, 200, settingFxMoonSize(), "%", "set_fx_moon_size")
        fxSlider(L("月光の濃さ", "Moonlight Opacity"), 0, 100, settingFxMoonlightOp(), "%", "set_fx_moonlight_op")
        fxSlider(L("月光の幅", "Moonlight Width"), 10, 100, settingFxMoonlightWidth(), "%", "set_fx_moonlight_width")
        content.addView(settingsSectionHeader(L("水面・氷", "Water / Ice")))
        fxSlider(L("水面・氷の高さ", "Surface Height"), 60, 95, settingFxBandY(), "%", "set_fx_band_y")
        fxSlider(L("水面の透明度", "Water Opacity"), 10, 100, settingFxWaterOp(), "%", "set_fx_water_op")
        fxSlider(L("氷の透明度", "Ice Opacity"), 10, 100, settingFxIceOp(), "%", "set_fx_ice_op")
        content.addView(settingsSectionHeader(L("鏡面", "Mirror")))
        fxSlider(L("鏡面の滑らかさ", "Mirror Smoothness"), 0, 100, settingFxMirrorSmooth(), "%", "set_fx_mirror_smooth")
        content.addView(settingsSectionHeader(L("組み合わせ（「組み合わせ」モードで有効）", "Combo (applies in Custom Combo mode)")))
        fun fxToggle(label: String, key: String, def: Boolean) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            row.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
                )
            })
            row.addView(Switch(this).apply {
                isChecked = usage.getBoolean(key, def)
                setOnCheckedChangeListener { _, checked ->
                    usage.edit().putBoolean(key, checked).apply()
                    homeEffectView?.refreshMode()
                }
            })
            content.addView(row)
        }
        fxToggle(L("雨", "Rain"), "set_fx_c_rain", true)
        fxToggle(L("波紋", "Ripples"), "set_fx_c_ripple", true)
        fxToggle(L("雪", "Snow"), "set_fx_c_snow", false)
        fxToggle(L("雲", "Clouds"), "set_fx_c_cloud", true)
        fxToggle(L("月", "Moon"), "set_fx_c_moon", false)
        fxToggle(L("水面", "Water"), "set_fx_c_water", false)
        fxToggle(L("氷", "Ice"), "set_fx_c_ice", false)
        fxToggle(L("鏡面反射", "Mirror"), "set_fx_c_mirror", false)
        fxToggle(L("月光", "Moonlight"), "set_fx_c_moonlight", false)
        fxToggle(L("ガラスの雨", "Rain on Glass"), "set_fx_c_glassrain", false)
        fxToggle(L("張り付く雪", "Sticking Snow"), "set_fx_c_glasssnow", false)
        content.addView(settingsActionRow(L("← ランチャー設定に戻る", "← Back to Launcher Settings")) {
            closeLauncherSettings()
            openLauncherSettings()
        })
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        launcherSettingsOverlay = overlay
        settingsBackAction = {
            closeLauncherSettings()
            openLauncherSettings()
        }
    }

    // ---- First-run setup wizard -------------------------------------
    private var setupOverlay: View? = null
    private var setupPageIdx = 0

    private fun permGranted(p: String): Boolean =
        checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun setupRequiredGranted(): Boolean =
        notificationAccessGranted() && Settings.System.canWrite(this) &&
            permGranted(Manifest.permission.RECORD_AUDIO)

    private fun setupText(text: String, size: Float, color: Int, bold: Boolean = false): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }

    private fun setupPermRow(name: String, desc: String, granted: Boolean, act: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(setupText(name, 15f, Color.WHITE))
        texts.addView(setupText(desc, 12.5f, 0x99FFFFFF.toInt()).apply {
            setPadding(0, dp(2), dp(8), 0)
        })
        row.addView(texts)
        if (granted) {
            row.addView(setupText(L("✓ 許可済み", "✓ Allowed"), 13.5f, 0xFF30D158.toInt(), true))
        } else {
            row.addView(TextView(this).apply {
                text = L("許可する", "Allow")
                textSize = 13.5f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(0xFF0A84FF.toInt())
                    cornerRadius = dp(16).toFloat()
                }
                setPadding(dp(14), dp(7), dp(14), dp(7))
                isClickable = true
                setOnClickListener { act() }
            })
        }
        return row
    }

    private fun setupButton(label: String, enabled: Boolean, act: () -> Unit): View {
        return TextView(this).apply {
            text = label
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(if (enabled) Color.WHITE else 0x99FFFFFF.toInt())
            background = GradientDrawable().apply {
                setColor(if (enabled) 0xFF0A84FF.toInt() else 0xFF3A3A3C.toInt())
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48),
            ).apply { topMargin = dp(12) }
            if (enabled) {
                isClickable = true
                setOnClickListener { act() }
            }
        }
    }

    private fun buildSetupFigure(): View {
        val colors = listOf(
            0xFF5BE7FF, 0xFFFF5B9E, 0xFFB45BFF, 0xFF5B8CFF,
            0xFF5BFF8C, 0xFFFFE75B, 0xFFFF9E5B, 0xFFFC3C44,
            0xFF64D2FF, 0xFFBF5AF2, 0xFF30D158, 0xFFFF9500,
        )
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xFF1E2A38.toInt())
                cornerRadius = dp(18).toFloat()
            }
            setPadding(dp(14), dp(14), dp(14), dp(12))
        }
        val grid = android.widget.GridLayout(this).apply { columnCount = 4 }
        for (idx in 0 until 12) {
            grid.addView(View(this).apply {
                background = GradientDrawable().apply {
                    setColor(colors[idx % colors.size].toInt())
                    cornerRadius = dp(7).toFloat()
                }
            }, android.widget.GridLayout.LayoutParams().apply {
                width = dp(30)
                height = dp(30)
                setMargins(dp(5), dp(5), dp(5), dp(5))
            })
        }
        box.addView(grid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { gravity = Gravity.CENTER })
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(0x46FFFFFF)
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        for (idx in 0 until 4) {
            dock.addView(View(this).apply {
                background = GradientDrawable().apply {
                    setColor(colors[(idx * 3 + 1) % colors.size].toInt())
                    cornerRadius = dp(7).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                    setMargins(dp(5), 0, dp(5), 0)
                }
            })
        }
        box.addView(dock, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { gravity = Gravity.CENTER; topMargin = dp(10) })
        return box
    }

    private fun openSetup(page: Int) {
        setupPageIdx = page
        setupOverlay?.let { root.removeView(it) }
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0xFF101012.toInt())
            isClickable = true
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), currentTopInset() + dp(18), dp(22), dp(16))
        }
        overlay.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        card.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ))
        if (page == 0) {
            content.addView(setupText(L("iLauncher-Extra へようこそ", "Welcome to iLauncher-Extra"), 24f, Color.WHITE, true))
            content.addView(setupText(
                L("iOS 風のホーム画面アプリです。使い始める前に、必要な権限を確認します。",
                    "An iOS-style home screen. Before you start, let's check the permissions iLauncher needs."),
                13.5f, 0xCCFFFFFF.toInt(),
            ).apply { setPadding(0, dp(8), 0, dp(14)) })
            content.addView(buildSetupFigure())
            content.addView(setupText(L("必要な権限", "Required permissions"), 16f, Color.WHITE, true)
                .apply { setPadding(0, dp(18), 0, dp(2)) })
            content.addView(setupPermRow(
                L("通知へのアクセス", "Notification access"),
                L("通知バッジと通知センターが使えるようになります", "Enables notification badges and the Notification Center"),
                notificationAccessGranted(),
            ) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
            content.addView(setupPermRow(
                L("システム設定の変更", "Modify system settings"),
                L("コントロールセンターで明るさと画面回転ロックを切り替えます", "Lets the Control Center change brightness and rotation lock"),
                Settings.System.canWrite(this),
            ) {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.parse("package:" + packageName)
                })
            })
            content.addView(setupPermRow(
                L("録音", "Microphone"),
                L("メディアウィジェットのスペクトラム表示に使います", "Used for the media widget's spectrum display"),
                permGranted(Manifest.permission.RECORD_AUDIO),
            ) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MEDIA_AUDIO) })
            card.addView(setupButton(L("次へ", "Next"), true) { openSetup(1) })
        } else {
            content.addView(setupText(L("使い方", "How to use"), 22f, Color.WHITE, true))
            val tips = listOf(
                L("右上から下スワイプ：コントロールセンター", "Swipe down from the top right: Control Center"),
                L("左上から下スワイプ：通知センター", "Swipe down from the top left: Notification Center"),
                L("真ん中から下スワイプ：検索", "Swipe down from the middle: Search"),
                L("iLauncher のアイコン：設定を開く", "The iLauncher icon opens Settings"),
                L("テーマとエフェクトで見た目を変えられます", "Themes and effects change the look"),
            )
            for (tip in tips) {
                content.addView(setupText("・" + tip, 14f, 0xE6FFFFFF.toInt())
                    .apply { setPadding(0, dp(5), 0, dp(5)) })
            }
            content.addView(setupText(L("任意の権限（あとからでもOK）", "Optional permissions"), 16f, Color.WHITE, true)
                .apply { setPadding(0, dp(16), 0, dp(2)) })
            content.addView(setupPermRow(
                L("位置情報", "Location"),
                L("天気ウィジェットで今いる地域の天気を表示します", "Shows the weather for your area in the weather widget"),
                permGranted(Manifest.permission.ACCESS_COARSE_LOCATION),
            ) { requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 64) })
            content.addView(setupPermRow(
                L("連絡先", "Contacts"),
                L("検索で連絡先も探せるようになります", "Lets Search find your contacts too"),
                permGranted(Manifest.permission.READ_CONTACTS),
            ) { requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACTS) })
            if (!setupRequiredGranted()) {
                content.addView(setupText(
                    L("必須の権限がまだ許可されていません", "Some required permissions are still missing"),
                    13.5f, 0xFFFF9F0A.toInt(),
                ).apply { setPadding(0, dp(12), 0, 0) })
                card.addView(setupButton(L("権限の確認へ戻る", "Back to permissions"), true) { openSetup(0) })
            }
            card.addView(setupButton(L("使い始める", "Start using iLauncher"), setupRequiredGranted()) {
                usage.edit().putBoolean("setup_done", true).apply()
                setupOverlay?.let { root.removeView(it) }
                setupOverlay = null
                refreshCountBadges()
            })
        }
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        setupOverlay = overlay
    }

    private fun settingsPageHeader(title: String, onBack: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(10))
        }
        row.addView(TextView(this).apply {
            text = L("‹ 戻る", "‹ Back")
            textSize = 15f
            setTextColor(0xFF5BE7FF.toInt())
            setPadding(0, dp(6), dp(14), dp(6))
            setOnClickListener { onBack() }
        })
        row.addView(TextView(this).apply {
            text = title
            textSize = 17f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        return row
    }

    /** App-icon launches (CATEGORY_LAUNCHER without CATEGORY_HOME)
     *  open the settings page; the Home button keeps going home. */
    private fun routeFromIntent(intent: Intent?): Boolean {
        val cats = intent?.categories ?: return false
        if (cats.contains(Intent.CATEGORY_LAUNCHER) &&
            !cats.contains(Intent.CATEGORY_HOME)) {
            closeOverlays()
            openLauncherSettings()
            launcherSettingsOverlay?.let { ov ->
                ov.alpha = 0f
                ov.scaleX = 0.97f
                ov.scaleY = 0.97f
                ov.translationY = dp(12).toFloat()
                ov.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(300)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .start()
            }
            return true
        }
        return false
    }

    /** One full-screen settings page; returns its content column. */
    private fun settingsPage(title: String, onBack: () -> Unit): LinearLayout {
        closeLauncherSettings()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0xFF101012.toInt())
            isClickable = true
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xFF1C1C1F.toInt())
                cornerRadius = 0f
            }
            setPadding(dp(18), currentTopInset() + dp(14), dp(18), dp(12))
            isClickable = true
        }
        overlay.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        card.addView(settingsPageHeader(title, onBack))
        val settingsScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        settingsScroll.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        card.addView(settingsScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ))
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        launcherSettingsOverlay = overlay
        settingsBackAction = onBack
        return content
    }

    private fun settingsIndexRow(color: Int, kind: Int, label: String, act: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(11), dp(2), dp(11))
            setOnClickListener { act() }
        }
        val iconBox = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(7).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
        }
        iconBox.addView(
            CcGlyphView(this, kind, 0xFFFFFFFF.toInt()),
            FrameLayout.LayoutParams(dp(20), dp(20)).apply { gravity = Gravity.CENTER },
        )
        row.addView(iconBox)
        row.addView(TextView(this).apply {
            text = label
            textSize = 15.5f
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 20f
            setTextColor(0x66FFFFFF)
        })
        return row
    }

    /** The settings index: iOS-Settings-style category rows. */
    private fun openLauncherSettings() {
        val content = settingsPage(L("設定", "Settings")) { closeSettingsAnimated() }
        content.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.14f).toInt(),
            )
        })
        settingsBackAction = {
            Toast.makeText(
                this,
                L("設定は終了しません（ホームボタンでホームへ）", "Settings stays open; press Home to leave"),
                Toast.LENGTH_SHORT,
            ).show()
        }
        content.addView(settingsIndexRow(0xFF8E8E93.toInt(), CC_GEAR, L("一般", "General")) {
            openSettingsCategory("general")
        })
        content.addView(settingsIndexRow(0xFF0A84FF.toInt(), CC_SUN, L("画面表示", "Display")) {
            openSettingsCategory("display")
        })
        content.addView(settingsIndexRow(0xFFBF5AF2.toInt(), CC_ROTATE, L("ページアニメーション", "Page Animation")) {
            closeLauncherSettings()
            openPageAnimPicker()
            menuBackAction = { openLauncherSettings() }
            menuBackTarget = menuOverlay
        })
        content.addView(settingsIndexRow(0xFF5E5CE6.toInt(), CC_SPARKLE, L("エフェクト設定", "Effect Settings")) {
            closeLauncherSettings()
            openEffectSettings()
        })
        content.addView(settingsIndexRow(0xFFFF6482.toInt(), CC_PAINT, L("テーマ", "Theme")) {
            closeLauncherSettings()
            openThemePicker()
            menuBackAction = { openLauncherSettings() }
            menuBackTarget = menuOverlay
        })
        content.addView(settingsIndexRow(0xFF40C8E0.toInt(), CC_CLOCK, L("時計設定", "Clock")) {
            openSettingsCategory("clock")
        })
        content.addView(settingsIndexRow(0xFF32ADE6.toInt(), CC_SLIDERS, L("コントロールセンター", "Control Center")) {
            openSettingsCategory("cc")
        })
        content.addView(settingsIndexRow(0xFFFC3C44.toInt(), CC_NOTE, L("メディア", "Media")) {
            openSettingsCategory("media")
        })
        content.addView(settingsIndexRow(0xFFFF9500.toInt(), CC_BELL, L("通知", "Notifications")) {
            openSettingsCategory("notifications")
        })
        content.addView(TextView(this).apply {
            text = "iLauncher-Extra v" + BuildConfig.VERSION_NAME
            textSize = 12f
            setTextColor(0x66FFFFFF)
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        })
    }

    private fun settingsNavRow(label: String, value: String?, act: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(12), dp(2), dp(12))
            setOnClickListener { act() }
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (value != null) {
            row.addView(TextView(this).apply {
                text = value
                textSize = 14f
                setTextColor(0x99FFFFFF.toInt())
                setPadding(0, 0, dp(6), 0)
            })
        }
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 20f
            setTextColor(0x66FFFFFF)
        })
        return row
    }

    /** One setting gets its own page, so a scroll slip on some other
     *  page can never change it by accident. */
    private fun openSettingPage(cat: String, title: String, build: (LinearLayout) -> Unit) {
        val content = settingsPage(title) {
            closeLauncherSettings()
            openSettingsCategory(cat)
        }
        build(content)
    }

    private fun colorSettingPage(cat: String, title: String, options: List<Int>,
        current: Int, apply: (Int) -> Unit) {
        openSettingPage(cat, title) { content ->
            content.addView(settingsColorRow(title, options, current) { c ->
                apply(c)
                colorSettingPage(cat, title, options, c, apply)
            })
        }
    }

    private fun openWidgetOpacityPage() {
        openSettingPage("display", L("ウィジェットの透明度", "Widget Opacity")) { content ->
            val rows = listOf(
                "clock" to L("時計", "Clock"),
                "calendar" to L("カレンダー", "Calendar"),
                "weather" to L("天気", "Weather"),
                "system" to L("システム", "System"),
                "sysring" to L("システムモニター（円グラフ）", "System Monitor (Rings)"),
                "systext" to L("システムモニター（テキスト）", "System Monitor (Text)"),
                "netgraph" to L("通信モニター（グラフ）", "Network Monitor (Graph)"),
                "nettext" to L("通信モニター（テキスト）", "Network Monitor (Text)"),
                "todo" to "Todo",
                "memo" to L("メモ帳", "Memo"),
                "sticky" to L("付箋", "Sticky Note"),
                "calc" to L("電卓", "Calculator"),
                "battery" to L("バッテリー", "Battery"),
                "wifi" to L("Wi-Fi詳細", "Wi-Fi Details"),
                "volume" to L("ボリューム", "Volume"),
                "photo" to L("フォトフレーム", "Photo Frame"),
                "stocks" to L("株価", "Stocks"),
            )
            for ((type, label) in rows) {
                content.addView(settingsSliderRow(label, 0, 100, widgetOpacity(type), "%") { v ->
                    usage.edit().putInt("walpha_" + type, v).apply()
                    refreshWidgets()
                    rebuildPages()
                })
            }
        }
    }

    private fun openMonitorColorsPage() {
        openSettingPage("display", L("モニターの色", "Monitor Colors")) { content ->
            val palette = listOf(
                0xFF30D158.toInt(), 0xFF0A84FF.toInt(), 0xFF64D2FF.toInt(),
                0xFFFF9F0A.toInt(), 0xFFFF453A.toInt(), 0xFFBF5AF2.toInt(),
                0xFFFFD60A.toInt(), 0xFFFF6482.toInt(), 0xFFFFFFFF.toInt(),
            )
            val rows = listOf(
                Triple("mon_color_cpu", "CPU", 0xFF30D158.toInt()),
                Triple("mon_color_mem", L("メモリ", "Memory"), 0xFF0A84FF.toInt()),
                Triple("mon_color_read", L("ディスク読込", "Disk Read"), 0xFF64D2FF.toInt()),
                Triple("mon_color_write", L("ディスク書込", "Disk Write"), 0xFFFF9F0A.toInt()),
                Triple("mon_color_down", L("受信", "Download"), 0xFF30D158.toInt()),
                Triple("mon_color_up", L("送信", "Upload"), 0xFFFF9F0A.toInt()),
                Triple("vol_color", L("ボリューム", "Volume"), 0xFF7FE7DC.toInt()),
            )
            for ((key, label, def) in rows) {
                content.addView(settingsNavRow(label, null) {
                    colorSettingPage("display", label, palette, monColor(key, def)) { c ->
                        usage.edit().putInt(key, c).apply()
                        refreshWidgets()
                        rebuildPages()
                    }
                })
            }
        }
    }

    private fun openCcSlotPicker(slot: Int) {
        openSettingPage("cc", L("ショートカット", "Shortcut") + " " + slot) { content ->
            val current = ccSlotAction(slot)
            for ((key, name) in listOf(
                "torch" to L("ライト", "Flashlight"),
                "timer" to L("タイマー", "Timer"),
                "calc" to L("電卓", "Calculator"),
                "camera" to L("カメラ", "Camera"),
            )) {
                content.addView(menuRow(name + if (current == key) " ✓" else "", Color.WHITE, null) {
                    usage.edit().putString("set_cc_slot" + slot, key).apply()
                    openSettingsCategory("cc")
                })
            }
            content.addView(settingsDivider())
            for (e in apps.sortedBy { it.label.lowercase() }) {
                val v = "app:" + e.packageName
                content.addView(menuRow(e.label + if (current == v) " ✓" else "", Color.WHITE, null) {
                    usage.edit().putString("set_cc_slot" + slot, v).apply()
                    openSettingsCategory("cc")
                })
            }
        }
    }

    private fun openSettingsCategory(cat: String) {
        val title = when (cat) {
            "general" -> L("一般", "General")
            "display" -> L("画面表示", "Display")
            "media" -> L("メディア", "Media")
            "clock" -> L("時計設定", "Clock")
            "cc" -> L("コントロールセンター", "Control Center")
            else -> L("通知", "Notifications")
        }
        val content = settingsPage(title) {
            closeLauncherSettings()
            openLauncherSettings()
        }
        when (cat) {
            "display" -> {
                val preview = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, dp(8))
                }
                content.addView(preview)
                settingsPreviewBox = preview
                refreshSettingsPreview()
                content.addView(settingsNavRow(L("アイコンサイズ", "Icon Size"), settingIconDp().toString() + "dp") {
                    openSettingPage("display", L("アイコンサイズ", "Icon Size")) { content ->
                val preview = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, dp(8))
                }
                content.addView(preview)
                settingsPreviewBox = preview
                refreshSettingsPreview()
        content.addView(settingsSliderRow(L("アイコンサイズ", "Icon Size"), 48, 68, settingIconDp(), "dp") { v ->
            usage.edit().putInt("set_icon_dp", v).apply()
            rebuildPages()
            refreshSettingsPreview()
        })
                    }
                })
                content.addView(settingsNavRow(L("フォルダアイコンのサイズ", "Folder Icon Size"), settingFolderIconDp().toString() + "dp") {
                    openSettingPage("display", L("フォルダアイコンのサイズ", "Folder Icon Size")) { content ->
                val preview = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, dp(8))
                }
                content.addView(preview)
                settingsPreviewBox = preview
                refreshSettingsPreview()
        content.addView(settingsSliderRow(L("フォルダアイコンのサイズ", "Folder Icon Size"), 48, 68, settingFolderIconDp(), "dp") { v ->
            usage.edit().putInt("set_folder_icon_dp", v).apply()
            rebuildPages()
            refreshSettingsPreview()
        })
                    }
                })
                content.addView(settingsNavRow(L("ラベルサイズ（0で非表示）", "Label Size (0 hides)"), if (settingLabelSp() == 0) L("非表示", "Hidden") else settingLabelSp().toString() + "sp") {
                    openSettingPage("display", L("ラベルサイズ（0で非表示）", "Label Size (0 hides)")) { content ->
                val preview = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, dp(8))
                }
                content.addView(preview)
                settingsPreviewBox = preview
                refreshSettingsPreview()
        content.addView(settingsSliderRow(L("ラベルサイズ（0で非表示）", "Label Size (0 hides)"), 0, 13, settingLabelSp(), "sp") { v ->
            usage.edit().putInt("set_label_sp", v).apply()
            rebuildPages()
            refreshSettingsPreview()
        })
                    }
                })
                content.addView(settingsNavRow(L("背景ぼかし", "Background Blur"), settingBlur().toString()) {
                    openSettingPage("display", L("背景ぼかし", "Background Blur")) { content ->
        content.addView(settingsSliderRow(L("背景ぼかし", "Background Blur"), 0, 30, settingBlur(), "") { v ->
            usage.edit().putInt("set_blur", v).apply()
        })
                    }
                })
        val glassRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        glassRow.addView(TextView(this).apply {
            text = L("ドックのすりガラス", "Dock Glass")
            textSize = 14f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        glassRow.addView(Switch(this).apply {
            isChecked = settingDockGlass()
            setOnCheckedChangeListener { _, on ->
                usage.edit().putBoolean("set_dock_glass", on).apply()
                recreateDock()
            }
        })
        content.addView(glassRow)
                content.addView(settingsNavRow(L("アニメーションの速さ", "Animation Speed"), usage.getInt("set_anim_speed", 100).toString() + "%") {
                    openSettingPage("display", L("アニメーションの速さ", "Animation Speed")) { content ->
        content.addView(settingsSliderRow(L("アニメーションの速さ", "Animation Speed"), 50, 200, usage.getInt("set_anim_speed", 100), "%") { v ->
            usage.edit().putInt("set_anim_speed", v).apply()
        })
                    }
                })
        val liquidRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        liquidRow.addView(TextView(this).apply {
            text = L("リキッドグラス（背景ぼかし）", "Liquid Glass (Backdrop Blur)")
            textSize = 14f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        liquidRow.addView(Switch(this).apply {
            isChecked = settingLiquidGlass()
            setOnCheckedChangeListener { _, on ->
                usage.edit().putBoolean("set_glass_liquid", on).apply()
            }
        })
        content.addView(liquidRow)
                content.addView(settingsNavRow(L("ウィジェットの背景色", "Widget Background Color"), null) {
                    colorSettingPage("display", L("ウィジェットの背景色", "Widget Background Color"),
                        listOf(
                            0xB31B1B1E.toInt(), 0xB3000000.toInt(), 0xB31B2A4A.toInt(),
                            0xB31B3A2A.toInt(), 0xB33A1B26.toInt(), 0xB32A1B3A.toInt(),
                        ),
                        settingWidgetBg(),
                    ) { c ->
                        usage.edit().putInt("set_widget_bg", c).apply()
                        refreshWidgets()
                        rebuildPages()
                    }
                })
                content.addView(settingsNavRow(L("モニターの色", "Monitor Colors"), null) {
                    openMonitorColorsPage()
                })
                content.addView(settingsNavRow(L("ウィジェットの透明度", "Widget Opacity"), null) {
                    openWidgetOpacityPage()
                })
            }
            "clock" -> {
                content.addView(settingsNavRow(L("アナログ時計の背景の透明度", "Analog Clock BG Opacity"), settingAclockBg().toString() + "%") {
                    openSettingPage("clock", L("アナログ時計の背景の透明度", "Analog Clock BG Opacity")) { content ->
        content.addView(settingsSliderRow(L("アナログ時計の背景の透明度", "Analog Clock BG Opacity"), 0, 100, settingAclockBg(), "%") { v ->
            usage.edit().putInt("set_aclock_bg", v).apply()
            rebuildPages()
            refreshWidgets()
        })
                    }
                })
                content.addView(settingsNavRow(L("秒針の色", "Second Hand Color"), null) {
                    colorSettingPage("clock", L("秒針の色", "Second Hand Color"),
                        listOf(
                            0xFFFFCC00.toInt(), 0xFFFF3B30.toInt(), 0xFF0A84FF.toInt(),
                            0xFF30D158.toInt(), 0xFFFF9F0A.toInt(), 0xFFFFFFFF.toInt(),
                        ),
                        settingSecondColor(),
                    ) { c ->
                        usage.edit().putInt("set_second_color", c).apply()
                        refreshWidgets()
                        rebuildPages()
                    }
                })
            }
            "cc" -> {
                for (slot in 1..4) {
                    content.addView(settingsNavRow(
                        L("ショートカット", "Shortcut") + " " + slot,
                        ccSlotName(ccSlotAction(slot)),
                    ) {
                        openCcSlotPicker(slot)
                    })
                }
                content.addView(settingsNavRow(L("背景色", "Background Color"), null) {
                    colorSettingPage("cc", L("背景色", "Background Color"),
                        listOf(
                            0xFFEDF0F3.toInt(), 0xFFFFFFFF.toInt(), 0xFFF5EFE0.toInt(),
                            0xFFFDE8EF.toInt(), 0xFFE3F0FF.toInt(), 0xFFE4F7EA.toInt(),
                            0xFFEDE7F6.toInt(), 0xFF2A2E35.toInt(), 0xFF1B2A4A.toInt(),
                        ),
                        settingCcBg(),
                    ) { c ->
                        usage.edit().putInt("set_cc_bg", c).apply()
                    }
                })
                content.addView(settingsNavRow(L("透明度", "Opacity"), settingCcAlpha().toString() + "%") {
                    openSettingPage("cc", L("透明度", "Opacity")) { content ->
        content.addView(settingsSliderRow(L("透明度", "Opacity"), 30, 100, settingCcAlpha(), "%") { v ->
            usage.edit().putInt("set_cc_alpha", v).apply()
        })
                    }
                })
                val overlayRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                }
                overlayRow.addView(TextView(this).apply {
                    text = L("他のアプリでも開く（上端の帯）", "Open over other apps (top strip)")
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                overlayRow.addView(Switch(this).apply {
                    isChecked = usage.getBoolean(StripService.PREF_KEY, false)
                    setOnCheckedChangeListener { _, on ->
                        usage.edit().putBoolean(StripService.PREF_KEY, on).apply()
                        if (on && !android.provider.Settings.canDrawOverlays(this@MainActivity)) {
                            ccToast(L("『他のアプリの上に表示』を許可してください", "Please allow drawing over other apps"))
                            try {
                                startActivity(android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:$packageName")))
                            } catch (e: Exception) { /* settings app missing */ }
                        }
                        StripService.refresh(this@MainActivity)
                    }
                })
                content.addView(overlayRow)
                content.addView(TextView(this).apply {
                    text = L("画面の上端を下へ引くと、どのアプリの上でもコントロールセンター（右側）と通知センター（左・中央）を開けます。",
                        "Pull down from the top edge to open the Control Center (right side) or Notification Center (left/center) over any app.")
                    textSize = 12f
                    setTextColor(0xFF8E8E93.toInt())
                    setPadding(0, 0, 0, dp(8))
                })
            }
            "media" -> {
                content.addView(settingsNavRow(L("メディアエフェクト", "Media Effect"), mediaEffectName(settingMediaEffect())) {
                    closeLauncherSettings()
                    openMediaEffectPicker()
                    menuBackAction = { openSettingsCategory("media") }
                    menuBackTarget = menuOverlay
                })
                content.addView(settingsNavRow(L("メディアのフレームレート", "Media Frame Rate"), settingMediaFps().toString() + "fps") {
                    closeLauncherSettings()
                    openMediaFpsPicker()
                    menuBackAction = { openSettingsCategory("media") }
                    menuBackTarget = menuOverlay
                })
                content.addView(settingsNavRow(L("メディアボタンの透過", "Media Button Opacity"), settingMediaBtnOp().toString() + "%") {
                    openSettingPage("media", L("メディアボタンの透過", "Media Button Opacity")) { content ->
        content.addView(settingsSliderRow(L("メディアボタンの透過", "Media Button Opacity"), 0, 50, settingMediaBtnOp(), "%") { v ->
            usage.edit().putInt("set_media_btn_op", v).apply()
            rebuildPages()
            refreshWidgets()
        })
                    }
                })
                content.addView(settingsNavRow(L("メディア背景の透過", "Media Background Opacity"), settingMediaBgOp().toString() + "%") {
                    openSettingPage("media", L("メディア背景の透過", "Media Background Opacity")) { content ->
        content.addView(settingsSliderRow(L("メディア背景の透過", "Media Background Opacity"), 0, 100, settingMediaBgOp(), "%") { v ->
            usage.edit().putInt("set_media_bg_op", v).apply()
            rebuildPages()
            refreshWidgets()
        })
                    }
                })
                content.addView(settingsNavRow(L("メディアの基準色", "Media Accent Color"), null) {
                    colorSettingPage("media", L("メディアの基準色", "Media Accent Color"),
                        listOf(
                            0xFF5BE7FF.toInt(), 0xFFFF5B9E.toInt(), 0xFFB45BFF.toInt(),
                            0xFF5B8CFF.toInt(), 0xFF5BFF8C.toInt(), 0xFFFFE75B.toInt(),
                            0xFFFF9E5B.toInt(),
                        ),
                        settingMediaAccent(),
                    ) { c ->
                        usage.edit().putInt("set_media_accent", c).apply()
                        refreshWidgets()
                        rebuildPages()
                    }
                })
                content.addView(settingsNavRow(L("メディアの背景色", "Media Background Color"), null) {
                    colorSettingPage("media", L("メディアの背景色", "Media Background Color"),
                        listOf(
                            0xFF1B1B1E.toInt(), 0xFF000000.toInt(), 0xFF1B2A4A.toInt(),
                            0xFF1B3A2A.toInt(), 0xFF3A1B26.toInt(), 0xFF2A1B3A.toInt(),
                        ),
                        settingMediaBg(),
                    ) { c ->
                        usage.edit().putInt("set_media_bg", c).apply()
                        refreshWidgets()
                        rebuildPages()
                    }
                })
            }
            "notifications" -> {
        val badgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        badgeRow.addView(TextView(this).apply {
            text = L("通知バッジ", "Notification Badges")
            textSize = 14f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        badgeRow.addView(Switch(this).apply {
            isChecked = badgesEnabled()
            setOnCheckedChangeListener { _, on ->
                usage.edit().putBoolean("set_badges", on).apply()
                refreshCountBadges()
                if (on && !notificationAccessGranted()) {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            }
        })
        content.addView(badgeRow)
        if (!notificationAccessGranted()) {
            content.addView(settingsActionRow(L("通知へのアクセスを許可する", "Allow Notification Access")) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            })
        }
            }
            else -> {
                val showHiddenRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                }
                showHiddenRow.addView(TextView(this).apply {
                    text = L("非表示にしたアプリも表示", "Show Hidden Apps")
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                showHiddenRow.addView(Switch(this).apply {
                    isChecked = settingShowHidden()
                    setOnCheckedChangeListener { _, on ->
                        usage.edit().putBoolean("set_show_hidden", on).apply()
                        rebuildPages()
                    }
                })
                content.addView(showHiddenRow)
        content.addView(settingsNavRow(
            L("正確な位置情報（天気）", "Precise Location (Weather)"),
            if (preciseLocationGranted()) L("使用中", "On") else L("オフ", "Off"),
        ) {
            if (preciseLocationGranted()) {
                Toast.makeText(
                    this,
                    L("オフにする場合はシステム設定の権限から変更してください", "To turn it off, change the permission in system settings"),
                    Toast.LENGTH_LONG,
                ).show()
            } else {
                requestPermissions(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                    REQ_PRECISE_LOCATION,
                )
            }
        })
        content.addView(settingsActionRow(L("言語", "Language") + ": " + if (settingLang() == "en") "English" else "日本語") {
            closeLauncherSettings()
            openLangPicker()
            menuBackAction = { openSettingsCategory("general") }
            menuBackTarget = menuOverlay
        })
        content.addView(settingsDivider())
        content.addView(settingsActionRow(L("バックアップを書き出す", "Export Backup")) {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(
                    Intent.EXTRA_TITLE,
                    "iLauncher-backup-" +
                        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) + ".json",
                )
            }
            startActivityForResult(intent, REQ_EXPORT)
        })
        content.addView(settingsActionRow(L("バックアップを読み込む", "Import Backup")) {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQ_IMPORT)
        })
        content.addView(settingsActionRow(L("設定をリセット", "Reset Settings"), red = true) {
            usage.edit()
                .remove("set_icon_dp").remove("set_label_sp")
                .remove("set_blur").remove("set_dock_glass")
                .remove("set_aclock_bg").remove("set_badges").remove("set_folder_icon_dp")
                .remove("set_anim_speed").remove("set_glass_liquid")
                .remove("set_show_hidden")
                    .remove("set_cc_slot1").remove("set_cc_slot2")
                    .remove("set_cc_slot3").remove("set_cc_slot4")
                    .remove("set_cc_bg").remove("set_cc_alpha")
                .remove("set_second_color").remove("set_widget_bg")
                .remove("set_page_anim").remove("set_lang").remove("set_media_effect")
                .remove("set_media_fps").remove("set_media_btn_op")
                .remove("set_media_bg_op").remove("set_media_accent")
                .remove("set_media_bg").remove("set_home_effect")
                .remove("set_fx_rain_count").remove("set_fx_rain_speed")
                .remove("set_fx_rain_color").remove("set_fx_rain_surface")
                .remove("set_fx_ripple_chance").remove("set_fx_ripple_size")
                .remove("set_fx_ripple_color").remove("set_fx_snow_count")
                .remove("set_fx_snow_speed").remove("set_fx_snow_size")
                .remove("set_fx_snow_surface").remove("set_fx_cloud_count")
                .remove("set_fx_cloud_speed").remove("set_fx_moon_size")
                .remove("set_fx_band_y")
                .remove("set_fx_c_rain").remove("set_fx_c_ripple")
                .remove("set_fx_c_snow").remove("set_fx_c_cloud")
                .remove("set_fx_c_moon").remove("set_fx_c_water")
                .remove("set_fx_c_ice").remove("set_fx_c_mirror")
                .remove("set_fx_mirror_smooth")
                .remove("set_fx_water_op").remove("set_fx_ice_op")
                .remove("set_fx_cloud_size").remove("set_fx_cloud_height")
                .remove("set_fx_moonlight_op").remove("set_fx_moonlight_width")
                .remove("set_fx_crystal_count").remove("set_fx_crystal_size")
                .remove("set_fx_crystal_speed").remove("set_fx_crystal_alpha")
                .remove("set_fx_crystal_color").remove("set_fx_crystal_edge")
                .remove("set_fx_c_moonlight")
                .remove("set_fx_glassrain_count").remove("set_fx_glasssnow_count")
                .remove("set_fx_c_glassrain").remove("set_fx_c_glasssnow")
                .apply()
            rebuildPages()
            recreateDock()
            closeLauncherSettings()
            openSettingsCategory("general")
        })
            }
        }
    }

    private fun refreshSettingsPreview() {
        val box = settingsPreviewBox ?: return
        box.removeAllViews()
        for (e in apps.take(3)) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(10), 0, dp(10), 0)
            }
            cell.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(settingIconDp()), dp(settingIconDp()))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(iconFor(e))
            })
            if (settingLabelSp() > 0) {
                cell.addView(TextView(this).apply {
                    text = e.label
                    textSize = settingLabelSp().toFloat()
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(
                        dp(76), ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(3) }
                })
            }
            box.addView(cell)
        }
    }

    private fun settingsSliderRow(
        title: String, min: Int, max: Int, value: Int, unit: String,
        onChange: (Int) -> Unit,
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(2))
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valueLabel = TextView(this).apply {
            text = "$value$unit"
            textSize = 13f
            setTextColor(0xFF9E9EA7.toInt())
        }
        head.addView(valueLabel)
        row.addView(head)
        row.addView(SeekBar(this).apply {
            this.max = max - min
            progress = value - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val v = min + p
                        valueLabel.text = "$v$unit"
                        onChange(v)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { }
                override fun onStopTrackingTouch(sb: SeekBar?) { }
            })
        })
        return row
    }


    private fun openLangPicker() {
        closeMenu()
        val content = settingsPage(L("言語", "Language")) {
            closeLauncherSettings()
            openSettingsCategory("general")
        }
        val current = settingLang()
        content.addView(menuRow(
            L("端末の言語に合わせる", "Use Device Language") +
                if (usage.getString("set_lang", null) == null) " ✓" else "",
            Color.WHITE, null,
        ) {
            usage.edit().remove("set_lang").apply()
            refreshWidgets()
            rebuildPages()
            recreateDock()
            openSettingsCategory("general")
        })
        for ((key, label) in listOf("ja" to "日本語", "en" to "English")) {
            content.addView(menuRow(label + if (key == current) " ✓" else "", Color.WHITE, null) {
                usage.edit().putString("set_lang", key).apply()
                refreshWidgets()
                rebuildPages()
                recreateDock()
                openSettingsCategory("general")
            })
        }
    }

    private fun openPageAnimPicker() {
        closeMenu()
        val content = settingsPage(L("ページアニメーション", "Page Animation")) {
            closeLauncherSettings()
            openLauncherSettings()
        }
        val current = settingPageAnim()
        for (key in listOf("slide", "fade", "zoom", "rotate", "paper", "scatter", "iconspin", "orbit", "backspin", "mist", "ring", "vscroll", "condense", "shrink3d")) {
            val label = pageAnimName(key) + if (key == current) " ✓" else ""
            content.addView(menuRow(label, Color.WHITE, null) {
                usage.edit().putString("set_page_anim", key).apply()
                applyPageAnim()
                openLauncherSettings()
            })
        }
    }

    private fun openMediaEffectPicker() {
        closeMenu()
        val list = settingsPage(L("メディアエフェクト", "Media Effect")) {
            closeLauncherSettings()
            openSettingsCategory("media")
        }
        val current = settingMediaEffect()
        for (key in listOf(
            "ring_ripple", "ring", "ripple", "bars", "bars_rainbow", "halo", "off",
            "viz_classic", "viz_rainbow", "viz_cyber", "viz_aurora", "viz_ellipse", "viz_wave",
            "viz_minimal", "viz_space", "viz_flat", "viz_hud", "viz_glowbeat", "viz_cosmic",
            "viz_beatwall", "viz_enigmatic", "viz_luminance", "viz_spotlight", "viz_hologram",
            "viz_reactive", "viz_electro", "viz_minbeat", "viz_roundbase",
        )) {
            val label = mediaEffectName(key) + if (key == current) " ✓" else ""
            list.addView(menuRow(label, Color.WHITE, null) {
                usage.edit().putString("set_media_effect", key).apply()
                rebuildPages()
                refreshWidgets()
                openSettingsCategory("media")
            })
        }
    }
    private fun openThemePicker() {
        closeMenu()
        val listBox = settingsPage(L("テーマ", "Theme")) {
            closeLauncherSettings()
            openLauncherSettings()
        }
        val current = usage.getString("set_theme_id", "builtin.ios16")
        listBox.addView(menuRow("iOS 16" + if (current == "builtin.ios16") " ✓" else "", Color.WHITE, null) {
            applyTheme("builtin.ios16")
            openLauncherSettings()
        })
        listBox.addView(menuRow("iOS 6" + if (current == "builtin.ios6") " ✓" else "", Color.WHITE, null) {
            applyTheme("builtin.ios6")
            openLauncherSettings()
        })
        listBox.addView(menuRow("iOS 10" + if (current == "builtin.ios10") " ✓" else "", Color.WHITE, null) {
            applyTheme("builtin.ios10")
            openLauncherSettings()
        })
        listBox.addView(menuRow(L("ガラス", "Glass") + if (current == "builtin.glass") " ✓" else "", Color.WHITE, null) {
            applyTheme("builtin.glass")
            openLauncherSettings()
        })
        listBox.addView(menuRow(L("木目", "Wood") + if (current == "builtin.wood") " ✓" else "", Color.WHITE, null) {
            applyTheme("builtin.wood")
            openLauncherSettings()
        })
        for ((tid, tname) in listOf(
            "builtin.water" to L("水々しい", "Water"),
            "builtin.forest" to L("森", "Forest"),
            "builtin.ice" to L("氷", "Ice"),
            "builtin.snow" to L("雪", "Snow"),
            "builtin.magma" to L("マグマ", "Magma"),
            "builtin.rose" to L("バラとイバラ", "Rose & Thorns"),
            "builtin.metalred" to L("赤黒メタリック", "Red Metal"),
            "builtin.metalgold" to L("金黒メタリック", "Gold Metal"),
            "builtin.metalcyber" to L("サイバーメタリック", "Cyber Metal"),
            "builtin.metalrainbow" to L("レインボーメタリック", "Rainbow Metal"),
        )) {
            listBox.addView(menuRow(tname + if (current == tid) " ✓" else "", Color.WHITE, null) {
                applyTheme(tid)
                openLauncherSettings()
            })
        }
        for ((id, name) in importedThemes()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(11), dp(6), dp(11))
                isClickable = true
                setOnClickListener {
                    applyTheme(id)
                    openLauncherSettings()
                }
            }
            row.addView(TextView(this).apply {
                text = name + if (current == id) " ✓" else ""
                textSize = 15f
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = "✕"
                textSize = 14f
                setTextColor(0xFFFF8080.toInt())
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(4), dp(12), dp(4))
                isClickable = true
                setOnClickListener {
                    deleteTheme(id)
                    openThemePicker()
                }
            })
            listBox.addView(row)
        }
        listBox.addView(menuRow(L("テーマファイル (.ilos) を読み込む", "Import a theme file (.ilos)"), 0xFF8FD0FF.toInt(), null) {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQ_ILOS)
        })
    }


    private fun openHomeEffectPicker() {
        closeMenu()
        val listBox = settingsPage(L("ホームエフェクト", "Home Effect")) {
            closeLauncherSettings()
            openEffectSettings()
        }
        val current = settingHomeEffect()
        for (key in listOf(
            "off", "auto", "uyuni", "chichibugahama", "pamukkale", "sahara",
            "combo", "rain_ripple", "snow_ripple",
            "rain", "snow", "ripple", "cloud", "moon", "sun", "moonlight", "water", "ice",
            "glass_rain", "glass_snow",
        )) {
            val label = homeEffectName(key) + if (key == current) " ✓" else ""
            listBox.addView(menuRow(label, Color.WHITE, null) {
                usage.edit().putString("set_home_effect", key).apply()
                homeEffectView?.refreshMode()
                openEffectSettings()
            })
        }
    }

    private fun openMediaFpsPicker() {
        closeMenu()
        val content = settingsPage(L("メディアのフレームレート", "Media Frame Rate")) {
            closeLauncherSettings()
            openSettingsCategory("media")
        }
        val current = settingMediaFps()
        for (fps in listOf(30, 60, 120)) {
            val label = fps.toString() + "fps" + if (fps == current) " ✓" else ""
            content.addView(menuRow(label, Color.WHITE, null) {
                usage.edit().putInt("set_media_fps", fps).apply()
                rebuildPages()
                refreshWidgets()
                openSettingsCategory("media")
            })
        }
    }
    private fun settingsColorRow(
        label: String,
        options: List<Int>,
        current: Int,
        onPick: (Int) -> Unit,
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
            )
        })
        for (c in options) {
            row.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    if (c == current) {
                        setStroke(dp(2), Color.WHITE)
                    } else {
                        setStroke(dp(1), 0x55FFFFFF)
                    }
                }
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                    setMargins(dp(4), 0, dp(4), 0)
                }
                isClickable = true
                setOnClickListener { onPick(c) }
            })
        }
        return row
    }

    private fun settingsActionRow(label: String, red: Boolean = false, onClick: () -> Unit): View =
        TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(if (red) 0xFFFF453A.toInt() else Color.WHITE)
            setPadding(0, dp(11), 0, dp(11))
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun settingsDivider(): View = View(this).apply {
        setBackgroundColor(0x33FFFFFF)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 1,
        ).apply {
            topMargin = dp(6)
            bottomMargin = dp(2)
        }
    }

    /** Backup export: the whole "usage" prefs plus every custom icon
     *  (PNG bytes as Base64) in one JSON file, via the system picker. */
    private fun writeBackup(uri: Uri) {
        try {
            val rootObj = JSONObject()
            rootObj.put("app", "iLauncher")
            rootObj.put("format", 1)
            rootObj.put(
                "exportedAt",
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.JAPAN).format(Date()),
            )
            val prefsObj = JSONObject()
            for ((k, v) in usage.all) {
                when (v) {
                    is String, is Int, is Boolean, is Long -> prefsObj.put(k, v)
                }
            }
            rootObj.put("prefs", prefsObj)
            val icons = JSONObject()
            val dir = File(filesDir, "custom_icons")
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile) {
                        icons.put(
                            f.name.removeSuffix(".png"),
                            Base64.encodeToString(f.readBytes(), Base64.NO_WRAP),
                        )
                    }
                }
            }
            rootObj.put("customIcons", icons)
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(rootObj.toString().toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, "バックアップを書き出しました", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, L("書き出しに失敗しました", "Export failed"), Toast.LENGTH_LONG).show()
        }
    }

    /** Backup import: everything is parsed and validated BEFORE any
     *  state changes, so a broken file leaves the current setup intact. */
    private fun readBackup(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            } ?: throw IllegalArgumentException("empty")
            val rootObj = JSONObject(text)
            if (rootObj.optString("app") != "iLauncher" || !rootObj.has("prefs")) {
                throw IllegalArgumentException("not an iLauncher backup")
            }
            val prefsObj = rootObj.getJSONObject("prefs")
            val iconsObj = rootObj.optJSONObject("customIcons") ?: JSONObject()
            var placed = 0
            var folders = 0
            for (key in listOf("layout_v1", "dock_v1")) {
                val raw = prefsObj.optString(key, "")
                if (raw.isNotEmpty()) {
                    for (part in raw.split(";")) {
                        if (part.startsWith("a:") || part.startsWith("f:")) placed++
                        if (part.startsWith("f:")) folders++
                    }
                }
            }
            val iconBytes = mutableMapOf<String, ByteArray>()
            val iconKeys = iconsObj.keys()
            while (iconKeys.hasNext()) {
                val pkg = iconKeys.next()
                iconBytes[pkg] = Base64.decode(iconsObj.getString(pkg), Base64.DEFAULT)
            }
            // Restore pristine labels first, so an override that exists
            // now but not in the backup does not leak through as a fake
            // "original" when the new overrides are applied.
            for (app in apps) {
                origLabels[app.packageName]?.let { app.label = it }
                origCategories[app.packageName]?.let { app.category = it }
            }
            val editor = usage.edit()
            editor.clear()
            val keys = prefsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                when (val v = prefsObj.get(k)) {
                    is String -> editor.putString(k, v)
                    is Int -> editor.putInt(k, v)
                    is Boolean -> editor.putBoolean(k, v)
                    is Long -> editor.putLong(k, v)
                }
            }
            editor.apply()
            val dir = File(filesDir, "custom_icons")
            dir.listFiles()?.forEach { it.delete() }
            if (iconBytes.isNotEmpty() && !dir.exists()) dir.mkdirs()
            for ((pkg, bytes) in iconBytes) {
                File(dir, "$pkg.png").writeBytes(bytes)
            }
            iconCache.evictAll()
            applyAppOverrides()
            loadDock()
            loadLayout()
            libraryPageView = null
            widgetPageView = null
            closeLauncherSettings()
            rebuildPages()
            recreateDock()
            Toast.makeText(
                this,
                L("復元しました: 配置${placed}件 / フォルダ${folders}個 / カスタムアイコン${iconBytes.size}個", "Restored: ${placed} placed / ${folders} folders / ${iconBytes.size} custom icons"),
                Toast.LENGTH_LONG,
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "バックアップを読み込めませんでした", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadHidden(): MutableSet<String> =
        (usage.getString("hidden_pkgs", "") ?: "")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()

    private fun saveHidden(set: Set<String>) {
        usage.edit().putString("hidden_pkgs", set.joinToString(",")).apply()
    }

    private fun visibleApps(): List<AppEntry> {
        val hidden = loadHidden()
        return if (hidden.isEmpty()) apps else apps.filter { it.packageName !in hidden }
    }

    /** One roomy row of a context-menu card. */
    private fun menuRow(label: String, color: Int, icon: Drawable?, action: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            isClickable = true
            setOnClickListener { action() }
        }
        if (icon != null) {
            row.addView(ImageView(this).apply {
                setImageDrawable(icon)
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                    rightMargin = dp(14)
                }
            })
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 16f
            setTextColor(color)
        })
        return row
    }

    /** Merged menu: launcher actions + the app's own shortcuts (like the
     *  reference launcher shows for LINE: 新規トーク / QRコード ...). */
    private fun showAppMenu(entry: AppEntry, fromFolder: HomeItem.FolderItem? = null) {
        closeMenu()
        val isHidden = entry.packageName in loadHidden()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x40000000)
            isClickable = true
            setOnClickListener { closeMenu() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            background = GradientDrawable().apply {
                setColor(0xF22C2C2E.toInt())
                cornerRadius = dp(24).toFloat()
            }
        }
        val cardW = min(pageWidthPx - dp(56), dp(320))
        overlay.addView(card, FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })
        if (entry.packageName != packageName) {
            card.addView(menuRow(L("削除", "Delete"), 0xFFFF453A.toInt(), null) {
                closeMenu()
                uninstall(entry)
            })
        }
        card.addView(menuRow(L("画面を編集", "Edit Home Screen"), Color.WHITE, null) {
            closeMenu()
            if (fromFolder == null) closeOverlays()
            enterEditMode()
            if (fromFolder != null) applyFolderEditPresentation()
        })
        card.addView(menuRow(if (isHidden) L("アプリを表示", "Show App") else L("アプリを隠す", "Hide App"), Color.WHITE, null) {
            val set = loadHidden()
            if (isHidden) set.remove(entry.packageName) else set.add(entry.packageName)
            saveHidden(set)
            closeMenu()
            rebuildPages()
        })
        card.addView(menuRow(L("アプリ情報", "App Info"), Color.WHITE, null) {
            closeMenu()
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:" + entry.packageName)
                })
            } catch (e: Exception) { }
        })
        card.addView(menuRow(L("アプリ設定", "App Settings"), Color.WHITE, null) {
            closeMenu()
            openAppSettings(entry, fromFolder)
        })
        if (fromFolder != null) {
            card.addView(menuRow(L("フォルダから出す", "Remove from Folder"), Color.WHITE, null) {
                closeMenu()
                removeFromFolder(fromFolder, entry)
            })
        }
        val shortcuts = shortcutsFor(entry)
        if (shortcuts.isNotEmpty()) {
            card.addView(View(this).apply {
                setBackgroundColor(0x33FFFFFF)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1,
                ).apply { setMargins(dp(20), dp(6), dp(20), dp(6)) }
            })
            val la = getSystemService(LauncherApps::class.java)
            for (sc in shortcuts) {
                val icon = try {
                    la?.getShortcutIconDrawable(sc, resources.displayMetrics.densityDpi)
                } catch (e: Exception) { null }
                card.addView(menuRow(sc.shortLabel?.toString() ?: sc.id, Color.WHITE, icon) {
                    closeMenu()
                    startShortcut(sc)
                })
            }
        }
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        menuOverlay = overlay
    }

    private fun closeMenu() {
        menuOverlay?.let { root.removeView(it) }
        menuOverlay = null
    }

    private fun shortcutsFor(entry: AppEntry): List<ShortcutInfo> {
        return try {
            val la = getSystemService(LauncherApps::class.java) ?: return emptyList()
            val query = LauncherApps.ShortcutQuery()
                .setPackage(entry.packageName)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
                )
            la.getShortcuts(query, Process.myUserHandle()) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun startShortcut(sc: ShortcutInfo) {
        try {
            getSystemService(LauncherApps::class.java)?.startShortcut(sc, null, null)
        } catch (e: Exception) { }
    }

    // ---- per-app settings ---------------------------------------------------

    private var appSettingsOverlay: View? = null
    private var categoryPickerOverlay: View? = null
    private var settingsEntryPkg: String? = null
    private var settingsFolder: HomeItem.FolderItem? = null
    private var settingsDirty = false
    private var iconPickTarget: String? = null
    private var origLabels: Map<String, String> = emptyMap()
    private var origCategories: Map<String, Int> = emptyMap()

    private fun customIconFile(pkg: String): java.io.File =
        java.io.File(filesDir, "custom_icons/$pkg.png")

    /** Applies the user's per-app overrides (display name / library
     *  category) to the loaded app list; custom icons are consulted per
     *  lookup in iconFor. The pre-override values are kept for resets. */
    private fun applyAppOverrides() {
        origLabels = apps.associate { it.packageName to it.label }
        origCategories = apps.associate { it.packageName to it.category }
        for (app in apps) {
            usage.getString("label:" + app.packageName, null)?.let { app.label = it }
            if (usage.contains("cat:" + app.packageName)) {
                app.category = usage.getInt("cat:" + app.packageName, app.category)
            }
        }
    }

    /** The per-app settings panel: rename, custom icon from the gallery,
     *  and a manual App Library category. Changes save as they are made;
     *  the home/library refresh happens when the panel closes. */
    private fun openAppSettings(entry: AppEntry, fromFolder: HomeItem.FolderItem?) {
        closeMenu()
        appSettingsOverlay?.let { root.removeView(it) }
        appSettingsOverlay = null
        settingsEntryPkg = entry.packageName
        if (fromFolder != null) settingsFolder = fromFolder
        val pkg = entry.packageName
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { closeAppSettings() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            background = GradientDrawable().apply {
                setColor(0xF22C2C2E.toInt())
                cornerRadius = dp(24).toFloat()
            }
            isClickable = true
        }
        val cardW = min(pageWidthPx - dp(48), dp(340))
        overlay.addView(card, FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        header.addView(ImageView(this).apply {
            setImageDrawable(iconFor(entry))
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                rightMargin = dp(12)
            }
        })
        header.addView(TextView(this).apply {
            text = pkg
            textSize = 12f
            setTextColor(0xFFB0B0B5.toInt())
        })
        card.addView(header)
        card.addView(TextView(this).apply {
            text = L("名前", "Name")
            textSize = 12f
            setTextColor(0xFFB0B0B5.toInt())
            setPadding(dp(20), dp(10), dp(20), 0)
        })
        val nameEdit = EditText(this).apply {
            setText(entry.label)
            setSelection(text.length)
            textSize = 16f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(0x22FFFFFF)
                cornerRadius = dp(10).toFloat()
            }
            isSingleLine = true
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { setMargins(dp(20), dp(6), dp(20), dp(6)) }
        }
        card.addView(nameEdit)
        nameEdit.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val t = s?.toString()?.trim().orEmpty()
                if (t.isEmpty()) {
                    if (usage.contains("label:$pkg")) {
                        usage.edit().remove("label:$pkg").apply()
                        entry.label = origLabels[pkg] ?: entry.label
                        settingsDirty = true
                    }
                } else if (t != entry.label) {
                    usage.edit().putString("label:$pkg", t).apply()
                    entry.label = t
                    settingsDirty = true
                }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
        })
        card.addView(menuRow(L("アイコンをギャラリーから選ぶ", "Choose Icon from Gallery"), Color.WHITE, null) {
            pickCustomIcon(entry)
        })
        if (customIconFile(pkg).exists()) {
            card.addView(menuRow(L("アイコンを元に戻す", "Reset Icon"), Color.WHITE, null) {
                customIconFile(pkg).delete()
                iconCache.remove(pkg + "/" + entry.className)
                settingsDirty = true
                refreshAppSettings(entry)
            })
        }
        val catNow = if (usage.contains("cat:$pkg")) categoryTitle(entry.category) else L("自動", "Automatic")
        card.addView(menuRow(L("カテゴリ", "Category") + ": $catNow", Color.WHITE, null) {
            openCategoryPicker(entry)
        })
        card.addView(menuRow(L("設定をすべてリセット", "Reset All Settings"), 0xFFFF453A.toInt(), null) {
            usage.edit().remove("label:$pkg").remove("cat:$pkg").apply()
            customIconFile(pkg).delete()
            iconCache.remove(pkg + "/" + entry.className)
            entry.label = origLabels[pkg] ?: entry.label
            entry.category = origCategories[pkg] ?: entry.category
            settingsDirty = true
            refreshAppSettings(entry)
        })
        card.addView(menuRow(L("閉じる", "Close"), Color.WHITE, null) { closeAppSettings() })
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        appSettingsOverlay = overlay
    }

    private fun refreshAppSettings(entry: AppEntry) {
        appSettingsOverlay?.let { root.removeView(it) }
        appSettingsOverlay = null
        openAppSettings(entry, null)
    }

    private fun closeAppSettings() {
        closeCategoryPicker()
        appSettingsOverlay?.let { root.removeView(it) }
        appSettingsOverlay = null
        settingsEntryPkg = null
        if (settingsDirty) {
            settingsDirty = false
            libraryPageView = null
            rebuildPages()
            val f = settingsFolder
            if (f != null && folderOverlay != null &&
                (layout.contains(f) || dockItems.any { it === f })
            ) {
                openFolder(f)
            }
        }
        settingsFolder = null
    }

    /** Manual App Library category: the rescue for apps whose declared
     *  Android category does not match what they actually are. */
    private fun openCategoryPicker(entry: AppEntry) {
        closeCategoryPicker()
        val pkg = entry.packageName
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { closeCategoryPicker() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            background = GradientDrawable().apply {
                setColor(0xF22C2C2E.toInt())
                cornerRadius = dp(24).toFloat()
            }
            isClickable = true
        }
        val cardW = min(pageWidthPx - dp(56), dp(320))
        overlay.addView(card, FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })
        val current: Int? = if (usage.contains("cat:$pkg")) entry.category else null
        val options: List<Pair<String, Int?>> = listOf(
            L("自動 (Androidの申告どおり)", "Automatic (as reported by Android)") to null,
            L("ゲーム", "Games") to ApplicationInfo.CATEGORY_GAME,
            L("ミュージック&オーディオ", "Music & Audio") to ApplicationInfo.CATEGORY_AUDIO,
            L("写真&ビデオ", "Photos & Video") to ApplicationInfo.CATEGORY_VIDEO,
            L("ソーシャル", "Social") to ApplicationInfo.CATEGORY_SOCIAL,
            L("仕事効率化", "Productivity") to ApplicationInfo.CATEGORY_PRODUCTIVITY,
            L("ニュース＆雑誌", "News & Magazines") to ApplicationInfo.CATEGORY_NEWS,
            L("マップ＆ナビ", "Maps & Navigation") to ApplicationInfo.CATEGORY_MAPS,
            L("その他", "Other") to ApplicationInfo.CATEGORY_UNDEFINED,
        )
        for ((title, value) in options) {
            val mark = if (value == current) "  ✓" else ""
            card.addView(menuRow(title + mark, Color.WHITE, null) {
                if (value == null) {
                    usage.edit().remove("cat:$pkg").apply()
                    entry.category = origCategories[pkg] ?: entry.category
                } else {
                    usage.edit().putInt("cat:$pkg", value).apply()
                    entry.category = value
                }
                settingsDirty = true
                closeCategoryPicker()
                refreshAppSettings(entry)
            })
        }
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        categoryPickerOverlay = overlay
    }

    private fun closeCategoryPicker() {
        categoryPickerOverlay?.let { root.removeView(it) }
        categoryPickerOverlay = null
    }

    private fun pickCustomIcon(entry: AppEntry) {
        iconPickTarget = entry.packageName
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }, REQ_PICK_ICON)
        } catch (e: Exception) {
            iconPickTarget = null
        }
    }

    /** Copies the picked image into our private storage, downscaled, so
     *  the custom icon survives without any storage permission. */
    private fun saveCustomIcon(pkg: String, uri: Uri) {
        try {
            val bounds = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) {
                sample *= 2
            }
            val opts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sample
            }
            val bmp = contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opts)
            } ?: return
            val scaled = if (bmp.width > 512 || bmp.height > 512) {
                val s = 512f / Math.max(bmp.width, bmp.height)
                android.graphics.Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * s).toInt().coerceAtLeast(1),
                    (bmp.height * s).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                bmp
            }
            val file = customIconFile(pkg)
            file.parentFile?.mkdirs()
            java.io.FileOutputStream(file).use { out ->
                scaled.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }
            iconCache.remove(pkg + "/" + (entryFor(pkg)?.className ?: ""))
            settingsDirty = true
        } catch (e: Exception) { }
    }

    /** Edit mode: entered by long-pressing empty home space (or from an app
     *  menu). Shows a ＋ button (add widgets) and a 完了 button, iOS-style. */
    /** Everything edit mode looks like; re-applied after a pages rebuild. */
    private fun applyEditVisuals() {
        setJiggle(true)
        for (badge in homeBadges) {
            if (badge.isAttachedToWindow) badge.visibility = View.VISIBLE
        }
        refreshCheckBadges()
        // Count badges make way for the edit-mode badges.
        refreshCountBadges()
    }

    private fun enterEditMode() {
        if (editMode) return
        editMode = true
        refreshHintBars()
        applyEditVisuals()
        // Shift the whole pager down by the bar's height while editing,
        // so the bar never covers the first row of apps (the layout
        // slides down a little instead; owner's call).
        (pager.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.topMargin = dp(40)
            pager.layoutParams = it
        }
        // The bar stays tiny and hugs the top, just under the status bar,
        // so it covers as little of the first row as possible.
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
        }
        bar.addView(TextView(this).apply {
            text = "＋"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x40FFFFFF)
            }
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            setOnClickListener { showEditPlusMenu() }
        })
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        bar.addView(TextView(this).apply {
            text = L("エフェクト", "Effects")
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(11), dp(4), dp(11), dp(4))
            background = GradientDrawable().apply {
                setColor(0x40FFFFFF)
                cornerRadius = dp(20).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { rightMargin = dp(8) }
            setOnClickListener { openEffectSettings() }
        })
        bar.addView(TextView(this).apply {
            text = L("設定", "Settings")
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(11), dp(4), dp(11), dp(4))
            background = GradientDrawable().apply {
                setColor(0x40FFFFFF)
                cornerRadius = dp(20).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { rightMargin = dp(8) }
            setOnClickListener { openLauncherSettings() }
        })
        bar.addView(TextView(this).apply {
            text = L("完了", "Done")
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(11), dp(4), dp(11), dp(4))
            background = GradientDrawable().apply {
                setColor(0x40FFFFFF)
                cornerRadius = dp(20).toFloat()
            }
            setOnClickListener { exitEditMode() }
        })
        root.addView(bar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.TOP
            // Below the status bar, not inside it: buttons drawn in the
            // status-bar band never receive touches there (owner report),
            // so the bar rides just under the inset instead.
            topMargin = currentTopInset() + dp(4)
        })
        editBar = bar
    }

    private fun exitEditMode() {
        editMode = false
        refreshHintBars()
        setJiggle(false)
        if (::dockView.isInitialized) clearAnimationsDeep(dockView)
        if (folderOverlay != null) clearFolderEditPresentation()
        for (badge in homeBadges) badge.visibility = View.GONE
        checkedPkgs.clear()
        refreshCheckBadges()
        editBar?.let { root.removeView(it) }
        editBar = null
        (pager.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.topMargin = 0
            pager.layoutParams = it
        }
        // The owner's insight: a brief reload at the end of an edit
        // session discards every stale view state at once (a dock cell
        // still jiggling, a drag ghost) instead of chasing each one.
        // Fresh cells carry no animations and no leftovers.
        rebuildPages()
        recreateDock()
    }

    /** Rebuilds the dock's container itself, not just its cells: if a
     *  jiggle animation somehow lives anywhere in the dock subtree, a
     *  brand-new subtree is the one guarantee it cannot survive. */
    private fun recreateDock() {
        if (!::dockView.isInitialized) return
        val parent = dockView.parent as? ViewGroup ?: return
        val index = parent.indexOfChild(dockView)
        val wasVisibility = dockView.visibility
        parent.removeView(dockView)
        val fresh = buildDock()
        fresh.visibility = wasVisibility
        dockView = fresh
        parent.addView(fresh, index)
    }

    /** The iOS jiggle: a tiny rotation wobble on every home/dock app cell. */
    private fun setJiggle(on: Boolean) {
        val cells = mutableListOf<View>()
        fun walk(v: View) {
            if (v.tag == "appcell") {
                cells.add(v)
                return
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        pagerInner?.let { walk(it) }
        if (::dockView.isInitialized) walk(dockView)
        animateCells(cells, on)
    }

    private fun animateCells(cells: List<View>, on: Boolean) {
        for ((index, cell) in cells.withIndex()) {
            if (on) {
                val anim = RotateAnimation(
                    -1.7f, 1.7f,
                    Animation.RELATIVE_TO_SELF, 0.5f,
                    Animation.RELATIVE_TO_SELF, 0.5f,
                ).apply {
                    duration = 85L + (index % 4) * 12L
                    repeatMode = Animation.REVERSE
                    repeatCount = Animation.INFINITE
                    startOffset = (index % 7) * 13L
                }
                cell.startAnimation(anim)
            } else {
                cell.clearAnimation()
            }
        }
    }

    /** A built-in widget menu row: offers the destinations the type
     *  is not in yet (widget page and/or home grid), asking when both
     *  are available. Null when it is already in both places. */
    private fun builtinMenuRow(type: String, label: String): View? {
        val canPage = type !in builtinWidgets
        val canHome = layout.none { it is HomeItem.BuiltinItem && it.type == type }
        if (!canPage && !canHome) return null
        return menuRow(label, Color.WHITE, null) {
            closeMenu()
            exitEditMode()
            val options = mutableListOf<Pair<String, () -> Unit>>()
            if (canPage) {
                options.add("ウィジェットページに追加" to {
                    builtinWidgets.add(type)
                    saveBuiltinWidgets()
                    pager.goToPage(0)
                    refreshWidgets()
                })
            }
            if (canHome) {
                options.add("ホームに追加" to { addBuiltinToHome(type) })
            }
            if (options.size == 1) {
                options[0].second()
            } else {
                AlertDialog.Builder(this)
                    .setTitle(label)
                    .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                        options[which].second()
                    }
                    .setNegativeButton(L("キャンセル", "Cancel"), null)
                    .show()
            }
        }
    }

    private fun addBuiltinToHome(type: String) {
        val (cols, rows) = when (type) {
            "clock" -> 4 to 2
            "aclock" -> 2 to 3
            "weather" -> 4 to 2
            "system" -> 4 to 2
            "media" -> 4 to 2
            "sysring" -> 4 to 2
            "systext" -> 4 to 2
            "netgraph" -> 4 to 2
            "nettext" -> 4 to 2
            "todo" -> 4 to 2
            "memo" -> 4 to 2
            "sticky" -> 2 to 2
            "calc" -> 4 to 3
            "battery" -> 2 to 2
            "wifi" -> 4 to 2
            "volume" -> 4 to 3
            "photo" -> 4 to 3
            "stocks" -> 4 to 2
            else -> 4 to 3
        }
        val item = HomeItem.BuiltinItem(type, cols, rows)
        layout.add(item)
        setSlot(item, firstFreeRect(cols, rows))
        saveLayout()
        rebuildPages()
        pager.goToPage(FIRST_GRID_PAGE + slotOf(item) / (COLUMNS * ROWS))
        Toast.makeText(this, L("ホームに配置しました", "Added to Home Screen"), Toast.LENGTH_SHORT).show()
    }

    private fun showEditPlusMenu() {
        closeMenu()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x40000000)
            isClickable = true
            setOnClickListener { closeMenu() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            background = GradientDrawable().apply {
                setColor(0xF22C2C2E.toInt())
                cornerRadius = dp(24).toFloat()
            }
        }
        val cardW = min(pageWidthPx - dp(56), dp(320))
        overlay.addView(card, FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })
        // The row list outgrew the screen once the widget catalog
        // passed ~20 entries: scroll it, capped at 78% of the
        // display height.
        val menuScroll = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        val menuList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        menuScroll.addView(menuList)
        card.addView(menuScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        menuScroll.post {
            val maxH = (resources.displayMetrics.heightPixels * 0.78f).toInt()
            if (menuList.height > maxH) {
                menuScroll.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, maxH,
                )
            }
        }
        builtinMenuRow("clock", L("時計ウィジェットを追加", "Add Clock Widget"))?.let { menuList.addView(it) }
        builtinMenuRow("calendar", L("カレンダーウィジェットを追加", "Add Calendar Widget"))?.let { menuList.addView(it) }
        builtinMenuRow("aclock", L("アナログ時計を追加", "Add Analog Clock"))?.let { menuList.addView(it) }
        builtinMenuRow("weather", L("天気ウィジェットを追加", "Add Weather Widget"))?.let { menuList.addView(it) }
        builtinMenuRow("system", L("システムウィジェットを追加", "Add System Widget"))?.let { menuList.addView(it) }
        builtinMenuRow("sysring", L("システムモニター（円グラフ）を追加", "Add System Monitor (Rings)"))?.let { menuList.addView(it) }
        builtinMenuRow("systext", L("システムモニター（テキスト）を追加", "Add System Monitor (Text)"))?.let { menuList.addView(it) }
        builtinMenuRow("netgraph", L("通信モニター（グラフ）を追加", "Add Network Monitor (Graph)"))?.let { menuList.addView(it) }
        builtinMenuRow("nettext", L("通信モニター（テキスト）を追加", "Add Network Monitor (Text)"))?.let { menuList.addView(it) }
        builtinMenuRow("todo", L("Todoを追加", "Add Todo"))?.let { menuList.addView(it) }
        builtinMenuRow("memo", L("メモ帳を追加", "Add Memo"))?.let { menuList.addView(it) }
        builtinMenuRow("sticky", L("付箋を追加", "Add Sticky Note"))?.let { menuList.addView(it) }
        builtinMenuRow("calc", L("電卓を追加", "Add Calculator"))?.let { menuList.addView(it) }
        builtinMenuRow("battery", L("バッテリーを追加", "Add Battery"))?.let { menuList.addView(it) }
        builtinMenuRow("wifi", L("Wi-Fi詳細を追加", "Add Wi-Fi Details"))?.let { menuList.addView(it) }
        builtinMenuRow("volume", L("ボリュームを追加", "Add Volume"))?.let { menuList.addView(it) }
        builtinMenuRow("photo", L("フォトフレームを追加", "Add Photo Frame"))?.let { menuList.addView(it) }
        builtinMenuRow("stocks", L("株価を追加", "Add Stocks"))?.let { menuList.addView(it) }
        builtinMenuRow("media", L("メディアウィジェットを追加", "Add Media Widget"))?.let { menuList.addView(it) }
        menuList.addView(menuRow(L("アプリのウィジェットを追加", "Add an App Widget"), Color.WHITE, null) {
            closeMenu()
            exitEditMode()
            pager.goToPage(0)
            pickWidget()
        })
        menuList.addView(menuRow(L("ホームにウィジェットを追加", "Add Widget to Home Screen"), Color.WHITE, null) {
            closeMenu()
            exitEditMode()
            openWidgetPicker(forHome = true)
        })
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        menuOverlay = overlay
    }

    // ---- App Library ----------------------------------------------------------

    private fun categoryTitle(category: Int): String = when (category) {
        ApplicationInfo.CATEGORY_GAME -> L("ゲーム", "Games")
        ApplicationInfo.CATEGORY_AUDIO -> L("ミュージック&オーディオ", "Music & Audio")
        ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> L("写真&ビデオ", "Photos & Video")
        ApplicationInfo.CATEGORY_SOCIAL -> L("ソーシャル", "Social")
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> L("仕事効率化", "Productivity")
        ApplicationInfo.CATEGORY_NEWS -> L("ニュース＆雑誌", "News & Magazines")
        ApplicationInfo.CATEGORY_MAPS -> L("マップ＆ナビ", "Maps & Navigation")
        else -> L("その他", "Other")
    }

    private fun launchCount(entry: AppEntry): Int = usage.getInt("c:" + entry.packageName, 0)

    /** (title, apps) units for the library, in display order. */
    private fun libraryUnits(): List<Pair<String, List<AppEntry>>> {
        val units = mutableListOf<Pair<String, List<AppEntry>>>()
        val byCount = apps.filter { launchCount(it) > 0 }
            .sortedByDescending { launchCount(it) }
        val suggestions = if (byCount.isNotEmpty()) byCount else
            apps.sortedByDescending { it.firstInstallTime }
        units.add(L("おすすめ", "Suggested") to suggestions)
        units.add(L("最近追加", "Recently Added") to apps.sortedByDescending { it.firstInstallTime })
        val order = listOf(
            L("ゲーム", "Games"), L("ミュージック&オーディオ", "Music & Audio"), L("写真&ビデオ", "Photos & Video"), L("ソーシャル", "Social"),
            L("仕事効率化", "Productivity"), L("ニュース＆雑誌", "News & Magazines"), L("マップ＆ナビ", "Maps & Navigation"), L("その他", "Other"),
        )
        val grouped = apps.groupBy { categoryTitle(it.category) }
        for (title in order) {
            val list = grouped[title]
            if (!list.isNullOrEmpty()) units.add(title to list)
        }
        return units
    }

    private fun buildLibraryPage(): View {
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(pageWidthPx, ViewGroup.LayoutParams.MATCH_PARENT)
            isVerticalScrollBarEnabled = false
            // Dim the wallpaper so cards and labels stay readable.
            setBackgroundColor(0x66000000)
        }
        // Let vertical drags scroll the library instead of turning the page.
        var downX = 0f
        var downY = 0f
        scroll.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.y - downY) > abs(ev.x - downX) * 1.2f) {
                        v.parent.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(16))
        }
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Search pill (opens the search overlay).
        content.addView(TextView(this).apply {
            text = L("🔍  アプリライブラリ", "🔍  App Library")
            textSize = 15f
            setTextColor(0xDDFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(11), dp(16), dp(11))
            background = GradientDrawable().apply {
                setColor(if (isDarkMode()) 0x4D000000 else 0x4DFFFFFF)
                cornerRadius = dp(22).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { setMargins(dp(6), 0, dp(6), dp(18)) }
            setOnClickListener { openSearch() }
        })

        val cardW = (pageWidthPx - dp(28) - dp(14)) / 2
        val units = libraryUnits()
        var i = 0
        while (i < units.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(16) }
            }
            val left = categoryUnit(units[i].first, units[i].second, cardW)
            left.layoutParams = LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT)
            row.addView(left)
            if (i + 1 < units.size) {
                val right = categoryUnit(units[i + 1].first, units[i + 1].second, cardW)
                right.layoutParams = LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = dp(14)
                }
                row.addView(right)
            }
            content.addView(row)
            i += 2
        }

        // Tiny version label so screenshots show which build is running.
        // (Settings used to sit beside it; they live in the app proper
        // now, so the library footer keeps only the label.)
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(6))
        }
        footer.addView(TextView(this).apply {
            text = "iLauncher-Extra v${BuildConfig.VERSION_NAME}"
            textSize = 11f
            setTextColor(0x99FFFFFF.toInt())
        })
        content.addView(footer)
        return scroll
    }

    /** One library category: frosted card with up to 3 big icons + a 2x2 mini cluster, name below. */
    private fun categoryUnit(title: String, list: List<AppEntry>, cardW: Int): View {
        val unit = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cardH = (cardW * 0.84).toInt()
        val card = GridLayout(this).apply {
            columnCount = 2
            rowCount = 2
            setPadding(dp(10), dp(10), dp(10), dp(10))
            val catPanel = folderPanel(24)
            if (catPanel != null) {
                background = catPanel
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(24).toFloat())
                    }
                }
            } else {
                background = GradientDrawable().apply {
                    setColor(if (isDarkMode()) 0x4D000000 else 0x4DFFFFFF)
                    cornerRadius = dp(24).toFloat()
                }
            }
            layoutParams = LinearLayout.LayoutParams(cardW, cardH)
            isClickable = true
            setOnClickListener { openCategory(title, list) }
        }
        val slotW = (cardW - dp(20)) / 2
        val slotH = (cardH - dp(20)) / 2
        val bigIcon = min(slotW, slotH) - dp(12)
        val shown = list.take(7)
        for (slot in 0 until 4) {
            val holder = FrameLayout(this).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = slotW
                    height = slotH
                }
            }
            if (slot < 3 && slot < shown.size) {
                val icon = roundedIconPx(shown[slot], bigIcon)
                icon.layoutParams = FrameLayout.LayoutParams(bigIcon, bigIcon).apply {
                    gravity = Gravity.CENTER
                }
                val entry = shown[slot]
                icon.isClickable = true
                icon.setOnClickListener { launch(entry, icon) }
                holder.addView(icon)
            } else if (slot == 3 && shown.size > 3) {
                // Mini 2x2 cluster of the next apps; tapping opens the category.
                val mini = GridLayout(this).apply {
                    columnCount = 2
                    rowCount = 2
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { gravity = Gravity.CENTER }
                }
                val miniSize = (min(slotW, slotH) - dp(16)) / 2
                for (m in shown.subList(3, shown.size)) {
                    val iv = roundedIconPx(m, miniSize)
                    iv.layoutParams = GridLayout.LayoutParams().apply {
                        width = miniSize
                        height = miniSize
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                    mini.addView(iv)
                }
                holder.addView(mini)
            }
            card.addView(holder)
        }
        unit.addView(card)
        unit.addView(TextView(this).apply {
            text = title
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(4f, 0f, 1f, 0xCC000000.toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
        })
        return unit
    }

    /** Full-screen list of one category's apps. */
    private fun openCategory(title: String, list: List<AppEntry>) {
        closeOverlays()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0xD91A1A1A.toInt())
            isClickable = true
            setOnClickListener { closeOverlays() }
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setOnClickListener { closeOverlays() }
        }
        overlay.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        col.addView(TextView(this).apply {
            text = title
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, currentTopInset() + dp(16), 0, dp(14))
        })
        // (No close button: tapping any empty area closes, see below.)
        val scroll = ScrollView(this)
        // Tapping an empty area (not an app, not a scroll) closes the view.
        // A plain click listener is unreliable on a ScrollView, so detect
        // single taps with a GestureDetector that leaves scrolling alone.
        val tapDetector = android.view.GestureDetector(
            this,
            object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true
                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    closeOverlays()
                    return true
                }
            },
        )
        scroll.setOnTouchListener { _, ev ->
            tapDetector.onTouchEvent(ev)
            false
        }
        val grid = GridLayout(this).apply {
            columnCount = COLUMNS
            setPadding(dp(8), 0, dp(8), dp(16))
        }
        val cellW = (pageWidthPx - dp(16)) / COLUMNS
        val hiddenPkgs = loadHidden()
        for (entry in list) {
            val cell = appCell(entry, withLabel = true, iconDp = settingIconDp())
            // The library shows every app; hidden ones are dimmed so
            // they can be told apart (and restored from the menu).
            if (entry.packageName in hiddenPkgs) cell.alpha = 0.45f
            cell.layoutParams = GridLayout.LayoutParams().apply {
                width = cellW
                height = dp(88)
            }
            grid.addView(cell)
        }
        scroll.addView(grid)
        col.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        categoryOverlay = overlay
        // Gentle open, a touch slower than a folder's (owner: the
        // library categories popped in too abruptly).
        val speed = settingAnimSpeed().coerceIn(0.25f, 4f)
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration((240 / speed).toLong()).start()
        col.scaleX = 0.95f
        col.scaleY = 0.95f
        col.alpha = 0f
        col.animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration((380 / speed).toLong())
            .setInterpolator(android.view.animation.OvershootInterpolator(0.5f))
            .start()
    }

    // ---- search ---------------------------------------------------------------

    private fun sectionKey(label: String): String {
        val c = label.firstOrNull() ?: return "#"
        return when {
            c in 'a'..'z' || c in 'A'..'Z' -> c.uppercaseChar().toString()
            c in '0'..'9' -> "#"
            else -> c.toString()
        }
    }


    // ---------------------------------------------------------------
    // Control Center + Notification Center (v0.32.0)
    // Gesture map (owner's design): a downward swipe starting in the
    // top band opens the notification center from the left third and
    // the control center from the right third; the middle keeps
    // Spotlight. Android's own shade still owns swipes that start on
    // the status bar itself (a system window no app can suppress).
    // ---------------------------------------------------------------

    private fun refreshHintBars() {
        val vis = if (editMode) View.GONE else View.VISIBLE
        hintBarLeft?.visibility = vis
        hintBarRight?.visibility = vis
    }

    private fun homeGestureFree(): Boolean {
        if (!::root.isInitialized || editMode) return false
        if (spotlightOverlay != null || menuOverlay != null || folderOverlay != null ||
            searchOverlay != null || categoryOverlay != null ||
            launcherSettingsOverlay != null || appSettingsOverlay != null ||
            widgetPickerOverlay != null || resizeOverlay != null ||
            ccOverlay != null || notifOverlay != null
        ) return false
        return currentPagerPage in FIRST_GRID_PAGE..gridPages
    }

    private fun ccToast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun ccStart(intent: android.content.Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            ccToast(L("開けませんでした", "Could not open it"))
        }
    }

    /** Decorative shaded roses for the rose theme. */
    private inner class RoseDecorView : View(this) {
        /** (cx, cy, radius) triples in this view's coordinates. */
        var roses: List<FloatArray> = emptyList()
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(c: Canvas) {
            for (rose in roses) drawRose(c, rose[0], rose[1], rose[2])
        }

        private fun drawRose(c: Canvas, cx: Float, cy: Float, r: Float) {
            p.style = Paint.Style.FILL
            p.color = 0x55000000
            c.drawOval(
                android.graphics.RectF(
                    cx - r * 0.81f, cy - r * 0.6f, cx + r * 1.09f, cy + r * 1.0f,
                ), p,
            )
            for (i in 0 until 5) {
                c.save()
                c.translate(cx, cy)
                c.rotate(i * 72f)
                p.color = 0xFF7E1F35.toInt()
                c.drawOval(
                    android.graphics.RectF(r * 0.08f, -r * 0.34f, r * 0.98f, r * 0.34f), p,
                )
                c.restore()
            }
            for (i in 0 until 5) {
                c.save()
                c.translate(cx, cy)
                c.rotate(i * 72f + 36f)
                p.color = 0xFF9E2A44.toInt()
                c.drawOval(
                    android.graphics.RectF(r * 0.02f, -r * 0.24f, r * 0.66f, r * 0.24f), p,
                )
                c.restore()
            }
            p.color = 0xFFB03A52.toInt()
            c.drawCircle(cx, cy, r * 0.30f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = r * 0.07f
            p.color = 0xFF571226.toInt()
            c.drawArc(
                android.graphics.RectF(
                    cx - r * 0.17f, cy - r * 0.17f, cx + r * 0.17f, cy + r * 0.17f,
                ), 20f, 300f, false, p,
            )
            p.style = Paint.Style.FILL
        }
    }

    private fun maybeOpenControlCenter() {
        if (homeGestureFree()) openControlCenter()
    }

    private var roseDockDecor: RoseDecorView? = null

    /** Shows/positions the rose decor spilling over the dock. */
    private fun refreshRoseDecor() {
        val show = theme.id == "builtin.rose"
        if (show && roseDockDecor == null) {
            val d = RoseDecorView()
            d.isClickable = false
            d.isFocusable = false
            roseDockDecor = d
            root.addView(d, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }
        val d = roseDockDecor ?: return
        d.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        d.post {
            if (!::dockView.isInitialized) return@post
            val dl = IntArray(2)
            dockView.getLocationInWindow(dl)
            val rl = IntArray(2)
            root.getLocationInWindow(rl)
            val x0 = (dl[0] - rl[0]).toFloat()
            val y0 = (dl[1] - rl[1]).toFloat()
            val w = dockView.width.toFloat()
            val h = dockView.height.toFloat()
            d.roses = listOf(
                floatArrayOf(x0 + dp(4).toFloat(), y0 - dp(3).toFloat(), dp(30).toFloat()),
                floatArrayOf(x0 + w - dp(4).toFloat(), y0 - dp(1).toFloat(), dp(25).toFloat()),
                floatArrayOf(x0 - dp(1).toFloat(), y0 + h * 0.55f, dp(19).toFloat()),
            )
            d.invalidate()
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

    private fun ccSlotName(v: String): String = when {
        v == "torch" -> L("ライト", "Flashlight")
        v == "timer" -> L("タイマー", "Timer")
        v == "calc" -> L("電卓", "Calculator")
        v == "camera" -> L("カメラ", "Camera")
        v.startsWith("app:") -> apps.find {
            it.packageName == v.removePrefix("app:")
        }?.label ?: v.removePrefix("app:")
        else -> v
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

    // ---------- Now Playing card (Control Center) ----------
    // iOS-style media card at the bottom of the Control Center:
    // artwork, title/artist, a seek bar, transport buttons and the
    // AirPlay-audio button (which opens the cast sheet locked to
    // audio-only). Driven by the same media session state the home
    // media widget uses. Returns null when nothing is playing.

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
        ccMediaArtView = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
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
        val apBtn = CcGlyphView(this, CC_CAST, 0xFFD1D1D6.toInt()).apply {
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
            setOnClickListener { openCastSheet(audioOnly = true) }
        }
        top.addView(apBtn)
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
        ccMediaSeek = android.widget.SeekBar(this).apply {
            max = (mediaDuration / 1000).toInt().coerceAtLeast(0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, p: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {
                    ccMediaSeeking = true
                }

                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {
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
                if (ccOverlay == null) return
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

    private fun openControlCenter() {
        closeControlCenter(instant = true)
        val am = getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        val nm = getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager

        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x73000000)
            isClickable = true
            setOnClickListener { closeControlCenter() }
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // The top (default) sheet stretches a little further down.
            setPadding(dp(20), dp(18), dp(20), if (theme.ccStyle == "top") dp(58) else dp(22))
            background = GradientDrawable().apply {
                setColor(
                    ((settingCcAlpha().coerceIn(0, 100) * 255 / 100) shl 24) or
                        (settingCcBg() and 0x00FFFFFF),
                )
                val r = dp(20).toFloat()
                cornerRadii = if (theme.ccStyle == "top") {
                    floatArrayOf(r, r, r, r, r, r, r, r)
                } else {
                    floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                }
            }
            isClickable = true
        }
        ccPanelTop = theme.ccStyle == "top"
        overlay.addView(panel, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = if (ccPanelTop) Gravity.TOP else Gravity.BOTTOM
            // The top sheet starts below the status bar, not under it.
            if (ccPanelTop) topMargin = currentTopInset()
        })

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
                ccStart(android.content.Intent(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS))
            }
        }
        addToggle(CC_WIFI) {
            val on = try {
                (applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as
                    android.net.wifi.WifiManager).isWifiEnabled
            } catch (e: Exception) { null }
            Triple(on, 0xFF007AFF.toInt()) {
                try {
                    startActivity(android.content.Intent(android.provider.Settings.Panel.ACTION_WIFI))
                } catch (e: Exception) {
                    ccStart(android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
                }
            }
        }
        addToggle(CC_BT) {
            val on = try {
                android.bluetooth.BluetoothAdapter.getDefaultAdapter()?.isEnabled
            } catch (e: Exception) { null }
            Triple(on, 0xFF007AFF.toInt()) {
                ccStart(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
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
                    ccStart(android.content.Intent(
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
                    ccStart(android.content.Intent(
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
            ccStart(android.content.Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS))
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
                    startActivity(android.content.Intent(android.provider.AlarmClock.ACTION_SHOW_TIMERS))
                } catch (e: Exception) {
                    ccStart(android.content.Intent(android.provider.AlarmClock.ACTION_SET_TIMER).apply {
                        putExtra(android.provider.AlarmClock.EXTRA_LENGTH, 300)
                        putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)
                    })
                }
            }
                "calc" -> shortcut(CC_CALC) { _, _ ->
                try {
                    startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
                        addCategory(android.content.Intent.CATEGORY_APP_CALCULATOR)
                        flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                    })
                } catch (e: Exception) {
                    ccToast(L("計算機が見つかりません", "No calculator found"))
                }
            }
                "camera" -> shortcut(CC_CAMERA) { _, _ ->
                ccStart(android.content.Intent("android.media.action.STILL_IMAGE_CAMERA"))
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
        ccOverlay = overlay
        root.addView(overlay)
        overlay.visibility = View.INVISIBLE
        overlay.post {
            overlay.visibility = View.VISIBLE
            panel.translationY = if (ccPanelTop) -panel.height.toFloat() else panel.height.toFloat()
            panel.animate().translationY(0f).setDuration(240)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
    }

    // ---------- AirPlay Cast sheet (Control Center) ----------
    // The cast pill opens this sheet instead of the system cast
    // settings: pick a discovered receiver, choose what to send
    // (video+audio / audio only / video only), and start. The engine
    // is the AirPlay Cast stack in the cast package; the system
    // screen-capture consent dialog still appears once per start.

    private fun openCastSheet(audioOnly: Boolean = false) {
        closeCastSheet()
        castAudioOnly = audioOnly
        if (audioOnly) castMode = CaptureService.MODE_AUDIO_ONLY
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
        // The receiver list scrolls inside the sheet; the mode row and
        // the action button stay reachable no matter how many
        // receivers are found.
        val listScroll = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            )
        }
        listScroll.addView(castListBox)
        card.addView(listScroll)
        // Mode selector: a full-width outlined box that always shows
        // the current choice ("送るもの: 音楽のみ"). A Spinner rendered
        // invisibly here (theme text colour on the white card), so the
        // selector is a plain row + choice dialog instead.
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
                AlertDialog.Builder(this@MainActivity)
                    .setItems(modeLabels.toTypedArray()) { _, which ->
                        castMode = which
                        refreshCastModeText(modeLabels)
                    }
                    .show()
            }
        }
        refreshCastModeText(modeLabels)
        card.addView(castModeText)
        // Volume: the engine applies it live (LiveCast.setVolume ->
        // CaptureService.applyVolume), so the slider works both
        // before starting and while casting.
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
        volRow.addView(android.widget.SeekBar(this).apply {
            max = 100
            progress = (LiveCast.volumeF * 100).toInt().coerceIn(0, 100)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) LiveCast.setVolume(p / 100f)
                }

                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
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
        // About half the screen tall, like the AirPlay picker: the
        // sheet never covers everything, and the list scrolls inside.
        val sheetH = (resources.displayMetrics.heightPixels * 0.55f).toInt()
        overlay.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, sheetH,
        ).apply {
            gravity = Gravity.BOTTOM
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
        castStatusText?.text = if (LiveCast.running) {
            L("状態: ${LiveCast.status}", "Status: ${LiveCast.status}")
        } else {
            L("状態: ${LiveCast.status}", "Status: ${LiveCast.status}")
        }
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
        closeCastSheet()
        closeControlCenter(instant = true)
        val mpm = getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE)
            as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAST_PROJ)
    }

    private fun closeControlCenter(instant: Boolean = false) {
        closeCastSheet()
        stopCcMediaTicker()
        val overlay = ccOverlay ?: return
        ccOverlay = null
        ccRefresh = null
        if (instant) {
            (overlay.parent as? ViewGroup)?.removeView(overlay)
            return
        }
        val panel = (overlay as FrameLayout).getChildAt(0)
        panel.animate()
            .translationY(if (ccPanelTop) -panel.height.toFloat() else panel.height.toFloat())
            .setDuration(200)
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction { (overlay.parent as? ViewGroup)?.removeView(overlay) }
            .start()
    }

    private fun maybeOpenNotifications() {
        if (homeGestureFree()) openNotifications()
    }

    private fun openNotifications() {
        closeNotifications()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x8C000000.toInt())
            isClickable = true
            setOnClickListener { closeNotifications() }
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(10))
            isClickable = true
        }
        overlay.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = L("通知センター", "Notification Center")
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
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
        notifScroll = scroll
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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
                        ccStart(android.content.Intent(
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
        notifOverlay = overlay
        root.addView(overlay)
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
                typeface = android.graphics.Typeface.DEFAULT_BOLD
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
                closeNotifications()
            } catch (e: Exception) {
                ccToast(L("開けませんでした", "Could not open it"))
            }
        }
        return card
    }

    private fun closeNotifications() {
        val overlay = notifOverlay ?: return
        notifOverlay = null
        notifScroll = null
        notifRefill = null
        (overlay.parent as? ViewGroup)?.removeView(overlay)
    }

    private fun openSearch() {
        closeOverlays()
        val overlay = FrameLayout(this).apply { setBackgroundColor(0xD91A1A1A.toInt()) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), currentTopInset() + dp(12), dp(14), 0)
        }
        overlay.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        scroll.addView(listBox, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val headers = mutableMapOf<String, View>()
        fun rebuild(query: String) {
            listBox.removeAllViews()
            headers.clear()
            val q = query.trim()
            if (q.isEmpty()) {
                var lastKey: String? = null
                for (entry in apps) {
                    val key = sectionKey(entry.label)
                    if (key != lastKey) {
                        lastKey = key
                        val header = TextView(this).apply {
                            text = key
                            textSize = 15f
                            setTextColor(0xCCFFFFFF.toInt())
                            setPadding(dp(6), dp(12), 0, dp(4))
                        }
                        headers[key] = header
                        listBox.addView(header)
                    }
                    listBox.addView(searchRow(entry))
                }
            } else {
                for (entry in apps) {
                    if (entry.label.contains(q, ignoreCase = true)) {
                        listBox.addView(searchRow(entry))
                    }
                }
                if (listBox.childCount == 0) {
                    listBox.addView(TextView(this).apply {
                        text = L("見つかりませんでした", "Not found")
                        textSize = 14f
                        setTextColor(0xAAFFFFFF.toInt())
                        gravity = Gravity.CENTER
                        setPadding(0, dp(30), 0, 0)
                    })
                }
            }
        }

        val edit = EditText(this).apply {
            hint = "アプリライブラリ"
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(0xAAFFFFFF.toInt())
            isSingleLine = true
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply {
                setColor(if (isDarkMode()) 0x4D000000 else 0x4DFFFFFF)
                cornerRadius = dp(22).toFloat()
            }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(edit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(TextView(this).apply {
            text = L("キャンセル", "Cancel")
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(8), dp(2), dp(8))
            setOnClickListener { closeOverlays() }
        })
        col.addView(topRow)
        col.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Alphabet rail on the right edge (unfiltered view only).
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        overlay.addView(rail, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            rightMargin = dp(2)
        })

        edit.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString() ?: ""
                rebuild(q)
                rail.visibility = if (q.isBlank()) View.VISIBLE else View.GONE
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        rebuild("")
        val railKeys = headers.keys.toList()
        val letterH = if (railKeys.isEmpty()) {
            dp(18)
        } else {
            (resources.displayMetrics.heightPixels * 0.72f / railKeys.size)
                .toInt().coerceIn(dp(10), dp(18))
        }
        for (key in railKeys) {
            rail.addView(TextView(this).apply {
                text = key
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xDDFFFFFF.toInt())
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(26), letterH)
            })
        }
        // Tap or slide along the rail to jump to that letter's section
        // (the old per-letter targets were too small to hit reliably).
        rail.setOnTouchListener { v, ev ->
            if (railKeys.isEmpty() || v.height == 0) {
                false
            } else {
                when (ev.action) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        val idx = (ev.y / v.height * railKeys.size).toInt()
                            .coerceIn(0, railKeys.size - 1)
                        val header = headers[railKeys[idx]]
                        if (header != null) {
                            if (ev.action == MotionEvent.ACTION_DOWN) {
                                scroll.smoothScrollTo(0, header.top)
                            } else {
                                scroll.scrollTo(0, header.top)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                    else -> false
                }
            }
        }

        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        searchOverlay = overlay
        edit.requestFocus()
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun searchRow(entry: AppEntry): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(7), dp(6), dp(7))
            isClickable = true
            setOnClickListener { launch(entry, this) }
        }
        row.addView(roundedIcon(entry, 44))
        row.addView(TextView(this).apply {
            text = entry.label
            textSize = 16f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { leftMargin = dp(14) }
        })
        return row
    }

    // ---- Spotlight search (swipe down on a home grid page) ----

    /** Watches for a mostly-vertical downward swipe anywhere on the
     *  home screen; the events themselves are never consumed here. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                swipeTrackX = ev.x
                swipeTrackY = ev.y
                swipeTrackTime = ev.eventTime
                swipeStartScrollY = spotlightScroll?.scrollY ?: 0
                notifStartScrollY = notifScroll?.scrollY ?: 0
                pullClaimed = false
                pullLocked = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!pullClaimed && pullClaimEligible(ev)) {
                    // The pull will open a panel on release; cancel the
                    // stream the home underneath is holding so the pager
                    // does not turn and a folder or app under the finger
                    // does not fire alongside the panel.
                    pullClaimed = true
                    val cancel = MotionEvent.obtain(ev)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    return true
                }
                if (pullClaimed) return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pullClaimed = false
            }
            MotionEvent.ACTION_UP -> {
                val dy = ev.y - swipeTrackY
                val dx = ev.x - swipeTrackX
                // Loosened at the owner's request: a shorter drag, a
                // quick short flick, and a less strict vertical ratio.
                val fast = ev.eventTime - swipeTrackTime < 250
                val downHit = (dy > dp(45) || (fast && dy > dp(26))) && dy > abs(dx) * 1.2f
                val upHit = (-dy > dp(45) || (fast && -dy > dp(26))) && -dy > abs(dx) * 1.2f
                if (ccOverlay != null) {
                    // The closing swipe mirrors where the panel lives:
                    // down for the bottom sheet, up for the top sheet.
                    if (ccPanelTop) {
                        if (upHit && swipeTrackY < root.height * 0.65f) closeControlCenter()
                    } else if (downHit && swipeTrackY > root.height * 0.35f) {
                        closeControlCenter()
                    }
                } else if (notifOverlay != null) {
                    val scrolledN = (notifScroll?.scrollY ?: 0) != notifStartScrollY
                    if (upHit && !scrolledN) closeNotifications()
                } else if (spotlightOverlay != null) {
                    // Swipe up closes the search — unless the gesture
                    // actually scrolled the results (then it was browsing).
                    val scrolled = (spotlightScroll?.scrollY ?: 0) != swipeStartScrollY
                    if (upHit && !scrolled) closeSpotlight()
                } else if (downHit && !pullLocked) {
                    // Top band split (owner's map): left third opens the
                    // notification center, right third the control center,
                    // the middle (and anywhere lower) keeps Spotlight.
                    val wpx = if (::root.isInitialized && root.width > 0) root.width
                        else resources.displayMetrics.widthPixels
                    val hpx = if (::root.isInitialized && root.height > 0) root.height
                        else resources.displayMetrics.heightPixels
                    val fromTop = swipeTrackY < hpx * 0.40f
                    when {
                        fromTop && swipeTrackX < wpx / 3f -> maybeOpenNotifications()
                        fromTop && swipeTrackX > wpx * 2f / 3f -> maybeOpenControlCenter()
                        else -> maybeOpenSpotlight()
                    }
                }
            }
        }
        if (ev.action == MotionEvent.ACTION_UP && pullClaimed) {
            // The panel routing above already ran; the release itself
            // must not reach the home (it would read as a tap there).
            pullClaimed = false
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    /** True when the in-flight gesture is shaping up as a pull-down
     *  that will open the notification center, the control center or
     *  Spotlight on release, so the home underneath should stop
     *  reacting to it (page turns, folder opens, app launches, and the
     *  App Library opening alongside the control center). Only the
     *  plain home grid qualifies: overlays keep their own gestures,
     *  and the widget / library pages keep their vertical scrolling. */
    private fun pullClaimEligible(ev: MotionEvent): Boolean {
        if (pullLocked) return false
        if (!::root.isInitialized || editMode || dragView != null) return false
        if (ccOverlay != null || notifOverlay != null || spotlightOverlay != null ||
            folderOverlay != null || menuOverlay != null || searchOverlay != null ||
            categoryOverlay != null || launcherSettingsOverlay != null ||
            appSettingsOverlay != null || widgetPickerOverlay != null ||
            resizeOverlay != null || setupOverlay != null
        ) return false
        if (currentPagerPage < FIRST_GRID_PAGE || currentPagerPage > gridPages) return false
        val dy = ev.y - swipeTrackY
        val dx = ev.x - swipeTrackX
        return dy > dp(24) && dy > abs(dx) * 1.5f
    }

    private fun maybeOpenSpotlight() {
        if (!::root.isInitialized || editMode) return
        if (spotlightOverlay != null || menuOverlay != null || folderOverlay != null ||
            searchOverlay != null || categoryOverlay != null ||
            launcherSettingsOverlay != null || appSettingsOverlay != null ||
            widgetPickerOverlay != null || resizeOverlay != null
        ) return
        // Grid pages only: the widget page scrolls vertically, and the
        // App Library already has its own search.
        if (currentPagerPage < FIRST_GRID_PAGE || currentPagerPage > gridPages) return
        openSpotlight()
    }

    private fun openSpotlight() {
        closeSpotlight()
        applyBackdropBlur()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x59000000)
            isClickable = true
            setOnClickListener { closeSpotlight() }
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), currentTopInset() + dp(10), dp(16), dp(16))
            isClickable = true
            // Tapping anywhere that is not the keyboard (or a result)
            // dismisses the search.
            setOnClickListener { closeSpotlight() }
        }
        overlay.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val input = EditText(this).apply {
            hint = L("検索", "Search")
            setHintTextColor(0x99FFFFFF.toInt())
            setTextColor(Color.WHITE)
            textSize = 16f
            isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            background = GradientDrawable().apply {
                setColor(if (isDarkMode()) 0x33000000 else 0x33FFFFFF)
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(14), dp(9), dp(14), dp(9))
        }
        row.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = L("キャンセル", "Cancel")
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(2), dp(8))
            isClickable = true
            setOnClickListener { closeSpotlight() }
        })
        col.addView(row)
        val scroll = ScrollView(this).apply {
            isClickable = true
            setOnClickListener { closeSpotlight() }
        }
        val results = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setOnClickListener { closeSpotlight() }
        }
        scroll.addView(results)
        col.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ).apply { topMargin = dp(10) })
        spotlightOverlay = overlay
        spotlightInput = input
        spotlightResults = results
        spotlightScroll = scroll
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun afterTextChanged(s: Editable?) { refreshSpotlight() }
        })
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        refreshSpotlight()
        overlay.post {
            input.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
        // Contacts search needs a runtime permission; ask once, the
        // first time the search opens without it. (The key is v2: the
        // v1 ask ran while READ_CONTACTS was missing from the manifest
        // and auto-denied without ever showing a dialog.)
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED &&
            !usage.getBoolean("contacts_asked2", false)
        ) {
            usage.edit().putBoolean("contacts_asked2", true).apply()
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACTS)
        }
    }

    private fun closeSpotlight() {
        val overlay = spotlightOverlay ?: return
        spotlightInput?.let { input ->
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(input.windowToken, 0)
        }
        if (::root.isInitialized) root.removeView(overlay)
        spotlightOverlay = null
        spotlightInput = null
        spotlightResults = null
        spotlightScroll = null
        clearBackdropBlur()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CONTACTS && spotlightOverlay != null) refreshSpotlight()
        if (requestCode == REQ_LOCATION &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        ) {
            fetchWeather(force = true)
        }
        if (requestCode == REQ_PRECISE_LOCATION) {
            // The dialog may have granted only the approximate level;
            // either way the weather re-queries with whatever it got,
            // and the settings row re-reads the real state.
            if (preciseLocationGranted()) fetchWeather(force = true)
            if (launcherSettingsOverlay != null) openSettingsCategory("general")
        }
        if (requestCode == REQ_MEDIA_AUDIO &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        ) {
            ensureVisualizer()
        }
        if (requestCode == REQ_CAST_AUDIO &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        ) {
            requestCastProjection()
        }
    }

    private fun refreshSpotlight() {
        val box = spotlightResults ?: return
        box.removeAllViews()
        val q = spotlightInput?.text?.toString()?.trim().orEmpty()
        if (q.isEmpty()) {
            val suggestions = spotlightSuggestions()
            if (suggestions.isNotEmpty()) {
                box.addView(spotlightSectionTitle(L("おすすめ", "Suggested")))
                val grid = GridLayout(this).apply { columnCount = 4 }
                val cellW = (pageWidthPx - dp(32)) / 4
                for (entry in suggestions) {
                    grid.addView(spotlightAppCell(entry), GridLayout.LayoutParams().apply {
                        width = cellW
                    })
                }
                box.addView(grid)
            }
            return
        }
        val lower = q.lowercase()
        val matched = apps.filter { it.label.lowercase().contains(lower) }.take(8)
        if (matched.isNotEmpty()) {
            box.addView(spotlightSectionTitle(L("アプリ", "Apps")))
            for (entry in matched) box.addView(spotlightAppRow(entry))
        }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            val contacts = queryContacts(q)
            if (contacts.isNotEmpty()) {
                box.addView(spotlightSectionTitle(L("連絡先", "Contacts")))
                for ((name, uri) in contacts) box.addView(spotlightContactRow(name, uri))
            }
        } else {
            box.addView(TextView(this).apply {
                text = L("連絡先の検索には許可が必要です（タップで許可）", "Contacts permission is needed (tap to allow)")
                textSize = 13f
                setTextColor(0x99FFFFFF.toInt())
                setPadding(dp(6), dp(14), dp(6), dp(4))
                isClickable = true
                setOnClickListener {
                    requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACTS)
                }
            })
        }
        box.addView(TextView(this).apply {
            text = if (settingLang() == "en") {
                "Search the web for \"" + q + "\" ›"
            } else {
                "「" + q + "」を Web で検索 ›"
            }
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(dp(6), dp(16), dp(6), dp(10))
            isClickable = true
            setOnClickListener {
                closeSpotlight()
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                        "https://www.google.com/search?q=" + Uri.encode(q),
                    )))
                } catch (e: Exception) { }
            }
        })
    }

    /** Suggested apps for the empty search: most recently launched
     *  first (launch recency is recorded by launch()), filled up with
     *  the most recently installed apps. */
    private fun spotlightSuggestions(): List<AppEntry> {
        val hidden = loadHidden()
        val visible = apps.filter {
            it.packageName !in hidden && it.packageName != packageName
        }
        val used = visible.filter { launchCount(it) > 0 }.sortedWith(
            compareByDescending<AppEntry> { usage.getLong("ll:" + it.packageName, 0L) }
                .thenByDescending { launchCount(it) },
        )
        val fresh = visible.filter { launchCount(it) == 0 }
            .sortedByDescending { it.firstInstallTime }
        return (used + fresh).take(8)
    }

    private fun spotlightSectionTitle(text: String): View = TextView(this).apply {
        this.text = text
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(0x99FFFFFF.toInt())
        setPadding(dp(4), dp(14), 0, dp(6))
    }

    private fun spotlightAppCell(entry: AppEntry): View {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
            isClickable = true
            setOnClickListener { launch(entry, this) }
        }
        cell.addView(roundedIcon(entry, 56))
        cell.addView(TextView(this).apply {
            text = entry.label
            textSize = 11f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(2), dp(4), dp(2), 0)
        })
        return cell
    }

    private fun spotlightAppRow(entry: AppEntry): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(8), dp(6), dp(8))
            isClickable = true
            setOnClickListener { launch(entry, this) }
        }
        row.addView(roundedIcon(entry, 40))
        row.addView(TextView(this).apply {
            text = entry.label
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, 0, 0)
        })
        return row
    }

    private fun queryContacts(q: String): List<Pair<String, Uri>> {
        val out = mutableListOf<Pair<String, Uri>>()
        try {
            contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.LOOKUP_KEY,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ),
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " LIKE ?",
                arrayOf("%" + q + "%"),
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " ASC",
            )?.use { cursor ->
                while (cursor.moveToNext() && out.size < 8) {
                    val id = cursor.getLong(0)
                    val lookup = cursor.getString(1) ?: continue
                    val name = cursor.getString(2) ?: continue
                    out.add(name to ContactsContract.Contacts.getLookupUri(id, lookup))
                }
            }
        } catch (e: Exception) { }
        return out
    }

    private fun spotlightContactRow(name: String, uri: Uri): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(8), dp(6), dp(8))
            isClickable = true
            setOnClickListener {
                closeSpotlight()
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (e: Exception) { }
            }
        }
        row.addView(TextView(this).apply {
            text = name.firstOrNull()?.toString() ?: ""
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF636366.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        })
        row.addView(TextView(this).apply {
            text = name
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, 0, 0)
        })
        return row
    }

    private fun closeOverlays() {
        // The crash-trace screen returns from onCreate before root
        // exists; Home/Back can still deliver events to that instance.
        if (!::root.isInitialized) return
        closeSpotlight()
        closeMenu()
        exitResizeMode()
        closeWidgetPicker()
        closeCategoryPicker()
        appSettingsOverlay?.let { root.removeView(it) }
        appSettingsOverlay = null
        settingsEntryPkg = null
        settingsFolder = null
        clearBackdropBlur()
        launcherSettingsOverlay?.let { root.removeView(it) }
        launcherSettingsOverlay = null
        settingsPreviewBox = null
        searchOverlay?.let { root.removeView(it) }
        categoryOverlay?.let { root.removeView(it) }
        val rebuildForRename = folderDirty && folderOverlay != null
        folderOverlay?.let { root.removeView(it) }
        searchOverlay = null
        categoryOverlay = null
        folderOverlay = null
        folderGridView = null
        folderScrollView = null
        folderPagerView = null
        if (rebuildForRename) {
            folderDirty = false
            rebuildPages()
        }
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(root.windowToken, 0)
    }

    // ---- helpers ------------------------------------------------------------

    private fun iconFor(entry: AppEntry): Drawable? {
        val key = entry.packageName + "/" + entry.className
        iconCache.get(key)?.let { return it }
        val custom = customIconFile(entry.packageName)
        if (custom.exists()) {
            val d: Drawable? = try {
                val bmp = android.graphics.BitmapFactory.decodeFile(custom.absolutePath)
                if (bmp != null) {
                    android.graphics.drawable.BitmapDrawable(resources, bmp)
                } else {
                    AppLoader.loadIcon(this, entry)
                }
            } catch (e: Exception) {
                AppLoader.loadIcon(this, entry)
            }
            if (d != null) iconCache.put(key, d)
            return d
        }
        // Disk cache (UCRT-style, at the owner's suggestion): a PNG
        // named with the package's last-update stamp, so an icon is
        // re-read from the PackageManager only when the app changed.
        loadDiskIcon(entry)?.let {
            iconCache.put(key, it)
            return it
        }
        val d = AppLoader.loadIcon(this, entry)
        if (d != null) {
            iconCache.put(key, d)
            storeDiskIcon(entry, d)
        }
        return d
    }

    private val iconDiskDir: File by lazy {
        File(cacheDir, "icon_cache").apply { mkdirs() }
    }
    private val iconDiskWriting =
        java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private fun diskIconFile(entry: AppEntry): File? {
        if (entry.lastUpdateTime <= 0L) return null
        return File(
            iconDiskDir,
            entry.packageName + "__" + entry.className + "__" +
                entry.lastUpdateTime + ".png",
        )
    }

    private fun loadDiskIcon(entry: AppEntry): Drawable? {
        val f = diskIconFile(entry) ?: return null
        if (!f.exists()) return null
        return try {
            android.graphics.BitmapFactory.decodeFile(f.absolutePath)?.let {
                android.graphics.drawable.BitmapDrawable(resources, it)
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Writes the icon PNG on a background thread; the in-memory copy
     *  is already serving the UI, so timing does not matter. */
    private fun storeDiskIcon(entry: AppEntry, d: Drawable) {
        val f = diskIconFile(entry) ?: return
        if (!iconDiskWriting.add(f.name)) return
        Thread {
            try {
                val bmp = drawableToBitmapCapped(d, 256)
                if (bmp != null) {
                    val prefix = entry.packageName + "__" + entry.className + "__"
                    iconDiskDir.listFiles()?.forEach {
                        if (it.name.startsWith(prefix) && it.name != f.name) it.delete()
                    }
                    val tmp = File(iconDiskDir, f.name + ".tmp")
                    java.io.FileOutputStream(tmp).use { out ->
                        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    }
                    tmp.renameTo(f)
                }
            } catch (e: Exception) {
                // The disk cache is best-effort.
            } finally {
                iconDiskWriting.remove(f.name)
            }
        }.start()
    }

    private fun drawableToBitmapCapped(d: Drawable, cap: Int): android.graphics.Bitmap? =
        try {
            if (d is android.graphics.drawable.BitmapDrawable && d.bitmap != null) {
                val b = d.bitmap
                if (b.width <= cap && b.height <= cap) {
                    b
                } else {
                    val scale = cap.toFloat() / kotlin.math.max(b.width, b.height)
                    android.graphics.Bitmap.createScaledBitmap(
                        b,
                        (b.width * scale).toInt().coerceAtLeast(1),
                        (b.height * scale).toInt().coerceAtLeast(1),
                        true,
                    )
                }
            } else {
                // Draw a private copy so the shared drawable's bounds
                // are never touched from the writer thread.
                val copy = d.constantState?.newDrawable()?.mutate() ?: d
                val w = if (copy.intrinsicWidth > 0) min(copy.intrinsicWidth, cap) else cap
                val h = if (copy.intrinsicHeight > 0) min(copy.intrinsicHeight, cap) else cap
                val bmp = android.graphics.Bitmap.createBitmap(
                    w, h, android.graphics.Bitmap.Config.ARGB_8888,
                )
                val canvas = android.graphics.Canvas(bmp)
                copy.setBounds(0, 0, w, h)
                copy.draw(canvas)
                bmp
            }
        } catch (e: Exception) {
            null
        }

    private fun launch(entry: AppEntry, fromView: View? = null) {
        if (editMode) return // no launching while the icons jiggle
        usage.edit()
            .putInt("c:" + entry.packageName, launchCount(entry) + 1)
            .putLong("ll:" + entry.packageName, System.currentTimeMillis())
            .apply()
        // Zoom-from-the-icon transition (smoother opening, at the
        // owner's request). The bundle must be captured BEFORE
        // closeOverlays(): a folder member's view is detached by it.
        val bundle = if (fromView != null && fromView.isAttachedToWindow && fromView.width > 0) {
            try {
                android.app.ActivityOptions.makeScaleUpAnimation(
                    fromView, 0, 0, fromView.width, fromView.height,
                ).toBundle()
            } catch (e: Exception) {
                null
            }
        } else {
            null
        }
        closeOverlays()
        try {
            if (bundle != null) {
                startActivity(entry.launchIntent(), bundle)
            } else {
                startActivity(entry.launchIntent())
            }
        } catch (e: Exception) {
            // The app disappeared between listing and tapping; ignore.
        }
    }

    private fun isDefaultHome(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val ri = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName == packageName
    }

    private fun requestHomeRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                @Suppress("DEPRECATION")
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME_ROLE)
                return
            }
        }
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (e: Exception) {
            // No home settings on this device; nothing more we can do here.
        }
    }
}
