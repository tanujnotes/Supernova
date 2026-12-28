package com.supernova.launcher.ui

import android.view.MotionEvent
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.gesture.Gesture
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.gesture.GestureDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRightSwipeTest {
    private val swipe = FeedRightSwipe(touchSlop = 10)

    private fun down(allowed: Boolean = true) =
        assertFalse(swipe.onTouch(MotionEvent.ACTION_DOWN, 0f, 0f, allowed))

    private fun move(x: Float, y: Float, allowed: Boolean = true) =
        assertFalse(swipe.onTouch(MotionEvent.ACTION_MOVE, x, y, allowed))

    private fun lift(x: Float = 100f, y: Float = 0f) =
        swipe.onTouch(MotionEvent.ACTION_UP, x, y, allowed = true)

    @Test
    fun openingPullNeedsAFreshPressBeforeTheActionCanFire() {
        down(allowed = false)
        move(80f, 0f)
        assertFalse(lift())
        down()
        move(60f, 8f)
        assertTrue(lift())
        assertFalse(lift())
    }

    @Test
    fun verticalScrollClosingDragAndHeldCardKeepTheLiftEvenAfterTurningRight() {
        down()
        move(4f, 18f)
        assertFalse(lift())
        down()
        move(-30f, 3f)
        assertFalse(lift())
        down()
        move(60f, 0f, allowed = false)
        assertFalse(lift())
    }

    @Test
    fun shortDiagonalAndLeftwardSwipesDoNothing() {
        down()
        assertFalse(lift(29f))
        down()
        assertFalse(lift(60f, -30f))
        down()
        assertFalse(lift(-80f))
        down()
        assertTrue(lift(30f))
    }

    @Test
    fun cancellationOrASecondPointerDisarmsTheSwipe() {
        for (action in listOf(MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN)) {
            down()
            move(50f, 0f)
            assertFalse(swipe.onTouch(action, 60f, 0f, allowed = true))
            assertFalse(lift())
        }
    }

    @Test
    fun usesTheRightSwipeTargetOnlyWhenEnabledAndMeaningful() {
        val target = GestureBinding(GestureAction.LAUNCH_APP, "pkg/cls@0", "App")
        val prefs = LauncherPrefs(gestureBindings = setOf(GestureDefaults.encode(Gesture.SWIPE_RIGHT, target)))
        assertEquals(target, FeedRightSwipe.binding(prefs))
        assertNull(FeedRightSwipe.binding(prefs.copy(infiniteScroll = true)))
        assertNull(FeedRightSwipe.binding(prefs.copy(feedEnabled = false)))
        assertNull(FeedRightSwipe.binding(LauncherPrefs()))
        assertNull(FeedRightSwipe.binding(LauncherPrefs(gestureBindings = setOf("SWIPE_RIGHT:OPEN_FEED"))))
    }
}
