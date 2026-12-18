package com.supernova.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.AppOverride
import com.supernova.launcher.data.IconRenderer
import com.supernova.launcher.data.IconShape
import com.supernova.launcher.data.PaneGlass
import com.supernova.launcher.data.ReshapeLegacy
import com.supernova.launcher.data.ShortcutIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShortcutSizeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val renderer = IconRenderer(context)
    private val slot = context.resources.getDimensionPixelSize(R.dimen.search_result_icon)

    private fun disc(radius: Int, x: Int = 64, y: Int = 64, color: Int = Color.BLUE): Bitmap =
        createBitmap(128, 128).also {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
            Canvas(it).drawCircle(x.toFloat(), y.toFloat(), radius.toFloat(), paint)
        }

    // Measure after the final draw, independently of the renderer's bounds calculation.
    private fun visible(icon: Drawable, side: Int = slot, threshold: Int = 128): Rect {
        val output = createBitmap(side, side)
        icon.setBounds(0, 0, side, side)
        icon.draw(Canvas(output))
        val pixels = IntArray(side * side)
        output.getPixels(pixels, 0, side, 0, 0, side, side)
        val bounds = Rect()
        pixels.forEachIndexed { i, pixel ->
            if (Color.alpha(pixel) >= threshold) bounds.union(i % side, i / side, i % side + 1, i / side + 1)
        }
        return bounds
    }

    @Test
    fun avatarsFillTheRowRegardlessOfPaddingOrLauncherSettings() {
        val pictures = listOf(disc(64), disc(59), disc(31, 33, 88), disc(7, 102, 11))
        for (reshape in ReshapeLegacy.entries) {
            renderer.reshapeLegacy = reshape
            for (normalize in listOf(false, true)) {
                renderer.normalizeSize = normalize
                renderer.shadow = normalize
                for (picture in pictures) {
                    val listed = renderer.renderShortcut(picture.toDrawable(context.resources), IconShape.SYSTEM, null)
                    val pinned = renderer.renderShortcutItem(picture, IconShape.SYSTEM, null)
                    for (side in listOf(slot, 48, 127)) {
                        val full = Rect(0, 0, side, side)
                        assertEquals("listed $reshape $normalize $side", full, visible(listed, side))
                        assertEquals("pinned $reshape $normalize $side", full, visible(pinned, side))
                    }
                    assertEquals(normalize, renderer.shadow)
                }
            }
        }
    }

    @Test
    fun aPaddedPhotoMatchesAnUnpaddedOneInEveryShape() {
        renderer.shadow = true
        renderer.glass = PaneGlass(50, Color.WHITE)
        for (shape in IconShape.entries) {
            fun listed(radius: Int) =
                visible(renderer.renderShortcut(disc(radius).toDrawable(context.resources), shape, null))
            fun pinned(radius: Int) = visible(renderer.renderShortcutItem(disc(radius), shape, null))
            assertEquals("listed $shape", listed(64), listed(24))
            assertEquals("pinned $shape", pinned(64), pinned(24))
            assertTrue(renderer.shadow)
        }
    }

    @Test
    fun changingTheShapeOrChoosingOriginalKeepsTheStoredPhotoFitted() {
        renderer.reshapeLegacy = ReshapeLegacy.ON
        renderer.glass = PaneGlass(50, Color.WHITE)
        val icons = ShortcutIcons(
            renderer, null, IconShape.SYSTEM, { _, _ -> null }, { _, _ -> error("No replacement") }, { it }
        )
        val picture = disc(19, 26, 67)
        for (edit in listOf(AppOverride(iconShape = "CIRCLE"), AppOverride(iconVariant = "ORIGINAL"))) {
            val icon = requireNotNull(icons.draw(edit, picture.toDrawable(context.resources), picture))
            assertEquals(Rect(0, 0, slot, slot), visible(icon))
        }
    }

    @Test
    fun hardwareBackedPhotosCanBeMeasured() {
        val bitmap = disc(32).copy(Bitmap.Config.HARDWARE, false)
        val result = renderer.renderShortcut(bitmap.toDrawable(context.resources), IconShape.SYSTEM, null)
        assertEquals(Rect(0, 0, slot, slot), visible(result))
    }

    @Test
    fun adaptiveAndInsetDrawablesFillTheSameSlot() {
        val background = ColorDrawable(Color.BLUE)
        val inset = InsetDrawable(ColorDrawable(Color.BLUE), 15, 21, 24, 18)
        for (icon in listOf(AdaptiveIconDrawable(background, null), inset)) {
            val result = renderer.renderShortcut(icon, IconShape.SYSTEM, null)
            assertEquals(Rect(0, 0, slot, slot), visible(result))
        }
    }

    @Test
    fun aWideGlyphKeepsItsAspectRatioAndIgnoresFaintShadows() {
        val bitmap = createBitmap(80, 160)
        bitmap.eraseColor(0x18000000)
        Canvas(bitmap).drawRect(10f, 93f, 70f, 123f, Paint().apply { color = Color.RED })
        val icon = renderer.renderShortcut(bitmap.toDrawable(context.resources), IconShape.SYSTEM, null)
        assertEquals(Rect(0, 25, 100, 75), visible(icon, 100))
    }

    @Test
    fun translucentArtIsFittedAndAnEmptyShortcutStaysEmpty() {
        val translucent = disc(18, color = 0x600000ff)
        val icon = renderer.renderShortcut(translucent.toDrawable(context.resources), IconShape.SYSTEM, null)
        assertEquals(Rect(0, 0, slot, slot), visible(icon, threshold = 48))
        renderer.reshapeLegacy = ReshapeLegacy.ON
        for (shape in listOf(IconShape.SYSTEM, IconShape.CIRCLE)) {
            val empty = createBitmap(32, 32)
            val result = renderer.renderShortcut(empty.toDrawable(context.resources), shape, null)
            assertTrue(visible(result, threshold = 1).isEmpty)
            assertTrue(visible(renderer.renderShortcutItem(empty, shape, null), threshold = 1).isEmpty)
        }
    }
}
