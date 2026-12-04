package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// A pack's typical icon width (#458): the middle of its square icons, so a
// few circles, a tile with a hand sticking out or a wide glyph don't move it.
class PackArtBoxTest {

    private fun square(box: Float) = IconNormalizer.Footprint(box, round = false)
    private fun round(box: Float) = IconNormalizer.Footprint(box, round = true)

    @Test
    fun middleOfTheSquareIcons() {
        val pack = listOf(
            square(0.84f), square(0.85f), square(0.84f), round(0.87f), square(0.95f), round(0.88f), square(0.83f)
        )
        assertEquals(0.84f, PackArtBox.typical(pack)!!, 0.001f)
    }

    @Test
    fun oddIconsDoNotMoveIt() {
        val tiles = List(20) { square(0.84f) }
        val odd = listOf(square(0.99f), square(0.99f), square(0.99f), round(0.9f), round(0.9f))
        assertEquals(0.84f, PackArtBox.typical(tiles + odd)!!, 0.001f)
    }

    @Test
    fun aRoundPackCountsItsCirclesAsSquares() {
        val pack = listOf(round(0.9f), round(0.9f), round(0.9f), square(0.8f))
        assertEquals(0.9f / IconNormalizer.roundAllowance, PackArtBox.typical(pack)!!, 0.001f)
    }

    @Test
    fun nothingToMeasure() {
        assertNull(PackArtBox.typical(emptyList()))
    }

    @Test
    fun samplesSpreadOverTheWholeList() {
        val names = List(100) { "icon$it" }
        val sample = PackArtBox.spread(names, 4)
        assertEquals(listOf("icon0", "icon25", "icon50", "icon75"), sample)
        assertEquals(names.take(3), PackArtBox.spread(names.take(3), 4))
    }
}
