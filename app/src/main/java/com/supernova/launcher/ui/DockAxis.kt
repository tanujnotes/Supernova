package com.supernova.launcher.ui

import com.supernova.launcher.data.WorkspaceGeometry
import kotlin.math.roundToInt

// The model always stores a single row. A column displays the first rank at
// the bottom, so increasing rank goes up, including in RTL.
class DockAxis(private val count: Int, val vertical: Boolean, private val rtl: Boolean) {
    fun start(slot: Int, span: Int): Int = if (vertical || rtl) count - slot - span else slot

    fun span(width: Int, height: Int): Int = if (vertical) height else width

    fun slot(x: Int, y: Int, span: Int): Int = start(if (vertical) y else x, span)

    fun room(room: WorkspaceGeometry.ResizeRoom): WorkspaceGeometry.ResizeRoom = when {
        vertical -> WorkspaceGeometry.ResizeRoom(0, room.right, 0, room.left)
        rtl -> room.copy(left = room.right, right = room.left)
        else -> room
    }

    fun widget(slot: Int, span: Int, inset: Int): WorkspaceCanvas.WidgetParams {
        val first = start(slot, span)
        return if (vertical) {
            WorkspaceCanvas.WidgetParams(0, first, 1, span, 1, count, inset)
        } else {
            WorkspaceCanvas.WidgetParams(first, 0, span, 1, count, 1, inset)
        }
    }

    // Slots are inserted in reverse order in a column. A horizontal RTL
    // LinearLayout mirrors its children itself, preserving their indices.
    fun childAt(position: Float, length: Int, span: Int): Int {
        val distance = if (vertical || rtl) length - position else position
        val first = (distance * count / length.coerceAtLeast(1) - span / 2f).roundToInt()
            .coerceIn(0, count - span)
        return if (vertical) count - 1 - first else first
    }
}
