package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageFlingSettleTest {

    private val page = 1080
    private val density = 2.625f

    private fun duration(distance: Int, velocity: Float) = PageFlingSettle.durationMs(distance, page, velocity, density)

    @Test
    fun successiveFlicksCountEachDestinationOnce() {
        fun forward(snap: Int, pending: Int) =
            PageFlingSettle.destination(snap, step = 1, count = 5, pending = pending, previousStep = 1)
        assertEquals(2, forward(1, 1))
        assertEquals(2, forward(2, 1))
        assertEquals(3, forward(1, 2))
        assertEquals(4, forward(4, 4))
        assertEquals(0, PageFlingSettle.destination(0, -1, 5, 0, -1))
    }

    @Test
    fun aReversalOrFreshFlickUsesTheVisiblePages() {
        assertEquals(1, PageFlingSettle.destination(1, -1, 5, 3, 1))
        assertEquals(1, PageFlingSettle.destination(1, 1, 5, 2, 0))
    }

    @Test
    fun aQuickFlickSettlesWellUnderTheOldCeiling() {
        // 700px flicked in 80ms leaves ~380px at ~9000px/s.
        val ms = duration(380, 9000f)
        assertTrue("was $ms", ms in 150..250)
    }

    @Test
    fun fasterFlingsSettleSooner() {
        assertTrue(duration(380, 15000f) < duration(380, 6000f))
    }

    @Test
    fun aSlowFlingSettlesAtTheClassicPace() {
        // 800px/s is ~300dp/s here: over the old 300ms ceiling, under the snap.
        val ms = duration(480, 800f)
        assertTrue("was $ms", ms in 450..650)
    }

    @Test
    fun aReleaseUnderTheFlingSpeedTakesThePageSnap() {
        assertEquals(750, duration(480, 300f))
        assertEquals(750, duration(1080, 0f))
    }

    @Test
    fun noSettleOutlastsThePageSnap() {
        assertTrue(duration(1080, 700f) <= 750)
    }

    @Test
    fun nothingLeftMeansNoSettle() {
        assertEquals(0, duration(0, 9000f))
        assertEquals(0, PageFlingSettle.durationMs(100, 0, 9000f, density))
    }
}
