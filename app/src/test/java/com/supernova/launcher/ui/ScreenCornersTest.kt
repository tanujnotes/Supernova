package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.hypot

class ScreenCornersTest {

    @Test
    fun noCornerOrAnIconPastItNeedsNothing() {
        assertEquals(0f, ScreenCorners.extraTop(0f, 100f, 60f, 10f, 10f), 0f)
        assertEquals(0f, ScreenCorners.extraTop(140f, 140f, 60f, 10f, 10f), 0f)
        // A corner smaller than the icon's reach is cleared by any icon in the dock.
        assertEquals(0f, ScreenCorners.extraTop(60f, 100f, 60f, 10f, 10f), 0f)
    }

    @Test
    fun anIconUnderTheArcMovesDownToClearIt() {
        val corner = 140f
        val centreX = 108f
        val radius = 60f
        val gap = 10f
        val extra = ScreenCorners.extraTop(corner, centreX, radius, 0f, gap)
        val centreY = extra + radius
        // Moved down, the icon sits exactly its reach inside the arc.
        assertEquals(corner - radius - gap, hypot(corner - centreX, corner - centreY), 0.01f)
    }

    @Test
    fun anIconAlreadyLowEnoughStaysPut() {
        assertEquals(0f, ScreenCorners.extraTop(140f, 108f, 60f, 60f, 10f), 0f)
    }

    @Test
    fun anIconTooNearTheSideGoesBelowTheCorner() {
        // Centre 50 in, reach 70: it can't fit under the arc, so its centre
        // drops level with the arc's centre.
        assertEquals(140f - 60f, ScreenCorners.extraTop(140f, 50f, 60f, 0f, 10f), 0.01f)
    }
}
