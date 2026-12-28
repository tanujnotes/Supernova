package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLaunchTest {
    private val rejected = SecurityException("Attempt to launch activity without category Intent.CATEGORY_LAUNCHER")

    @Test
    fun keepsAnExistingAliasOnlyForCategoryRejection() {
        val listed = listOf("Other", "Selected")
        assertEquals("Selected", retryActivity("Selected", listed, rejected))
        assertNull(retryActivity("Selected", listed, SecurityException("Permission denied")))
    }

    @Test
    fun followsAReplacedAliasButNeverAnUnlistedTarget() {
        assertEquals("Current", retryActivity("Old", listOf("Current"), rejected))
        assertNull(retryActivity("Old", emptyList(), rejected))
    }
}
