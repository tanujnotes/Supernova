package com.supernova.launcher.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerExpansionTest {
    private val expansion = DrawerExpansion()

    @Test
    fun aLateExpansionAfterParkingCannotHideHome() {
        expansion.parking()
        assertFalse(expansion.onExpanded(visible = false))
        assertFalse(expansion.onExpanded(visible = false))
        // A visible drag settling back open still counts.
        assertTrue(expansion.onExpanded(visible = true))
    }

    @Test
    fun parkingThatFinishesDuringAPullDoesNotOpenTheDrawer() {
        expansion.parking()
        assertFalse(expansion.onExpanded(visible = true))
        assertTrue(expansion.onExpanded(visible = true))
    }
}
