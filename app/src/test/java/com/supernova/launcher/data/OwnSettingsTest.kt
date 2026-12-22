package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnSettingsTest {

    private val own = "com.supernova.launcher"
    private val settings = LaunchableApp(own, OwnSettings.CLASS_NAME, "Super Settings")

    @Test
    fun keepsTheNameItHadAsALauncherEntry() {
        assertEquals("com.supernova.launcher.SettingsLauncherAlias", OwnSettings.CLASS_NAME)
    }

    @Test
    fun onlyTheLaunchersOwnSettingsIsIt() {
        assertTrue(OwnSettings.isIt(own, OwnSettings.CLASS_NAME, own))
        assertFalse(OwnSettings.isIt(own, "com.supernova.launcher.LauncherActivity", own))
        assertFalse(OwnSettings.isIt("com.other.app", OwnSettings.CLASS_NAME, own))
        assertFalse(OwnSettings.isIt(null, null, own))
    }

    @Test
    fun theAppListGainsSettings() {
        val apps = listOf(LaunchableApp(own, "com.supernova.launcher.LauncherActivity", "Super Launcher"))
        assertEquals(apps + settings, OwnSettings.addedTo(apps, settings))
    }

    @Test
    fun settingsIsNotListedTwice() {
        // An older system still listing the alias as a launcher entry.
        val apps = listOf(settings.copy(label = "Listed"))
        assertEquals(apps, OwnSettings.addedTo(apps, settings))
    }

    @Test
    fun anotherProfilesCopyDoesNotCount() {
        val apps = listOf(settings.copy(userSerial = 10L))
        assertEquals(apps + settings, OwnSettings.addedTo(apps, settings))
    }
}
