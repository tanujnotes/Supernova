package com.supernova.launcher

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.supernova.launcher.data.LauncherPreferences
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.StoreKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingGateTest {
    @Test
    fun seededLayoutCountsOnlyWhenAlreadyDefaultHome() {
        assertTrue(canSkipWelcome(hasItems = true, seeded = true, homePromptShown = false, holdsHome = true))
        assertFalse(canSkipWelcome(hasItems = true, seeded = true, homePromptShown = false, holdsHome = false))
    }

    @Test
    fun homeRoleAloneDoesNotSkipFirstRun() {
        assertFalse(canSkipWelcome(hasItems = false, seeded = false, homePromptShown = false, holdsHome = true))
    }

    @Test
    fun olderInstallsStillSkipWelcome() {
        assertTrue(canSkipWelcome(hasItems = true, seeded = false, homePromptShown = false, holdsHome = false))
        assertTrue(canSkipWelcome(hasItems = false, seeded = false, homePromptShown = true, holdsHome = false))
    }

    @Test
    fun restoringSettingsCompletesSetupWithoutDependingOnLayoutItems() {
        val target = mutablePreferencesOf()
        LauncherPreferences.writeRestored(target, LauncherPrefs(gridRows = 7))
        assertEquals(7, LauncherPreferences.decode(target).gridRows)
        assertEquals(true, target[StoreKeys.onboardingDone])
        assertEquals(true, target[StoreKeys.homePromptShown])
    }
}
