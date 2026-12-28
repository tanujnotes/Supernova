package com.supernova.launcher

import android.content.Intent
import android.view.View
import android.view.inspector.WindowInspector
import androidx.datastore.preferences.core.edit
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.supernova.launcher.data.Pref
import com.supernova.launcher.data.PrefWrite
import com.supernova.launcher.data.supernovaStore
import com.supernova.launcher.ui.DrawerStyle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class DrawerGridSaveTest {
    @Test
    fun confirmedGridSurvivesClosingSettingsWhileAnotherWriteIsPending() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.appGraph.preferences
        val initial = prefs.snapshot()
        assumeTrue(initial.drawerStyle != DrawerStyle.VERTICAL_LIST)
        val device = UiDevice.getInstance(instrumentation)
        val activity = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SettingsActivity.EXTRA_SECTION_TITLE_RES, R.string.settings_section_drawer)
                .putExtra(SettingsActivity.EXTRA_HIGHLIGHT_TITLE_RES, R.string.drawer_grid)
        )
        val ready = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            device.wait(Until.findObject(By.text(activity.getString(R.string.drawer_grid))), 5000).click()
            check(device.wait(Until.hasObject(By.res(context.packageName, "colsUp")), 5000))
            instrumentation.waitForIdleSync()
            // Keep the store occupied until the activity's view model has been cleared.
            val busy = launch(Dispatchers.IO) {
                context.supernovaStore.edit {
                    ready.complete(Unit)
                    withTimeout(10000) { release.await() }
                }
            }
            withTimeout(5000) { ready.await() }
            val delta = if (initial.drawerColumns > 1) -1 else 1
            val landDelta = if (initial.drawerColumnsLand > 1) -1 else 1
            instrumentation.runOnMainSync {
                val dialog = WindowInspector.getGlobalWindowViews().first { it.findViewById<View>(R.id.colsUp) != null }
                dialog.findViewById<View>(R.id.gridPortrait).performClick()
                dialog.findViewById<View>(if (delta < 0) R.id.colsDown else R.id.colsUp).performClick()
                dialog.findViewById<View>(R.id.gridLandscape).performClick()
                dialog.findViewById<View>(if (landDelta < 0) R.id.colsDown else R.id.colsUp).performClick()
                dialog.findViewById<View>(android.R.id.button1).performClick()
                activity.finish()
            }
            instrumentation.waitForIdleSync()
            withTimeout(5000) { while (!activity.isDestroyed) kotlinx.coroutines.delay(50) }
            release.complete(Unit)
            busy.join()
            // Queue behind all writes submitted by OK before checking the saved pair.
            context.supernovaStore.edit { }
            val saved = prefs.snapshot()
            assertEquals(initial.drawerColumns + delta, saved.drawerColumns)
            assertEquals(initial.drawerColumnsLand + landDelta, saved.drawerColumnsLand)
            assertEquals(initial.drawerRows, saved.drawerRows)
            assertEquals(initial.drawerRowsLand, saved.drawerRowsLand)
        } finally {
            release.complete(Unit)
            instrumentation.runOnMainSync { if (!activity.isDestroyed) activity.finish() }
            prefs.setAll(listOf(
                PrefWrite(Pref.drawerColumns, initial.drawerColumns),
                PrefWrite(Pref.drawerRows, initial.drawerRows),
                PrefWrite(Pref.drawerColumnsLand, initial.drawerColumnsLand),
                PrefWrite(Pref.drawerRowsLand, initial.drawerRowsLand)
            ))
        }
    }
}
