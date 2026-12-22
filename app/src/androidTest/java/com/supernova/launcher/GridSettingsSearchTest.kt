package com.supernova.launcher

import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.settings.SettingsSearchIndex
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GridSettingsSearchTest {

    @Test
    fun gridControlsLeadToTheDialogsThatShowThem() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val model = ViewModelProvider(activity, LauncherViewModel.Factory(activity.appGraph))[
                    LauncherViewModel::class.java
                ]
                val index = SettingsSearchIndex.build(activity, model)
                fun targets(label: Int) = index.search(activity.getString(label), LauncherPrefs())
                    .filter { it.entry.itemLabel == activity.getString(label) }
                    .map { it.entry.itemTitleRes }
                    .filter { it == R.string.desktop_grid || it == R.string.drawer_grid }

                assertEquals(listOf(R.string.desktop_grid), targets(R.string.subgrid))
                assertEquals(listOf(R.string.drawer_grid), targets(R.string.grid_landscape))
                assertEquals(setOf(R.string.desktop_grid, R.string.drawer_grid), targets(R.string.grid_rows).toSet())
            }
        }
    }
}
