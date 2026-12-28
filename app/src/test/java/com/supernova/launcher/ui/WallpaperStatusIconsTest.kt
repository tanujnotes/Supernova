package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperStatusIconsTest {
    @Test
    fun aDarkWallpaperOverridesAConflictingDarkTextHint() {
        assertFalse(WallpaperStatusIcons.darkIconsForWallpaper(1, 0.02))
        assertTrue(WallpaperStatusIcons.darkIconsForWallpaper(1, 0.8))
        assertTrue(WallpaperStatusIcons.darkIconsForWallpaper(1 or 4, 0.8))
        // Dark theme hint alone, or no hints: light icons.
        assertFalse(WallpaperStatusIcons.darkIconsForWallpaper(2, 0.8))
        assertFalse(WallpaperStatusIcons.darkIconsForWallpaper(0, 0.8))
    }

    @Test
    fun unavailableHintsUseThePrimaryColour() {
        assertFalse(WallpaperStatusIcons.darkIconsForWallpaper(null, 0.02))
        assertTrue(WallpaperStatusIcons.darkIconsForWallpaper(null, 0.8))
    }

    @Test
    fun wallpaperChoiceReadsBackByName() {
        assertEquals(StatusBarIcons.WALLPAPER, StatusBarIcons.fromName("WALLPAPER"))
        assertEquals(StatusBarIcons.AUTO, StatusBarIcons.fromName("AUTO"))
        assertEquals(StatusBarIcons.WALLPAPER, StatusBarIcons.fromName("SOMETHING_ELSE"))
    }
}
