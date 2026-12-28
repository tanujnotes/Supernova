package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PreviewRemovalTest {
    private val removal = PreviewRemoval(300)
    private val pages = mutableListOf("a", "b", "c")
    private var undo: String? = null

    private fun tap(now: Long) = removal.request(now) {
        undo = pages.removeAt(0)
        true
    }

    @Test
    fun doubleTapLeavesJustOneRemovalToUndo() {
        tap(0)
        tap(100)
        assertEquals(listOf("b", "c"), pages)
        pages.add(0, checkNotNull(undo))
        assertEquals(listOf("a", "b", "c"), pages)
    }

    @Test
    fun aSlowRebuildKeepsStaleControlsBlocked() {
        tap(0)
        tap(500)
        assertEquals(listOf("b", "c"), pages)
        removal.rebuilt()
        tap(600)
        assertEquals(listOf("c"), pages)
    }

    @Test
    fun aFastRebuildDoesNotLetTheSecondTapThrough() {
        tap(0)
        removal.rebuilt()
        assertEquals(60L, removal.remainingMs(240))
        assertEquals(0L, removal.remainingMs(320))
        tap(250)
        assertEquals(listOf("b", "c"), pages)
    }

    @Test
    fun lockedLayoutDoesNotBlockATapAfterUnlock() {
        removal.request(0) { false }
        assertFalse(removal.pending)
        tap(100)
        assertEquals(listOf("b", "c"), pages)
    }
}
