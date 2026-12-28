package com.supernova.launcher

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.ArtUse
import com.supernova.launcher.data.IconPackDecoration
import com.supernova.launcher.data.IconRenderer
import com.supernova.launcher.data.IconShape
import com.supernova.launcher.data.PackArtBox
import com.supernova.launcher.data.ReshapeLegacy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

// Every way an icon is drawn, measured against the others (#458). Each kind
// of icon - adaptive, an app's own legacy icon, a pack's art, an app on a
// pack's plate - used to have a size rule of its own, and fixing one against
// its neighbour (#231, #249, #332) left another one off. This table holds
// them together: a change to one path that moves it away from the rest
// fails here. Widths are the widest row of the icon's own colour, against
// an adaptive icon of the same shape on the same phone, so the test holds
// for any system mask. Nothing of the launcher's own is read or written.
@RunWith(AndroidJUnit4::class)
class IconSizeTableTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun renderer(normalize: Boolean = true, reshape: ReshapeLegacy = ReshapeLegacy.ON) =
        IconRenderer(context).apply {
            normalizeSize = normalize
            reshapeLegacy = reshape
            // Twice the base size, so a pixel is half a percent.
            resolutionScale = 2f
        }

    @Test
    fun shapedDiscExtendsItsBackingWithoutZoomingTheLogo() {
        val art = picture { paint ->
            paint.color = DISC_COLOR
            drawCircle(SIDE / 2f, SIDE / 2f, BIG_DISC / 2, paint)
            paint.color = GLYPH_COLOR
            drawCircle(SIDE / 2f, SIDE / 2f, SIDE / 4f, paint)
        }
        for (mode in listOf(ReshapeLegacy.ON, ReshapeLegacy.AUTO)) {
            val renderer = renderer(reshape = mode)
            val square = renderer.renderOwnIcon(art, IconShape.SQUARE, null, null) as BitmapDrawable
            val circle = renderer.renderOwnIcon(art, IconShape.CIRCLE, null, null) as BitmapDrawable
            val corner = renderer.iconSizePx / 10
            // The average of antialiased edge pixels may differ by one channel level.
            val backing = square.bitmap.getPixel(corner, corner)
            assertEquals(255, Color.alpha(backing))
            assertTrue(Color.red(backing) >= 254 && Color.green(backing) <= 1 && Color.blue(backing) <= 1)
            assertEquals(Color.TRANSPARENT, circle.bitmap.getPixel(corner, corner))
            assertEquals(width(circle, GLYPH_COLOR), width(square, GLYPH_COLOR))
            assertTrue(width(square, GLYPH_COLOR) > 0)
        }
    }

    @Test
    fun largeFolderArtUsesItsOwnResolutionAndLeavesNormalIconsAlone() {
        val catalog = com.supernova.launcher.data.AppCatalog(context)
        catalog.applyLargeIconResolution(2f)
        val normal = catalog.folderIconSize(false)
        val picture = createBitmap(512, 512).apply { eraseColor(Color.RED) }
        val large = checkNotNull(catalog.renderPickedPicture(picture, ArtUse.LARGE_FOLDER))
        assertEquals(normal * 2, catalog.folderIconSize(true))
        assertEquals(normal * 2, large.intrinsicWidth)
        assertEquals(normal, checkNotNull(catalog.renderPickedPicture(picture, ArtUse.FOLDER)).intrinsicWidth)
    }

    @Test
    fun fullyTransparentPictureStaysClearEvenWithLegacyPlates() {
        val renderer = renderer(reshape = ReshapeLegacy.ON)
        val picture = createBitmap(64, 64)
        val icon = renderer.renderPicture(picture, IconShape.SYSTEM, null)
            ?: renderer.render(picture.toDrawable(context.resources))
        val output = createBitmap(64, 64)
        icon.setBounds(0, 0, output.width, output.height)
        icon.draw(Canvas(output))
        val pixels = IntArray(output.width * output.height)
        output.getPixels(pixels, 0, output.width, 0, 0, output.width, output.height)
        assertTrue(pixels.all { Color.alpha(it) == 0 })
    }

    private fun adaptiveWidth(renderer: IconRenderer, shape: IconShape = IconShape.SYSTEM): Int =
        width(renderer.render(AdaptiveIconDrawable(ColorDrawable(ADAPTIVE), null), null, shape), ADAPTIVE)

    // A pack drawn the way the reporter's was: tiles with a margin, circles a
    // little wider, a tile with a hand sticking out, one with a long shadow.
    @Test
    fun aPackKeepsItsOwnProportions() {
        for (normalize in listOf(true, false)) {
            val renderer = renderer(normalize)
            val pack = listOf(tile(), tile(), tile(), disc(), tileWithHand(), tileWithShadow())
            val box = PackArtBox.of(pack)
            fun art(drawable: Drawable, color: Int) =
                width(renderer.packArt(drawable, IconShape.SYSTEM, box), color)
            val tileWidth = art(tile(), TILE_COLOR)
            val hand = art(tileWithHand(), TILE_COLOR)
            val shadow = art(tileWithShadow(), TILE_COLOR)
            assertEquals("normalize=$normalize hand", tileWidth.toFloat(), hand.toFloat(), 2f)
            assertEquals("normalize=$normalize shadow", tileWidth.toFloat(), shadow.toFloat(), 2f)
            val discRatio = art(disc(), DISC_COLOR) / tileWidth.toFloat()
            assertEquals("normalize=$normalize disc", DISC_DIAMETER / TILE_WIDTH, discRatio, RATIO_TOLERANCE)
        }
    }

    // Normalize brings a pack whose art fills its canvas down to the width
    // of the adaptive icons beside it, and never enlarges one drawn small.
    @Test
    fun aPacksTypicalIconIsAsWideAsAnAdaptiveIcon() {
        val renderer = renderer()
        val adaptive = adaptiveWidth(renderer)
        val big = listOf(tile(BIG_INSET), tile(BIG_INSET), tile(BIG_INSET))
        val bigWidth = width(renderer.packArt(tile(BIG_INSET), IconShape.SYSTEM, PackArtBox.of(big)), TILE_COLOR)
        assertClose("big pack tile", adaptive, bigWidth)
        val small = listOf(tile(SMALL_INSET), tile(SMALL_INSET), tile(SMALL_INSET))
        val smallWidth =
            width(renderer.packArt(tile(SMALL_INSET), IconShape.SYSTEM, PackArtBox.of(small)), TILE_COLOR)
        assertTrue("small pack tile $smallWidth < $adaptive", smallWidth < adaptive)
    }

    // An unthemed app on the pack's plate is as wide as the pack's art.
    @Test
    fun aPlatedIconIsTheSizeOfThePacksArt() {
        for (normalize in listOf(true, false)) {
            val renderer = renderer(normalize)
            val box = PackArtBox.of(listOf(tile(), tile(), tile(), disc()))
            val art = width(renderer.packArt(tile(), IconShape.SYSTEM, box), TILE_COLOR)
            val decoration =
                IconPackDecoration(back = tile(), mask = null, upon = null, scale = PLATE_SCALE, artBox = box)
            val plated = width(renderer.render(tile(Color.GREEN, BIG_INSET), decoration), TILE_COLOR)
            assertEquals("normalize=$normalize", art.toFloat(), plated.toFloat(), 2f)
        }
    }

    // An app's own legacy icon that is a tile comes out as wide as an
    // adaptive icon, whatever Reshape legacy is; a disc too, round art up to
    // a guideline circle's extra width when drawn as it is.
    @Test
    fun anAppsOwnIconIsAsWideAsAnAdaptiveIcon() {
        for (reshape in ReshapeLegacy.entries) {
            val renderer = renderer(reshape = reshape)
            val adaptive = adaptiveWidth(renderer)
            val tile =
                width(renderer.renderOwnIcon(tile(BIG_INSET), IconShape.SYSTEM, null, renderer.glass), TILE_COLOR)
            assertClose("$reshape tile", adaptive, tile)
            val disc = width(renderer.renderOwnIcon(disc(BIG_DISC), IconShape.SYSTEM, null, renderer.glass), DISC_COLOR)
            if (reshape == ReshapeLegacy.OFF) {
                assertTrue("$reshape disc $disc vs $adaptive", disc >= adaptive - 2 && disc <= adaptive * ROUND_MAX)
            } else {
                assertClose("$reshape disc", adaptive, disc)
            }
        }
        // A logo Reshape legacy can't reshape is drawn as it is: as wide as
        // the icons beside it when it fills its canvas, as the pack's glyphs.
        for (reshape in listOf(ReshapeLegacy.OFF, ReshapeLegacy.AUTO)) {
            val renderer = renderer(reshape = reshape)
            val logo = width(renderer.renderOwnIcon(glyph(), IconShape.SYSTEM, null, renderer.glass), GLYPH_COLOR)
            assertClose("$reshape logo", adaptiveWidth(renderer), logo)
        }
    }

    // The same picture is one size whether it is the app's own icon or a
    // pack's, alone or measured with its pack.
    @Test
    fun theSamePictureIsOneSizeWhereverItComesFrom() {
        for (normalize in listOf(true, false)) {
            val renderer = renderer(normalize, ReshapeLegacy.OFF)
            val own = width(renderer.renderOwnIcon(tile(), IconShape.SYSTEM, null, renderer.glass), TILE_COLOR)
            val lone = width(renderer.packArt(tile(), IconShape.SYSTEM, null), TILE_COLOR)
            val packed = width(
                renderer.packArt(tile(), IconShape.SYSTEM, PackArtBox.of(listOf(tile(), tile(), tile()))),
                TILE_COLOR
            )
            assertEquals("normalize=$normalize lone", own.toFloat(), lone.toFloat(), 2f)
            assertEquals("normalize=$normalize packed", own.toFloat(), packed.toFloat(), 2f)
        }
    }

    // In a chosen shape a tile, the pack's or the app's own, fills the shape
    // as an adaptive icon does, and a pack's glyphs keep their proportions.
    @Test
    fun everyShapeHoldsItsIconsToOneSize() {
        val shapes = IconShape.entries - IconShape.SYSTEM - IconShape.CUSTOM
        for (shape in shapes) {
            for (reshape in ReshapeLegacy.entries) {
                val renderer = renderer(reshape = reshape)
                val adaptive = adaptiveWidth(renderer, shape)
                val packTile = width(renderer.packArt(tile(BIG_INSET), shape, null), TILE_COLOR)
                assertClose("$shape $reshape pack tile", adaptive, packTile)
                val ownTile = width(renderer.renderOwnIcon(tile(BIG_INSET), shape, null, renderer.glass), TILE_COLOR)
                assertClose("$shape $reshape own tile", adaptive, ownTile)
            }
            val renderer = renderer()
            val box = PackArtBox.of(listOf(glyph(), glyph(), glyph(NARROW_GLYPH)))
            val wide = width(renderer.packArt(glyph(), shape, box), GLYPH_COLOR)
            val narrow = width(renderer.packArt(glyph(NARROW_GLYPH), shape, box), GLYPH_COLOR)
            assertEquals("$shape glyphs", NARROW_GLYPH / GLYPH_WIDTH, narrow / wide.toFloat(), RATIO_TOLERANCE)
        }
    }

    // A pack's art, its pack's typical icon measured as `box` (null: none).
    private fun IconRenderer.packArt(art: Drawable, shape: IconShape, box: Float?): Drawable {
        packArtBox = { box }
        return renderPackArt(art, shape, null, PACK)
    }

    private fun assertClose(what: String, expected: Int, actual: Int) {
        assertTrue("$what: $actual vs $expected", abs(actual - expected) <= expected * CLOSE)
    }

    private fun picture(draw: Canvas.(Paint) -> Unit): Drawable {
        val bitmap = createBitmap(SIDE, SIDE)
        Canvas(bitmap).draw(Paint(Paint.ANTI_ALIAS_FLAG))
        return bitmap.toDrawable(context.resources)
    }

    private fun tile(color: Int = TILE_COLOR, inset: Float = INSET): Drawable = picture { paint ->
        paint.color = color
        drawRoundRect(inset, inset, SIDE - inset, SIDE - inset, CORNER, CORNER, paint)
    }

    private fun tile(inset: Float): Drawable = tile(TILE_COLOR, inset)

    private fun disc(diameter: Float = DISC_DIAMETER): Drawable = picture { paint ->
        paint.color = DISC_COLOR
        drawCircle(SIDE / 2f, SIDE / 2f, diameter / 2f, paint)
    }

    // A hand reaching past the tile's bottom right corner, in its own colour.
    private fun tileWithHand(): Drawable = picture { paint ->
        paint.color = TILE_COLOR
        drawRoundRect(INSET, INSET, SIDE - INSET, SIDE - INSET, CORNER, CORNER, paint)
        paint.color = HAND_COLOR
        drawRoundRect(SIDE * 0.62f, SIDE * 0.6f, SIDE - 3f, SIDE - 2f, CORNER, CORNER, paint)
    }

    // A flat pack's long shadow, solid enough to count as part of the art.
    private fun tileWithShadow(): Drawable = picture { paint ->
        paint.color = SHADOW_COLOR
        for (step in 1..SHADOW_STEPS) {
            val offset = step.toFloat()
            val far = SIDE - INSET + offset
            drawRoundRect(INSET + offset, INSET + offset, far, far, CORNER, CORNER, paint)
        }
        paint.color = TILE_COLOR
        drawRoundRect(INSET, INSET, SIDE - INSET, SIDE - INSET, CORNER, CORNER, paint)
    }

    // A wide glyph of bars with gaps, drawn on nothing: not one solid body.
    private fun glyph(width: Float = GLYPH_WIDTH): Drawable = picture { paint ->
        paint.color = GLYPH_COLOR
        val left = (SIDE - width) / 2f
        var x = left
        while (x < left + width) {
            drawRect(x, SIDE * 0.3f, minOf(x + BAR, left + width), SIDE * 0.7f, paint)
            x += BAR * 2
        }
        drawRect(left + width - BAR, SIDE * 0.3f, left + width, SIDE * 0.7f, paint)
    }

    // The widest row of pixels of the colour, edge to edge.
    private fun width(icon: Drawable, color: Int): Int {
        val bitmap = IconRenderer.bitmapOf(icon)!!
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        var widest = 0
        for (y in 0 until bitmap.height) {
            var first = -1
            var last = -1
            for (x in 0 until bitmap.width) {
                if (matches(pixels[y * bitmap.width + x], color)) {
                    if (first == -1) first = x
                    last = x
                }
            }
            if (first != -1) widest = maxOf(widest, last - first + 1)
        }
        return widest
    }

    private fun matches(pixel: Int, color: Int): Boolean =
        Color.alpha(pixel) > OPAQUE &&
            abs(Color.red(pixel) - Color.red(color)) + abs(Color.green(pixel) - Color.green(color)) +
            abs(Color.blue(pixel) - Color.blue(color)) < COLOR_TOLERANCE

    private companion object {
        const val SIDE = 192
        const val PACK = "pack"
        // The reporter's pack: 192px art with about 15px around it.
        const val INSET = 15f
        const val TILE_WIDTH = SIDE - 2 * INSET
        const val DISC_DIAMETER = TILE_WIDTH * 1.035f
        const val BIG_INSET = 4f
        const val BIG_DISC = SIDE - 2 * BIG_INSET
        const val SMALL_INSET = 30f
        const val CORNER = 24f
        const val SHADOW_STEPS = 14
        const val GLYPH_WIDTH = 176f
        const val NARROW_GLYPH = 120f
        const val BAR = 16f
        const val PLATE_SCALE = 0.6f
        const val TILE_COLOR = Color.BLUE
        const val DISC_COLOR = Color.RED
        const val HAND_COLOR = Color.YELLOW
        const val GLYPH_COLOR = Color.CYAN
        const val ADAPTIVE = Color.MAGENTA
        const val SHADOW_COLOR = 0xA0000000.toInt()
        const val OPAQUE = 200
        const val COLOR_TOLERANCE = 90
        // Within 2% counts as the same size; ratios within 1.5%.
        const val CLOSE = 0.02f
        const val RATIO_TOLERANCE = 0.015f
        // Round art drawn as it is may be a guideline circle's width wider.
        const val ROUND_MAX = 1.15f
    }
}
