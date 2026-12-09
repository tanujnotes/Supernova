package com.supernova.launcher.gesture

import kotlin.math.abs
import kotlin.math.hypot

// Whether two fingers the scale detector reads as pinching really are, from
// where they are now against where they were when the second one landed. A
// quick two-finger swipe seldom keeps its fingers the same distance apart,
// and that drift alone read as a pinch in or out (#524): a pinch is the
// fingers moving apart or together, more than the pair moves as one.
//
// Kept free of MotionEvent so the rules can be unit-tested directly.
object TwoFingerClassifier {

    // Both fingers moving within this angle of each other (cos 60 degrees)
    // are moving the same way: a swipe, however their distance changes.
    private const val SAME_DIRECTION_COS = 0.5f

    // Two fingers' positions, the first pointer's then the second's.
    data class Pointers(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        val span: Float get() = hypot(x1 - x0, y1 - y0)
        val midX: Float get() = (x0 + x1) / 2f
        val midY: Float get() = (y0 + y1) / 2f
    }

    // minDistance is the swipe distance; bias how far the change of distance
    // between the fingers must outweigh the pair's travel.
    fun isPinch(start: Pointers, now: Pointers, minDistance: Float, bias: Float): Boolean {
        val spanChange = abs(now.span - start.span)
        val travel = hypot(now.midX - start.midX, now.midY - start.midY)
        // A real change of distance, not a few pixels between close fingers;
        // and whichever dominates decides: the fingers parting (or closing),
        // or the pair travelling together.
        return spanChange >= minDistance && spanChange >= travel * bias && !movedTogether(start, now, minDistance)
    }

    // Both fingers went a swipe's distance, the same way.
    private fun movedTogether(start: Pointers, now: Pointers, minDistance: Float): Boolean {
        val dx0 = now.x0 - start.x0
        val dy0 = now.y0 - start.y0
        val dx1 = now.x1 - start.x1
        val dy1 = now.y1 - start.y1
        val len0 = hypot(dx0, dy0)
        val len1 = hypot(dx1, dy1)
        if (len0 < minDistance || len1 < minDistance) return false
        return (dx0 * dx1 + dy0 * dy1) / (len0 * len1) > SAME_DIRECTION_COS
    }
}
