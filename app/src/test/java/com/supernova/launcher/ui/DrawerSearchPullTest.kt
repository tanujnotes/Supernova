package com.supernova.launcher.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerSearchPullTest {
    private val pull = DrawerSearchPull(threshold = 56f)

    private fun start(atTop: Boolean = false, atBottom: Boolean = false) {
        pull.start(enabled = true)
        pull.update(0f, 0f, atTop, atBottom)
    }

    @Test
    fun downAtTheTopAndUpAtTheBottomOpenSearchOnRelease() {
        start(atTop = true)
        pull.update(10f, 60f, atTop = true, atBottom = false)
        assertTrue(pull.release())
        assertFalse(pull.release())

        start(atBottom = true)
        pull.update(10f, -60f, atTop = false, atBottom = true)
        assertTrue(pull.release())
    }

    @Test
    fun scrollingToAnEdgeDoesNotCountTowardThePull() {
        start()
        pull.update(0f, 300f, atTop = false, atBottom = false)
        pull.update(0f, 400f, atTop = true, atBottom = false)
        pull.update(0f, 456f, atTop = true, atBottom = false)
        assertFalse(pull.release())

        start()
        pull.update(0f, -400f, atTop = false, atBottom = true)
        pull.update(0f, -460f, atTop = false, atBottom = true)
        assertTrue(pull.release())
    }

    @Test
    fun movingIntoTheListOrLeavingAnEdgeDisarmsSearch() {
        start(atTop = true)
        pull.update(0f, -80f, atTop = true, atBottom = false)
        assertFalse(pull.release())

        start(atBottom = true)
        pull.update(0f, -80f, atTop = false, atBottom = true)
        pull.update(0f, -70f, atTop = false, atBottom = false)
        pull.update(0f, -90f, atTop = false, atBottom = true)
        assertFalse(pull.release())
    }

    @Test
    fun aPageAcceptsBothDirectionsButNotASidewaysSwipeOrARetraction() {
        for (dy in listOf(80f, -80f)) {
            start(atTop = true, atBottom = true)
            pull.update(10f, dy, atTop = true, atBottom = true)
            assertTrue(pull.release())

            start(atTop = true, atBottom = true)
            pull.update(10f, dy, atTop = true, atBottom = true)
            pull.update(90f, dy, atTop = true, atBottom = true)
            assertFalse(pull.release())

            start(atTop = true, atBottom = true)
            pull.update(10f, dy, atTop = true, atBottom = true)
            pull.update(10f, 0f, atTop = true, atBottom = true)
            assertFalse(pull.release())
        }
    }

    @Test
    fun cancelledOrDisabledGesturesCannotOpenSearch() {
        start(atTop = true)
        pull.update(0f, 80f, atTop = true, atBottom = false)
        pull.cancel()
        pull.update(0f, 160f, atTop = true, atBottom = false)
        assertFalse(pull.release())

        pull.start(enabled = false)
        assertFalse(pull.active)
        pull.update(0f, 0f, atTop = true, atBottom = false)
        pull.update(0f, 80f, atTop = true, atBottom = false)
        assertFalse(pull.release())
    }
}
