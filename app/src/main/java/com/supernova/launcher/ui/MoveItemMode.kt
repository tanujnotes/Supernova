package com.supernova.launcher.ui

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import com.supernova.launcher.R
import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.PlacementSpots
import com.supernova.launcher.data.PlacementSpots.Spot
import kotlin.math.roundToInt

// A screen reader's Move item on a home or dock icon (#607), as the
// reference launcher's accessible drag: the icon is picked up, every place
// on the page shown and in the dock it can go to becomes a spot that says
// where it is ("Row 2, Column 3", "Dock position 1", "Create folder with
// Maps"), and a double tap on one drops it there through the drag's own drop
// code and says where it landed. A scroll turns the page, past the last one
// onto a new page (MovePages, #616); Back, Home or the layer's Cancel put
// everything back as it was.
class MoveItemMode(private val root: ViewGroup, private val host: Host) {

    interface Host {
        fun state(): LauncherUiState
        // The page shown, counted from zero, and its canvas.
        val shownPage: Int
        val pageCount: Int
        fun pageCanvas(): ViewGroup?
        // Turns a page (MovePages.turn): shown hears the page once it is in
        // view; false when there is none.
        fun turnPage(forward: Boolean, shown: (Int) -> Unit): Boolean
        // The dock's slots shown, by rank.
        fun dockSlots(): List<Pair<Int, View>>
        fun canMergeIntoDock(itemId: String, rank: Int): Boolean
        // The drag's drops; false when the drop was refused.
        fun dropOnPage(itemId: String, drop: PageDrop): Boolean
        fun dropOnDock(itemId: String, rank: Int, merge: Boolean): Boolean
        // An icon's name as it is shown.
        fun labelOf(item: LauncherItem): String
        fun announce(text: CharSequence)
        // The move is over: dropped, from the home page it left (null for
        // the dock), or not (MovePages.ended).
        fun moveEnded(dropped: Boolean, fromPage: Int?)
    }

    // A drop on a page as a drag makes it: the cell, and the point let go
    // at in cells, the middle of an icon to join.
    class PageDrop(val page: Int, val cellX: Int, val cellY: Int, val rawCellX: Float, val rawCellY: Float)

    private var overlay: PlacementOverlay? = null
    private var itemId: String? = null
    // What the screen reader may visit under the layer, as it was.
    private val hidden = HashMap<View, Int>()

    val isActive: Boolean get() = overlay != null

    fun start(itemId: String) {
        cancel(silently = true)
        val item = item(itemId) ?: return
        this.itemId = itemId
        val layer = PlacementOverlay(root.context).apply {
            cancelLabel = context.getString(R.string.a11y_cancel_move)
            onCancel = { cancel() }
            onScroll = { forward -> turn(forward) }
        }
        overlay = layer
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            hidden[child] = child.importantForAccessibility
            child.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        root.addView(layer, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        // Laid over the dock and every panel's elevation.
        layer.translationZ = LAYER_Z
        host.announce(root.context.getString(R.string.a11y_moving, host.labelOf(item)))
        layer.post {
            refresh()
            // From where the icon is now, when that is in view.
            layer.focus(spots.indexOfFirst { PlacementSpots.isWhere(it, item) }.coerceAtLeast(0))
        }
    }

    // Puts everything back, the icon where it was, and takes away a page
    // the move added.
    fun cancel(silently: Boolean = false) {
        if (!close()) return
        host.moveEnded(dropped = false, fromPage = null)
        if (!silently) host.announce(root.context.getString(R.string.a11y_move_cancelled))
    }

    // The layer gone and the screen as the screen reader saw it; false when
    // no move was under way.
    private fun close(): Boolean {
        val layer = overlay ?: return false
        overlay = null
        itemId = null
        root.removeView(layer)
        hidden.forEach { (view, mode) -> view.importantForAccessibility = mode }
        hidden.clear()
        return true
    }

    private var spots: List<Spot> = emptyList()

    private fun item(id: String): LauncherItem? =
        host.state().takeUnless { it.prefs.desktopLocked }?.model?.items?.firstOrNull { it.id == id }

    private fun refresh() {
        val layer = overlay ?: return
        val item = itemId?.let(::item) ?: return cancel(silently = true)
        val state = host.state()
        val page = host.shownPage
        val cols = state.prefs.gridCols
        val rows = state.prefs.gridRows
        val onPage = PlacementSpots.page(state.model, item, page, cols, rows)
        val slots = host.dockSlots()
        val inDock = if (state.prefs.dockEnabled) {
            PlacementSpots.dock(state.model, item, slots.map { it.first }) { host.canMergeIntoDock(item.id, it) }
        } else {
            emptyList()
        }
        val canvas = host.pageCanvas()?.screenRect()
        val placed = onPage.mapNotNull { spot -> canvas?.let { spot to placed(item, spot, it, cols, rows) } } +
            inDock.mapNotNull { spot ->
                slots.firstOrNull { it.first == spot.rank }?.second?.let { spot to placed(item, spot, it.screenRect()) }
            }
        spots = placed.map { it.first }
        layer.show(placed.map { it.second })
    }

    private fun placed(item: LauncherItem, spot: Spot, canvas: Rect, cols: Int, rows: Int): PlacementOverlay.Spot {
        val cellW = canvas.width() / cols.toFloat()
        val cellH = canvas.height() / rows.toFloat()
        fun cellBox(x: Float, y: Float) = Rect(
            (canvas.left + x * cellW).roundToInt(), (canvas.top + y * cellH).roundToInt(),
            (canvas.left + (x + 1) * cellW).roundToInt(), (canvas.top + (y + 1) * cellH).roundToInt()
        )
        val context = root.context
        return when (spot) {
            is PlacementSpots.Cell -> PlacementOverlay.Spot(
                cellBox(spot.cellX.toFloat(), spot.cellY.toFloat()),
                context.getString(R.string.a11y_spot_cell, spot.row, spot.column)
            ) {
                drop(context.getString(R.string.a11y_moved_to_cell, spot.row, spot.column)) {
                    host.dropOnPage(
                        item.id, PageDrop(spot.page, spot.cellX, spot.cellY, spot.cellX + HALF, spot.cellY + HALF)
                    )
                }
            }
            is PlacementSpots.Join -> {
                val name = host.labelOf(spot.target)
                val (say, said) = joinWords(spot.intoFolder, name)
                PlacementOverlay.Spot(cellBox(spot.centerX - HALF, spot.centerY - HALF), say) {
                    drop(said) {
                        host.dropOnPage(
                            item.id,
                            PageDrop(spot.page, spot.target.cellX, spot.target.cellY, spot.centerX, spot.centerY)
                        )
                    }
                }
            }
            else -> error("not a page spot: $spot")
        }
    }

    private fun placed(item: LauncherItem, spot: PlacementSpots.Dock, box: Rect): PlacementOverlay.Spot {
        val context = root.context
        val target = spot.target
        val (say, said) = if (target == null) {
            context.getString(R.string.a11y_spot_dock, spot.position) to
                context.getString(R.string.a11y_moved_to_dock, spot.position)
        } else {
            joinWords(spot.intoFolder, host.labelOf(target))
        }
        return PlacementOverlay.Spot(box, say) {
            drop(said) { host.dropOnDock(item.id, spot.rank, merge = target != null) }
        }
    }

    // What a join spot says, and what is said once the icon is in.
    private fun joinWords(intoFolder: Boolean, target: String): Pair<String, String> {
        val context = root.context
        return if (intoFolder) {
            context.getString(R.string.a11y_spot_into_folder, target) to
                context.getString(R.string.a11y_added_to_folder, target)
        } else {
            context.getString(R.string.a11y_spot_new_folder, target) to
                context.getString(R.string.a11y_folder_created, target)
        }
    }

    private fun drop(said: String, run: () -> Boolean) {
        val from = itemId?.let(::item)?.takeIf { it.container == ContainerType.WORKSPACE }?.page
        close()
        val dropped = run()
        host.announce(if (dropped) said else root.context.getString(R.string.a11y_no_room))
        host.moveEnded(dropped, from)
    }

    private fun turn(forward: Boolean): Boolean = host.turnPage(forward) { page ->
        val layer = overlay ?: return@turnPage
        host.announce(root.context.getString(R.string.page_desc, page + 1, host.pageCount))
        // Once the page turned to is laid out.
        layer.postDelayed({ refresh() }, PAGE_SETTLE_MS)
    }

    private companion object {
        const val HALF = 0.5f
        const val LAYER_Z = 1000f
        const val PAGE_SETTLE_MS = 150L
    }
}
