package com.supernova.launcher.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale

// Shortcut publishers leave different amounts of clear space around the same
// size avatar. Centre the visible bounds and fit their longer side to the slot.
internal object ShortcutArtwork {
    fun fit(source: Drawable, size: Int): Bitmap {
        val bitmap = IconRenderer.bitmapOf(source) ?: source.toBitmap(size, size)
        val picture = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val width = picture.width
        val height = picture.height
        val pixels = IntArray(width * height)
        picture.getPixels(pixels, 0, width, 0, 0, width, height)
        val box = bounds(pixels, width) ?: return createBitmap(size, size)
        return crop(picture, box, size)
    }

    private fun crop(picture: Bitmap, box: IntArray, size: Int): Bitmap {
        val left = box[BakedBacking.LEFT]
        val top = box[BakedBacking.TOP]
        val width = box[BakedBacking.RIGHT] - left + 1
        val height = box[BakedBacking.BOTTOM] - top + 1
        val full = width == picture.width && height == picture.height
        // Crop before filtering. Sampling the clear border while enlarging
        // a small avatar can leave its first row or column half transparent.
        val art = if (full) picture else Bitmap.createBitmap(picture, left, top, width, height)
        return when {
            width != height -> centred(art, size)
            width == size -> art
            else -> art.scale(size, size)
        }
    }

    private fun centred(art: Bitmap, size: Int): Bitmap {
        val scale = size.toFloat() / maxOf(art.width, art.height)
        val x = (size - art.width * scale) / 2f
        val y = (size - art.height * scale) / 2f
        val target = RectF(x, y, size - x, size - y)
        return createBitmap(size, size).also {
            Canvas(it).drawBitmap(art, null, target, Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    // Ignore faint shadows. For wholly translucent art use half its peak
    // opacity, keeping an intentionally empty icon empty.
    private fun bounds(pixels: IntArray, width: Int): IntArray? =
        BakedBacking.contentBounds(pixels, width) ?: run {
            val peak = pixels.maxOfOrNull(Pixels::alpha) ?: 0
            if (peak == 0) null else BakedBacking.contentBounds(pixels, width, (peak + 1) / 2)
        }
}
