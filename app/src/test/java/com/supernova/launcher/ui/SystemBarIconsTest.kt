package com.supernova.launcher.ui

import com.supernova.launcher.data.LauncherPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemBarIconsTest {
    @Test
    fun defaultStatusIconsFollowWallpaperChangesRegardlessOfTheme() {
        val prefs = LauncherPrefs()
        for (night in listOf(false, true)) {
            assertTrue(SystemBarIcons.lightStatusBar(prefs, night, null) { true })
            assertFalse(SystemBarIcons.lightStatusBar(prefs, night, null) { false })
            assertFalse(SystemBarIcons.lightStatusBar(prefs, night, null) { null })
        }
    }

    @Test
    fun automaticStatusIconsRespectBlackBandAndScrimBehindDrawer() {
        val prefs = LauncherPrefs(showScrims = true)
        assertFalse(SystemBarIcons.lightStatusBar(prefs, false, null) { true })
        assertTrue(SystemBarIcons.lightStatusBar(prefs, false, true) { false })
        assertFalse(SystemBarIcons.lightStatusBar(prefs.copy(transparentStatus = false), false, true) { true })
    }

    @Test
    fun explicitStatusChoicesOverrideTheBackground() {
        fun darkIcons(choice: StatusBarIcons, night: Boolean) =
            SystemBarIcons.lightStatusBar(LauncherPrefs(darkStatusIcons = choice), night, null) {
                error("Explicit choices should not read the wallpaper")
            }
        assertTrue(darkIcons(StatusBarIcons.LIGHT, night = true))
        assertFalse(darkIcons(StatusBarIcons.DARK, night = false))
        assertTrue(darkIcons(StatusBarIcons.AUTO, night = false))
        assertFalse(darkIcons(StatusBarIcons.AUTO, night = true))
    }

    @Test
    fun navButtonsCanFollowTheStatusBarChoice() {
        val prefs = LauncherPrefs(
            darkStatusIcons = StatusBarIcons.WALLPAPER,
            navBarButtons = NavBarButtons.STATUS_BAR
        )
        assertEquals(StatusBarIcons.WALLPAPER, SystemBarIcons.navChoice(prefs))
        assertEquals(StatusBarIcons.DARK, SystemBarIcons.navChoice(prefs.copy(navBarButtons = NavBarButtons.DARK)))
    }

    @Test
    fun navButtonsDefaultToTheTheme() {
        assertEquals(NavBarButtons.AUTO, LauncherPrefs().navBarButtons)
        assertEquals(StatusBarIcons.AUTO, SystemBarIcons.navChoice(LauncherPrefs()))
        assertEquals(NavBarButtons.AUTO, NavBarButtons.fromName("SOMETHING_ELSE"))
    }

    @Test
    fun wallpaperChoiceNeedsATransparentBar() {
        assertTrue(SystemBarIcons.lightBar(StatusBarIcons.WALLPAPER, night = true, transparent = true) { true })
        assertFalse(SystemBarIcons.lightBar(StatusBarIcons.WALLPAPER, night = false, transparent = false) { true })
        // No wallpaper colours read as no hints: light icons, whatever the
        // theme (#502).
        assertFalse(SystemBarIcons.lightBar(StatusBarIcons.WALLPAPER, night = false, transparent = true) { null })
        assertFalse(SystemBarIcons.lightBar(StatusBarIcons.AUTO, night = true, transparent = true) { true })
    }

    @Test
    fun anOpenDrawerDecidesForTheWallpaperChoice() {
        // A light drawer over a dark wallpaper: dark icons (#502).
        assertTrue(SystemBarIcons.lightBar(StatusBarIcons.WALLPAPER, false, true, surfaceDarkIcons = true) { false })
        assertFalse(SystemBarIcons.lightBar(StatusBarIcons.WALLPAPER, false, true, surfaceDarkIcons = false) { true })
        // One the wallpaper shows through leaves it to the wallpaper.
        assertNull(SystemBarIcons.surfaceDarkIcons(0x40FFFFFF))
        assertNull(SystemBarIcons.surfaceDarkIcons(null))
        // The other choices don't look under the bar.
        assertTrue(SystemBarIcons.lightBar(StatusBarIcons.AUTO, false, true, surfaceDarkIcons = false) { false })
        assertFalse(SystemBarIcons.lightBar(StatusBarIcons.DARK, false, true, surfaceDarkIcons = true) { true })
    }
}
