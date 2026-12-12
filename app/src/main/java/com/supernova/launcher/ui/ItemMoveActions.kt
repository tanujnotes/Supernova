package com.supernova.launcher.ui

import android.os.Bundle
import android.view.View
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import com.supernova.launcher.R
import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.WorkspaceGeometry
import kotlin.math.roundToInt

// Moving a home screen icon is a long-press and a drag, which a screen
// reader or a switch can't perform. Each dock and desktop icon offers Move
// item instead, which lets it pick the spot (MoveItemMode), as the reference
// launcher's does (#607); a widget, a cell over in each direction and a
// size. The actions are listed only when an accessibility service asks for
// the item, so they cost a bound one nothing.
class ItemMoveActions(private val host: Host) {

    interface Host {
        fun state(): LauncherUiState
        // Move item: the spots to pick from.
        fun startMove(itemId: String)
        // A widget's new cells; done says whether there was room for them.
        fun placeWidget(itemId: String, rect: WorkspaceGeometry.CellRect, done: (Boolean) -> Unit)
        fun announce(text: CharSequence)
        // The item's everyday menu rows, offered alongside its moves.
        fun quickActions(itemId: String): List<IconAction>
    }

    fun attach(view: View, itemId: String) {
        ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                IconActions.addTo(host, info, this@ItemMoveActions.host.quickActions(itemId))
                if (movesIcon(itemId)) {
                    val label = host.context.getString(R.string.a11y_move_item)
                    info.addAction(AccessibilityActionCompat(R.id.a11y_move_item, label))
                }
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                val moves = action == R.id.a11y_move_item && movesIcon(itemId)
                if (moves) this@ItemMoveActions.host.startMove(itemId)
                return moves || IconActions.perform(this@ItemMoveActions.host.quickActions(itemId), action) ||
                    super.performAccessibilityAction(host, action, args)
            }
        })
    }

    // A widget is moved and resized by dragging its frame. As actions: a
    // cell over in each direction, and a cell wider, narrower, taller or
    // shorter (from its right and bottom edges), each only where the grid
    // has room for it.
    fun attachWidget(view: View, itemId: String) {
        ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                IconActions.addTo(host, info, this@ItemMoveActions.host.quickActions(itemId))
                widgetChanges(itemId).forEach { change ->
                    info.addAction(AccessibilityActionCompat(change.action, host.context.getString(change.label)))
                }
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                val change = widgetChanges(itemId).firstOrNull { it.action == action }
                    ?: return IconActions.perform(this@ItemMoveActions.host.quickActions(itemId), action) ||
                        super.performAccessibilityAction(host, action, args)
                this@ItemMoveActions.host.placeWidget(itemId, change.rect) { placed ->
                    val context = host.context
                    val (row, column) = landed(change.rect)
                    val said = when {
                        !placed -> context.getString(R.string.a11y_no_room)
                        change.resizes -> context.getString(R.string.a11y_resized)
                        else -> context.getString(R.string.a11y_moved_to_cell, row, column)
                    }
                    this@ItemMoveActions.host.announce(said)
                }
                return true
            }
        })
    }

    private class WidgetChange(
        val action: Int,
        val label: Int,
        val rect: WorkspaceGeometry.CellRect,
        val resizes: Boolean
    )

    private fun widgetChanges(itemId: String): List<WidgetChange> {
        val state = host.state()
        val widget = movable(state, itemId)
            ?.takeIf { it.container == ContainerType.WORKSPACE } ?: return emptyList()
        val cols = state.prefs.gridCols
        val rows = state.prefs.gridRows
        val r = WorkspaceGeometry.itemRect(widget, cols, rows)
        val width = r.right - r.left
        val height = r.bottom - r.top
        fun moved(dx: Float, dy: Float) =
            WorkspaceGeometry.CellRect(r.left + dx, r.top + dy, r.right + dx, r.bottom + dy)
        return listOfNotNull(
            WidgetChange(R.id.a11y_move_left, R.string.a11y_move_left, moved(-1f, 0f), false).takeIf { r.left >= 1f },
            WidgetChange(R.id.a11y_move_right, R.string.a11y_move_right, moved(1f, 0f), false)
                .takeIf { r.right <= cols - 1f },
            WidgetChange(R.id.a11y_move_up, R.string.a11y_move_up, moved(0f, -1f), false).takeIf { r.top >= 1f },
            WidgetChange(R.id.a11y_move_down, R.string.a11y_move_down, moved(0f, 1f), false)
                .takeIf { r.bottom <= rows - 1f },
            WidgetChange(R.id.a11y_wider, R.string.a11y_wider, r.copy(right = r.right + 1f), true)
                .takeIf { r.right <= cols - 1f },
            WidgetChange(R.id.a11y_narrower, R.string.a11y_narrower, r.copy(right = r.right - 1f), true)
                .takeIf { width >= 2f },
            WidgetChange(R.id.a11y_taller, R.string.a11y_taller, r.copy(bottom = r.bottom + 1f), true)
                .takeIf { r.bottom <= rows - 1f },
            WidgetChange(R.id.a11y_shorter, R.string.a11y_shorter, r.copy(bottom = r.bottom - 1f), true)
                .takeIf { height >= 2f }
        )
    }

    // Nothing while the desktop is locked: it refuses a drag, and so these.
    private fun movable(state: LauncherUiState, itemId: String): LauncherItem? =
        state.model.items.firstOrNull { it.id == itemId }.takeUnless { state.prefs.desktopLocked }

    // A dock or desktop icon, on a desktop that isn't locked.
    private fun movesIcon(itemId: String): Boolean = movable(host.state(), itemId)?.let {
        it.itemType != ItemType.WIDGET && it.container in ICON_PLACES
    } == true

    companion object {
        private val ICON_PLACES = setOf(ContainerType.WORKSPACE, ContainerType.DOCK)

        // The row and column a widget's top left is said at, counted from one.
        fun landed(rect: WorkspaceGeometry.CellRect): Pair<Int, Int> =
            rect.top.roundToInt() + 1 to rect.left.roundToInt() + 1
    }
}
