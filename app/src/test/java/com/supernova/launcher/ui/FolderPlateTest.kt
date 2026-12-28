package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderPlateTest {
    @Test
    fun homeAndTransparentDrawerFollowWallpaper() {
        assertEquals(0x21FFFFFF, FolderIconDrawable.defaultPlate(0) { 0xFF101018.toInt() })
        assertEquals(0x59FFFFFF, FolderIconDrawable.defaultPlate(0x00FFFFFF) { 0xFFE8E8E8.toInt() })
    }

    @Test
    fun opaqueDrawerDecidesIndependentlyOfWallpaper() {
        assertEquals(0x21FFFFFF, FolderIconDrawable.defaultPlate(0xFF1E2633.toInt()) { error("wallpaper read") })
        assertEquals(0x59FFFFFF, FolderIconDrawable.defaultPlate(0xFFF0F0F0.toInt()) { error("wallpaper read") })
    }

    @Test
    fun matchingWindowOverridesAdaptiveColor() {
        val window = 0xFF303030.toInt()
        assertEquals(window, FolderIconDrawable.plateColor(true, "", window, 0x21FFFFFF))
        assertEquals(0x21FFFFFF, FolderIconDrawable.plateColor(false, "", window, 0x21FFFFFF))
    }
}
