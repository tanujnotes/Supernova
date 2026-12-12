package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.customview.widget.ExploreByTouchHelper

// The see-through layer a screen reader's Move item (#607) lays over the
// home screen or an open folder: each place the item can go is a spot to
// explore by touch or swipe to, saying where it is, and a double tap drops
// the item there. Laid over everything, it takes the taps meant for what is
// under it, so nothing launches while a spot is being picked. The layer
// itself offers a cancel and, where there are pages, a page turn.
@SuppressLint("ViewConstructor")
class PlacementOverlay(context: Context) : View(context) {

    // A place, by its rect on screen, what it says, and the drop.
    class Spot(val screen: Rect, val label: CharSequence, val pick: () -> Unit)

    // A page turn the layer offers as a scroll; true when the page turned.
    var onScroll: ((forward: Boolean) -> Boolean)? = null
    var onCancel: (() -> Unit)? = null
    var cancelLabel: CharSequence = ""

    private var spots: List<Spot> = emptyList()
    private val origin = IntArray(2)
    private val helper = SpotHelper()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        ViewCompat.setAccessibilityDelegate(this, helper)
    }

    fun show(spots: List<Spot>) {
        this.spots = spots
        helper.invalidateRoot()
    }

    // Puts the screen reader on the spot at index, to start from there.
    fun focus(index: Int) {
        if (index !in spots.indices) return
        helper.getAccessibilityNodeProvider(this)
            ?.performAction(index, AccessibilityNodeInfoCompat.ACTION_ACCESSIBILITY_FOCUS, null)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        helper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = true

    private fun localRect(spot: Spot): Rect {
        getLocationOnScreen(origin)
        return Rect(spot.screen).apply { offset(-origin[0], -origin[1]) }
    }

    private inner class SpotHelper : ExploreByTouchHelper(this@PlacementOverlay) {

        override fun getVirtualViewAt(x: Float, y: Float): Int {
            val index = spots.indexOfFirst { localRect(it).contains(x.toInt(), y.toInt()) }
            return if (index >= 0) index else INVALID_ID
        }

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            virtualViewIds.addAll(spots.indices)
        }

        override fun onPopulateNodeForVirtualView(virtualViewId: Int, node: AccessibilityNodeInfoCompat) {
            // A spot gone with a refresh still needs a node; an empty one.
            val spot = spots.getOrNull(virtualViewId)
            node.contentDescription = spot?.label ?: ""
            @Suppress("DEPRECATION")
            node.setBoundsInParent(spot?.let(::localRect) ?: Rect(0, 0, 1, 1))
            if (spot != null) {
                node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
                node.isClickable = true
            }
        }

        override fun onPerformActionForVirtualView(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
            val spot = spots.getOrNull(virtualViewId)?.takeIf { action == AccessibilityNodeInfoCompat.ACTION_CLICK }
            spot?.let {
                sendEventForVirtualView(virtualViewId, AccessibilityEvent.TYPE_VIEW_CLICKED)
                it.pick()
            }
            return spot != null
        }

        override fun onPopulateNodeForHost(node: AccessibilityNodeInfoCompat) {
            if (onScroll != null) {
                node.addAction(AccessibilityActionCompat.ACTION_SCROLL_FORWARD)
                node.addAction(AccessibilityActionCompat.ACTION_SCROLL_BACKWARD)
                node.isScrollable = true
            }
            if (onCancel != null) node.addAction(AccessibilityActionCompat(ACTION_CANCEL, cancelLabel))
        }

        override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean = when (action) {
            AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD -> onScroll?.invoke(true) ?: false
            AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD -> onScroll?.invoke(false) ?: false
            ACTION_CANCEL -> onCancel?.let { it(); true } ?: false
            else -> super.performAccessibilityAction(host, action, args)
        }
    }

    private companion object {
        val ACTION_CANCEL = com.supernova.launcher.R.id.a11y_cancel_move
    }
}
