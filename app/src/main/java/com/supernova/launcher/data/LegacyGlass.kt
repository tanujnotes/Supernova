package com.supernova.launcher.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import kotlin.math.roundToInt

// Glass for a legacy icon, which is one picture: a tile of its own (Paseo's
// blue square, FAST's white disc) is enlarged to fill the shape and cleared
// like an adaptive icon's background; a tile that is a picture all over (a
// map with a face on it) fills the shape whole; an object or a logo standing
// free (a SIM card with a gear beside it, a cloud over a page) sits whole on
// a white pane.
internal class LegacyGlass(private val painter: GlassPainter) {

    // The icon enlarged across the mask, and whether it has a backing to
    // clear; without one the picture stays as it is.
    private class Tile(val art: Bitmap, val backed: Boolean)

    // A legacy icon is one picture: its tile is cleared from that, with the
    // outline unmixed; one without a tile sits whole on a white pane.
    fun draw(canvas: Canvas, icon: Drawable, mask: Path, glass: PaneGlass) {
        val size = canvas.width
        val tile = tiled(icon, mask, size)
        if (tile == null) {
            canvas.withClip(mask) { painter.drawPane(this, glass, size, size) }
            drawFreeStanding(canvas, icon, size)
            return
        }
        val pixels = IntArray(size * size)
        tile.art.getPixels(pixels, 0, size, 0, 0, size, size)
        tile.art.recycle()
        val original = pixels.copyOf()
        val cleared = if (tile.backed) BakedBacking.clear(pixels, size) else null
        // A flood that followed a steep gradient into soft-edged art (Equate's
        // bevelled letters) leaves an empty pane or scraps of the art, depending
        // on the shape: the picture stays whole instead.
        val whole = cleared == null ||
            BakedBacking.clearedAway(original, pixels) || BakedBacking.ranFar(original, cleared)
        canvas.withClip(mask) {
            painter.drawPane(this, glass, size, size)
            drawPixels(this, if (whole) original else pixels, size)
        }
    }

    // A legacy icon that is one solid body, enlarged so it reaches just past
    // the mask: one whose backing spans it (Paseo's blue tile, FAST's white
    // disc), or a square tile that is a picture all over. Null for an object
    // or a logo: a body with gaps in it is no tile even when one of its
    // colours spans it, and clearing that colour took half the logo.
    private fun tiled(icon: Drawable, mask: Path, outputSize: Int): Tile? {
        val size = BakedBacking.SAMPLE_SIZE
        val pixels = picture(icon, size)
        val content = BakedBacking.contentBounds(pixels, size)?.takeIf { PictureFrame.solid(pixels, size) }
        val square = PictureFrame.tile(pixels, size) != null
        val backed = content != null && BakedBacking.clear(pixels, size)
            ?.let { BakedBacking.spans(it, content, (size * BakedBacking.TILE_SLACK).roundToInt()) } == true
        return content?.takeIf { backed || square }?.let { box ->
            val art = createBitmap(outputSize, outputSize)
            Canvas(art).withClip(mask) { drawFitted(this, icon, outputSize, box, TILE_FILL) }
            Tile(art, backed)
        }
    }

    // An object standing free, centred on its pane at a logo's size.
    private fun drawFreeStanding(canvas: Canvas, icon: Drawable, size: Int) {
        val sample = BakedBacking.SAMPLE_SIZE
        val content = BakedBacking.contentBounds(picture(icon, sample), sample) ?: return
        drawFitted(canvas, icon, size, content, FREE_FILL)
    }

    // Draws the icon so its content box spans fill of the size, centred.
    private fun drawFitted(canvas: Canvas, icon: Drawable, size: Int, content: IntArray, fill: Float) {
        val left = content[BakedBacking.LEFT]
        val top = content[BakedBacking.TOP]
        val right = content[BakedBacking.RIGHT]
        val bottom = content[BakedBacking.BOTTOM]
        val extent = maxOf(right - left + 1, bottom - top + 1)
        val scale = BakedBacking.SAMPLE_SIZE * fill / extent
        val centreX = (left + right + 1) / 2f
        val centreY = (top + bottom + 1) / 2f
        val fit = size * fill / extent
        canvas.withTranslation(size / 2f - centreX * fit, size / 2f - centreY * fit) {
            scale(scale, scale)
            icon.setBounds(0, 0, size, size)
            icon.draw(this)
        }
    }

    // The icon drawn at the size, read back.
    private fun picture(icon: Drawable, size: Int): IntArray {
        val bitmap = createBitmap(size, size)
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(bitmap))
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        bitmap.recycle()
        return pixels
    }

    private companion object {
        // A tile is enlarged to reach just past the mask; an object standing
        // free fills about what an adaptive icon's logo does.
        const val TILE_FILL = 1.06f
        const val FREE_FILL = 0.62f
    }
}
