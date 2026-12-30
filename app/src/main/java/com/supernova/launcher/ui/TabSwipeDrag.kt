package com.supernova.launcher.ui

import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import androidx.core.animation.doOnEnd
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.sign

// A sideways swipe on a list moves to the neighbouring tab the way
// the classic launcher's tab pages do (#278): the list follows the finger,
// and the lift changes tab past 40% of the width or on a fling over
// 500dp/s, unless the fling heads back the other way from a third of the
// width on. Anything less springs back. Before, only a quick fling switched,
// and a deliberate drag that slowed before the lift did nothing at all.
//
// The neighbouring tab rides in beside the list as it moves, as the home
// pages do: the caller places it from onOffset, and a commit settles the
// list a whole width over, where that tab sits, before handing over.
//
// Watching only, so vertical scrolling is untouched, until the gesture
// reads as a sideways swipe. Then it is taken: the row under the finger
// gets a cancel and drops its press, so a swipe never opens the app it
// crosses.
//
// The list drags the drawer's sheet down with it from the top, and any
// release on the way down closes the drawer. Only a gesture steeper than 45
// degrees (PageSwipeGuard) may start that, and one that turns sideways later
// puts the sheet back (#427). Otherwise a tab swipe angled down a little, or
// one that dipped first, closed the drawer.
internal class TabSwipeDrag(
    // What moves with the finger: the list's container.
    private val list: View,
    private val host: Host
) : RecyclerView.SimpleOnItemTouchListener() {

    interface Host {
        fun swipeable(): Boolean

        // A horizontal pager gets first choice within the current tab.
        fun canPage(delta: Int): Boolean = false

        // Whether there is a tab that way (+1 the next, -1 the previous).
        fun hasTab(delta: Int): Boolean

        // The list's offset as it moves, on every frame of the drag and the
        // settles; 0 once it is back in place.
        fun onOffset(offset: Float)

        // The tab that way has slid fully in: the caller shows it in the
        // list and puts the list back in place.
        fun onLanded(delta: Int)

        fun animate(): Boolean

        // True as the list starts to move, false once a drag that changed
        // nothing is back in place (a landing is the caller's).
        fun onMoving(moving: Boolean)

        // While the gesture is more sideways than down, the drawer's sheet
        // doesn't start to follow the list.
        fun holdSheet(hold: Boolean) = Unit

        // The gesture is sideways after all: a sheet it had started down
        // goes back up.
        fun putSheetBack() = Unit

        // Only the vertical drawer can close on a downward fling.
        fun closeOnFling(rv: RecyclerView): (() -> Unit)? = null
    }

    private val config = ViewConfiguration.get(list.context)
    private val slop = config.scaledTouchSlop
    private val pagingSlop = config.scaledPagingTouchSlop
    private val maxVelocity = config.scaledMaximumFlingVelocity.toFloat()
    private val density = list.resources.displayMetrics.density

    private var downX = 0f
    private var downY = 0f
    private var closeOnFling: (() -> Unit)? = null
    private var startX = 0f
    private var totalMotion = 0f
    private var lastX = 0f
    private var dragging = false
    // Past the slop and more sideways than up or down, so far; the sheet is
    // held while it is.
    private var sideways = false
        set(value) {
            field = value
            host.holdSheet(value)
        }
    private var tracker: VelocityTracker? = null
    // The list on its way to a landing or back in place, while it is. A
    // press meanwhile (#542) finds the list most of a width over, so it
    // lands on the neighbour beside it, which only shows, or off the list
    // altogether, and a quick second swipe did nothing: the caller ends this
    // before the press finds its view. A landing lands, a spring back is
    // back in place, and the press reaches the list as the next swipe.
    var settle: ValueAnimator? = null
        private set

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                closeOnFling = host.closeOnFling(rv)
                dragging = false
                sideways = false
                tracker?.recycle()
                tracker = VelocityTracker.obtain()
                tracker?.addOnScreen(e)
            }
            MotionEvent.ACTION_POINTER_DOWN -> closeOnFling = null
            MotionEvent.ACTION_MOVE -> {
                tracker?.addOnScreen(e)
                val dx = abs(e.rawX - downX)
                val dy = abs(e.rawY - downY)
                sideways = PageSwipeGuard.isVerticalSwipe(dx, dy, slop.toFloat()) == false
                if (dx > slop && dx > dy * SIDEWAYS_RATIO && host.swipeable()) {
                    val delta = if (e.rawX < downX) 1 else -1
                    if (!host.canPage(delta)) start(rv, e.rawX)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // Before the list ends its scroll, which would close the
                // drawer. From the last move: a cancel can come without a
                // position.
                val close = flingAction(rv, e)
                if (close != null) {
                    rv.stopNestedScroll(androidx.core.view.ViewCompat.TYPE_TOUCH)
                    close()
                } else if (sideways) {
                    host.putSheetBack()
                }
                sideways = false
                release()
            }
        }
        return dragging
    }

    // A view in the list has taken the rest of the gesture; its lift won't
    // come here.
    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept) sideways = false
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        if (!dragging) return
        tracker?.addOnScreen(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> follow(e.rawX)
            MotionEvent.ACTION_POINTER_DOWN -> closeOnFling = null
            MotionEvent.ACTION_UP -> {
                val close = flingAction(rv, e)
                finish(e.rawX, cancelled = close != null)
                close?.invoke()
            }
            MotionEvent.ACTION_CANCEL -> finish(e.rawX, cancelled = true)
        }
    }

    // A small reversal at lift can send the sheet back up, and a sideways
    // start can give the tab the gesture. Count a fast downward swipe across
    // the whole path, only if the list was already at the top.
    private fun flingAction(rv: RecyclerView, e: MotionEvent): (() -> Unit)? {
        if (closeOnFling == null || e.actionMasked != MotionEvent.ACTION_UP || rv.canScrollVertically(-1)) return null
        val dy = e.rawY - downY
        val duration = (e.eventTime - e.downTime).coerceAtLeast(1L)
        return closeOnFling.takeIf {
            dy > pagingSlop && dy > abs(e.rawX - downX) && dy * MS_PER_S / duration > FLING_THRESHOLD_DP * density
        }
    }

    private fun start(rv: RecyclerView, x: Float) {
        dragging = true
        // Taking the gesture ends the list's scroll, which would close the
        // drawer.
        host.putSheetBack()
        sideways = false
        // From where the swipe was claimed, so the list doesn't jump by the
        // slop.
        startX = x
        lastX = x
        totalMotion = 0f
        // A settle still running finishes at once: a landing lands, a
        // spring back is back in place.
        settle?.end()
        list.animate().cancel()
        host.onMoving(true)
        rv.parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun follow(x: Float) {
        totalMotion += abs(x - lastX)
        lastX = x
        val dx = x - startX
        // Past the first or last tab (Loop tabs off) the list gives a little
        // and comes back, like the edge of a page.
        val delta = if (dx < 0) 1 else -1
        moveTo(if (dx != 0f && !host.hasTab(delta)) dx * EDGE_RESISTANCE else dx)
    }

    private fun moveTo(offset: Float) {
        list.translationX = offset
        host.onOffset(offset)
    }

    private fun finish(x: Float, cancelled: Boolean) {
        val velocityTracker = tracker
        velocityTracker?.computeCurrentVelocity(MS_PER_S, maxVelocity)
        val velocity = velocityTracker?.xVelocity ?: 0f
        release()
        val width = list.width.toFloat()
        // Measured from the press, as the pager does; the list itself only
        // moved from where the swipe was claimed.
        val dx = x - downX
        val fling = totalMotion > pagingSlop && abs(velocity) > FLING_THRESHOLD_DP * density
        val delta = if (cancelled || width <= 0f) 0 else target(dx, velocity, width, fling)
        if (delta != 0 && host.hasTab(delta)) {
            // On a whole width over, where the next tab sits.
            settleTo(-delta * width, abs(velocity)) { host.onLanded(delta) }
        } else {
            // Back in place.
            settleTo(0f, abs(velocity)) { host.onMoving(false) }
        }
    }

    // In the pager's settle time for the finger's speed.
    private fun settleTo(target: Float, velocityPxPerS: Float, done: () -> Unit) {
        val from = list.translationX
        if (!host.animate() || from == target) {
            moveTo(target)
            done()
            return
        }
        val ms = PageFlingSettle.durationMs(abs(target - from).toInt(), list.width, velocityPxPerS, density)
        settle = ValueAnimator.ofFloat(from, target).apply {
            duration = ms.toLong()
            interpolator = PageFlingSettle.QuinticOut
            addUpdateListener { moveTo(it.animatedValue as Float) }
            // On end or cancel alike: the next drag ends a running settle.
            doOnEnd {
                if (settle === it) settle = null
                moveTo(target)
                done()
            }
            start()
        }
    }

    private fun release() {
        closeOnFling = null
        dragging = false
        tracker?.recycle()
        tracker = null
    }

    private companion object {
        // The classic launcher pager's choice on a lift: a significant move goes
        // the way it went, a fling the way it flew, and a fling back against a
        // long move stays.
        fun target(dx: Float, velocity: Float, width: Float, fling: Boolean): Int {
            val significant = abs(dx) > width * SIGNIFICANT_MOVE
            val flungBack = fling && abs(dx) > width * RETURN_THRESHOLD && sign(velocity) != sign(dx)
            return when {
                flungBack -> 0
                fling -> if (velocity < 0) 1 else -1
                significant -> if (dx < 0) 1 else -1
                else -> 0
            }
        }

        const val SIDEWAYS_RATIO = 1.5f
        // The classic launcher pager's thresholds.
        const val SIGNIFICANT_MOVE = 0.4f
        const val RETURN_THRESHOLD = 0.33f
        const val FLING_THRESHOLD_DP = 500f
        const val EDGE_RESISTANCE = 0.25f
        const val MS_PER_S = 1000
    }
}

// Screen coordinates throughout: the list's own move with the list, which
// follows the finger, so they saw only part of each drag and its speed.
private fun VelocityTracker.addOnScreen(e: MotionEvent) {
    val onScreen = MotionEvent.obtain(e)
    onScreen.setLocation(e.rawX, e.rawY)
    addMovement(onScreen)
    onScreen.recycle()
}
