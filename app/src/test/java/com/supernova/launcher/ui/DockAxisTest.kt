package com.supernova.launcher.ui

import com.supernova.launcher.data.WorkspaceGeometry.ResizeRoom
import org.junit.Assert.assertEquals
import org.junit.Test

class DockAxisTest {
    @Test
    fun verticalWidgetsGrowUpwardFromTheirSavedRank() {
        for (rtl in listOf(false, true)) {
            val axis = DockAxis(5, vertical = true, rtl = rtl)
            assertEquals(3, axis.start(0, 2))
            assertEquals(0, axis.slot(0, 3, 2))
            assertEquals(1, axis.slot(0, 1, 3))
            assertEquals(3, axis.span(1, 3))
            assertEquals(ResizeRoom(0, 2, 0, 1), axis.room(ResizeRoom(1, 0, 2, 0)))
            // Children are in screen order. A two-slot drop picks the lower one.
            assertEquals(4, axis.childAt(400f, 500, 2))
            assertEquals(1, axis.childAt(-10f, 500, 2))
            assertEquals(0, axis.childAt(0f, 500, 1))
            assertEquals(4, axis.childAt(520f, 500, 1))
        }
    }

    @Test
    fun horizontalWidgetsMirrorInRtlAndKeepTheirLogicalSlot() {
        val left = DockAxis(5, vertical = false, rtl = false)
        val right = DockAxis(5, vertical = false, rtl = true)
        assertEquals(0, left.start(0, 2))
        assertEquals(3, right.start(0, 2))
        assertEquals(0, left.childAt(100f, 500, 2))
        assertEquals(0, right.childAt(400f, 500, 2))
        assertEquals(3, right.childAt(0f, 500, 2))
        assertEquals(ResizeRoom(2, 0, 1, 0), right.room(ResizeRoom(1, 0, 2, 0)))
    }
}
