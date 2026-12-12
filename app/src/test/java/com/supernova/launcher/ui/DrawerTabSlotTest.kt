package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerTabSlotTest {

    @Test
    fun workComesAfterEveryGroupTab() {
        assertEquals(
            listOf(
                DrawerTabSlot.All, DrawerTabSlot.Group("Games"), DrawerTabSlot.Group("Social"),
                DrawerTabSlot.Work, DrawerTabSlot.Private
            ),
            DrawerTabSlot.order(all = true, groups = listOf("Games", "Social"), work = true, private = true)
        )
    }

    @Test
    fun withAllHiddenTheFirstGroupTabLeads() {
        assertEquals(
            listOf(DrawerTabSlot.Group("Games"), DrawerTabSlot.Work),
            DrawerTabSlot.order(all = false, groups = listOf("Games"), work = true, private = false)
        )
    }

    @Test
    fun withNoGroupsWorkSitsNextToAll() {
        assertEquals(
            listOf(DrawerTabSlot.All, DrawerTabSlot.Work),
            DrawerTabSlot.order(all = true, groups = emptyList<String>(), work = true, private = false)
        )
    }
}
