package com.supernova.launcher.ui

import com.supernova.launcher.ui.theme.SurfaceShapes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.hypot

class ScreenCornersTest {
    @Test
    fun dockBehindNavigationUsesTheChosenRadiusAboveAndScreenCornersBelow() {
        val corners = ScreenCorners(102, 96, 104, 100)
        assertArrayEquals(
            floatArrayOf(42f, 42f, 96f, 102f),
            corners.dockRadii(42f, behindNav = true), 0f
        )
        assertArrayEquals(
            floatArrayOf(0f, 0f, 96f, 102f),
            corners.dockRadii(0f, behindNav = true), 0f
        )
    }

    @Test
    fun dockBehindNavigationKeepsUnreportedBottomCornersSquare() {
        assertArrayEquals(
            floatArrayOf(42f, 42f, 0f, 0f),
            ScreenCorners.NONE.dockRadii(42f, behindNav = true), 0f
        )
    }

    @Test
    fun dockAboveNavigationUsesTheChosenRadiusOnAllFourCorners() {
        val corners = ScreenCorners(102, 96, 104, 100)
        assertArrayEquals(
            floatArrayOf(42f, 42f, 42f, 42f),
            corners.dockRadii(42f, behindNav = false), 0f
        )
    }

    @Test
    fun dockPreviewPairsBothAxesOfEachCornerForTheDrawable() {
        val corners = ScreenCorners(102, 96, 104, 100)
        assertArrayEquals(
            floatArrayOf(42f, 42f, 42f, 42f, 42f, 42f, 42f, 42f),
            SurfaceShapes.drawableRadii(corners.dockRadii(42f, behindNav = false)), 0f
        )
        assertArrayEquals(
            floatArrayOf(42f, 42f, 42f, 42f, 96f, 96f, 102f, 102f),
            SurfaceShapes.drawableRadii(corners.dockRadii(42f, behindNav = true)), 0f
        )
    }

    @Test
    fun zeroRadiusAboveNavigationKeepsAllFourCornersSquare() {
        assertArrayEquals(
            floatArrayOf(0f, 0f, 0f, 0f),
            ScreenCorners(102, 96, 104, 100).dockRadii(0f, behindNav = false), 0f
        )
    }

    @Test
    fun drawerUsesOnlyTheTopCornersAndFallsBackIndependently() {
        val corners = ScreenCorners(102, 102, 104, 96)
        assertArrayEquals(floatArrayOf(104f, 104f, 96f, 96f, 0f, 0f, 0f, 0f), corners.drawerRadii(84f), 0f)
        assertEquals(84f, corners.copy(topLeft = 0).drawerRadii(84f)[0], 0f)
        assertEquals(96f, corners.copy(topLeft = 0).drawerRadii(84f)[2], 0f)
        assertArrayEquals(floatArrayOf(84f, 84f, 84f, 84f, 0f, 0f, 0f, 0f), ScreenCorners.NONE.drawerRadii(84f), 0f)
    }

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
