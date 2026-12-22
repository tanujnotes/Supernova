package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PopupMenuBoundsTest {
    private val bounds = PopupMenuBounds(windowHeight = 800, insetTop = 32, insetBottom = 48, edge = 8, pad = 22)

    @Test
    fun flippedMenuClearsTheStatusBar() {
        assertEquals(40, bounds.cardTop(preferred = 12, height = 500))
        assertEquals(100, bounds.cardTop(preferred = 100, height = 500))
    }

    @Test
    fun tallMenuFitsBetweenBarsWithShadowOutside() {
        val cardHeight = bounds.maxWindowHeight - 2 * 22
        assertEquals(712, cardHeight)
        assertEquals(752, bounds.cardTop(preferred = -200, height = cardHeight) + cardHeight)
    }

    @Test
    fun hiddenBarsKeepTheOriginalEdgeAndMeasurementLimit() {
        val fullscreen = PopupMenuBounds(800, 0, 0, edge = 8, pad = 22)
        assertEquals(8, fullscreen.cardTop(preferred = -20, height = 600))
        assertEquals(800, fullscreen.maxWindowHeight)
    }
}
