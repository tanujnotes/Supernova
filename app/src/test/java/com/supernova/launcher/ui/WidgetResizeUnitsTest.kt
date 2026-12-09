package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetResizeUnitsTest {

    @Test
    fun wholeCellsWithSubgridOff() {
        assertEquals(1, WidgetResizeUnits.of(subgrid = false, onHalfCells = false))
    }

    @Test
    fun halfCellsWithSubgridOn() {
        assertEquals(2, WidgetResizeUnits.of(subgrid = true, onHalfCells = false))
    }

    // #536: a widget left on half cells after Subgrid went off.
    @Test
    fun aWidgetOnHalfCellsIsResizedInHalves() {
        assertEquals(2, WidgetResizeUnits.of(subgrid = false, onHalfCells = true))
    }
}
