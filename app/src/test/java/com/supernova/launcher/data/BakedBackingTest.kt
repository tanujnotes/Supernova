package com.supernova.launcher.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BakedBackingTest {

    private val white = 0xFFFFFFFF.toInt()
    private val red = 0xFFE8453C.toInt()
    private val blue = 0xFF2F6FE0.toInt()
    private val clear = 0

    // Rows of characters: W white, R red, B blue, . transparent.
    private fun image(vararg rows: String): IntArray =
        rows.joinToString("").map {
            when (it) {
                'W' -> white
                'R' -> red
                'B' -> blue
                else -> clear
            }
        }.toIntArray()

    @Test
    fun aPictureFilledWithItsBackingKeepsOnlyTheLogo() {
        // Play Store: white to every edge, the logo in the middle.
        val pixels = image(
            "WWWWW",
            "WRRRW",
            "WRRRW",
            "WRRRW",
            "WWWWW"
        )
        val cleared = BakedBacking.clear(pixels, 5)
        assertNotNull(cleared)
        assertEquals(white, cleared!!.color)
        assertArrayEquals(
            image(
                ".....",
                ".RRR.",
                ".RRR.",
                ".RRR.",
                "....."
            ),
            pixels
        )
    }

    @Test
    fun aTileOnATransparentLayerIsClearedButAHoleInTheLogoStays() {
        // Maps: a white tile, the pin on it with a white hole.
        val pixels = image(
            ".......",
            ".WWWWW.",
            ".WRRRW.",
            ".WRWRW.",
            ".WRRRW.",
            ".WWWWW.",
            "......."
        )
        assertNotNull(BakedBacking.clear(pixels, 7))
        assertArrayEquals(
            image(
                ".......",
                ".......",
                "..RRR..",
                "..RWR..",
                "..RRR..",
                ".......",
                "......."
            ),
            pixels
        )
    }

    @Test
    fun aGradientTileIsFollowedToTheLogo() {
        // Fender: an orange-to-red tile, shading a little each pixel, with a
        // white mark the flood must stop at.
        val size = 12
        val pixels = IntArray(size * size) { index ->
            val x = index % size
            val y = index / size
            if (x in 4..7 && y in 4..7) {
                white
            } else {
                val shade = (x + y) * 3
                0xFF000000.toInt() or ((0xF0 - shade / 2) shl 16) or ((0x80 - shade) shl 8) or 0x20
            }
        }
        assertNotNull(BakedBacking.clear(pixels, size))
        for (index in pixels.indices) {
            val x = index % size
            val y = index / size
            val expected = if (x in 4..7 && y in 4..7) white else 0
            assertEquals("pixel $x,$y", expected, pixels[index])
        }
    }

    @Test
    fun aThinOutlineIsNoTileAndTheArtIsLeftWhole() {
        // Blue art to the edge with a 1px white rim: the rim is the edge's
        // colour but under 15% of the icon, so nothing is cleared.
        val size = 30
        val pixels = IntArray(size * size) { index ->
            val x = index % size
            val y = index / size
            if (minOf(x, y) == 0 || maxOf(x, y) == size - 1) white else blue
        }
        val before = pixels.copyOf()
        assertNull(BakedBacking.clear(pixels, size))
        assertArrayEquals(before, pixels)
    }

    @Test
    fun nothingSolidIsNoBacking() {
        val pixels = IntArray(16)
        assertNull(BakedBacking.clear(pixels, 4))
    }

    @Test
    fun aTileSpansItsContentButAnObjectWithSomethingBesideItDoesNot() {
        // FAST: a white disc with a red mark - the white reaches every side.
        val disc = image(
            "..WWW..",
            ".WWWWW.",
            "WWRRRWW",
            "WWRRRWW",
            "WWRRRWW",
            ".WWWWW.",
            "..WWW.."
        )
        val discBounds = BakedBacking.contentBounds(disc, 7)!!
        val discCleared = BakedBacking.clear(disc, 7)!!
        assertTrue(BakedBacking.spans(discCleared, discBounds, slack = 0))
        // The SIM card: a white card with a red gear poking out at the right.
        val sim = image(
            "WWWW...",
            "WWWW...",
            "WWWWRR.",
            "WWWWRRR",
            "WWWWRR.",
            "WWWW...",
            "WWWW..."
        )
        val simBounds = BakedBacking.contentBounds(sim, 7)!!
        val simCleared = BakedBacking.clear(sim, 7)!!
        assertFalse(BakedBacking.spans(simCleared, simBounds, slack = 1))
    }

    @Test
    fun anOutlineMixedWithTheBackingBecomesTheLogoAtPartOpacity() {
        // A red mark on white whose left column is anti-aliased: half red,
        // half white. That pixel must come out red at half opacity, not as
        // the pale pink that would rim the logo on glass.
        val pink = 0xFFF4A29E.toInt()
        val pixels = image(
            "WWWWWW",
            "WWWWWW",
            "WWRRWW",
            "WWRRWW",
            "WWWWWW",
            "WWWWWW"
        )
        pixels[2 * 6 + 1] = pink
        pixels[3 * 6 + 1] = pink
        assertNotNull(BakedBacking.clear(pixels, 6))
        for (index in intArrayOf(2 * 6 + 1, 3 * 6 + 1)) {
            val pixel = pixels[index]
            assertEquals("colour", red and 0xFFFFFF, pixel and 0xFFFFFF)
            val alpha = pixel ushr 24
            assertTrue("alpha $alpha", alpha in 110..145)
        }
        // The solid logo is untouched.
        assertEquals(red, pixels[2 * 6 + 2])
        assertEquals(red, pixels[3 * 6 + 3])
    }

    @Test
    fun aForegroundCopyOfTheBackingGoesOnlyWhereTheBackgroundWasCleared() {
        // Over cleared background (allowed) the white goes; over the
        // background's own detail (not allowed) the same white stays.
        val front = image(
            "WWW...",
            "WWW...",
            "WWW...",
            "...WWW",
            "...WWW",
            "...WWW"
        )
        val allowed = BooleanArray(36) { index -> index % 6 < 3 && index / 6 < 3 }
        assertTrue(BakedBacking.clearMatching(front, 6, IntArray(36) { white }, allowed))
        for (index in 0 until 36) {
            val x = index % 6
            val y = index / 6
            val expected = if (x >= 3 && y >= 3) white else 0
            assertEquals("pixel $x,$y", expected, front[index])
        }
    }

    @Test
    fun aForegroundDiscInTheBackgroundsFamilyIsNotTakenForACopyOfIt() {
        // Samsung Contacts: a red tile shading from light to dark, and over
        // it a darker red disc, itself lighter at the top. The disc sits near
        // enough to the tile's colour for the tile's own tolerance, but it is
        // art, not a copy of the tile, and stays whole.
        val size = 8
        val tile = IntArray(size * size) { index ->
            val y = index / size
            0xFF000000.toInt() or (254 shl 16) or ((69 - 2 * y) shl 8) or (68 - 2 * y)
        }
        val front = IntArray(size * size) { index ->
            val x = index % size
            val y = index / size
            if (x in 2..5 && y in 2..5) 0xFF000000.toInt() or ((222 - 2 * y) shl 16) or (34 shl 8) or 34 else clear
        }
        val before = front.copyOf()
        assertFalse(BakedBacking.clearMatching(front, size, tile, BooleanArray(size * size) { true }))
        assertArrayEquals(before, front)
    }

    @Test
    fun aForegroundCopyFollowsTheBackgroundsShading() {
        // A copy of a shaded tile goes wherever it repeats the shade under it.
        val size = 6
        val tile = IntArray(size * size) { index ->
            0xFF000000.toInt() or (200 shl 16) or ((40 + 20 * (index / size)) shl 8)
        }
        val front = tile.copyOf()
        assertTrue(BakedBacking.clearMatching(front, size, tile, BooleanArray(size * size) { true }))
        assertTrue(front.all { it == 0 })
    }

    @Test
    fun maskExcludesClippedCornersButCountsHolesInTheArtwork() {
        val mask = image("..WW..", ".WWWW.", "WWWWWW", "WWWWWW", ".WWWW.", "..WW..")
        val tile = mask.copyOf()
        for (y in 2..3) for (x in 1..4) tile[y * 6 + x] = red
        val cleared = checkNotNull(BakedBacking.clear(tile, 6))
        val box = intArrayOf(0, 0, 5, 5)
        assertFalse(BakedBacking.covers(cleared, box, 0.5f))
        assertTrue(BakedBacking.covers(cleared, box, 0.5f, mask))
        assertFalse(BakedBacking.covers(cleared, box, 0.5f, IntArray(36)))
    }

    @Test
    fun aForegroundTileFillsTheShownAreaButALogoDoesNot() {
        // Fender: an orange tile on a transparent layer, inset from the
        // picture's edges, with a white mark on it.
        val orange = 0xFFF0602A.toInt()
        val size = 10
        val tile = IntArray(size * size) { index ->
            val x = index % size
            val y = index / size
            when {
                x !in 1..8 || y !in 1..8 -> clear
                x in 4..5 && y in 4..5 -> white
                else -> orange
            }
        }
        val shown = intArrayOf(1, 1, 8, 8)
        val cleared = BakedBacking.clear(tile, size)!!
        assertTrue(BakedBacking.spans(cleared, shown, slack = 0))
        assertTrue(BakedBacking.covers(cleared, shown, 0.5f))
        // A logo ring well inside the shown area reaches none of its sides.
        val logo = IntArray(size * size) { index ->
            val x = index % size
            val y = index / size
            val inRing = x in 3..6 && y in 3..6
            val inHole = x in 4..5 && y in 4..5
            if (inRing && !inHole) red else clear
        }
        val ring = BakedBacking.clear(logo, size)!!
        assertFalse(BakedBacking.spans(ring, shown, slack = 0))
        assertFalse(BakedBacking.covers(ring, shown, 0.5f))
    }

    @Test
    fun aTileWithASoftEdgeStillFindsItsBacking() {
        // A scaled picture: the tile's outline fades through half-clear
        // pixels, so no solid pixel touches a fully clear one.
        val orange = 0xFFF0602A.toInt()
        val soft = 0x60F0602A
        val size = 8
        val pixels = IntArray(size * size) { index ->
            val x = index % size
            val y = index / size
            when {
                minOf(x, y) == 0 || maxOf(x, y) == size - 1 -> clear
                minOf(x, y) == 1 || maxOf(x, y) == size - 2 -> soft
                x in 3..4 && y in 3..4 -> white
                else -> orange
            }
        }
        assertNotNull(BakedBacking.clear(pixels, size))
        assertEquals(white, pixels[3 * size + 3])
        assertEquals(0, pixels[2 * size + 2])
    }

    @Test
    fun textureLeftOnABackgroundGoesButADetailStays() {
        val green = 0xFF3DDC84.toInt()
        val gridLine = 0xFF6CE4A2.toInt()
        val pixels = intArrayOf(gridLine, red, green, 0)
        BakedBacking.clearTexture(pixels, green)
        assertArrayEquals(intArrayOf(0, red, 0, 0), pixels)
    }

    @Test
    fun aPictureLeftWithSpecksWasClearedAway() {
        val whole = IntArray(1000) { 0xFF336699.toInt() }
        val specks = IntArray(1000) { if (it < 10) 0xFF000000.toInt() else 0 }
        val logo = IntArray(1000) { if (it < 100) 0xFF000000.toInt() else 0 }
        assertTrue(BakedBacking.clearedAway(whole, specks))
        assertFalse(BakedBacking.clearedAway(whole, logo))
    }

    private fun rgb(red: Int, green: Int, blue: Int) = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    // A vertical gradient tile, light at the top and dark at the bottom, with a
    // dark bar whose edges fade softly into the gradient.
    private fun softGradientTile(size: Int, top: IntArray, bottom: IntArray): IntArray =
        IntArray(size * size) { index ->
            val y = index / size
            val x = index % size
            val base = IntArray(3) { top[it] + (bottom[it] - top[it]) * y / (size - 1) }
            val edge = minOf(x - size / 4, 3 * size / 4 - x, y - size / 4, 3 * size / 4 - y)
            val ink = (edge + 8).coerceIn(0, 16) / 16f
            val mixed = IntArray(3) { (base[it] * (1f - ink) + 0x2B * ink).toInt() }
            rgb(mixed[0], mixed[1], mixed[2])
        }

    @Test
    fun aFloodDownASteepGradientRanFar() {
        val original = softGradientTile(96, intArrayOf(0x86, 0xDA, 0x4E), intArrayOf(0x3C, 0x55, 0x2B))
        val cleared = BakedBacking.clear(original.copyOf(), 96)
        assertNotNull(cleared)
        assertTrue(BakedBacking.ranFar(original, cleared!!))
    }

    @Test
    fun aTilesOwnShadingIsNotRunningFar() {
        val original = image(
            "BBBBB",
            "BRRRB",
            "BRRRB",
            "BRRRB",
            "BBBBB"
        )
        val cleared = BakedBacking.clear(original.copyOf(), 5)
        assertNotNull(cleared)
        assertFalse(BakedBacking.ranFar(original, cleared!!))
    }
}
