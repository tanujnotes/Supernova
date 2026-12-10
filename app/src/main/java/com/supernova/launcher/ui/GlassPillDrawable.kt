package com.supernova.launcher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import com.supernova.launcher.data.GlassPainter
import com.supernova.launcher.data.IconGlass
import com.supernova.launcher.data.PaneGlass

// The home search bar as a glass pill (DesktopSearchBarConfig.glass), the
// same pane an icon with a white background gets, so bar and icons match.
// The open folder's window wears glass too, as its Frost and Tint make it
// (pane), with its own corners.
// Painted once per size into a bitmap, so a frame only draws that.
class GlassPillDrawable(
    val glass: IconGlass,
    val radius: Float,
    // Each corner's radius in px, [TL, TR, BR, BL] as SurfaceShapes takes
    // them; null rounds all four by radius.
    private val radii: FloatArray? = null,
    // The rim's width in px; null scales it with the pill's height, as an
    // icon's. A folder window is far taller than a bar, and its rim was
    // five times as thick.
    private val edgePx: Float? = null,
    // A pane as the Glass settings make it (the folder window's), painted in
    // place of glass's style.
    val pane: PaneGlass? = null
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var cache: Bitmap? = null

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        val bitmap = cache?.takeIf { it.width == bounds.width() && it.height == bounds.height() }
            ?: render(bounds.width(), bounds.height()).also {
                cache?.recycle()
                cache = it
            }
        canvas.drawBitmap(bitmap, bounds.left.toFloat(), bounds.top.toFloat(), paint)
    }

    private fun render(width: Int, height: Int): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val half = minOf(width, height) / 2f
        val path = Path().apply {
            val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())
            val corners = radii
            if (corners == null) {
                val corner = radius.coerceAtMost(half)
                addRoundRect(rect, corner, corner, Path.Direction.CW)
            } else {
                val r = FloatArray(CORNERS * 2) { corners[it / 2].coerceAtMost(half) }
                addRoundRect(rect, r, Path.Direction.CW)
            }
        }
        val edge = edgePx
        if (pane != null) {
            painter.pane.draw(canvas, path, pane, edge ?: minOf(width, height) * PANE_EDGE_FRACTION)
            return bitmap
        }
        canvas.withClip(path) { painter.drawPane(this, glass, Color.WHITE, width, height) }
        if (edge == null) {
            painter.drawEdge(canvas, path, glass, width, height)
        } else {
            painter.drawEdge(canvas, path, glass, edge)
        }
        return bitmap
    }

    // The pill's outline, for the ripple and the view's clip. Uneven corners
    // take the smallest, which stays inside the pane.
    override fun getOutline(outline: Outline) {
        val corner = radii?.min() ?: radius
        outline.setRoundRect(bounds, corner.coerceAtMost(minOf(bounds.width(), bounds.height()) / 2f))
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {
        if (paint.alpha == alpha) return
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun getAlpha(): Int = paint.alpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        // Stateless apart from its grain tile, which every pill can share.
        val painter = GlassPainter()
        const val CORNERS = 4
        // A Glass-settings pane given no rim width: about an icon's.
        const val PANE_EDGE_FRACTION = 0.022f
    }
}
