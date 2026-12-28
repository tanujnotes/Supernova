package com.supernova.launcher

import android.graphics.Rect
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.core.view.descendants
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.android.material.tabs.TabLayout
import com.supernova.launcher.data.Pref
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.settings.SettingsAdapter
import com.supernova.launcher.ui.settings.SettingsSearchIndex
import com.supernova.launcher.ui.settings.StylePickerSheet
import com.supernova.launcher.ui.theme.SurfaceId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsTabsTest {
    @Test
    fun homeLabelOpacityAndResetLeaveTheBackgroundAlone() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("supernovaDisposable") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val store = context.appGraph.preferences
        val before = store.snapshot()
        try {
            store.set(Pref.labelColor, "#FF123456")
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                lateinit var model: LauncherViewModel
                scenario.onActivity { activity ->
                    model = ViewModelProvider(activity, LauncherViewModel.Factory(activity.appGraph))[
                        LauncherViewModel::class.java
                    ]
                }
                // The sheet reads the color once, when it opens.
                withTimeout(5000L) { model.state.first { it.loaded && it.prefs.labelColor == "#FF123456" } }
                lateinit var sheet: android.app.Dialog
                scenario.onActivity { sheet = StylePickerSheet.show(it, model, SurfaceId.HOME) }
                instrumentation.waitForIdleSync()
                // Use this sheet's controls, even if the sheet is still sliding into view.
                fun tap(id: Int) {
                    val control = checkNotNull(sheet.findViewById<View>(id))
                    assertTrue(control.isShown)
                    assertTrue(control.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null))
                }
                try {
                    scenario.onActivity {
                        tap(R.id.slotText)
                        tap(R.id.opacityDown)
                    }
                    val changed = withTimeout(5000L) { store.flow.first { it.labelColor != "#FF123456" } }
                    assertEquals("#FC123456", changed.labelColor)
                    scenario.onActivity {
                        tap(R.id.slotSurface)
                        tap(R.id.slotText)
                        val percent = context.getString(R.string.opacity_percent, 99)
                        assertEquals(percent, sheet.findViewById<TextView>(R.id.opacityValue)?.text.toString())
                        tap(R.id.styleDefault)
                    }
                    val reset = withTimeout(5000L) { store.flow.first { it.labelColor.isEmpty() } }
                    assertEquals(before.styleConfig, reset.styleConfig)
                } finally {
                    scenario.onActivity { sheet.dismiss() }
                }
            }
        } finally {
            store.set(Pref.labelColor, before.labelColor)
        }
    }

    @Test
    fun homeLabelColorLivesInTheHomeStyleEditor() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val context = instrumentation.targetContext
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val model = ViewModelProvider(activity, LauncherViewModel.Factory(activity.appGraph))[
                    LauncherViewModel::class.java
                ]
                val query = activity.getString(R.string.style_home_label_color)
                val hit = SettingsSearchIndex.build(activity, model).search(query, model.state.value.prefs)
                    .single { it.entry.sectionTitleRes == R.string.style_tab && it.entry.itemLabel == query }
                assertEquals(R.string.settings_section_home, hit.entry.itemTitleRes)
                requireNotNull(activity.findViewById<TabLayout>(R.id.settingsTabs).getTabAt(1)).select()
                val list = activity.findViewById<RecyclerView>(R.id.settingsRecycler)
                val rows = list.adapter as SettingsAdapter
                assertEquals(-1, rows.positionOf(R.string.style_home_label_color))
                list.scrollToPosition(rows.positionOf(hit.entry.itemTitleRes))
            }
            val home = By.text(context.getString(R.string.settings_section_home))
            requireNotNull(device.wait(Until.findObject(home), 5000L)).click()
            val label = By.res(context.packageName, "slotText").text(context.getString(R.string.label_color))
            requireNotNull(device.wait(Until.findObject(label), 5000L)).click()
            assertTrue(device.wait(Until.hasObject(label.checked(true)), 5000L))
            assertTrue(device.hasObject(By.res(context.packageName, "opacitySeek")))
            assertFalse(device.hasObject(By.res(context.packageName, "contrastSeek")))
            device.pressBack()
        }
    }

    @Test
    fun tabLabelsFitAboveTheIndicator() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val tabs = activity.findViewById<TabLayout>(R.id.settingsTabs)
                val labels = tabs.descendants.filterIsInstance<TextView>().filter { it.isShown }.toList()
                assertEquals(2, labels.size)
                for (label in labels) {
                    val available = label.height - label.compoundPaddingTop - label.compoundPaddingBottom
                    assertTrue("Clipped tab: ${label.text}", label.layout.height <= available)
                }
            }
        }
    }

    @Test
    fun scrollingHidesOnlyTheTabsAndScrollingBackRevealsThem() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val list = By.res(instrumentation.targetContext.packageName, "settingsRecycler")
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            for (tab in 0..1) {
                scenario.onActivity { activity ->
                    val tabs = activity.findViewById<TabLayout>(R.id.settingsTabs)
                    requireNotNull(tabs.getTabAt(tab)).select()
                }
                val bounds = requireNotNull(device.wait(Until.findObject(list), 5000L)).visibleBounds
                val x = bounds.centerX()
                val top = bounds.top + bounds.height() / 4
                val bottom = bounds.bottom - bounds.height() / 4
                assertTrue(device.swipe(x, bottom, x, top, 35))
                device.waitForIdle()
                scenario.onActivity { activity ->
                    val tabs = activity.findViewById<View>(R.id.settingsTabs)
                    val search = activity.findViewById<View>(R.id.rootSearch)
                    val viewport = Rect()
                    assertTrue(activity.findViewById<View>(R.id.settingsCoordinator).getGlobalVisibleRect(viewport))
                    val visible = Rect()
                    assertFalse(tabs.getGlobalVisibleRect(visible))
                    assertTrue(search.getGlobalVisibleRect(visible))
                    assertEquals(search.height, visible.height())
                    assertEquals(viewport.top, visible.top)
                }
                assertTrue(device.swipe(x, top, x, bottom, 35))
                device.waitForIdle()
                scenario.onActivity { activity ->
                    assertTrue(activity.findViewById<View>(R.id.settingsTabs).getGlobalVisibleRect(Rect()))
                }
            }
        }
    }

    @Test
    fun swipingAcrossRowsSwitchesTabsInBothDirections() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val context = instrumentation.targetContext
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            val list = device.wait(Until.findObject(By.res(context.packageName, "settingsRecycler")), 5000L)
            val bounds: Rect = requireNotNull(list).visibleBounds
            val start = bounds.left + bounds.width() / 5
            val end = bounds.right - bounds.width() / 5
            val y = bounds.centerY()
            assertTrue(device.swipe(end, y, start, y, 30))
            assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.color_palette))), 5000L))
            scenario.onActivity { activity ->
                assertEquals(1, activity.findViewById<TabLayout>(R.id.settingsTabs).selectedTabPosition)
            }
            assertTrue(device.swipe(start, y, end, y, 30))
            assertTrue(device.wait(Until.hasObject(By.text(context.getString(R.string.default_launcher))), 5000L))
            scenario.onActivity { activity ->
                assertEquals(0, activity.findViewById<TabLayout>(R.id.settingsTabs).selectedTabPosition)
            }
        }
    }

    @Test
    fun stylesOpensFromTheHeaderAndSurvivesRecreation() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val tabs = activity.findViewById<TabLayout>(R.id.settingsTabs)
                val rows = activity.findViewById<RecyclerView>(R.id.settingsRecycler).adapter as SettingsAdapter
                assertTrue(tabs.bottom <= activity.findViewById<View>(R.id.rootSearch).top)
                assertTrue(rows.positionOf(R.string.settings_section_icons) >= 0)
                assertEquals(-1, rows.positionOf(R.string.style_tab))
                requireNotNull(tabs.getTabAt(1)).select()
                assertTrue(rows.positionOf(R.string.color_palette) >= 0)
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val tabs = activity.findViewById<TabLayout>(R.id.settingsTabs)
                val rows = activity.findViewById<RecyclerView>(R.id.settingsRecycler).adapter as SettingsAdapter
                assertEquals(1, tabs.selectedTabPosition)
                assertTrue(rows.positionOf(R.string.color_palette) >= 0)
                requireNotNull(tabs.getTabAt(0)).select()
                assertTrue(rows.positionOf(R.string.default_launcher) >= 0)
            }
        }
    }
}
