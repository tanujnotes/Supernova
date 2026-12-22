package com.supernova.launcher

import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.tabs.TabLayout
import com.supernova.launcher.ui.settings.SettingsAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsTabsTest {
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
