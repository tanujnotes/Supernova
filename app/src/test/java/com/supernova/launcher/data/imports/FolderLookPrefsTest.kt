package com.supernova.launcher.data.imports

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.FolderPreviewStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Preference values as a real backup held them (2026-12-09).
class FolderLookPrefsTest {

    private fun scheme(plate: Long) =
        "{0:72057598316118028:72057598316118025:72057598316118023:72057598316118023:40:20}:" +
            "{0:0:288230376151711744:72057598316118023:72057598316118023:40:20}:".repeat(8) +
            "::{0:$plate:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118025:288230376151711744:72057598316118023:72057598316118023:40:20}"

    @Test
    fun aStackOnASquircleInAPaletteColour() {
        val look = FolderLookPrefs.read(
            mapOf(
                "folder_icon_config" to "SQUIRCLE:STACK:true:#ffffffff:160:true:false",
                "color_scheme_day" to scheme(72057596722282527L)
            )
        )!!
        assertEquals("STACK", look.style)
        assertEquals("SQUIRCLE", look.shape)
        assertEquals(true, look.outline)
        assertEquals(false, look.matchWindow)
        // Alpha 160, the third palette's second-darkest row's second tone.
        assertEquals(ForeignColor.Palette(palette = 2, tone = 7, alpha = 160), look.plate)
    }

    @Test
    fun aFanOnACircleInAFixedColour() {
        val look = FolderLookPrefs.read(
            mapOf(
                "folder_icon_config" to "CIRCLE:FAN:false:#ffffffff:160:false:false",
                "color_scheme_day" to scheme(4282491974L)
            )
        )!!
        assertEquals("FAN", look.style)
        assertEquals("CIRCLE", look.shape)
        assertEquals(false, look.outline)
        assertEquals(ForeignColor.Fixed(0xFF41A446.toInt()), look.plate)
    }

    @Test
    fun theDefaultLookFollowsTheIconShapeAndTheWindowColour() {
        val look = FolderLookPrefs.read(
            mapOf(
                "folder_icon_config" to "DEFAULT:GRID:true:#40302:160:true:false",
                "color_scheme_day" to scheme(4282491974L)
            )
        )!!
        assertEquals("GRID", look.style)
        assertEquals("", look.shape)
        assertEquals(true, look.matchWindow)
        // The scheme still holds an earlier pick; it isn't used.
        assertNull(look.plate)
    }

    @Test
    fun theDenseLayoutsHaveTheirOwnNames() {
        fun style(layout: String) = FolderLookPrefs.read(mapOf("folder_icon_config" to "DEFAULT:$layout"))?.style
        assertEquals("GRID_3X3", style("GRID_9"))
        assertEquals("RADIAL_DENSE", style("RADIAL_9"))
        assertNull(style("SOMETHING_NEW"))
    }

    @Test
    fun noLookWithoutThePreference() {
        assertNull(FolderLookPrefs.read(emptyMap()))
    }

    @Test
    fun anUnsetColourIsNone() {
        assertNull(FolderLookPrefs.color(288230376151711744L))
    }

    @Test
    fun thePaletteColourTakesTheStoredAlpha() {
        val look = ForeignFolderLook(
            style = "STACK", shape = "SQUIRCLE", outline = false, matchWindow = false,
            plate = ForeignColor.Palette(2, 7, 0xA0)
        )
        val prefs = look.resolved { palette, tone ->
            if (palette == 2 && tone == 7) 0xFF605A7C.toInt() else null
        }.appliedTo(LauncherPrefs())
        assertEquals(FolderPreviewStyle.STACK, prefs.folderPreviewStyle)
        assertEquals("SQUIRCLE", prefs.folderIconShape)
        assertFalse(prefs.folderIconOutline)
        assertFalse(prefs.folderMatchWindowColor)
        assertEquals("#A0605A7C", prefs.folderPlateColor)
    }

    @Test
    fun aPaletteColourThePhoneHasNoneOfKeepsThePlate() {
        val base = LauncherPrefs(folderPlateColor = "#FF112233")
        val look = ForeignFolderLook(matchWindow = false, plate = ForeignColor.Palette(0, 3, 0xFF))
        assertEquals("#FF112233", look.resolved { _, _ -> null }.appliedTo(base).folderPlateColor)
        assertEquals("#FF112233", look.appliedTo(base).folderPlateColor)
    }

    @Test
    fun whatTheBackupLeavesOutStays() {
        val base = LauncherPrefs(folderPlateColor = "#FF112233", folderIconOutline = true)
        val prefs = ForeignFolderLook(style = "LINE").appliedTo(base)
        assertEquals(FolderPreviewStyle.LINE, prefs.folderPreviewStyle)
        assertEquals("#FF112233", prefs.folderPlateColor)
        assertTrue(prefs.folderIconOutline)
    }

    @Test
    fun aDarkThemePlateComesWhenTheLightOneWasntPicked() {
        val look = FolderLookPrefs.read(
            mapOf(
                "folder_icon_config" to "CIRCLE:GRID_PLATFORM:true:#ffffffff:160:false:true",
                "color_scheme_night" to scheme(4282491974L)
            )
        )!!
        assertEquals("GRID", look.style)
        assertNull(look.plate)
        assertEquals(ForeignColor.Fixed(0xFF41A446.toInt()), look.nightPlate)
        assertEquals(true, look.prioritizeFirst)
        val prefs = look.inMode(night = false).appliedTo(LauncherPrefs())
        assertEquals("#FF41A446", prefs.folderPlateColor)
        assertTrue(prefs.folderPrioritizeFirst)
    }
}
