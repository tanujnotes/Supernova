package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IconPackImagesTest {

    @Test
    fun anyAttributeNamesAnImage() {
        // #430: Blue Icon Pack Masked names its back img2 and its upon img0.
        assertEquals(listOf("icon_back"), PackPlates.images(listOf("img2" to "icon_back")))
        assertEquals(listOf("icon_upon"), PackPlates.images(listOf("img0" to "icon_upon")))
    }

    @Test
    fun imagesKeepTheFilesOrderAndSkipBlanks() {
        val attributes = listOf("img3" to "c", "img1" to " ", "img2" to "b ")
        assertEquals(listOf("c", "b"), PackPlates.images(attributes))
    }

    @Test
    fun scaleFallsBackOnBadFactors() {
        assertEquals(0.55f, PackPlates.scaleOf(".55", PackPlates.DEFAULT_SCALE), 0f)
        assertEquals(PackPlates.DEFAULT_SCALE, PackPlates.scaleOf(null, PackPlates.DEFAULT_SCALE), 0f)
        assertEquals(PackPlates.DEFAULT_SCALE, PackPlates.scaleOf("big", PackPlates.DEFAULT_SCALE), 0f)
        assertEquals(PackPlates.DEFAULT_SCALE, PackPlates.scaleOf("0", PackPlates.DEFAULT_SCALE), 0f)
    }

    @Test
    fun aShapedMaskKeepsItsInside() {
        assertTrue(PackPlates.keepsInside(cornerAlpha = 0, middleAlpha = 255))
        // A cut-out mask: solid at the corner, clear in the middle.
        assertFalse(PackPlates.keepsInside(cornerAlpha = 255, middleAlpha = 0))
        // #430's mask is clear all over: it cuts nothing.
        assertFalse(PackPlates.keepsInside(cornerAlpha = 0, middleAlpha = 0))
    }
}
