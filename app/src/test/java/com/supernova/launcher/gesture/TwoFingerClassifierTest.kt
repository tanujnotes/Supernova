package com.supernova.launcher.gesture

import com.supernova.launcher.gesture.TwoFingerClassifier.Pointers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoFingerClassifierTest {

    private val min = 60f
    private val bias = 1.2f

    // Two fingers side by side, 300px apart, as for a two-finger swipe.
    private val sideBySide = Pointers(400f, 1000f, 700f, 1000f)

    private fun isPinch(start: Pointers, now: Pointers) = TwoFingerClassifier.isPinch(start, now, min, bias)

    @Test
    fun fingersClosingInPlaceAreAPinch() {
        assertTrue(isPinch(sideBySide, Pointers(500f, 1000f, 600f, 1000f)))
    }

    @Test
    fun fingersPartingInPlaceAreAPinch() {
        assertTrue(isPinch(sideBySide, Pointers(250f, 1000f, 850f, 1000f)))
    }

    @Test
    fun oneFingerHeldAndTheOtherMovedIsAPinch() {
        assertTrue(isPinch(sideBySide, Pointers(400f, 1000f, 550f, 1000f)))
        assertTrue(isPinch(sideBySide, Pointers(400f, 1000f, 900f, 1000f)))
    }

    @Test
    fun aPinchThatDriftsALittleIsStillAPinch() {
        assertTrue(isPinch(sideBySide, Pointers(500f, 1040f, 600f, 1060f)))
    }

    @Test
    fun aSwipeUpWhoseFingersConvergeIsNoPinch() {
        // The #524 case: 60px closer over 600px of travel.
        assertFalse(isPinch(sideBySide, Pointers(430f, 400f, 670f, 400f)))
    }

    @Test
    fun aSwipeDownWhoseFingersSpreadIsNoPinch() {
        assertFalse(isPinch(sideBySide, Pointers(340f, 1600f, 760f, 1600f)))
    }

    @Test
    fun aSwipeWithOneFingerLaggingIsNoPinch() {
        // Fingers one above the other: the lag shows as a change of distance.
        val stacked = Pointers(500f, 900f, 500f, 1100f)
        assertFalse(isPinch(stacked, Pointers(500f, 300f, 500f, 650f)))
    }

    @Test
    fun bothFingersMovingTheSameWayIsNoPinch() {
        // The distance grows by more than the pair travels, but both fingers
        // went a swipe's distance to the right.
        assertFalse(isPinch(sideBySide, Pointers(460f, 1000f, 1000f, 1000f)))
    }

    @Test
    fun aSmallChangeOfDistanceIsNoPinch() {
        // Close fingers: 40% closer, but only 40px.
        val close = Pointers(500f, 1000f, 600f, 1000f)
        assertFalse(isPinch(close, Pointers(520f, 1000f, 580f, 1000f)))
    }
}
