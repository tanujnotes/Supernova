package com.supernova.launcher

import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.supernova.launcher.data.Pref
import com.supernova.launcher.fixture.ConfigurableWidget
import com.supernova.launcher.ui.DesktopSearchBarConfig
import com.supernova.launcher.ui.SearchBarConfig
import com.supernova.launcher.ui.StatusBarIcons
import com.supernova.launcher.ui.WidgetController
import com.supernova.launcher.widget.SupernovaWidgetHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherSystemTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val workspace = By.res(context.packageName, "workspacePager")

    @Before
    fun onDisposableEmulator() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("supernovaDisposable") == "true")
    }

    @Test
    fun homeButtonReturnsFromAnotherApp() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val previous = context.packageManager.resolveActivity(home, 0)?.activityInfo?.let {
            ComponentName(it.packageName, it.name).flattenToString()
        }
        val launcher = ComponentName(context, LauncherActivity::class.java).flattenToString()
        try {
            assertTrue(shell("cmd package set-home-activity $launcher").contains("Success"))
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings")), WAIT_MS))
            device.pressHome()
            assertTrue(device.wait(Until.hasObject(workspace), WAIT_MS))
        } finally {
            if (previous != null && previous != launcher) shell("cmd package set-home-activity $previous")
        }
    }

    @Test
    fun automaticStatusIconsFollowWallpaperChanges() = runBlocking {
        val store = context.appGraph.preferences
        val before = store.snapshot()
        val wallpaper = WallpaperManager.getInstance(context)
        val image = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        try {
            store.set(Pref.darkStatusIcons, StatusBarIcons.WALLPAPER)
            store.set(Pref.showScrims, false)
            store.set(Pref.transparentStatus, true)
            store.set(Pref.hideStatusBar, false)
            context.startActivity(Intent(context, LauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue(device.wait(Until.hasObject(workspace), WAIT_MS))
            for (color in listOf(Color.WHITE, Color.BLACK)) {
                image.eraseColor(color)
                wallpaper.setBitmap(image, null, false, WallpaperManager.FLAG_SYSTEM)
                withTimeout(WAIT_MS) {
                    var darkIcons: Boolean? = null
                    while (darkIcons != (color == Color.WHITE)) {
                        delay(100)
                        val launcher = resumedLauncher()
                        instrumentation.runOnMainSync {
                            val window = launcher.window
                            darkIcons = WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars
                        }
                    }
                }
            }
        } finally {
            image.recycle()
            store.set(Pref.showScrims, before.showScrims)
            store.set(Pref.hideStatusBar, before.hideStatusBar)
            store.set(Pref.transparentStatus, before.transparentStatus)
            store.set(Pref.darkStatusIcons, before.darkStatusIcons)
        }
    }

    @Test
    fun widgetConfigurationResultSurvivesLauncherRecreation() = runBlocking {
        val store = context.appGraph.preferences
        val before = store.snapshot()
        val host = SupernovaWidgetHost(context, SupernovaWidgetHost.HOST_ID)
        val originalIds = host.appWidgetIds.toSet()
        val manager = AppWidgetManager.getInstance(context)
        val provider = ComponentName(instrumentation.context.packageName, ConfigurableWidget::class.java.name)
        val info = manager.installedProviders.single { it.provider == provider }
        val finish = By.text("Finish widget configuration")
        shell("appwidget grantbind --package ${context.packageName} --user 0")
        try {
            val bar = DesktopSearchBarConfig(placement = "TOP")
            store.set(Pref.searchBarConfig, SearchBarConfig(bar).encode())
            context.startActivity(Intent(context, LauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue(device.wait(Until.hasObject(workspace), WAIT_MS))
            val original = resumedLauncher()
            instrumentation.runOnMainSync { original.widgets.bind(info, WidgetController.Target.SearchBar) }
            val done = checkNotNull(device.wait(Until.findObject(finish), WAIT_MS)) { "widget setup did not open" }
            instrumentation.runOnMainSync { original.recreate() }
            done.click()
            assertTrue(device.wait(Until.hasObject(workspace), WAIT_MS))
            val replacement = resumedLauncher()
            assertNotSame(original, replacement)
            withTimeout(WAIT_MS) {
                while (store.snapshot().searchBarWidgetProvider != provider.flattenToString()) delay(50)
            }
            val saved = store.snapshot().searchBarWidgetId
            assertTrue(saved !in originalIds && manager.getAppWidgetInfo(saved)?.provider == provider)
            withTimeout(WAIT_MS) {
                while (manager.getAppWidgetOptions(saved).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) !in 1..56) {
                    delay(50)
                }
            }
        } finally {
            store.set(Pref.searchBarConfig, before.searchBarConfig)
            store.setSearchBarWidget(before.searchBarWidgetId, before.searchBarWidgetProvider)
            host.appWidgetIds.filterNot(originalIds::contains).forEach(host::deleteAppWidgetId)
            shell("appwidget revokebind --package ${context.packageName} --user 0")
        }
    }

    private fun resumedLauncher(): LauncherActivity {
        var activity: LauncherActivity? = null
        instrumentation.runOnMainSync {
            activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<LauncherActivity>().singleOrNull()
        }
        return checkNotNull(activity) { "Launcher is not resumed" }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
