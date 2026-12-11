package com.supernova.launcher.data

import kotlin.test.Test
import kotlin.test.assertEquals

class GlassPrefsTest {

    @Test
    fun switchingTheFolderGlassOnBlursItAtHalf() {
        val off = LauncherPrefs(folderGlass = IconGlass.OFF, folderGlassFrost = 40, folderGlassBlur = 0)
        val on = applied(off, on = true, blurs = true)
        assertEquals(IconGlass.CLEAR, on.folderGlass)
        assertEquals(50, on.folderGlassBlur)
        assertEquals(40, on.folderGlassFrost)
    }

    @Test
    fun withoutBlurItIsFullyFrostedInstead() {
        val off = LauncherPrefs(folderGlass = IconGlass.OFF, folderGlassFrost = 40, folderGlassBlur = 0)
        val on = applied(off, on = true, blurs = false)
        assertEquals(IconGlass.CLEAR, on.folderGlass)
        assertEquals(PaneGlass.FROST_MAX, on.folderGlassFrost)
        assertEquals(0, on.folderGlassBlur)
    }

    @Test
    fun otherChangesLeaveBlurAndFrostAlone() {
        val glass = LauncherPrefs(folderGlass = IconGlass.CLEAR, folderGlassFrost = 40, folderGlassBlur = 20)
        val frost = PaneGlass.edit(GlassPrefs.folderStored(glass), frost = 60)
        val edited = LauncherPreferences.applied(glass, GlassPrefs.folderEditWrites(glass, frost, blurs = true))
        assertEquals(60, edited.folderGlassFrost)
        assertEquals(20, edited.folderGlassBlur)

        val off = applied(glass, on = false, blurs = true)
        assertEquals(IconGlass.OFF, off.folderGlass)
        assertEquals(40, off.folderGlassFrost)
        assertEquals(20, off.folderGlassBlur)
    }

    private fun applied(prefs: LauncherPrefs, on: Boolean, blurs: Boolean): LauncherPrefs {
        val stored = PaneGlass.edit(GlassPrefs.folderStored(prefs), on = on)
        return LauncherPreferences.applied(prefs, GlassPrefs.folderEditWrites(prefs, stored, blurs))
    }
}
