package com.supernova.launcher.ui

import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.hypot

// A tap on a page indicator dot goes to that dot's page, as on One UI (#453).
//
// The indicator sits over the home screen and takes no touches itself, so a
// swipe or a long press that starts on it still belongs to the workspace.
// This watches the activity's stream instead: a press on a dot is held back
// from everything under it. Lifted where it went down, it is the tap. Moved
// past the touch slop, a second finger, or held past the long-press timeout,
// it was never a tap: the press is handed on as it came (replay, through the
// activity's own dispatch) and the rest of the stream follows untouched.
class IndicatorTaps(
    private val indicator: PageIndicatorView,
    private val replay: (MotionEvent) -> Unit,
    private val goTo: (Int) -> Unit
) {

    private val slop = ViewConfiguration.get(indicator.context).scaledTouchSlop.toFloat()
    private val location = IntArray(2)
    private var held: MotionEvent? = null
    private var page = -1
    // Set while the held press goes round the activity a second time.
    private var replaying = false
    private val longPress = Runnable { release() }

    // True when the event is this tap's, to keep from everything else.
    fun onTouch(ev: MotionEvent): Boolean = when {
        replaying -> false
        ev.actionMasked == MotionEvent.ACTION_DOWN -> hold(ev)
        held == null -> false
        else -> follow(ev)
    }

    // The rest of a held press's stream.
    private fun follow(ev: MotionEvent): Boolean {
        val down = checkNotNull(held)
        val keep = when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> hypot(ev.x - down.x, ev.y - down.y) <= slop
            // A second finger: a pinch, not a tap.
            MotionEvent.ACTION_POINTER_DOWN -> false
            MotionEvent.ACTION_UP -> {
                drop()
                goTo(page)
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                drop()
                true
            }
            else -> true
        }
        if (!keep) release()
        return keep
    }

    private fun hold(ev: MotionEvent): Boolean {
        drop()
        indicator.getLocationInWindow(location)
        page = indicator.pageAt(ev.x - location[0], ev.y - location[1])
        if (page < 0) return false
        held = MotionEvent.obtain(ev)
        indicator.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
        return true
    }

    private fun release() {
        val down = held ?: return
        indicator.removeCallbacks(longPress)
        held = null
        replaying = true
        try {
            replay(down)
        } finally {
            replaying = false
            down.recycle()
        }
    }

    private fun drop() {
        indicator.removeCallbacks(longPress)
        held?.recycle()
        held = null
    }
}
