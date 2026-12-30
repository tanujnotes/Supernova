package com.supernova.launcher

import android.graphics.Typeface
import android.net.Uri
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.CustomFonts
import com.supernova.launcher.ui.LabelConfig
import com.supernova.launcher.ui.LabelContext
import com.supernova.launcher.ui.LabelFont
import com.supernova.launcher.ui.LabelOverride
import com.supernova.launcher.ui.LabelStyler
import com.supernova.launcher.ui.settings.fontChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.io.File

class CustomFontsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun importsTrueType() = checkFont("ttf")

    @Test fun importsOpenType() = checkFont("otf")

    private fun checkFont(extension: String) {
        val source = File("/system/fonts").listFiles()?.firstOrNull { it.extension == extension }
        assumeNotNull(source)
        val input = File.createTempFile("label-test", ".$extension", context.cacheDir)
        val copy = File(context.filesDir, "label-fonts")
        var imported: File? = null
        try {
            requireNotNull(source).copyTo(input, overwrite = true)
            val key = CustomFonts.import(context, Uri.fromFile(input))
            imported = File(copy, key)
            assertEquals(key, CustomFonts.import(context, Uri.fromFile(input)))
            assertTrue(input.delete())
            assertTrue(key in CustomFonts.list(context))
            assertNotNull(Typeface.Builder(imported).build())
            val config = LabelConfig(desktopFont = key, drawer = LabelOverride(font = LabelFont.SERIF.name))
            val prefs = LauncherPrefs(labelFont = LabelFont.CUSTOM, labelConfig = config.encode())
            var selected = ""
            val choice = fontChoice(context, prefs, LabelContext.DESKTOP, { selected = "import" }) { selected = it }
            assertEquals(input.nameWithoutExtension, choice.labels[choice.selected])
            choice.onPick(choice.selected)
            assertEquals(key, selected)
            choice.onPick(choice.labels.lastIndex)
            assertEquals("import", selected)
            instrumentation.runOnMainSync {
                val label = TextView(context)
                LabelStyler.apply(label, prefs, true)
                assertEquals(CustomFonts.load(context, key), label.typeface)
                LabelStyler.apply(label, prefs, true, LabelContext.DOCK)
                assertEquals(CustomFonts.load(context, key), label.typeface)
                LabelStyler.apply(label, prefs, false, LabelContext.DRAWER)
                assertEquals(Typeface.SERIF, label.typeface)
                LabelStyler.apply(label, prefs.copy(labelFont = LabelFont.MONOSPACE), true)
                assertEquals(Typeface.MONOSPACE, label.typeface)
                LabelStyler.apply(label, prefs.copy(labelConfig = LabelConfig(desktopFont = "../missing").encode()), true)
                assertEquals(Typeface.SANS_SERIF, label.typeface)
            }
        } finally {
            input.delete()
            imported?.delete()
        }
    }

    @Test fun rejectsInvalidFont() {
        val input = File.createTempFile("invalid", ".ttf", context.cacheDir)
        try {
            input.writeText("invalid")
            val before = CustomFonts.list(context)
            assertTrue(runCatching { CustomFonts.import(context, Uri.fromFile(input)) }.isFailure)
            assertEquals(before, CustomFonts.list(context))
        } finally {
            input.delete()
        }
    }
}
