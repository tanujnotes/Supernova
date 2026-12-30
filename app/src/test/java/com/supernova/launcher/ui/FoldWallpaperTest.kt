package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldWallpaperTest {
    @Test
    fun theCoverStartsAtTheFrameInTheSystemLayoutDirection() {
        val cover = FoldWallpaper.COVER
        assertEquals(0f, cover.offset(0.5f, 42, 42, rtl = false), 0f)
        assertEquals(1f, cover.offset(0.5f, 42, 42, rtl = true), 0f)
    }

    @Test
    fun theInnerDisplayAndOtherPhonesKeepTheUsualCenter() {
        for (screen in listOf(FoldWallpaper.INNER, FoldWallpaper.OTHER)) {
            assertEquals(0.5f, screen.offset(0.5f, 42, 42, rtl = false), 0f)
        }
    }

    @Test
    fun replacingTheWallpaperOrHavingNoSavedCropRestoresNormalOffsets() {
        val cover = FoldWallpaper.COVER
        assertEquals(0.5f, cover.offset(0.5f, 42, 43, rtl = false), 0f)
        assertEquals(0.5f, cover.offset(0.5f, 0, 0, rtl = true), 0f)
    }

    @Test
    fun onlyTheSinglePageInnerCropLosesItsExtraWidth() {
        assertFalse(FoldWallpaper.INNER.needsParallax(1))
        assertTrue(FoldWallpaper.COVER.needsParallax(1))
        assertTrue(FoldWallpaper.OTHER.needsParallax(1))
        for (screen in FoldWallpaper.entries) assertTrue(screen.needsParallax(3))
    }
}
