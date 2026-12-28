package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DockWidgetsTest {
    private val widget = LauncherItem(
        id = "w", itemType = ItemType.WIDGET, spanX = 2, appWidgetId = 17, widgetPadding = 4
    )
    private fun icon(rank: Int) = LauncherItem(
        id = "i$rank", itemType = ItemType.APP, container = ContainerType.DOCK, rank = rank
    )

    @Test
    fun movingAWidgetAlongTheRowShiftsIconsIntoItsOldSlots() {
        val docked = widget.copy(container = ContainerType.DOCK, rank = 6)
        val model = LauncherModel(items = listOf(icon(4), icon(5), docked, icon(8), icon(9)))
        val moved = LauncherRepository.movedToDock(model, "w", 8, 5)
        val expected = listOf(icon(4), icon(5), docked.copy(rank = 8), icon(8).copy(rank = 6), icon(9).copy(rank = 7))
        assertEquals(expected, moved.items)
        assertSame(model, LauncherRepository.movedToDock(model, "w", 9, 5))
    }

    @Test
    fun halfCellsRoundUpToWholeSlotsAndKeepTheBinding() {
        val half = widget.copy(halfCells = true, cellX = 5, cellY = 3, spanX = 3, spanY = 2)
        val model = LauncherModel(items = listOf(half, icon(2)))
        val moved = LauncherRepository.movedToDock(model, "w", 2, 4)
        assertEquals(widget.copy(container = ContainerType.DOCK, rank = 2), moved.items.first())
        assertEquals(1, moved.items.last().rank)
        assertNull(DockWidgets.place(model, half.copy(spanY = 3), 0, 4))
    }

    @Test
    fun aFullPageRefusesANewWidgetEvenWhenTheNextPageIsEmpty() {
        val model = LauncherModel(items = listOf(icon(0), icon(2), icon(3)))
        assertNull(DockWidgets.place(model, widget, 0, 4))
        val placed = DockWidgets.place(model, widget, 4, 4)!!
        assertEquals(widget.copy(container = ContainerType.DOCK, rank = 4), placed.items.last())
    }

    @Test
    fun everySlotOfAWidgetIsProtectedFromSwapsFoldersAndNewIcons() {
        val docked = widget.copy(container = ContainerType.DOCK, rank = 1)
        val model = LauncherModel(items = listOf(docked, icon(0)))
        for (rank in 1..2) {
            assertSame(model, LauncherRepository.movedToDock(model, "i0", rank, 5))
            assertSame(model, LauncherRepository.withNewDockItem(model, icon(rank), emptyList(), rank, 4, 5, 0))
            assertNull(DockFolders.target(model, icon(0), rank))
        }
        val ranks = (0..4).toList()
        assertEquals(listOf(0, 3, 4), PlacementSpots.dock(model, icon(0), ranks) { true }.map { it.rank })
        val spots = PlacementSpots.dock(model, docked, ranks) { true }
        assertEquals(listOf(0, 1, 2, 3), spots.map { it.rank })
        assertTrue(spots.all { it.target == null })
    }

    @Test
    fun resizingChangesTheAnchorWithinThePageAndStopsAtNeighbours() {
        val docked = widget.copy(container = ContainerType.DOCK, rank = 7)
        val model = LauncherModel(items = listOf(icon(5), docked, icon(9)))
        assertEquals(WorkspaceGeometry.ResizeRoom(1, 0, 0, 0), DockWidgets.room(model, "w", 7, 2, 5))
        fun resize(x: Int, width: Int, height: Int = 1) =
            DockWidgets.resized(model, docked, WorkspaceGeometry.cellRect(x, 0, width, height), 5)
        assertEquals(docked.copy(rank = 6, spanX = 3), resize(1, 3)!!.items[1])
        assertNull(resize(2, 3))
        assertNull(resize(0, 4))
        assertNull(resize(2, 2, 2))
    }

    @Test
    fun undoDoesNotSplitAWidgetAcrossPagesOrFillItsSecondSlot() {
        val docked = widget.copy(container = ContainerType.DOCK, rank = 1)
        val model = LauncherModel(items = listOf(icon(0), icon(1)))
        val restored = LauncherRepository.restored(model, listOf(docked), 4, 5, DockSpace(model, 6, 3))
        assertEquals(3, restored.items.last().rank)
        val again = LauncherRepository.restored(restored, listOf(icon(4)), 4, 5, DockSpace(restored, 6, 3))
        assertEquals(2, again.items.last().rank)
    }
}
