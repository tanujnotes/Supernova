package com.supernova.launcher

import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageSettingsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun onlyAnAccessibleSystemScreenReplacesThePicker() {
        // PackageManager omits disabled components from the query.
        assertTrue(LanguageSettings.needsPicker(context, emptyList()))
        val hidden = ResolveInfo().apply { activityInfo = ActivityInfo() }
        val restricted = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                exported = true
                permission = "android.permission.WRITE_SECURE_SETTINGS"
            }
        }
        assertTrue(LanguageSettings.needsPicker(context, listOf(hidden, restricted)))
        val available = ResolveInfo().apply { activityInfo = ActivityInfo().apply { exported = true } }
        assertFalse(LanguageSettings.needsPicker(context, listOf(hidden, available)))
    }
}
