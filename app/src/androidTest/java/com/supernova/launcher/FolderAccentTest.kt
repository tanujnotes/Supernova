package com.supernova.launcher

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.theme.AccentColor
import com.supernova.launcher.ui.theme.ColorSpec
import com.supernova.launcher.ui.theme.StyleConfig
import com.supernova.launcher.ui.theme.Styles
import com.supernova.launcher.ui.theme.SurfaceId
import com.supernova.launcher.ui.theme.SurfaceStyle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FolderAccentTest {
    @Test
    fun folderOutlineTracksCustomColorUnlessTheFolderHasItsOwnAccent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = LauncherPrefs(
            folderIconOutline = true, accentColor = AccentColor.CUSTOM, customAccentColor = Color.WHITE
        )
        assertEquals(Color.WHITE, Styles.resolve(context, prefs).of(SurfaceId.FOLDER).accent)

        val edited = prefs.copy(customAccentColor = 0xFF186BCD.toInt())
        assertEquals(edited.customAccentColor, Styles.resolve(context, edited).of(SurfaceId.FOLDER).accent)

        val folder = SurfaceStyle(accent = ColorSpec(fixed = "#123456"))
        val styled = edited.copy(styleConfig = StyleConfig().with(SurfaceId.FOLDER, folder).encode())
        val colors = Styles.resolve(context, styled)
        assertEquals(0xFF123456.toInt(), colors.of(SurfaceId.FOLDER).accent)
        assertEquals(edited.customAccentColor, colors.of(SurfaceId.DRAWER).accent)
    }
}
