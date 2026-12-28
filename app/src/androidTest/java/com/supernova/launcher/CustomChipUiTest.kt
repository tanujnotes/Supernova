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
import com.supernova.launcher.search.CustomSearchChip
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CustomChipUiTest {
    @Test
    fun savedProviderReopensWithItsNameAndUrl() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("supernovaDisposable") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val context = instrumentation.targetContext
        val store = context.appGraph.preferences
        val before = store.snapshot()
        val intent = Intent(context, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_SECTION_TITLE_RES, R.string.settings_section_search)
            .putExtra(SettingsActivity.EXTRA_HIGHLIGHT_TITLE_RES, R.string.search_chips)
        fun tap(label: Int) = requireNotNull(device.wait(Until.findObject(By.text(context.getString(label))), 5000L)) {
            context.getString(label)
        }.click()
        val field = By.clazz("android.widget.EditText")
        try {
            store.set(Pref.customSearchChips, "")
            val chip = CustomSearchChip("Library", "https://example.org/search?q=%s")
            ActivityScenario.launch<SettingsActivity>(intent).use {
                tap(R.string.search_chips)
                tap(R.string.search_chip_add)
                device.wait(Until.hasObject(field), 5000L)
                val fields = device.findObjects(field).sortedBy { it.visibleBounds.top }
                fields[0].text = chip.name
                fields[1].text = chip.template
                tap(R.string.ok)
                tap(R.string.save)
                val saved = withTimeout(5000L) { store.flow.first { it.customSearchChips.isNotEmpty() } }
                assertEquals(listOf(chip), CustomSearchChip.decode(saved.customSearchChips))
            }
            ActivityScenario.launch<SettingsActivity>(intent).use {
                tap(R.string.search_chips)
                val edit = By.desc(context.getString(R.string.search_chip_edit, chip.name))
                requireNotNull(device.wait(Until.findObject(edit), 5000L)).click()
                device.wait(Until.hasObject(field), 5000L)
                assertEquals(setOf(chip.name, chip.template), device.findObjects(field).map { it.text }.toSet())
            }
        } finally {
            store.setAll(
                listOf(PrefWrite(Pref.customSearchChips, before.customSearchChips), PrefWrite(Pref.searchChips, before.searchChips))
            )
        }
    }
}
