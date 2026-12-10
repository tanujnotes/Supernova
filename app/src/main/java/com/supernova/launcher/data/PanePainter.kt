package com.supernova.launcher.data

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.withClip
import kotlin.math.roundToInt

// Paints a pane as the Glass settings make it (PaneGlass), filling a mask:
// a white veil that thickens with frost, grain coming in with it, the tint
// over both, then a rim lit from the top left, catching a little light
// again bottom right, and a line along the top in the same light. Nothing
// behind it is blurred here. The grain is GlassPainter's.
class PanePainter internal constructor(private val painter: GlassPainter) {

    // Rim and top line edgePx wide.
    fun draw(canvas: Canvas, mask: Path, glass: PaneGlass, edgePx: Float) {
        val frost = glass.frostFraction
        val bounds = RectF().also { mask.computeBounds(it, true) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.withClip(mask) {
            paint.color = white(VEIL_CLEAR + VEIL_FROST * frost)
            drawRect(bounds, paint)
            if (frost > GRAIN_FROM) {
                paint.color = Color.BLACK
                paint.alpha = (PANE_GRAIN * frost * OPAQUE).roundToInt()
                paint.shader = BitmapShader(painter.grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                drawRect(bounds, paint)
                paint.shader = null
            }
            if (glass.tint != 0) {
                paint.color = glass.tint
                drawRect(bounds, paint)
            }
            paint.style = Paint.Style.STROKE
            // Doubled: the stroke is centred on the mask, which clips the outer half.
            paint.strokeWidth = edgePx * 2f
            paint.color = Color.BLACK
            paint.shader = topLeftLight(bounds, RIM_CLEAR - RIM_FROST * frost)
            drawPath(mask, paint)
            // The top line: what of the pane lies above itself moved down.
            clipOutPath(Path(mask).apply { offset(0f, edgePx) })
            paint.style = Paint.Style.FILL
            paint.shader = topLeftLight(bounds, TOP_LINE)
            drawRect(bounds, paint)
        }
    }

    // White at peak in the top left corner, falling off along the top and
    // the left side alike (it runs at 45 degrees, whatever the pane's shape),
    // dimmest at the other two corners, and up a little in the bottom right.
    private fun topLeftLight(bounds: RectF, peak: Float): Shader {
        val reach = (bounds.width() + bounds.height()) / 2f
        return LinearGradient(
            bounds.left, bounds.top, bounds.left + reach, bounds.top + reach,
            intArrayOf(white(peak), white(peak * LIGHT_FALL), white(peak * LIGHT_LOW), white(peak * LIGHT_BACK)),
            floatArrayOf(0f, LIGHT_FALL_STOP, LIGHT_LOW_STOP, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private companion object {
        const val OPAQUE = 255
        // White at 6% clear to 24% frosted, grain at up to 62% of the tile
        // from just past clear, a rim lit at 75% clear to 65% frosted in its
        // top left corner, and a line along the top at 33% there. The light
        // is down to 30% of that a third of the way to the bottom right
        // corner, 14% across the middle, where the other two corners are,
        // and back up to 42% in the bottom right.
        const val VEIL_CLEAR = 0.06f
        const val VEIL_FROST = 0.18f
        const val GRAIN_FROM = 0.05f
        const val PANE_GRAIN = 0.62f
        const val RIM_CLEAR = 0.75f
        const val RIM_FROST = 0.1f
        const val TOP_LINE = 0.33f
        const val LIGHT_FALL = 0.3f
        const val LIGHT_FALL_STOP = 0.33f
        const val LIGHT_LOW = 0.14f
        const val LIGHT_LOW_STOP = 0.55f
        const val LIGHT_BACK = 0.42f
    }
}
