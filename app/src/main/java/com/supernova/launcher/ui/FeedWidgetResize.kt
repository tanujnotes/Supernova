package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.supernova.launcher.feed.FeedCard

// Resizing a feed card's widget from the feed itself, as the home screen
// resizes one (widget/WidgetResizeFrame), but in height alone: a list has
// no columns to give, and the card is as wide as the feed already.
//
// The frame covers the whole page so a touch anywhere off its handles
// puts it away. A handle on each of the card's horizontal edges follows
// the finger - the bottom one grows the widget downwards, the top one
// upwards, with the list scrolled to hold the other edge still - and the
// height is stored when the finger lifts. It rides over the list,
// re-reading the card's place on every layout and scroll, so it stays on
// the card.
@SuppressLint("ViewConstructor")
class FeedWidgetResize(
    context: Context,
    private val list: RecyclerView,
    // The card's hosted widget view: what the handle resizes.
    private val widget: View,
    private val heights: IntRange,
    private val card: Card
) : View(context) {

    // What the frame does to the card it is on: the widget takes each
    // height as the finger moves, the last one is stored when it lifts,
    // and the feed is told when the frame goes.
    class Card(
        val onHeight: (Int) -> Unit,
        val onCommit: (Int) -> Unit,
        val onDismiss: () -> Unit
    )

    private val density = resources.displayMetrics.density
    private val handleRadius = HANDLE_RADIUS_DP * density
    private val grabBand = GRAB_BAND_DP * density
    private val corner = CORNER_DP * density

    // Two strokes, light over dark, and handles with a dark ring: a
    // widget may be white, black or anything between, and the frame has
    // to be seen on all of them.
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = SHADE_STROKE_DP * density
        color = SHADE_COLOR
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = OUTLINE_STROKE_DP * density
        color = OUTLINE_COLOR
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HANDLE_COLOR }
    private val handleRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = RING_STROKE_DP * density
        color = SHADE_COLOR
    }

    private val bounds = Rect()
    // The edge the drag in progress moves; null while nothing is held.
    private var edge: Edge? = null
    private var startY = 0f
    private var startHeight = 0

    private enum class Edge { TOP, BOTTOM }

    private val follow = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> invalidate() }

    private val scrolled = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = invalidate()
    }

    private var host: ViewGroup? = null

    fun show(pane: ViewGroup) {
        host = pane
        pane.addView(
            this,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        widget.addOnLayoutChangeListener(follow)
        list.addOnScrollListener(scrolled)
    }

    fun hide() {
        widget.removeOnLayoutChangeListener(follow)
        list.removeOnScrollListener(scrolled)
        (parent as? ViewGroup)?.removeView(this)
        host = null
        card.onDismiss()
    }

    // Where the widget sits on the page right now.
    private fun readBounds(): Boolean {
        val pane = host?.takeIf { widget.isShown && widget.height > 0 } ?: return false
        bounds.set(0, 0, widget.width, widget.height)
        // The frame covers the pane exactly, so the pane's coordinates
        // are its own.
        pane.offsetDescendantRectToMyCoords(widget, bounds)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        if (!readBounds()) return
        val inset = outlinePaint.strokeWidth / 2f
        val left = bounds.left + inset
        val top = bounds.top + inset
        val right = bounds.right - inset
        val bottom = bounds.bottom - inset
        canvas.drawRoundRect(left, top, right, bottom, corner, corner, shadePaint)
        canvas.drawRoundRect(left, top, right, bottom, corner, corner, outlinePaint)
        // One handle per edge the drag can move: the widget grows or
        // shrinks from whichever is pulled.
        val middle = bounds.centerX().toFloat()
        for (y in listOf(bounds.top.toFloat(), bounds.bottom.toFloat())) {
            canvas.drawCircle(middle, y, handleRadius, handlePaint)
            canvas.drawCircle(middle, y, handleRadius, handleRingPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val held = if (readBounds()) edgeAt(event.x, event.y) else null
                if (held == null) {
                    hide()
                    return true
                }
                edge = held
                startY = event.y
                startHeight = widget.height
            }
            MotionEvent.ACTION_MOVE -> edge?.let { held ->
                applyHeight(held, heightFor(held, event.y))
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> edge?.let { held ->
                edge = null
                val height = heightFor(held, event.y)
                applyHeight(held, height)
                card.onCommit(height)
            }
        }
        return true
    }

    // The top edge grows the widget upwards, so the list scrolls by what
    // it gained and the bottom edge stays where the finger is not.
    private fun applyHeight(held: Edge, height: Int) {
        val gained = height - widget.height
        card.onHeight(height)
        if (held == Edge.TOP && gained != 0) list.scrollBy(0, gained)
    }

    private fun heightFor(held: Edge, y: Float): Int {
        val travel = y - startY
        val raw = if (held == Edge.TOP) startHeight - travel else startHeight + travel
        return raw.toInt().coerceIn(heights.first, heights.last)
    }

    // The band around an edge a press still counts as taking it, either
    // side of it, as the home frame's edges are.
    private fun edgeAt(x: Float, y: Float): Edge? = when {
        x < bounds.left || x > bounds.right -> null
        y >= bounds.top - grabBand && y <= bounds.top + grabBand -> Edge.TOP
        y >= bounds.bottom - grabBand && y <= bounds.bottom + grabBand -> Edge.BOTTOM
        else -> null
    }

    companion object {
        // A feed card's widget resizes between these, as the retired
        // height stepper did.
        fun heightRange(context: Context): IntRange =
            context.dp(FeedCard.WIDGET_HEIGHT_MIN_DP)..context.dp(FeedCard.WIDGET_HEIGHT_MAX_DP)

        fun heightDp(context: Context, px: Int): Int =
            (px / context.resources.displayMetrics.density).toInt()
                .coerceIn(FeedCard.WIDGET_HEIGHT_MIN_DP, FeedCard.WIDGET_HEIGHT_MAX_DP)

        private const val HANDLE_RADIUS_DP = 9.5f
        private const val OUTLINE_STROKE_DP = 2f
        private const val SHADE_STROKE_DP = 5f
        private const val RING_STROKE_DP = 1.5f
        private const val GRAB_BAND_DP = 24f
        private const val CORNER_DP = 8f
        private const val OUTLINE_COLOR = 0xFFFFFFFF.toInt()
        private const val HANDLE_COLOR = 0xFFFFFFFF.toInt()
        // Under the white: what makes the frame readable on a white widget.
        private const val SHADE_COLOR = 0x80000000.toInt()
    }
}
