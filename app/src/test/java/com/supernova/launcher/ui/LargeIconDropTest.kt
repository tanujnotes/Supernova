package com.supernova.launcher.ui

import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.WorkspaceGeometry
import com.supernova.launcher.data.WorkspaceGeometry.CellRect
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.math.roundToInt

class LargeIconDropTest {
    private val icon = LauncherItem("big", ItemType.APP, spanX = 2, spanY = 2)
    private val prefs = LauncherPrefs(gridCols = 5, gridRows = 6, subgrid = true)

    @Test
    fun snapsEachAxisIndependentlyAndKeepsWholeCellsWithSubgridOff() {
        assertEquals(CellRect(1.5f, 2f, 3.5f, 4f), largeIconRect(icon, prefs, 2.6f, 3.2f))
        assertEquals(CellRect(1f, 2.5f, 3f, 4.5f), largeIconRect(icon, prefs, 2.2f, 3.4f))
        val whole = prefs.copy(subgrid = false)
        assertEquals(CellRect(2f, 2f, 4f, 4f), largeIconRect(icon, whole, 2.6f, 3.4f))
    }

    @Test
    fun clampsTheEntireFootprintAtEveryEdge() {
        assertEquals(CellRect(0f, 4f, 2f, 6f), largeIconRect(icon, prefs, 0.5f, 5.5f))
        assertEquals(CellRect(3f, 0f, 5f, 2f), largeIconRect(icon, prefs, 4.5f, 0.5f))
    }

    @Test
    fun reordersANeighbourClippedOnlyByTheHalfCellCorner() {
        val neighbour = LauncherItem("small", ItemType.APP, cellX = 1, cellY = 2)
        val model = LauncherModel(items = listOf(icon, neighbour))
        val target = largeIconRect(icon, prefs, 2.6f, 3.6f)
        val moves = WorkspaceGeometry.solveReorder(model, 0, target, 5, 6, setOf(icon.id))
        assertEquals(listOf(neighbour.id), moves?.map { it.itemId })
    }

    @Test
    fun savedCentreRestoresTheOutlinedFootprint() {
        val target = largeIconRect(icon, prefs, 2.6f, 3.6f)
        val placed = icon.copy(
            cellX = target.left.roundToInt(), cellY = target.top.roundToInt(),
            workspaceX = (target.left + target.right) / 2f / prefs.gridCols,
            workspaceY = (target.top + target.bottom) / 2f / prefs.gridRows
        )
        val saved = Json.encodeToString(LauncherModel(items = listOf(placed)))
        val restored = Json.decodeFromString<LauncherModel>(saved)
        assertSame(restored, WorkspaceGeometry.fitted(restored, 5, 6, subgrid = true))
        assertEquals(CellRect(1.5f, 2.5f, 3.5f, 4.5f), WorkspaceGeometry.itemRect(restored.items.single(), 5, 6))
    }
}
