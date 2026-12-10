package com.supernova.launcher.data

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import kotlin.math.roundToInt

// Paints IconGlass panes: IconRenderer's icons, and the home search bar's
// pill (GlassPillDrawable). A pane fills width x height from the origin.
class GlassPainter {

    private val legacy = LegacyGlass(this)

    // Panes as the Glass settings make them (PaneGlass).
    val pane = PanePainter(this)

    // The platform's own mask at the render size, for the System shape.
    fun systemMask(icon: AdaptiveIconDrawable, size: Int): Path {
        icon.setBounds(0, 0, size, size)
        return Path(icon.iconMask)
    }

    // The icon on glass, over a pane in its backing's colour, then the rim.
    // An adaptive icon's layers reach bleedFraction of the size past each
    // side, as the plain render's do.
    fun drawIcon(canvas: Canvas, source: Drawable, mask: Path, glass: IconGlass, bleedFraction: Float) {
        val size = canvas.width
        if (source is AdaptiveIconDrawable && source.background is ThemedPlate) {
            drawThemed(canvas, source, mask, glass, bleedFraction)
        } else if (source is AdaptiveIconDrawable) {
            drawLayers(canvas, source, mask, glass, bleedFraction)
        } else {
            legacy.draw(canvas, source, mask, glass)
        }
        drawEdge(canvas, mask, glass, size, size)
    }

    // Each layer read on its own, so the foreground's outline never takes
    // the background's colour into it. The background loses its backing
    // and keeps any detail on it (Camera's body); the foreground is drawn as
    // the app made it, less any copy of that backing over cleared background
    // (Maps' white tile). A foreground that carries a tile of its own across
    // the icon (Fender, Play Store) supplies the backing instead, and the
    // background layer under it, which never shows, is left out.
    private fun drawLayers(
        canvas: Canvas,
        icon: AdaptiveIconDrawable,
        mask: Path,
        glass: IconGlass,
        bleedFraction: Float
    ) {
        val size = canvas.width
        val bleed = (size * bleedFraction).roundToInt()
        val bounds = Rect(-bleed, -bleed, size + bleed, size + bleed)
        val back = icon.background?.let { layerPixels(it, bounds, mask, size) }
        var front = icon.foreground?.let { layerPixels(it, bounds, mask, size) }
        val frontTile = front?.let { frontTile(it, size, bleed) }
        val tint: Int
        if (frontTile != null) {
            front = frontTile.first
            tint = frontTile.second.color
        } else {
            val backOriginal = back?.copyOf()
            val cleared = back?.let { layer ->
                BakedBacking.clear(layer, size)?.also { BakedBacking.clearTexture(layer, it.backing) }
            }
            tint = cleared?.color ?: Color.WHITE
            if (front != null && cleared != null && backOriginal != null) {
                BakedBacking.clearMatching(front, size, backOriginal, cleared.taken)
            }
        }
        canvas.withClip(mask) {
            drawPane(this, glass, tint, size, size)
            if (frontTile == null) back?.let { drawPixels(this, it, size) }
            front?.let { drawPixels(this, it, size) }
        }
    }

    // A themed icon: its plate is the backing, so the pane takes the plate's
    // colour, and the glyph on it - a generated one may span the icon, like a
    // tinted copy of a whole picture - is drawn whole, never read for a tile.
    private fun drawThemed(
        canvas: Canvas,
        icon: AdaptiveIconDrawable,
        mask: Path,
        glass: IconGlass,
        bleedFraction: Float
    ) {
        val size = canvas.width
        val plate = (icon.background as? ThemedPlate)?.color ?: Color.WHITE
        val bleed = (size * bleedFraction).roundToInt()
        val bounds = Rect(-bleed, -bleed, size + bleed, size + bleed)
        val front = icon.foreground?.let { layerPixels(it, bounds, mask, size) }
        canvas.withClip(mask) {
            drawPane(this, glass, plate, size, size)
            front?.let { drawPixels(this, it, size) }
        }
    }

    // The foreground less its own tile, and what was cleared, when it has
    // one; null for a foreground that is a logo. What Android shows of the
    // layers is their middle two thirds (72 of 108dp): the whole icon, at
    // the platform's bleed. A foreground tile is drawn to fill it, where a logo
    // keeps to the safe zone inside it, so a backing that reaches its sides
    // and fills half of it is the icon's background.
    private fun frontTile(front: IntArray, size: Int, bleed: Int): Pair<IntArray, BakedBacking.Cleared>? {
        val inset = ((size - (size + 2 * bleed) * VIEWPORT) / 2).roundToInt().coerceAtLeast(0)
        val shown = intArrayOf(inset, inset, size - 1 - inset, size - 1 - inset)
        val slack = (size * BakedBacking.TILE_SLACK).roundToInt()
        val copy = front.copyOf()
        return BakedBacking.clear(copy, size)
            ?.takeIf { BakedBacking.spans(it, shown, slack) && BakedBacking.covers(it, shown, MIN_TILE_COVER) }
            ?.let { copy to it }
    }

    // One layer as it shows inside the mask, read back.
    private fun layerPixels(layer: Drawable, bounds: Rect, mask: Path, size: Int): IntArray {
        val bitmap = createBitmap(size, size)
        Canvas(bitmap).withClip(mask) {
            layer.bounds = bounds
            layer.draw(this)
        }
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        bitmap.recycle()
        return pixels
    }

    // Fills the clip with the pane: the tint, the grain, then the light.
    fun drawPane(canvas: Canvas, glass: IconGlass, color: Int, width: Int, height: Int) {
        val right = width.toFloat()
        val bottom = height.toFloat()
        val base = if (glass == IconGlass.SMOKED) IconGlass.SMOKE_COLOR else color
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = ColorUtils.setAlphaComponent(
            ColorUtils.blendARGB(base, Color.WHITE, glass.haze),
            (glass.tintAlpha * OPAQUE).roundToInt()
        )
        canvas.drawRect(0f, 0f, right, bottom, paint)
        // Shaders draw at the paint's alpha: keep it opaque from here.
        paint.color = Color.BLACK
        if (glass.grain) {
            paint.shader = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            canvas.drawRect(0f, 0f, right, bottom, paint)
        }
        val sheenEnd = bottom * SHEEN_DEPTH
        paint.shader = LinearGradient(
            0f, 0f, 0f, sheenEnd, white(glass.sheen), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, right, sheenEnd, paint)
        val glowStart = bottom * (1f - GLOW_DEPTH)
        paint.shader = LinearGradient(
            0f, bottom, 0f, glowStart, white(glass.glow), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, glowStart, right, bottom, paint)
    }

    // The rim: brightest top left, dim along the sides, catching light again
    // bottom right. Stroked twice its width inside the clip, so all of it
    // falls on the pane. Its width follows the shorter side.
    fun drawEdge(canvas: Canvas, mask: Path, glass: IconGlass, width: Int, height: Int) {
        val paint = edgePaint(glass, width, height, minOf(width, height) * EDGE_WIDTH_FRACTION)
        canvas.withClip(mask) { drawPath(mask, paint) }
    }

    // The same rim at a set width in px, for a pane far bigger than an icon
    // (a folder window), where a share of its size came out thick.
    fun drawEdge(canvas: Canvas, mask: Path, glass: IconGlass, edgePx: Float) {
        val bounds = android.graphics.RectF().also { mask.computeBounds(it, true) }
        val paint = edgePaint(glass, bounds.width().roundToInt(), bounds.height().roundToInt(), edgePx)
        canvas.withClip(mask) { drawPath(mask, paint) }
    }

    private fun edgePaint(glass: IconGlass, width: Int, height: Int, edgePx: Float): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            // Doubled: the stroke is centred on the mask, which clips the outer half.
            strokeWidth = edgePx * 2f
            shader = LinearGradient(
                0f, 0f, width * EDGE_SLANT, height.toFloat(),
                intArrayOf(white(glass.edge), white(glass.edge * EDGE_MID), white(glass.edge * EDGE_END)),
                floatArrayOf(0f, EDGE_MID_STOP, 1f),
                Shader.TileMode.CLAMP
            )
        }

    // Light and dark specks at a few percent: a frosted pane's texture. One
    // tile, made once and repeated.
    // The grain, a tile repeated across a pane; PanePainter's too.
    internal val grainTile: Bitmap by lazy {
        val random = java.util.Random(GRAIN_SEED)
        val pixels = IntArray(GRAIN_TILE_PX * GRAIN_TILE_PX) {
            val alpha = random.nextInt(GRAIN_MAX_ALPHA)
            if (random.nextBoolean()) Color.argb(alpha, OPAQUE, OPAQUE, OPAQUE) else Color.argb(alpha, 0, 0, 0)
        }
        Bitmap.createBitmap(pixels, GRAIN_TILE_PX, GRAIN_TILE_PX, Bitmap.Config.ARGB_8888)
    }

    private companion object {
        // The share of an adaptive layer Android shows, and how much of that
        // a foreground tile must fill.
        const val VIEWPORT = 2f / 3f
        const val MIN_TILE_COVER = 0.5f
        const val OPAQUE = 255
        // The sheen covers the top 55%, the glow the bottom 35%.
        const val SHEEN_DEPTH = 0.55f
        const val GLOW_DEPTH = 0.35f
        // The rim is about 1dp at the base icon size; its gradient runs to
        // the bottom, a little right of centre, fading to 18% midway and
        // back to 70%.
        const val EDGE_WIDTH_FRACTION = 0.022f
        const val EDGE_SLANT = 0.55f
        const val EDGE_MID = 0.18f
        const val EDGE_MID_STOP = 0.5f
        const val EDGE_END = 0.7f
        const val GRAIN_TILE_PX = 64
        const val GRAIN_MAX_ALPHA = 14
        const val GRAIN_SEED = 0x5EEDL
    }
}

// Draws pixels (size square, ARGB) at the canvas origin.
internal fun drawPixels(canvas: Canvas, pixels: IntArray, size: Int) {
    val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    canvas.drawBitmap(bitmap, 0f, 0f, null)
    bitmap.recycle()
}

// White at a share of full alpha, 0 to 1.
internal fun white(alpha: Float): Int =
    ColorUtils.setAlphaComponent(Color.WHITE, (alpha.coerceIn(0f, 1f) * WHITE_MAX_ALPHA).roundToInt())

private const val WHITE_MAX_ALPHA = 255
