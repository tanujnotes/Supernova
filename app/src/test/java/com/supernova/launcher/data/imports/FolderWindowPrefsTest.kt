package com.supernova.launcher.data.imports

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.FolderMode
import com.supernova.launcher.ui.FolderScroll
import com.supernova.launcher.ui.theme.ColorSpec
import com.supernova.launcher.ui.theme.PaletteRole
import com.supernova.launcher.ui.theme.StyleConfig
import com.supernova.launcher.ui.theme.SurfaceId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The open folder's window from a backup's preferences (#597).
class FolderWindowPrefsTest {

    private val untouched = "{0:72057598316118028:288230376151711744:72057598316118023:72057598316118023:40:20}"

    // The day scheme a fresh install has, with the folder window's slot (the
    // fifth) in its place.
    private fun scheme(window: String = untouched) =
        "{0:72057598316118028:72057598316118025:72057598316118023:72057598316118023:40:20}:" +
            "{0:0:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118028:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118021:288230376151711744:288230376151711744:288230376151711744:40:20}:" +
            "$window:" +
            "{0:72057598316118030:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118018:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118028:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{1:72057598316118028:288230376151711744:72057598316118023:72057598316118023:40:20}::"

    private fun slot(background: Long) =
        "{0:$background:288230376151711744:72057598316118023:72057598316118023:40:20}"

    private fun styleOf(prefs: LauncherPrefs) = StyleConfig.decode(prefs.styleConfig).styleFor(SurfaceId.FOLDER)

    @Test
    fun aSquareWindowInAPaletteColour() {
        // Alpha 0xA0 of the accent palette's fourth tone.
        val window = FolderWindowPrefs.read(
            mapOf(
                "folder_window_config" to "WINDOW:255:#ffffffff:0:true:true:3:4:HORIZONTAL:false:false:false",
                "color_scheme_day" to scheme(slot(72057596722282499L))
            )
        )!!
        assertEquals(ForeignColor.Palette(palette = 0, tone = 3, alpha = 0xA0), window.color)
        assertEquals(0, window.cornerDp)
        assertEquals(false, window.immersive)
        assertEquals(false, window.vertical)
        assertEquals(false, window.shadow)

        val prefs = window.appliedTo(LauncherPrefs())
        val style = styleOf(prefs)
        assertEquals(ColorSpec(role = PaletteRole.PRIMARY, tone = 80), style.surface)
        assertEquals(0.62f, style.alpha!!, 0.001f)
        assertEquals(listOf(0f, 0f, 0f, 0f), style.cornerRadii)
        assertEquals(FolderMode.WINDOW, prefs.folderMode)
        assertEquals(FolderScroll.HORIZONTAL, prefs.folderScroll)
        assertFalse(prefs.folderShadow)
    }

    @Test
    fun aFullScreenFolderInAFixedColour() {
        val window = FolderWindowPrefs.read(
            mapOf(
                "folder_window_config" to "IMMERSIVE:255:#ffffffff:40:true:false:3:5:VERTICAL:true:false:false",
                "color_scheme_day" to scheme(slot(0xCC203040L))
            )
        )!!
        val prefs = window.appliedTo(LauncherPrefs())
        val style = styleOf(prefs)
        assertEquals(ColorSpec(fixed = "#FF203040"), style.surface)
        assertEquals(0.8f, style.alpha!!, 0.001f)
        // Super Launcher's corners go to 32dp.
        assertEquals(listOf(32f, 32f, 32f, 32f), style.cornerRadii)
        assertEquals(FolderMode.IMMERSIVE, prefs.folderMode)
        assertEquals(FolderScroll.VERTICAL, prefs.folderScroll)
        assertFalse(prefs.folderShowName)
        assertTrue(prefs.folderShadow)
    }

    @Test
    fun theSchemesOwnWindowColourIsNoPick() {
        val window = FolderWindowPrefs.read(
            mapOf(
                "folder_window_config" to "WINDOW:255:#ffffffff:8",
                "color_scheme_day" to scheme()
            )
        )!!
        assertNull(window.color)
        val style = styleOf(window.appliedTo(LauncherPrefs()))
        assertTrue(style.surface.isDefault)
        assertNull(style.alpha)
        assertEquals(listOf(8f, 8f, 8f, 8f), style.cornerRadii)
    }

    @Test
    fun aColourWithoutTheRestStillComes() {
        val window = FolderWindowPrefs.read(mapOf("color_scheme_day" to scheme(slot(0xFF102030L))))!!
        assertEquals(ForeignColor.Fixed(0xFF102030.toInt()), window.color)
        val prefs = window.appliedTo(LauncherPrefs(folderMode = FolderMode.IMMERSIVE))
        assertEquals(ColorSpec(fixed = "#FF102030"), styleOf(prefs).surface)
        assertNull(styleOf(prefs).alpha)
        assertEquals(FolderMode.IMMERSIVE, prefs.folderMode)
    }

    @Test
    fun nothingWithoutEitherPreference() {
        assertNull(FolderWindowPrefs.read(mapOf("color_scheme_day" to scheme())))
        assertNull(FolderWindowPrefs.read(emptyMap()))
    }

    @Test
    fun theThirdPaletteBecomesTheColourItIsHere() {
        val window = ForeignFolderWindow(color = ForeignColor.Palette(2, 7, 0xFF))
        val resolved = window.resolved { palette, tone -> if (palette == 2 && tone == 7) 0xFF605A7C.toInt() else null }
        assertEquals(ForeignColor.Fixed(0xFF605A7C.toInt()), resolved.color)
        // The accent and neutral palettes stay palette colours.
        val accent = ForeignFolderWindow(color = ForeignColor.Palette(1, 0, 0xFF))
        assertEquals(accent, accent.resolved { _, _ -> 0 })
        // A palette colour the phone has none of keeps the window's colour.
        val prefs = window.resolved { _, _ -> null }.appliedTo(LauncherPrefs())
        assertTrue(styleOf(prefs).surface.isDefault)
    }

    @Test
    fun theWindowKeepsItsOtherStyleAndTheRestOfTheStyleStays() {
        val base = StyleConfig().with(
            SurfaceId.FOLDER,
            com.supernova.launcher.ui.theme.SurfaceStyle(minContrast = 30)
        ).with(SurfaceId.DOCK, com.supernova.launcher.ui.theme.SurfaceStyle(alpha = 0.5f))
        val prefs = ForeignFolderWindow(cornerDp = 12).appliedTo(LauncherPrefs(styleConfig = base.encode()))
        val config = StyleConfig.decode(prefs.styleConfig)
        assertEquals(30, config.styleFor(SurfaceId.FOLDER).minContrast)
        assertEquals(listOf(12f, 12f, 12f, 12f), config.styleFor(SurfaceId.FOLDER).cornerRadii)
        assertEquals(0.5f, config.styleFor(SurfaceId.DOCK).alpha)
    }

    // As a real backup held them (A32, 2026-12-12): the phone in its dark
    // theme, the window given the accent palette's fourth tone, the corners
    // 21dp and the shadow off.
    private val realNight =
        "{0:72057598316118038:72057598316118016:72057598316118021:72057598316118021:40:20}:" +
            "{0:0:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118038:288230376151711744:72057598316118021:72057598316118021:40:20}:" +
            "{0:72057598316118024:288230376151711744:72057598316118020:72057598316118020:40:20}:" +
            "{0:72057598316118019:288230376151711744:72057598316118021:72057598316118021:40:20}:" +
            "{0:72057598316118025:288230376151711744:72057598316118020:72057598316118020:40:20}:" +
            "{0:72057598316118025:288230376151711744:72057598316118020:72057598316118020:40:20}:" +
            "{0:72057598316118038:288230376151711744:72057598316118020:72057598316118020:40:20}:" +
            "{0:72057598316118025:288230376151711744:72057598316118020:72057598316118020:40:20}:" +
            "::{0:72057598316118028:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118025:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057596168634390:72057598316118016:72057598316118020:72057598316118020:40:20}:" +
            "{0:72057598316118037:72057598316118016:72057598316118020:72057598316118020:40:20}"
    private val realDay =
        "{0:72057598316118028:72057598316118025:72057598316118023:72057598316118023:40:20}:" +
            "{0:0:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118028:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118021:288230376151711744:288230376151711744:288230376151711744:40:20}:" +
            "{0:72057598316118028:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118030:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118018:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118028:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{1:72057598316118028:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "::{0:4282491974:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057598316118025:288230376151711744:72057598316118023:72057598316118023:40:20}:" +
            "{0:72057596168634390:72057598316118016:72057598316118020:72057598316118020:40:20}:" +
            "{0:72057598316118037:72057598316118016:72057598316118020:72057598316118020:40:20}"

    @Test
    fun aRealBackupsWindow() {
        val layout = BackupLayouts.layout(
            BackupContents(
                tables = mapOf("favorites" to emptyList()),
                prefs = mapOf(
                    "folder_window_config" to "WINDOW:255:#ffffffff:21:true:true:3:4:HORIZONTAL:false:false:true",
                    "color_scheme_day" to realDay,
                    "color_scheme_night" to realNight
                )
            )
        )!!
        val window = layout.folderWindow!!
        // The light theme's window was left as it came.
        assertNull(window.color)
        assertEquals(ForeignColor.Palette(palette = 0, tone = 3, alpha = 0xFF), window.nightColor)
        // Its columns read 4 while the folder sizes its own grid.
        assertNull(layout.grid.folderCols)

        val prefs = window.inMode(night = false).appliedTo(LauncherPrefs())
        val style = styleOf(prefs)
        assertEquals(ColorSpec(role = PaletteRole.PRIMARY, tone = 80), style.surface)
        assertNull(style.alpha)
        assertEquals(listOf(21f, 21f, 21f, 21f), style.cornerRadii)
        assertFalse(prefs.folderShadow)
        assertTrue(prefs.folderShowName)
    }

    @Test
    fun theThemeThePhoneIsInPicksTheColour() {
        val window = ForeignFolderWindow(color = ForeignColor.Fixed(1), nightColor = ForeignColor.Fixed(2))
        assertEquals(ForeignColor.Fixed(2), window.inMode(night = true).color)
        assertEquals(ForeignColor.Fixed(1), window.inMode(night = false).color)
        assertNull(window.inMode(night = true).nightColor)
    }

    @Test
    fun theNightSchemesOwnWindowColourIsNoPick() {
        val untouchedNight = realNight.replace(
            "{0:72057598316118019:288230376151711744:72057598316118021",
            "{0:72057598316118038:288230376151711744:72057598316118021"
        )
        assertNull(FolderWindowPrefs.read(mapOf("color_scheme_night" to untouchedNight)))
    }
}
