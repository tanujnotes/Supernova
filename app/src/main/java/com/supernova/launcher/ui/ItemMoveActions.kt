package com.supernova.launcher.ui

import android.os.Bundle
import android.view.View
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import com.supernova.launcher.R
import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.WorkspaceGeometry

// Moving a home screen icon is a long-press and a drag, which a screen
// reader or a switch can't perform. Each dock and desktop item offers Move
// item instead (among the host's quickActions), which lets it pick the spot
// (MoveItemMode), as the reference launcher's does (#607). Widgets also
// offer resize actions. Only build the list when a service asks for it.
class ItemMoveActions(private val host: Host) {

    interface Host {
        fun state(): LauncherUiState
        // A widget's new cells; done says whether there was room for them.
        fun placeWidget(itemId: String, rect: WorkspaceGeometry.CellRect, done: (Boolean) -> Unit)
        fun announce(text: CharSequence)
        // The item's everyday menu rows (IconActionPlan), Move item first.
        fun quickActions(itemId: String): List<IconAction>
    }

    // Move item leads the icon's actions (the host's quickActions), as it
    // leads its menu's everyday rows (#615).
    fun attach(view: View, itemId: String) = IconActions.attach(view) { host.quickActions(itemId) }

    // Resize from the right and bottom edges, one cell at a time.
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
                    val message = if (placed) R.string.a11y_resized else R.string.a11y_no_room
                    this@ItemMoveActions.host.announce(host.context.getString(message))
                }
                return true
            }
        })
    }

    private class WidgetChange(
        val action: Int,
        val label: Int,
        val rect: WorkspaceGeometry.CellRect
    )

    private fun widgetChanges(itemId: String): List<WidgetChange> {
        val state = host.state()
        val widget = movable(state, itemId) ?: return emptyList()
        val dock = widget.container == ContainerType.DOCK
        val cols = if (dock) state.prefs.dockCount else state.prefs.gridCols
        val rows = if (dock) 1 else state.prefs.gridRows
        val r = if (dock) {
            WorkspaceGeometry.cellRect(widget.rank % cols, 0, widget.spanX, 1)
        } else WorkspaceGeometry.itemRect(widget, cols, rows)
        val width = r.right - r.left
        val height = r.bottom - r.top
        return listOfNotNull(
            WidgetChange(R.id.a11y_wider, R.string.a11y_wider, r.copy(right = r.right + 1f))
                .takeIf { r.right <= cols - 1f },
            WidgetChange(R.id.a11y_narrower, R.string.a11y_narrower, r.copy(right = r.right - 1f))
                .takeIf { width >= 2f },
            WidgetChange(R.id.a11y_taller, R.string.a11y_taller, r.copy(bottom = r.bottom + 1f))
                .takeIf { r.bottom <= rows - 1f },
            WidgetChange(R.id.a11y_shorter, R.string.a11y_shorter, r.copy(bottom = r.bottom - 1f))
                .takeIf { height >= 2f }
        )
    }

    // Nothing while the desktop is locked: it refuses a drag, and so these.
    private fun movable(state: LauncherUiState, itemId: String): LauncherItem? =
        state.model.items.firstOrNull { it.id == itemId }.takeUnless { state.prefs.desktopLocked }
}
