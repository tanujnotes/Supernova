package com.supernova.launcher.ui

import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.PausedApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PausedIconTest {

    @Test
    fun onlyAPausedProfileMarksTheSignature() {
        val state = LauncherUiState(pausedApps = PausedApps(workProfiles = setOf(10L)))
        assertNotEquals("", PausedIcon.mark(state, item("a.b", 10L)))
        assertEquals("", PausedIcon.mark(state, item("a.b", 0L)))
        assertEquals("", PausedIcon.mark(LauncherUiState(), item("a.b", 10L)))
    }

    @Test
    fun onlyASuspendedAppMarksTheSignature() {
        val state = LauncherUiState(pausedApps = PausedApps(suspended = setOf("0/a.b")))
        assertNotEquals("", PausedIcon.mark(state, item("a.b", 0L)))
        assertEquals("", PausedIcon.mark(state, item("a.c", 0L)))
        // The same app in another profile is its own app.
        assertEquals("", PausedIcon.mark(state, item("a.b", 10L)))
        assertEquals("", PausedIcon.mark(state, item(null, 0L)))
    }

    @Test
    fun noIconStaysNone() {
        assertNull(PausedIcon.of(null, paused = true))
    }

    private fun item(packageName: String?, userSerial: Long) = LauncherItem(
        id = "1", itemType = ItemType.APP, container = ContainerType.WORKSPACE,
        packageName = packageName, userSerial = userSerial
    )
}
