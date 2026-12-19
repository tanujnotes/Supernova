package com.supernova.launcher.ui

import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityManager
import androidx.viewpager2.widget.ViewPager2
import com.supernova.launcher.R
import kotlin.math.abs

// Makes a home swipe one thing: a page turn or a swipe up or down, never both.
//
// The pager starts scrolling once a finger has moved sideways past its slop,
// however far it has gone up or down by then, while the swipe-up and
// swipe-down bindings are judged on the lift from the whole path. A pull for
// the notification shade a little off true did both: the page flipped and the
// shade came down. Holding the pager off only while the path stayed within 30
// degrees of vertical left a band (30 to 40 degrees, where the swipe-down
// still fires) and a swipe that curved at the end doing both.
//
// Launcher3 decides once, at the touch slop: a finger that leaves steeper
// than 45 degrees belongs to its status bar and all-apps pulls, which take
// the stream there; a flatter one is left to the workspace. This does the
// same: a steep start holds the pager's input off until the lift, and a
// stream the pager did take says so, for the lift to drop the swipe up or
// down (HomeSwipeClassifier).
//
// Observes the activity's dispatchTouchEvent stream, ahead of the views.
class PageSwipeGuard(
    private val pager: ViewPager2,
    private val drawer: Boolean = false,
    private val inFront: () -> Boolean
) {
    private var edgeStart = -1
    private val pagingSlop = ViewConfiguration.get(pager.context).scaledPagingTouchSlop

    private val accessibility = pager.context.getSystemService(AccessibilityManager::class.java)
    var exploring = false
        private set

    private val slop = ViewConfiguration.get(pager.context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    // One finger down on an idle pager, the pager not scrolling yet.
    private var watching = false
    // The finger has left the slop, and the stream's direction is settled.
    private var decided = false
    private var held = false

    // The pager scrolled under this stream's finger. Kept from the move it
    // started on until the next press, so the lift's swipe can read it.
    var pageTookStream = false
        private set

    fun onTouch(ev: MotionEvent, openingDrawer: Boolean = false) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                release()
                exploring = accessibility?.isTouchExplorationEnabled == true
                downX = ev.x
                downY = ev.y
                decided = false
                pageTookStream = false
                // A press that catches a page mid-settle already has the
                // pager dragging; taking its input away would strand it.
                watching = pager.scrollState == ViewPager2.SCROLL_STATE_IDLE &&
                    (!drawer || (exploring && pager.isShown))
                edgeStart = edgeStartPage()
            }
            // Pinches and two-finger swipes are not page swipes to judge.
            MotionEvent.ACTION_POINTER_DOWN -> {
                edgeStart = -1
                watching = false
                release()
            }
            MotionEvent.ACTION_MOVE -> if (watching && !notePagerScrolling() && !decided) {
                decide(ev, openingDrawer)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (ev.actionMasked == MotionEvent.ACTION_UP && edgeStart >= 0) announceEdge(ev)
                // The pager may have started on the very last move.
                if (watching) notePagerScrolling()
                watching = false
                release()
            }
        }
    }

    private fun edgeStartPage() = if (watching && exploring && inFront()) pager.currentItem else -1

    private fun announceEdge(ev: MotionEvent) {
        val page = edgeStart
        val count = pager.adapter?.itemCount ?: 0
        val forward = placementPageTurn(
            ev.x - downX, ev.y - downY, pagingSlop, pager.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        ) ?: return
        if (!atBoundary(page, count, forward)) return
        // The feed or a drawer pull can take this very lift.
        pager.post {
            if (inFront() && pager.currentItem == page) {
                pager.announceForAccessibility(pager.context.getString(R.string.page_desc, page + 1, count))
            }
        }
    }

    private fun decide(ev: MotionEvent, openingDrawer: Boolean) {
        val dy = ev.y - downY
        val drawerPull = exploring && (if (drawer) dy > 0 else openingDrawer && dy < 0)
        val vertical = isVerticalSwipe(ev.x - downX, dy, slop, drawerPull)
        if (vertical != null) {
            decided = true
            hold(vertical && (!drawer || drawerPull))
        }
    }

    // Whether the page is under the finger now; it stays there.
    private fun notePagerScrolling(): Boolean {
        if (pager.scrollState == ViewPager2.SCROLL_STATE_IDLE) return false
        watching = false
        pageTookStream = true
        return true
    }

    private fun hold(on: Boolean) {
        if (on == held) return
        held = on
        pager.isUserInputEnabled = !on
    }

    private fun release() = hold(false)

    companion object {
        internal fun atBoundary(page: Int, count: Int, forward: Boolean): Boolean =
            count > 0 && page == (if (forward) count - 1 else 0)

        // Give a screen reader's pass-through drag a little more room
        // sideways, both before the pager intercepts and during the pull.
        const val EXPLORATION_PULL_BIAS = 0.85f

        // How a finger that has travelled (dx, dy) from its press settles
        // the stream: true for a swipe up or down, which the pager is kept
        // out of until the lift, false for one the pager may take, null
        // while it is still inside the slop.
        fun isVerticalSwipe(dx: Float, dy: Float, slop: Float, explorationPull: Boolean = false): Boolean? = when {
            abs(dx) <= slop && abs(dy) <= slop -> null
            explorationPull -> abs(dy) > abs(dx) * EXPLORATION_PULL_BIAS
            else -> abs(dy) > abs(dx)
        }
    }
}
