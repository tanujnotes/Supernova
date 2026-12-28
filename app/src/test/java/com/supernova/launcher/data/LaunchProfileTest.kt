package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LaunchProfileTest {
    @Test
    fun resolvesCloneBySerialInsteadOfUserIdOrListOrder() {
        val profiles = mapOf(0 to 0L, 999 to 42L, 10 to 999L)
        assertEquals(999, matchingProfile(42, profiles.keys.toList(), profiles::getValue))
        assertNull(matchingProfile(42, listOf(0, 10), profiles::getValue))
    }

    @Test
    fun neverGuessesAnUnknownOrAmbiguousProfile() {
        assertNull(matchingProfile(-1, listOf(95)) { -1L })
        assertNull(matchingProfile(17, listOf(0, 95)) { 17L })
    }
}
