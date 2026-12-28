package com.supernova.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.core.graphics.withClip
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import kotlin.math.roundToInt

// How raw legacy (non-adaptive, unthemed) icons are made to match the rest
// (reshapeLegacy pref). AUTO rescales their visible content to a uniform
// fraction of the canvas (the old iconNormalize=true behavior); ON also bakes
// a neutral plate behind them so they read like adaptive icons.
enum class ReshapeLegacy {
    OFF,
    AUTO,
    ON;

    companion object {
        // "" derives from the legacy iconNormalize flag.
        fun fromPrefs(prefs: LauncherPrefs): ReshapeLegacy =
            entries.firstOrNull { it.name.equals(prefs.reshapeLegacy, ignoreCase = true) }
                ?: if (prefs.iconNormalize) AUTO else OFF
    }
}

// Flattens any launcher icon (adaptive, legacy, or icon-pack themed) into a
// fixed-size bitmap. Icon-pack back/mask/upon layers are composited here, which
// is also where user-selectable icon shapes plug in.
class IconRenderer(context: Context) {

    private val resources = context.resources
    // How much larger than the base icon the biggest icon on screen is
    // drawn (the icon size settings go to 200%), so a big icon is rendered
    // at its own size rather than a 48dp bitmap stretched soft.
    var resolutionScale: Float = 1f

    // Read each time, from the density now: Display size changes it under a
    // view model that outlives the activity, and the icons stayed at the
    // old resolution.
    val iconSizePx: Int
        get() = (ICON_SIZE_DP * resources.displayMetrics.density * resolutionScale).roundToInt()

    // reshapeLegacy pref: legacy icons get rescaled so their visible content
    // occupies a uniform fraction of the canvas (and, when ON, a plate baked
    // behind them).
    var reshapeLegacy: ReshapeLegacy = ReshapeLegacy.OFF

    // iconNormalization pref (Normalize icon size, #332): art drawn as it is
    // (a pack's, a legacy icon's) shrinks so it is no wider than an adaptive
    // icon of the shape; art already inside that keeps its size. It applies
    // to pack art whatever Reshape legacy is, and to legacy icons drawn as
    // they are; Reshape legacy Auto always does it for those.
    var normalizeSize: Boolean = false

    // The one size rule for everything drawn as it is rather than reshaped:
    // a pack's art, an app on a pack's plate, a legacy icon Reshape legacy
    // leaves alone (#458). Each one got a rule of its own before, and fixing
    // one against its neighbour (#231, #249, #332) left the next one off.
    //
    // The reference shrinks an adaptive icon to the Material guidelines and
    // draws everything else at the icon's full size. Adaptive icons fill the
    // icon here, so as-is art is drawn larger by as much as the reference
    // shrinks them (1/K): every as-is picture keeps the reference's size
    // against the adaptive icons beside it.
    //
    // Normalize then shrinks a set as one. A pack is drawn as a set: its
    // designer sized its circles, its tiles and its odd shapes against each
    // other, and fitting each icon to the shape on its own made its circles
    // 13% wider than its tiles and shrank a tile with a hand sticking out of
    // it (#458). `setBox` is how wide the set's typical icon is (PackArtBox),
    // and the whole set shrinks until that is as wide as an adaptive icon.
    // A legacy icon is a set of its own: square art no wider than the shape,
    // round art up to a guideline circle's extra width.
    private fun asIsFraction(
        source: Drawable,
        setBox: Float?,
        shape: IconShape,
        customShape: CustomShapeSpec?,
        normalize: Boolean = normalizeSize
    ): Float {
        val (scale, maskBox) = adaptiveFootprint(shape, customShape)
        val full = 1f / scale
        // Measured at half opacity: a soft shadow around the art doesn't
        // count, as it doesn't in the reference.
        val art = if (normalize && setBox == null) IconNormalizer.footprint(source, iconSizePx, ART_ALPHA_MIN) else null
        val widest = when {
            !normalize -> full
            setBox != null -> maskBox / setBox
            art == null -> full
            else -> maskBox * (if (art.round) IconNormalizer.roundAllowance else 1f) / art.box
        }
        return minOf(full, widest)
    }

    // How wide a pack's typical icon is, by its package (the catalog's
    // IconPackRepository.artBox); null for one that can't be measured.
    var packArtBox: (pack: String) -> Float? = { null }

    // A legacy icon drawn as it is, by the as-is rule: Reshape legacy Off, or
    // Auto for one it can't reshape (a logo, not a tile or a disc).
    private fun legacyAsIs(source: Drawable, shape: IconShape, customShape: CustomShapeSpec?): Drawable =
        drawnAsIs(source, asIsFraction(source, null, shape, customShape, ownNormalize))

    // Reshape legacy Auto hides the Normalize switch and always sized its
    // logos, so it always normalizes them.
    private val ownNormalize: Boolean get() = normalizeSize || reshapeLegacy == ReshapeLegacy.AUTO

    // The source drawn square, centred, `fraction` of the icon across. Art
    // drawn past the icon's edges gets a margin of its own, drawn past the
    // icon's bounds as a shadow is (ShadowedIconDrawable).
    private fun drawnAsIs(source: Drawable, fraction: Float): Drawable {
        val size = iconSizePx
        val drawn = (size * fraction).roundToInt()
        val margin = ((drawn - size + 1) / 2).coerceAtLeast(0)
        val side = size + 2 * margin
        val bitmap = createBitmap(side, side)
        val offset = (side - drawn) / 2
        source.setBounds(offset, offset, offset + drawn, offset + drawn)
        source.draw(Canvas(bitmap))
        return packArtDrawable(bitmap, margin)
    }

    // How far the reference shrinks an adaptive icon of this shape (the
    // platform's mask with System), and how wide the shape is at full size.
    private fun adaptiveFootprint(shape: IconShape, customShape: CustomShapeSpec?): Pair<Float, Float> {
        val size = iconSizePx
        val key = "$size|$shape|$customShape"
        adaptiveMemo?.let { (memoKey, footprint) -> if (memoKey == key) return footprint }
        val mask = shape.pathFor(size.toFloat(), customShape)
            ?: glassPainter.systemMask(AdaptiveIconDrawable(Color.BLACK.toDrawable(), null), size)
        val pixels = maskPixels(mask, size)
        val alpha = IntArray(pixels.size) { pixels[it] ushr ALPHA_SHIFT }
        val scale = IconNormalizer.scale(alpha, size, size, size).coerceIn(MIN_ADAPTIVE_SCALE, 1f)
        val box = IconNormalizer.footprint(alpha, size)?.box ?: 1f
        val footprint = scale to box
        adaptiveMemo = key to footprint
        return footprint
    }

    private var adaptiveMemo: Pair<String, Pair<Float, Float>>? = null

    // iconShadow pref: the flattened icon gets a soft drop shadow baked into
    // the cached bitmap, so binds stay free of per-frame shadow work. The
    // shadow falls outside the icon (ShadowedIconDrawable), which keeps its
    // full size.
    var shadow: Boolean = false

    // iconGlass pref (GlassPrefs.icons, null for off): adaptive icons, and the legacy plate, get a
    // glass pane in place of their background.
    var glass: PaneGlass? = null
    private val glassPainter = GlassPainter()

    fun render(
        source: Drawable,
        decoration: IconPackDecoration? = null,
        shape: IconShape = IconShape.SYSTEM,
        customShape: CustomShapeSpec? = null,
        glass: PaneGlass? = this.glass
    ): Drawable {
        // A user-chosen shape means every icon gets clipped to it, so legacy
        // icons must fill the frame rather than sit inset inside the mask.
        val shapePath = shape.pathFor(iconSizePx.toFloat(), customShape)
        // Glass sizes and places a legacy icon itself; Reshape legacy On
        // puts it on a plate. Otherwise it is drawn as it is.
        val asIs = isRawLegacy(source, decoration, shapePath) && glass == null &&
            reshapeLegacy != ReshapeLegacy.ON
        return if (asIs) {
            legacyAsIs(source, shape, customShape)
        } else {
            composed(source, decoration, shape, shapePath, glass)
        }
    }

    // Only raw legacy icons need resizing: adaptive icons and pack plates
    // are already uniform, and shaped rendering deliberately overfills.
    private fun isRawLegacy(source: Drawable, decoration: IconPackDecoration?, shapePath: Path?): Boolean =
        shapePath == null && decoration == null && source !is AdaptiveIconDrawable

    // The icon drawn onto a canvas of the icon's size: a pack's plates, glass,
    // a chosen shape, Reshape legacy On's plate.
    private fun composed(
        source: Drawable,
        decoration: IconPackDecoration?,
        shape: IconShape,
        shapePath: Path?,
        glass: PaneGlass?
    ): Drawable {
        val isRawLegacy = isRawLegacy(source, decoration, shapePath)
        val bitmap = Bitmap.createBitmap(iconSizePx, iconSizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val shouldNormalize = reshapeLegacy == ReshapeLegacy.ON && isRawLegacy
        // The pane's outline, when there is one: the shadow keeps clear of it.
        val glassMask = drawSource(canvas, source, decoration, shapePath, glass)
        if (decoration != null && shapePath == null) return platedAsPackArt(bitmap, source, decoration, shape)

        var flat = if (shouldNormalize && glassMask == null) normalized(bitmap) else bitmap
        // ON: bake a plate behind the (normalized) legacy icon so it reads
        // like an adaptive icon.
        if (shouldNormalize && glassMask == null) flat = withPlate(flat)
        return if (shadow) withShadow(flat, glassMask) else BitmapDrawable(resources, flat)
    }

    // A picture an app made for its shortcut (a contact's photo) that fills
    // its frame: drawn whole across the icon's shape - the chosen one, or
    // the platform's mask with System - enlarged only as far as a round
    // picture needs to cover it. Glass and Reshape legacy's resizing and
    // plate read each photo differently (one filled the icon, the next sat
    // small on a pane, another lost its background to glass), so they leave
    // it alone, as they do a picked picture. With System and Reshape legacy
    // Off it is drawn as it is, like any legacy icon then. Null for one that
    // doesn't fill its frame (a glyph), which is drawn as a legacy icon.
    // With glass, the pane lies over the picture, tinted with its mean colour,
    // so the whole picture still shows through.
    fun renderPicture(
        picture: Bitmap,
        shape: IconShape,
        customShape: CustomShapeSpec?,
        glass: PaneGlass? = null
    ): Drawable? {
        val side = picture.width
        // One that isn't square stays clear here, so it is no picture.
        val pixels = IntArray(side * side)
        if (side == picture.height) picture.getPixels(pixels, 0, side, 0, 0, side, side)
        val box = PictureFrame.frame(pixels, side)
        if (box == null) {
            // A clear PNG can be an intentional invisible icon (#677).
            // Falling through to legacy shaping gives it a solid plate.
            val clear = side == picture.height && pixels.all { Color.alpha(it) == 0 }
            return if (clear) picture.toDrawable(resources) else null
        }
        val size = iconSizePx
        val shapePath = shape.pathFor(size.toFloat(), customShape)
        return if (shapePath == null && reshapeLegacy == ReshapeLegacy.OFF && glass == null) {
            render(picture.toDrawable(resources), glass = null)
        } else {
            val mask = shapePath
                ?: glassPainter.systemMask(AdaptiveIconDrawable(Color.BLACK.toDrawable(), null), size)
            val cover = if (PictureFrame.square(pixels, side, box)) {
                1f
            } else {
                PictureFrame.reach(maskPixels(mask, size), size)
            }
            filledMask(picture, box, mask, cover, glass)
        }
    }

    // A folder's picked art under the icons' glass: a picture that fills its
    // frame shows through the pane, and one with a clear background sits on it
    // at its own size, never enlarged.
    fun renderFolderArt(source: Drawable, shape: IconShape, customShape: CustomShapeSpec?): Drawable {
        val glass = glass ?: return render(source, shape = shape, customShape = customShape, glass = null)
        val size = iconSizePx
        val picture = createBitmap(size, size)
        source.setBounds(0, 0, size, size)
        source.draw(Canvas(picture))
        return renderPicture(picture, shape, customShape, glass) ?: artOnPane(picture, shape, customShape, glass)
    }

    // A picture with a clear background, at its own size on a glass pane.
    private fun artOnPane(
        picture: Bitmap,
        shape: IconShape,
        customShape: CustomShapeSpec?,
        glass: PaneGlass
    ): Drawable {
        val size = picture.width
        val mask = shape.pathFor(size.toFloat(), customShape)
            ?: glassPainter.systemMask(AdaptiveIconDrawable(Color.BLACK.toDrawable(), null), size)
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        canvas.withClip(mask) { glassPainter.drawPane(this, glass, size, size) }
        glassPainter.drawEdge(canvas, mask, glass, size, size)
        canvas.drawBitmap(picture, 0f, 0f, null)
        return if (shadow) withShadow(bitmap, mask) else bitmap.toDrawable(resources)
    }

    // An app's own icon, left as it comes. A legacy one that is a tile of its
    // own takes the icon shape at full size, as an adaptive icon does, and a
    // disc of its own is drawn whole at that size (see legacyDisc);
    // rescaling it as a glyph left it smaller than the icons around it, and
    // overfilling a chosen shape cropped its art. A legacy logo is kept
    // whole on a plate of that shape (see legacyLogo). A pack's art, a picked picture
    // and the Original variant don't come here.
    fun renderOwnIcon(source: Drawable, shape: IconShape, customShape: CustomShapeSpec?, glass: PaneGlass?): Drawable {
        val reshapes = source !is AdaptiveIconDrawable && reshapeLegacy != ReshapeLegacy.OFF && glass == null
        val reshaped = if (reshapes) {
            val size = iconSizePx
            val picture = createBitmap(size, size)
            source.setBounds(0, 0, size, size)
            source.draw(Canvas(picture))
            val shapePath = shape.pathFor(size.toFloat(), customShape)
            val mask = shapePath ?: glassPainter.systemMask(AdaptiveIconDrawable(Color.BLACK.toDrawable(), null), size)
            // A logo goes on a plate with On; Auto leaves it as it is.
            legacyTile(picture, mask) ?: legacyDisc(picture, mask, shapePath != null && shape != IconShape.CIRCLE)
                ?: if (reshapeLegacy == ReshapeLegacy.ON) legacyLogo(picture, mask)
                else legacyAsIs(source, shape, customShape)
        } else {
            null
        }
        return reshaped ?: render(source, null, shape, customShape, glass)
    }

    // A pack's own art. It is finished as the pack made it, so Reshape legacy
    // leaves it alone: its resizing shrank it, and its light plate hid white
    // line art. In a chosen shape, art that is one solid body (a tile, a disc,
    // a plate with its logo) takes the shape as before; art drawn on nothing
    // (line art, a glyph) is drawn whole, since the shape's overfill and clip
    // cut its outer lines away.
    // `pack` is the package it comes from: every icon of one pack is drawn
    // at one scale, by its typical icon (packArtBox), as the pack made them.
    // Art with no pack to measure is sized on its own.
    fun renderPackArt(
        source: Drawable,
        shape: IconShape,
        customShape: CustomShapeSpec?,
        pack: String? = null
    ): Drawable {
        val asMade = source !is AdaptiveIconDrawable && (shape == IconShape.SYSTEM || !solid(source))
        if (!asMade) return render(source, null, shape, customShape, null)
        return drawnAsIs(source, asIsFraction(source, pack?.let(packArtBox), shape, customShape))
    }

    private fun packArtDrawable(bitmap: Bitmap, margin: Int): Drawable = when {
        shadow -> withShadow(bitmap, inset = margin)
        margin > 0 -> ShadowedIconDrawable(bitmap, margin)
        else -> bitmap.toDrawable(resources)
    }

    // An unthemed app on the pack's plate (back, mask, upon) is the pack's
    // look as much as its art is, so it gets the scale the art gets: the
    // pack's (IconPackDecoration.artBox). Left at the icon's own size it sat
    // a size below the pack's art beside it (#332). `plated` is the icon
    // composed at the icon's size, measured when the pack has no size; at
    // another size it is composed again rather than stretched.
    private fun platedAsPackArt(
        plated: Bitmap,
        source: Drawable,
        decoration: IconPackDecoration,
        shape: IconShape
    ): Drawable {
        val size = iconSizePx
        val fraction = asIsFraction(plated.toDrawable(resources), decoration.artBox, shape, null)
        val drawn = (size * fraction).roundToInt()
        if (drawn == size) return packArtDrawable(plated, 0)
        val margin = ((drawn - size + 1) / 2).coerceAtLeast(0)
        val side = size + 2 * margin
        val bitmap = createBitmap(side, side)
        val offset = (side - drawn) / 2f
        Canvas(bitmap).withTranslation(offset, offset) {
            scale(drawn / size.toFloat(), drawn / size.toFloat())
            drawSource(this, source, decoration, null, null)
        }
        plated.recycle()
        return packArtDrawable(bitmap, margin)
    }

    // Shortcuts in a list have no glass or shadow. The system outline is
    // already on the published drawable, but it can still contain padding.
    fun renderShortcut(source: Drawable, shape: IconShape, customShape: CustomShapeSpec?): Drawable =
        shortcutArt(source, shape, customShape, styleHomeIcon = false).toDrawable(resources)

    // A stored shortcut still has the publisher's padding. Add the home
    // shadow only after sizing the art so it never counts toward the fit.
    fun renderShortcutItem(
        picture: Bitmap,
        shape: IconShape,
        customShape: CustomShapeSpec?,
        original: Boolean = false
    ): Drawable {
        val art = shortcutArt(picture.toDrawable(resources), shape, customShape, styleHomeIcon = !original)
        return if (shadow) withShadow(art) else art.toDrawable(resources)
    }

    private fun shortcutArt(
        source: Drawable,
        shape: IconShape,
        customShape: CustomShapeSpec?,
        styleHomeIcon: Boolean
    ): Bitmap {
        val size = iconSizePx
        val restyle = styleHomeIcon && (reshapeLegacy != ReshapeLegacy.OFF || glass != null)
        if (shape == IconShape.SYSTEM && !restyle) return ShortcutArtwork.fit(source, size)
        val shadows = shadow
        shadow = false
        try {
            val shaped = if (source is AdaptiveIconDrawable) {
                // Replace the platform mask while we still have both layers.
                renderOwnIcon(source, shape, customShape, null)
            } else {
                val fitted = ShortcutArtwork.fit(source, size)
                renderPicture(fitted, shape, customShape)
                    ?: renderOwnIcon(fitted.toDrawable(resources), shape, customShape, glass.takeIf { styleHomeIcon })
            }
            // Some device masks have margins of their own.
            return ShortcutArtwork.fit(shaped, size)
        } finally {
            shadow = shadows
        }
    }

    // Whether the drawable, drawn at the icon's size, is one solid body.
    private fun solid(source: Drawable): Boolean {
        val size = iconSizePx
        val picture = createBitmap(size, size)
        source.setBounds(0, 0, size, size)
        source.draw(Canvas(picture))
        val pixels = IntArray(size * size)
        picture.getPixels(pixels, 0, size, 0, 0, size, size)
        picture.recycle()
        return PictureFrame.solid(pixels, size)
    }

    // The tile of a legacy icon cut to the icon's shape; null for one with no
    // tile, which stays a legacy icon.
    private fun legacyTile(picture: Bitmap, mask: Path): Drawable? {
        val size = iconSizePx
        val pixels = IntArray(size * size)
        picture.getPixels(pixels, 0, size, 0, 0, size, size)
        val box = PictureFrame.tile(pixels, size) ?: return null
        // Only as far as its own corners need to reach the mask's, so the art
        // on a rounder tile isn't cropped more than it has to be.
        val cover = PictureFrame.reach(maskPixels(mask, size), size) / PictureFrame.boxReach(pixels, size, box)
        return filledMask(picture, box, mask, cover.coerceAtLeast(1f))
    }

    // A legacy icon that is a disc of its own, drawn whole across the
    // icon's width inside its shape, as big as the icons beside it. As a
    // logo it sat at 72% of them, so at any icon size it looked a size
    // behind (#231). Null for one that isn't a disc.
    private fun legacyDisc(picture: Bitmap, mask: Path, extendBacking: Boolean): Drawable? {
        val size = iconSizePx
        val pixels = IntArray(size * size)
        picture.getPixels(pixels, 0, size, 0, 0, size, size)
        val box = PictureFrame.disc(pixels, size) ?: return null
        // Clipping a circle cannot fill a squircle's corners. Extend only a
        // backing that reaches all four sides, behind the original artwork.
        if (extendBacking) {
            val slack = (size * BakedBacking.TILE_SLACK).roundToInt()
            BakedBacking.clear(pixels, size)?.takeIf { BakedBacking.spans(it, box, slack) }?.let {
                Canvas(picture).drawColor(it.backing, PorterDuff.Mode.DST_OVER)
            }
        }
        return filledMask(picture, box, mask, 1f)
    }

    // A legacy logo with Reshape legacy On: whole, at the uniform size, on a
    // plate cut to the icon's shape - the chosen one, or the system's, so it
    // matches the icons beside it. Drawn across the shape as a tile would be,
    // it lost its edges to the clip.
    private fun legacyLogo(picture: Bitmap, shapePath: Path): Drawable {
        val flat = withPlate(normalized(picture), shapePath, SHAPED_PLATE_CONTENT)
        return if (shadow) withShadow(flat) else flat.toDrawable(resources)
    }

    // The picture's box drawn across the mask, enlarged by cover.
    private fun filledMask(
        picture: Bitmap,
        box: IntArray,
        mask: Path,
        cover: Float,
        glass: PaneGlass? = null
    ): Drawable {
        val size = iconSizePx
        val left = box[BakedBacking.LEFT]
        val top = box[BakedBacking.TOP]
        val right = box[BakedBacking.RIGHT]
        val bottom = box[BakedBacking.BOTTOM]
        val scale = size * cover / maxOf(right - left + 1, bottom - top + 1)
        val offsetX = size / 2f - (left + right + 1) / 2f * scale
        val offsetY = size / 2f - (top + bottom + 1) / 2f * scale
        val bitmap = createBitmap(size, size)
        Canvas(bitmap).withClip(mask) {
            withTranslation(offsetX, offsetY) {
                scale(scale, scale)
                drawBitmap(picture, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            }
            if (glass != null) glassPainter.drawPane(this, glass, size, size)
        }
        if (glass != null) glassPainter.drawEdge(Canvas(bitmap), mask, glass, size, size)
        return if (shadow) withShadow(bitmap) else bitmap.toDrawable(resources)
    }

    // The icon onto the canvas: a pack's back, the source - as glass, shaped
    // or plain - then the pack's mask and upon. The glass pane's outline
    // when it drew one.
    // With a pack's plates the icon is drawn as the reference draws it
    // (#430): at the pack's scale, in a layer of its own that the mask cuts,
    // so the mask never cuts the back under it.
    private fun drawSource(
        canvas: Canvas,
        source: Drawable,
        decoration: IconPackDecoration?,
        shapePath: Path?,
        glass: PaneGlass?
    ): Path? {
        decoration?.back?.let { back ->
            back.setBounds(0, 0, iconSizePx, iconSizePx)
            back.draw(canvas)
        }

        val iconLayer = decoration?.mask?.let { canvas.saveLayer(null, null) }
        // A pack's plates are the pack's look, so its icons keep them.
        val glassMask = if (glass != null && decoration == null) {
            val mask = glassShape(source, shapePath)
            // Drawn at the platform's bleed, as drawShapedBase draws them.
            glassPainter.drawIcon(canvas, source, mask, glass, PLATFORM_BLEED)
            mask
        } else {
            drawIcon(canvas, source, decoration, shapePath)
            null
        }
        decoration?.mask?.let { cutMask(canvas, it, decoration.maskKeeps) }
        iconLayer?.let(canvas::restoreToCount)

        decoration?.upon?.let { upon ->
            upon.setBounds(0, 0, iconSizePx, iconSizePx)
            upon.draw(canvas)
        }
        return glassMask
    }

    // The source itself, shaped or plain; on a pack's plates at the pack's
    // scale. There an adaptive icon keeps the chosen shape, made small, and
    // a legacy one is drawn small as it is.
    private fun drawIcon(canvas: Canvas, source: Drawable, decoration: IconPackDecoration?, shapePath: Path?) {
        val plated = decoration != null
        val scale = decoration?.scale?.takeIf { it > 0f }?.coerceIn(MIN_PACK_SCALE, 1f) ?: 1f
        if (shapePath != null && (!plated || source is AdaptiveIconDrawable)) {
            canvas.withSave {
                if (plated) scale(scale, scale, iconSizePx / 2f, iconSizePx / 2f)
                clipPath(shapePath)
                drawShapedBase(this, source)
            }
        } else {
            drawBase(canvas, source, scale, plated)
        }
    }

    // A pack's mask over what is drawn: cut out of it, or with `keeps` the
    // rest cut away.
    private fun cutMask(canvas: Canvas, mask: Drawable, keeps: Boolean) {
        val mode = if (keeps) PorterDuff.Mode.DST_IN else PorterDuff.Mode.DST_OUT
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(mode) }
        canvas.drawBitmap(drawableToBitmap(mask), null, android.graphics.Rect(0, 0, iconSizePx, iconSizePx), maskPaint)
    }

    // A neutral plate - rounded, or cut to a chosen shape - with the icon
    // content inset onto it, matching the footprint adaptive icons render at.
    private fun withPlate(bitmap: Bitmap, shapePath: Path? = null, content: Float = PLATE_CONTENT): Bitmap {
        val output = Bitmap.createBitmap(iconSizePx, iconSizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PLATE_COLOR }
        canvas.drawPath(shapePath ?: platePath(iconSizePx, PLATE_RADIUS_FRACTION), platePaint)
        val inset = (iconSizePx * (1f - content) / 2f)
        canvas.drawBitmap(
            bitmap, null,
            RectF(inset, inset, iconSizePx - inset, iconSizePx - inset),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        return output
    }

    // The glass icon's outline: the chosen shape; with System, the
    // platform's mask, or for a legacy icon the rounded plate Reshape legacy
    // icons would give it.
    private fun glassShape(source: Drawable, shapePath: Path?): Path =
        shapePath ?: (source as? AdaptiveIconDrawable)?.let { glassPainter.systemMask(it, iconSizePx) }
            ?: platePath(iconSizePx, PLATE_RADIUS_FRACTION)

    // Stamps a blurred alpha silhouette under the icon: ~30% black, 2dp blur,
    // nudged 1dp down. Runs once per render, inside the cache, not per bind.
    // The shadow gets a margin of its own around the full-size icon, and the
    // drawable draws that margin past its bounds. It used to be carved out of
    // the icon, as Launcher3's icons give up a margin inside their box, which
    // drew every icon 6dp under the size it was set to.
    // A glass icon's shadow is cast by its outline, not its pixels - a pane
    // is mostly see-through - and only what falls outside the pane is kept,
    // since a shadow seen through glass just muddies it.
    // `inset` is a margin the bitmap already has around the icon (pack art
    // drawn past its edges); the shadow's margin goes around that.
    private fun withShadow(bitmap: Bitmap, glassMask: Path? = null, inset: Int = 0): Drawable {
        val size = bitmap.width
        val density = resources.displayMetrics.density * resolutionScale
        val margin = ((SHADOW_BLUR_DP + SHADOW_OFFSET_Y_DP) * density).roundToInt()
        val blurPaint = Paint().apply {
            maskFilter = android.graphics.BlurMaskFilter(
                SHADOW_BLUR_DP * density, android.graphics.BlurMaskFilter.Blur.NORMAL
            )
        }
        val offsets = IntArray(2)
        val solid = glassMask?.let { mask ->
            createBitmap(size, size).also {
                Canvas(it).drawPath(mask, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
            }
        }
        val silhouette = (solid ?: bitmap).extractAlpha(blurPaint, offsets)
        solid?.recycle()
        val output = Bitmap.createBitmap(size + 2 * margin, size + 2 * margin, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SHADOW_COLOR }
        canvas.drawBitmap(
            silhouette,
            (margin + offsets[0]).toFloat(),
            margin + offsets[1] + SHADOW_OFFSET_Y_DP * density,
            shadowPaint
        )
        silhouette.recycle()
        if (glassMask != null) {
            val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
            canvas.withTranslation(margin.toFloat(), margin.toFloat()) { drawPath(glassMask, clear) }
        }
        canvas.drawBitmap(bitmap, margin.toFloat(), margin.toFloat(), null)
        return ShadowedIconDrawable(output, margin + inset)
    }

    // Finds the opaque bounding box (sampled every other pixel) and rescales
    // so its longer edge covers NORMALIZED_CONTENT of the canvas.
    private fun normalized(bitmap: Bitmap): Bitmap {
        val pixels = IntArray(iconSizePx * iconSizePx)
        bitmap.getPixels(pixels, 0, iconSizePx, 0, 0, iconSizePx, iconSizePx)
        var minX = iconSizePx
        var minY = iconSizePx
        var maxX = -1
        var maxY = -1
        var y = 0
        while (y < iconSizePx) {
            var x = 0
            val rowBase = y * iconSizePx
            while (x < iconSizePx) {
                if ((pixels[rowBase + x] ushr 24) > ALPHA_THRESHOLD) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                x += 2
            }
            y += 2
        }
        if (maxX < 0) return bitmap

        val contentSize = maxOf(maxX - minX + 1, maxY - minY + 1).toFloat()
        val scale = (iconSizePx * NORMALIZED_CONTENT) / contentSize
        if (scale in 0.95f..1.05f) return bitmap

        val output = Bitmap.createBitmap(iconSizePx, iconSizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val contentCx = (minX + maxX + 1) / 2f
        val contentCy = (minY + maxY + 1) / 2f
        canvas.translate(iconSizePx / 2f - contentCx * scale, iconSizePx / 2f - contentCy * scale)
        canvas.scale(scale, scale)
        canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        return output
    }

    private fun drawBase(
        canvas: Canvas,
        source: Drawable,
        packScale: Float,
        plated: Boolean
    ) {
        // Icon packs expect the app icon shrunk to sit inside their plates;
        // adaptive icons already carry their own mask.
        val fraction = when {
            plated -> packScale
            source is AdaptiveIconDrawable -> 1f
            // A legacy icon here goes on to Reshape legacy On's resizing.
            else -> 1f - (LEGACY_INSET_FRACTION * 2)
        }
        val drawnSize = (iconSizePx * fraction).roundToInt()
        val offset = (iconSizePx - drawnSize) / 2
        source.setBounds(offset, offset, offset + drawnSize, offset + drawnSize)
        source.draw(canvas)
    }

    private fun drawShapedBase(canvas: Canvas, source: Drawable) {
        if (source is AdaptiveIconDrawable) {
            // Draw the adaptive layers directly so our shape replaces the
            // platform mask instead of compounding with it. At the platform's
            // own bleed, so the art is as large as with System and only the
            // outline changes; at 12% it came out a sixth smaller (#495).
            val bleed = (iconSizePx * PLATFORM_BLEED).roundToInt()
            val bounds = android.graphics.Rect(-bleed, -bleed, iconSizePx + bleed, iconSizePx + bleed)
            source.background?.let { it.bounds = bounds; it.draw(canvas) }
            source.foreground?.let { it.bounds = bounds; it.draw(canvas) }
            return
        }
        // Legacy icons rarely fill their canvas; scale up so the shape reads as
        // a solid tile rather than a masked postage stamp.
        val drawnSize = (iconSizePx * LEGACY_SHAPE_FILL).roundToInt()
        val offset = (iconSizePx - drawnSize) / 2
        source.setBounds(offset, offset, offset + drawnSize, offset + drawnSize)
        source.draw(canvas)
    }

    // The pack ships one mask used by every icon; rasterize it once instead
    // of on each render.
    private var maskMemo: Pair<Drawable, Bitmap>? = null

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        (drawable as? BitmapDrawable)?.bitmap?.let { return it }
        maskMemo?.let { (memoDrawable, memoBitmap) ->
            if (memoDrawable === drawable) return memoBitmap
        }
        val bitmap = Bitmap.createBitmap(iconSizePx, iconSizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, iconSizePx, iconSizePx)
        drawable.draw(canvas)
        maskMemo = drawable to bitmap
        return bitmap
    }

    companion object {
        // The pixels behind a rendered icon, for code that reads them (cache
        // accounting, the dominant color); null for anything else.
        fun bitmapOf(icon: Drawable): Bitmap? =
            (icon as? BitmapDrawable)?.bitmap ?: (icon as? ShadowedIconDrawable)?.bitmap

        private const val ICON_SIZE_DP = 48f
        private const val LEGACY_INSET_FRACTION = 0.04f
        private const val LEGACY_SHAPE_FILL = 1.18f
        private const val MIN_PACK_SCALE = 0.3f
        // AdaptiveIconDrawable's own: its layers reach a quarter past the icon.
        private const val PLATFORM_BLEED = 0.25f
        private const val NORMALIZED_CONTENT = 0.72f
        private const val ALPHA_THRESHOLD = 40
        private const val ALPHA_SHIFT = 24
        private const val ART_ALPHA_MIN = 127
        // Guards against a shape whose hull is not a mask at all.
        private const val MIN_ADAPTIVE_SCALE = 0.7f
        // White like the platform's default adaptive plate; content sits at
        // roughly the adaptive foreground safe-zone fraction.
        private const val PLATE_COLOR = 0xFFF3F3F3.toInt()
        private const val PLATE_RADIUS_FRACTION = 0.25f
        private const val PLATE_CONTENT = 0.66f
        // On a plate cut to the icon's shape the logo is the whole icon, not a
        // glyph in a safe zone: about 68% of the shape with the uniform size,
        // which a square logo's corners still clear in a circle.
        private const val SHAPED_PLATE_CONTENT = 0.94f
        private const val SHADOW_BLUR_DP = 2f
        private const val SHADOW_OFFSET_Y_DP = 1f
        private const val SHADOW_COLOR = 0x4D000000
    }
}

// A mask drawn solid at the icon size, read back.
internal fun maskPixels(mask: Path, size: Int): IntArray {
    val bitmap = createBitmap(size, size)
    Canvas(bitmap).drawPath(mask, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
    val pixels = IntArray(size * size)
    bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
    bitmap.recycle()
    return pixels
}

// The rounded plate Reshape legacy icons sit on, as an outline.
private fun platePath(size: Int, radiusFraction: Float): Path {
    val radius = size * radiusFraction
    return Path().apply {
        addRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, Path.Direction.CW)
    }
}
