package com.supernova.launcher.ui

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.recyclerview.widget.RecyclerView
import com.supernova.launcher.R
import com.supernova.launcher.data.PlacementSpots

// Move item on an app in an open home or dock folder (#607): each place in
// the folder is a spot saying "Position 2 of 6", and a double tap puts the
// app there, the others keeping their order around it, as a drag inside the
// card does. A scroll turns the folder's page; Cancel, or the folder
// closing, leaves the order as it was.
object FolderMoveMode {

    // content: the folder window's root; grid: its members; from: the app's
    // place now. pick runs with the place picked, counted from zero.
    fun start(content: ViewGroup, grid: RecyclerView, label: String, from: Int, pick: (Int) -> Unit) {
        val context = content.context
        val count = grid.adapter?.itemCount ?: 0
        val hidden = (0 until content.childCount).map { content.getChildAt(it) }
            .associateWith { it.importantForAccessibility }
        val layer = PlacementOverlay(context)
        var shown = emptyList<Int>()
        lateinit var listener: RecyclerView.OnScrollListener
        fun close() {
            grid.removeOnScrollListener(listener)
            content.removeView(layer)
            hidden.forEach { (view, mode) -> view.importantForAccessibility = mode }
        }
        fun refresh() {
            val places = PlacementSpots.folder(count)
            val tiles = (0 until grid.childCount).map(grid::getChildAt)
                .mapNotNull { tile -> places.getOrNull(grid.getChildAdapterPosition(tile))?.let { tile to it } }
            shown = tiles.map { it.second.index }
            layer.show(
                tiles.map { (tile, place) ->
                    PlacementOverlay.Spot(
                        tile.screenRect(), context.getString(R.string.a11y_spot_position, place.position, count)
                    ) {
                        close()
                        pick(place.index)
                        content.announceForAccessibility(
                            context.getString(R.string.a11y_moved_to_position, place.position, count)
                        )
                    }
                }
            )
        }
        // A page scroll can lay out both pages, then snap again on idle.
        // Only expose destinations from the final settled layout.
        fun refreshAtRest() {
            grid.post {
                if (layer.parent === content && grid.scrollState == RecyclerView.SCROLL_STATE_IDLE) refresh()
            }
        }
        listener = object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) refreshAtRest() else layer.show(emptyList())
            }
        }
        grid.addOnScrollListener(listener)
        layer.cancelLabel = context.getString(R.string.a11y_cancel_move)
        layer.onCancel = {
            close()
            content.announceForAccessibility(context.getString(R.string.a11y_move_cancelled))
        }
        layer.onScroll = { forward ->
            val action = if (forward) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            grid.performAccessibilityAction(action, null).also { turned ->
                if (turned && grid.scrollState == RecyclerView.SCROLL_STATE_IDLE) refreshAtRest()
            }
        }
        hidden.keys.forEach { it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        content.addView(layer, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        layer.translationZ = LAYER_Z
        layer.announceForAccessibility(context.getString(R.string.a11y_moving, label))
        layer.post {
            refresh()
            layer.focus(shown.indexOf(from).coerceAtLeast(0))
        }
    }

    private const val LAYER_Z = 1000f
}
