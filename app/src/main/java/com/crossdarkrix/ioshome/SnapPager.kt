package com.crossdarkrix.ioshome

import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.widget.HorizontalScrollView
import kotlin.math.roundToInt

/**
 * A HorizontalScrollView that always settles exactly on a page boundary,
 * like the iOS home screen.
 *
 * Page turns are decided from BOTH drag distance and flick velocity: a quick
 * flick turns the page even though the content only followed the finger a
 * short way (killing the framework fling without replacing it with velocity
 * handling makes flicks spring back to the current page).
 *
 * Gesture start state is recorded in onInterceptTouchEvent because, with
 * clickable children, onTouchEvent never sees the initial ACTION_DOWN:
 * the child gets it, and this view only joins the stream once it intercepts.
 */
class SnapPager(context: Context) : HorizontalScrollView(context) {

    var pageWidthPx: Int = 0
    var pageCount: Int = 0
    var onPageChanged: ((Int) -> Unit)? = null

    private var tracker: VelocityTracker? = null
    private var startScrollX = 0
    private var startPage = 0

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        setOnScrollChangeListener { _, scrollX, _, _, _ ->
            if (pageWidthPx > 0) onPageChanged?.invoke(nearestPage(scrollX))
        }
    }

    private fun nearestPage(scrollX: Int = getScrollX()): Int {
        if (pageWidthPx == 0) return 0
        val max = (pageCount - 1).coerceAtLeast(0)
        return (scrollX.toFloat() / pageWidthPx).roundToInt().coerceIn(0, max)
    }

    fun goToPage(page: Int, smooth: Boolean = true) {
        if (pageWidthPx == 0) return
        val max = (pageCount - 1).coerceAtLeast(0)
        val x = page.coerceIn(0, max) * pageWidthPx
        if (smooth) smoothScrollTo(x, 0) else scrollTo(x, 0)
    }

    private fun noteEvent(ev: MotionEvent) {
        if (tracker == null) tracker = VelocityTracker.obtain()
        tracker?.addMovement(ev)
        if (ev.action == MotionEvent.ACTION_DOWN) {
            startScrollX = scrollX
            startPage = nearestPage(scrollX)
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        noteEvent(ev)
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        noteEvent(ev)
        when (ev.action) {
            MotionEvent.ACTION_UP -> {
                val handled = super.onTouchEvent(ev)
                settle()
                tracker?.recycle()
                tracker = null
                return handled
            }
            MotionEvent.ACTION_CANCEL -> {
                val handled = super.onTouchEvent(ev)
                // A cancelled gesture was claimed by someone else (e.g.
                // a pull-down opening a panel): fall back to the page
                // the gesture started on instead of settling by the
                // velocity it happened to carry.
                if (pageWidthPx > 0) goToPage(startPage)
                tracker?.recycle()
                tracker = null
                return handled
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun settle() {
        if (pageWidthPx == 0) return
        tracker?.computeCurrentVelocity(1000)
        val vx = tracker?.xVelocity ?: 0f
        val moved = scrollX - startScrollX
        val target = when {
            vx < -450f -> nearestPage() + 1       // fast flick left: next page
            vx > 450f -> nearestPage() - 1        // fast flick right: previous page
            moved > pageWidthPx / 5 -> startPage + 1
            moved < -pageWidthPx / 5 -> startPage - 1
            else -> nearestPage()
        }
        goToPage(target)
    }

    override fun fling(velocityX: Int) {
        // No free fling: settle() in onTouchEvent decides the landing page.
    }
}
