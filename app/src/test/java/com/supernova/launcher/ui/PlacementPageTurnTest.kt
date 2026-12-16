package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlacementPageTurnTest {

    @Test
    fun horizontalDragsFollowPageOrder() {
        assertEquals(true, placementPageTurn(-80f, 15f, 24, rtl = false))
        assertEquals(false, placementPageTurn(80f, -15f, 24, rtl = false))
        assertEquals(false, placementPageTurn(-80f, 15f, 24, rtl = true))
        assertEquals(true, placementPageTurn(80f, -15f, 24, rtl = true))
    }

    @Test
    fun tapsAndVerticalDragsLeaveThePageAlone() {
        assertNull(placementPageTurn(0f, 0f, 24, rtl = false))
        assertNull(placementPageTurn(-24f, 4f, 24, rtl = false))
        assertNull(placementPageTurn(40f, -40f, 24, rtl = false))
        assertNull(placementPageTurn(-40f, 80f, 24, rtl = false))
    }
}
