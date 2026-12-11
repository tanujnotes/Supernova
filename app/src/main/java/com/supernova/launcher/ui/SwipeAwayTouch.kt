package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.sign

// A sideways swipe that takes a row away, as a notification in the shade
// goes (#424). Until the finger moves sideways past the touch slop the row
// gets its own touches, so a tap still opens it and a vertical drag still
// scrolls the menu. Past a third of the row's width, or flung that way, it
// slides off and onGone runs; short of that it springs back.
internal class SwipeAwayTouch(private val onGone: () -> Unit) : View.OnTouchListener {

    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private var tracker: VelocityTracker? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(view: View, event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) start(event)
        track(event)
        if (!swiping && event.actionMasked == MotionEvent.ACTION_MOVE) maybeStartSwipe(view, event)
        if (!swiping) {
            if (event.isEnd()) stop()
            return view.onTouchEvent(event)
        }
        val dx = event.rawX - downX
        if (event.actionMasked == MotionEvent.ACTION_MOVE) {
            view.translationX = dx
            view.alpha = 1f - (abs(dx) / view.width.coerceAtLeast(1)).coerceAtMost(1f)
        } else if (event.isEnd()) {
            settle(view, dx, released = event.actionMasked == MotionEvent.ACTION_UP)
            stop()
        }
        return true
    }

    private fun start(event: MotionEvent) {
        downX = event.rawX
        downY = event.rawY
        swiping = false
        tracker?.recycle()
        tracker = VelocityTracker.obtain()
    }

    // In screen coordinates: the row moves under the finger, so its own
    // would read as no motion at all.
    private fun track(event: MotionEvent) {
        val screen = MotionEvent.obtain(event).apply { setLocation(event.rawX, event.rawY) }
        tracker?.addMovement(screen)
        screen.recycle()
    }

    private fun maybeStartSwipe(view: View, event: MotionEvent) {
        val dx = event.rawX - downX
        val dy = event.rawY - downY
        if (abs(dx) <= ViewConfiguration.get(view.context).scaledTouchSlop || abs(dx) <= abs(dy)) return
        swiping = true
        view.parent?.requestDisallowInterceptTouchEvent(true)
        // The press the row began is not a tap any more.
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        view.onTouchEvent(cancel)
        cancel.recycle()
    }

    private fun settle(view: View, dx: Float, released: Boolean) {
        val velocity = tracker?.run {
            computeCurrentVelocity(MS_PER_S)
            xVelocity
        } ?: 0f
        val minFling = ViewConfiguration.get(view.context).scaledMinimumFlingVelocity * FLING_FACTOR
        val flung = abs(velocity) > minFling && sign(velocity) == sign(dx)
        val gone = released && dx != 0f && (abs(dx) > view.width / THIRD || flung)
        if (gone) {
            view.animate().translationX(sign(dx) * view.width).alpha(0f).setDuration(SETTLE_MS)
                .withEndAction(onGone)
        } else {
            view.animate().translationX(0f).alpha(1f).setDuration(SETTLE_MS)
        }
    }

    private fun stop() {
        tracker?.recycle()
        tracker = null
        swiping = false
    }

    private fun MotionEvent.isEnd() = actionMasked == MotionEvent.ACTION_UP || actionMasked == MotionEvent.ACTION_CANCEL

    private companion object {
        const val SETTLE_MS = 150L
        const val MS_PER_S = 1000
        const val THIRD = 3f
        const val FLING_FACTOR = 4
    }
}
