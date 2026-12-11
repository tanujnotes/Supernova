package com.supernova.launcher.onboarding

import com.supernova.launcher.data.DeviceProfile
import com.supernova.launcher.data.LauncherPreferences
import com.supernova.launcher.data.LauncherPrefs
import kotlin.test.Test
import kotlin.test.assertEquals

class DensityTest {

    @Test
    fun theDockAndDrawerHaveAsManySlotsAsTheGridHasColumns() {
        for (profile in listOf(DeviceProfile.PHONE, DeviceProfile.MEDIUM, DeviceProfile.EXPANDED)) {
            for (density in OnboardingChoices.Density.entries) {
                val prefs = LauncherPreferences.applied(LauncherPrefs(), density.writes(profile))
                assertEquals(prefs.gridCols, prefs.dockCount, "$density on $profile")
                assertEquals(prefs.gridCols, prefs.drawerColumns, "$density on $profile")
                assertEquals(density, OnboardingChoices.Density.of(prefs, profile))
            }
        }
    }

    @Test
    fun roomyOnAPhoneIsFourByFiveAtOneHundredTwentyFivePercent() {
        val writes = OnboardingChoices.Density.ROOMY.writes(DeviceProfile.PHONE)
        val prefs = LauncherPreferences.applied(LauncherPrefs(), writes)
        assertEquals(4, prefs.gridCols)
        assertEquals(5, prefs.gridRows)
        assertEquals(4, prefs.dockCount)
        assertEquals(4, prefs.drawerColumns)
        assertEquals(1.25f, prefs.iconScale, 0.001f)
        assertEquals(1.25f, prefs.dockIconScale, 0.001f)
    }

    @Test
    fun aPageThatHoldsMoreStartsWithSmallerIcons() {
        val scales = OnboardingChoices.Density.entries.map {
            LauncherPreferences.applied(LauncherPrefs(), it.writes(DeviceProfile.PHONE)).iconScale
        }
        assertEquals(listOf(1.25f, 1.2f, 1.15f), scales)
    }
}
