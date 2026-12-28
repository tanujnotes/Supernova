package com.supernova.launcher

import android.content.res.Configuration
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class HungarianTest {
    @Test
    fun hungarianResourcesResolveForHungary() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("hu-HU"))
        }
        val resources = context.createConfigurationContext(configuration).resources
        assertEquals("Nyelv", resources.getString(R.string.app_language))
        assertEquals("1 modul", resources.getQuantityString(R.plurals.widget_count, 1, 1))
        assertEquals("3 modul", resources.getQuantityString(R.plurals.widget_count, 3, 3))
    }
}
