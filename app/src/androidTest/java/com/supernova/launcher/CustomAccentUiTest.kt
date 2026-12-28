package com.supernova.launcher

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.supernova.launcher.data.Pref
import com.supernova.launcher.data.PrefWrite
import com.supernova.launcher.ui.theme.AccentColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CustomAccentUiTest {
    @Test
    fun customAccentIsAppliedOnlyOnSave() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("supernovaDisposable") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val context = instrumentation.targetContext
        val store = context.appGraph.preferences
        val before = store.snapshot()
        val intent = Intent(context, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_SECTION_TITLE_RES, R.string.style_tab)
            .putExtra(SettingsActivity.EXTRA_HIGHLIGHT_TITLE_RES, R.string.accent_color)
        fun tap(label: Int) = requireNotNull(device.wait(Until.findObject(By.text(context.getString(label))), 5000L)) {
            context.getString(label)
        }.click()
        val field = By.clazz("android.widget.EditText")
        fun openPicker() {
            device.waitForIdle()
            tap(R.string.accent_color)
            device.waitForIdle()
            tap(R.string.custom_color_title)
            device.waitForIdle()
        }
        try {
            store.set(Pref.accentColor, AccentColor.BLUE)
            ActivityScenario.launch<SettingsActivity>(intent).use {
                openPicker()
                requireNotNull(device.wait(Until.findObject(field), 5000L)).text = "123456"
                assertEquals(AccentColor.BLUE, store.snapshot().accentColor)
                tap(R.string.save)
                val saved = withTimeout(5000L) { store.flow.first { it.accentColor == AccentColor.CUSTOM } }
                assertEquals(0xFF123456.toInt(), saved.customAccentColor)
            }
            ActivityScenario.launch<SettingsActivity>(intent).use {
                openPicker()
                assertEquals("123456", requireNotNull(device.wait(Until.findObject(field), 5000L)).text)
            }
        } finally {
            store.setAll(
                listOf(PrefWrite(Pref.customAccentColor, before.customAccentColor), PrefWrite(Pref.accentColor, before.accentColor))
            )
        }
    }
}
