package com.supernova.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.GlassPainter
import com.supernova.launcher.data.PaneGlass
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassTileTest {
    private val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources

    // The adaptive viewport is the central 1000 pixels of the 1500 pixel layer.
    private fun render(size: Int, mask: Path, inset: Float, radius: Float): Bitmap {
        val tile = createBitmap(1500, 1500)
        val edge = 250f + inset
        val paint = Paint().apply { color = Color.WHITE }
        Canvas(tile).apply {
            drawRect(edge, edge, 1500 - edge, 1500 - edge, paint)
            paint.color = Color.BLUE
            drawCircle(750f, 750f, radius, paint)
        }
        val source = AdaptiveIconDrawable(ColorDrawable(Color.BLACK), tile.toDrawable(resources))
        val output = createBitmap(size, size)
        GlassPainter().drawIcon(Canvas(output), source, mask, PaneGlass(0, Color.RED), 0.25f)
        return output
    }

    @Test
    fun circularMaskDoesNotCountClippedCornersAgainstTheBacking() {
        val mask = Path().apply { addCircle(64f, 64f, 64f, Path.Direction.CW) }
        val icon = render(128, mask, 0f, 325f)
        assertEquals(Color.RED, icon.getPixel(12, 64))
        assertEquals(Color.BLUE, icon.getPixel(64, 64))
        assertEquals(Color.TRANSPARENT, icon.getPixel(2, 2))
    }

    @Test
    fun insetTileKeepsGlassWhenEnlarged() {
        for (size in listOf(64, 128)) {
            val mask = Path().apply { addRect(0f, 0f, size.toFloat(), size.toFloat(), Path.Direction.CW) }
            val icon = render(size, mask, 67f, 220f)
            assertEquals(Color.RED, icon.getPixel(size / 8, size / 2))
            assertEquals(Color.BLUE, icon.getPixel(size / 2, size / 2))
        }
    }
}
