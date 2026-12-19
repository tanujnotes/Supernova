package com.supernova.launcher.data

import com.supernova.launcher.data.PlacementSpots.Cell
import com.supernova.launcher.data.PlacementSpots.Dock
import com.supernova.launcher.data.PlacementSpots.Join
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacementSpotsTest {

    private val cols = 4
    private val rows = 5

    private fun app(id: String, x: Int, y: Int, page: Int = 0, label: String = id) = LauncherItem(
        id = id, itemType = ItemType.APP, container = ContainerType.WORKSPACE, page = page, cellX = x, cellY = y,
        label = label
    )

    private fun spots(model: LauncherModel, moving: String, page: Int = 0) =
        PlacementSpots.page(model, model.items.first { it.id == moving }, page, cols, rows)

    @Test
    fun `an empty page offers every cell, row by row, counted from one`() {
        val moving = app("a", 0, 0, page = 1)
        val spots = spots(LauncherModel(items = listOf(moving), pageCount = 2), "a")
        assertEquals(cols * rows, spots.size)
        val first = spots.first() as Cell
        assertEquals(1 to 1, first.row to first.column)
        val second = spots[1] as Cell
        assertEquals(1 to 2, second.row to second.column)
        val last = spots.last() as Cell
        assertEquals(rows to cols, last.row to last.column)
    }

    @Test
    fun `the icon's own cell is a spot, and another icon's is a folder to make`() {
        val model = LauncherModel(items = listOf(app("a", 0, 0), app("b", 2, 1, label = "Maps")))
        val spots = spots(model, "a")
        assertTrue(Cell(0, 0, 0) in spots)
        val join = spots.filterIsInstance<Join>().single()
        assertEquals("b", join.target.id)
        assertFalse(join.intoFolder)
        assertEquals(2.5f to 1.5f, join.centerX to join.centerY)
        // In order: after row 2's first two cells.
        assertEquals(spots.indexOf(Cell(0, 1, 1)) + 1, spots.indexOf(join))
        assertFalse(Cell(0, 2, 1) in spots)
    }

    @Test
    fun `a folder takes an app in, and a widget's cells are no spot`() {
        val folder = LauncherItem(
            id = "f", itemType = ItemType.FOLDER, container = ContainerType.WORKSPACE, cellX = 1, cellY = 0
        )
        val widget = LauncherItem(
            id = "w", itemType = ItemType.WIDGET, container = ContainerType.WORKSPACE, cellX = 0, cellY = 2,
            spanX = 2, spanY = 2
        )
        val model = LauncherModel(items = listOf(app("a", 3, 4), folder, widget))
        val spots = spots(model, "a")
        assertTrue(spots.filterIsInstance<Join>().single().intoFolder)
        listOf(0 to 2, 1 to 2, 0 to 3, 1 to 3).forEach { (x, y) -> assertFalse(Cell(0, x, y) in spots) }
        assertEquals(cols * rows - 4, spots.size)
    }

    @Test
    fun `a folder joins only a folder, and a large icon joins nothing and needs its 2x2 free`() {
        val folder = LauncherItem(id = "f", itemType = ItemType.FOLDER, container = ContainerType.WORKSPACE)
        val model = LauncherModel(items = listOf(folder, app("b", 1, 0)))
        assertTrue(spots(model, "f").none { it is Join })

        val large = app("L", 0, 3).copy(spanX = 2, spanY = 2, workspaceX = null, workspaceY = null)
        val withLarge = LauncherModel(items = listOf(large, app("b", 2, 0)))
        val spots = spots(withLarge, "L")
        assertTrue(spots.none { it is Join })
        // Its top left can't sit on the last column or row, nor where the
        // 2x2 would cover b.
        assertFalse(Cell(0, cols - 1, 0) in spots)
        assertFalse(Cell(0, 0, rows - 1) in spots)
        assertFalse(Cell(0, 1, 0) in spots)
        assertTrue(Cell(0, 0, 0) in spots)
    }

    @Test
    fun `dock slots are empty, the icon's own, or one it can join`() {
        fun docked(id: String, rank: Int) = LauncherItem(
            id = id, itemType = ItemType.APP, container = ContainerType.DOCK, rank = rank
        )
        val moving = app("a", 0, 0)
        val model = LauncherModel(items = listOf(moving, docked("x", 0), docked("y", 2)))
        val spots = PlacementSpots.dock(model, moving, listOf(0, 1, 2, 3)) { it == 2 }
        assertEquals(listOf(Dock(1, 2, null), Dock(2, 3, model.items[2]), Dock(3, 4, null)), spots)
        val own = PlacementSpots.dock(model, model.items[1], listOf(0, 1)) { false }
        assertEquals(listOf(Dock(0, 1, null), Dock(1, 2, null)), own)
    }

    @Test
    fun `folder places say their position of the count, and a pick keeps the others' order`() {
        val places = PlacementSpots.folder(6)
        assertEquals(6, places.size)
        assertEquals(2 to 6, places[1].position to places[1].count)
        val ids = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "a", "c", "d"), PlacementSpots.reordered(ids, "a", 1))
        assertEquals(listOf("b", "c", "d", "a"), PlacementSpots.reordered(ids, "a", 3))
        assertEquals(listOf("d", "a", "b", "c"), PlacementSpots.reordered(ids, "d", 0))
        assertEquals(ids, PlacementSpots.reordered(ids, "z", 0))
    }

    @Test
    fun `widget moves fit the entire footprint and never join icons or use the dock`() {
        val widget = app("w", 2, 1).copy(itemType = ItemType.WIDGET, spanX = 2, spanY = 2)
        val model = LauncherModel(items = listOf(widget, app("other", 1, 1, page = 1)), pageCount = 2)
        val own = spots(model, "w").filterIsInstance<Cell>().single { PlacementSpots.isWhere(it, widget) }
        assertEquals(2 to 3, own.row to own.column)
        val next = spots(model, "w", 1)
        assertEquals(8, next.size)
        assertTrue(next.all { it is Cell && it.cellX <= 2 && it.cellY <= 3 })
        assertFalse(Cell(1, 0, 0) in next)
        assertTrue(PlacementSpots.dock(model, widget, listOf(0, 1)) { true }.isEmpty())
    }

    @Test
    fun `half-cell widget spans and starting position are in grid units`() {
        val widget = app("w", 4, 2).copy(itemType = ItemType.WIDGET, halfCells = true, spanX = 3, spanY = 4)
        val cells = spots(LauncherModel(items = listOf(widget)), "w")
        assertEquals(12, cells.size)
        assertTrue(PlacementSpots.isWhere(Cell(0, 2, 1), widget))
    }

    @Test
    fun `the spot the icon stands at is its own cell or its own empty dock slot`() {
        val onPage = app("a", 1, 2, page = 1)
        assertTrue(PlacementSpots.isWhere(Cell(1, 1, 2), onPage))
        assertFalse(PlacementSpots.isWhere(Cell(0, 1, 2), onPage))
        assertFalse(PlacementSpots.isWhere(Dock(0, 1, null), onPage))
        val docked = LauncherItem(id = "d", itemType = ItemType.APP, container = ContainerType.DOCK, rank = 2)
        assertTrue(PlacementSpots.isWhere(Dock(2, 3, null), docked))
        assertFalse(PlacementSpots.isWhere(Dock(2, 3, onPage), docked))
        assertFalse(PlacementSpots.isWhere(Cell(0, 0, 0), docked))
    }
}
