package com.supernova.launcher.ui

// The steps a widget's resize frame counts in per cell: halves with
// Subgrid positioning on, or for a widget that sits on half cells.
object WidgetResizeUnits {
    fun of(subgrid: Boolean, onHalfCells: Boolean): Int = if (subgrid || onHalfCells) 2 else 1
}
