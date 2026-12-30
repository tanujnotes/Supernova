package com.supernova.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.graphics.withClip

// The dock's bar. Its background (or blur) fills its bounds; the inset and
// behind-nav options move and size the bar itself. While its pages move
// (DockSlide), its slots are held inside that background, so an icon slides
// in and out at the background's edge (#606). A dock at rest isn't clipped:
// a badge, a label or a large icon that pokes out of it still does.
class DockBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    // Keep a real hit target for every rank. Widgets share a canvas
    // above the slots, so they can span several without sizing the dock.
    val slots = LinearLayout(context).apply {
        clipChildren = false
        clipToPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }
    val widgets = WorkspaceCanvas(context).apply { dockRow = true }

    init {
        addView(slots, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(widgets, LayoutParams(LayoutParams.MATCH_PARENT, 0, Gravity.CENTER_VERTICAL))
    }

    var sideLabelHeightPx = 0
    val vertical: Boolean get() = slots.orientation == LinearLayout.VERTICAL

    fun arrange(asColumn: Boolean, rowHeight: Int) {
        slots.orientation = if (asColumn) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        slots.layoutParams = slots.layoutParams.apply {
            height = if (asColumn) LayoutParams.MATCH_PARENT else LayoutParams.WRAP_CONTENT
        }
        widgets.layoutParams = widgets.layoutParams.apply {
            height = if (asColumn) LayoutParams.MATCH_PARENT else rowHeight
        }
    }

    // Rank zero stays nearest the bottom when the phone turns on its side.
    fun addSlot(slot: View) {
        if (vertical) {
            slots.addView(slot, 0, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            slots.addView(slot, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
    }

    fun axis(count: Int) = DockAxis(count, vertical, layoutDirection == LAYOUT_DIRECTION_RTL)

    inline fun forEachItem(action: (View) -> Unit) {
        for (i in 0 until slots.childCount) {
            val slot = slots.getChildAt(i) as ViewGroup
            for (c in 0 until slot.childCount) action(slot.getChildAt(c))
        }
        for (i in 0 until widgets.childCount) action(widgets.getChildAt(i))
    }

    // The background's corner radii in px, [TL, TR, BR, BL]; zeros for a
    // square background or none.
    var corners: FloatArray = FloatArray(CORNERS)
        set(value) {
            if (field.contentEquals(value)) return
            field = value.copyOf()
            shape = null
            if (clipping) invalidate()
        }

    // Whether the slots are held inside the background: on while a page turn
    // or a drag moves them.
    var clipping = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private var shape: Path? = null

    // The background's shape in the bar's coordinates. A moving page only
    // crosses its sides, so above and below it, where its edge runs straight,
    // it stays open: what pokes out of the dock at rest pokes out moving too.
    fun slideClip(): Path = shape ?: buildShape().also { shape = it }

    private fun buildShape(): Path {
        val w = width.toFloat()
        val h = height.toFloat()
        val most = minOf(w, h) / 2f
        val r = corners.map { it.coerceIn(0f, most) }
        val tl = r.first()
        val tr = r[1]
        val br = r[2]
        val bl = r.last()
        val radii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
        val path = Path().apply { addRoundRect(0f, 0f, w, h, radii, Path.Direction.CW) }
        val reach = maxOf(w, h)
        if (w - tr > tl) {
            path.op(Path().apply { addRect(tl, -reach, w - tr, h / 2f, Path.Direction.CW) }, Path.Op.UNION)
        }
        if (w - br > bl) {
            path.op(Path().apply { addRect(bl, h / 2f, w - br, h + reach, Path.Direction.CW) }, Path.Op.UNION)
        }
        return path
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shape = null
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (clipping) canvas.withClip(slideClip()) { super.dispatchDraw(this) } else super.dispatchDraw(canvas)
    }

    private companion object {
        const val CORNERS = 4
    }
}
