package com.supernova.launcher.ui

import com.supernova.launcher.data.IconGlass
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.PaneGlass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FolderIconDrawableTest {

    private val prefs = LauncherPrefs(iconGlass = IconGlass.CLEAR, iconGlassFrost = 40)

    @Test
    fun defaultPlateFollowsIconGlass() {
        assertEquals(PaneGlass(40, 0), FolderIconDrawable.glassFor(prefs))
        assertNull(FolderIconDrawable.glassFor(prefs.copy(iconGlass = IconGlass.OFF)))
    }

    @Test
    fun pickedPlateReplacesGlassEvenWhenTransparent() {
        for (color in listOf("#FF112233", "#80112233", "#00000000", "#59FFFFFF")) {
            assertNull(FolderIconDrawable.glassFor(prefs.copy(folderPlateColor = color)))
        }
    }

    @Test
    fun matchedWindowColorReplacesGlass() {
        assertNull(FolderIconDrawable.glassFor(prefs.copy(folderMatchWindowColor = true)))
    }

    @Test
    fun editorUsesUnsavedColorAndMatchIncludingResetToDefault() {
        assertNull(FolderIconDrawable.glassFor(prefs, match = false, picked = "#00FFFFFF"))
        assertNull(FolderIconDrawable.glassFor(prefs, match = true, picked = ""))
        val saved = prefs.copy(folderMatchWindowColor = true, folderPlateColor = "#FF112233")
        assertEquals(PaneGlass(40, 0), FolderIconDrawable.glassFor(saved, match = false, picked = ""))
    }
}
