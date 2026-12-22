package com.supernova.launcher

import android.graphics.Rect
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.android.material.tabs.TabLayout
import com.supernova.launcher.ui.settings.SettingsAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsTabsTest {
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
                assertTrue(tabs.bottom <= activity.findViewById<android.view.View>(R.id.rootSearch).top)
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
