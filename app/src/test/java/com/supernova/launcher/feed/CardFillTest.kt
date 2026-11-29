package com.supernova.launcher.feed

import org.junit.Assert.assertEquals
import org.junit.Test

class CardFillTest {

    // "Fullscreen": the card is the list's whole box, the padding (and
    // the system bars under it) included, not the padded area inside it.
    @Test
    fun theBoxIsTheWholeList() {
        val box = CardFill.Box(width = 1080, height = 2400, left = 36, top = 0, right = 36, bottom = 126)
        assertEquals(2400, box.height)
        assertEquals(1080, box.width)
    }
}
