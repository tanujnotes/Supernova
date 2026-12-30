package com.supernova.launcher

import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.SearchWindowMode
import com.supernova.launcher.ui.DrawerOpenCurve
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.settings.PreviewKind
import com.supernova.launcher.ui.settings.preview.SettingsPreviewView
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchPreviewTest {
    @Test
    fun transparentSearchShowsTheSameDimmingAsOnHome() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val model = ViewModelProvider(activity, LauncherViewModel.Factory(activity.appGraph))[
                    LauncherViewModel::class.java
                ]
                val preview = SettingsPreviewView(activity)
                fun backdrop(mode: SearchWindowMode): Int {
                    val prefs = LauncherPrefs(drawerBgOpacity = 0f, searchWindowMode = mode)
                    preview.bind(PreviewKind.SEARCH, prefs, model)
                    val bitmap = createBitmap(40, 40)
                    val background = requireNotNull(preview.background)
                    background.setBounds(0, 0, 40, 40)
                    background.draw(Canvas(bitmap))
                    return bitmap.getPixel(20, 20)
                }
                val immersive = Color.argb(DrawerOpenCurve.scrimAlpha(0f, 1f), 0f, 0f, 0f)
                assertEquals(immersive, backdrop(SearchWindowMode.IMMERSIVE))
                assertEquals(activity.getColor(R.color.searchWindowBackdrop), backdrop(SearchWindowMode.WINDOW))
            }
        }
    }
}
