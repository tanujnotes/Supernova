package com.supernova.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.IconPackDecoration
import com.supernova.launcher.data.IconRenderer
import com.supernova.launcher.data.IconShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

// An icon pack's two kinds of icon side by side (#332): its own art for an
// app it knows, and its plate under an app it doesn't. Both carry the pack's
// tile, so both must come out the same width, with Normalize icon size on
// and off. Nothing of the launcher's own is read or written.
@RunWith(AndroidJUnit4::class)
class PackPlateSizeTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun platedIconIsAsWideAsThePacksArt() {
        for (normalize in listOf(false, true)) {
            val renderer = IconRenderer(context).apply { normalizeSize = normalize }
            val art = renderer.renderPackArt(tile(Color.BLUE), IconShape.SYSTEM, null)
            val decoration = IconPackDecoration(back = tile(Color.RED), mask = null, upon = null, scale = PLATE_SCALE)
            val plated = renderer.render(tile(Color.GREEN), decoration)
            val artWidth = visibleWidth(art)
            val platedWidth = visibleWidth(plated)
            assertEquals("normalize=$normalize", artWidth.toFloat(), platedWidth.toFloat(), 2f)
            // The app's icon still sits inside the plate at the pack's scale.
            val inner = visibleWidth(plated, Color.GREEN)
            assertEquals("normalize=$normalize", platedWidth * PLATE_SCALE, inner.toFloat(), 3f)
            assertTrue("normalize=$normalize: $artWidth", artWidth > renderer.iconSizePx * TILE * 0.9f)
        }
    }

    // A square tile filling most of its picture, as a pack draws one.
    private fun tile(color: Int): Drawable {
        val bitmap = createBitmap(SIDE, SIDE)
        val inset = SIDE * (1f - TILE) / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        Canvas(bitmap).drawRoundRect(inset, inset, SIDE - inset, SIDE - inset, CORNER, CORNER, paint)
        return bitmap.toDrawable(context.resources)
    }

    // The widest run of columns holding an opaque pixel, of one colour when
    // one is given.
    private fun visibleWidth(icon: Drawable, color: Int? = null): Int {
        val bitmap: Bitmap = IconRenderer.bitmapOf(icon)!!
        val row = bitmap.height / 2
        val columns = (0 until bitmap.width).filter { x ->
            val pixel = bitmap.getPixel(x, row)
            if (color == null) Color.alpha(pixel) > OPAQUE else pixel == color
        }
        return if (columns.isEmpty()) 0 else columns.last() - columns.first() + 1
    }

    private companion object {
        const val SIDE = 192
        const val TILE = 0.9f
        const val CORNER = 40f
        const val PLATE_SCALE = 0.6f
        const val OPAQUE = 200
    }
}
