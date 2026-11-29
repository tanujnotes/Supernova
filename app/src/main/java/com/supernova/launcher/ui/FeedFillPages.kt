package com.supernova.launcher.ui

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SnapHelper
import com.supernova.launcher.feed.CardFill
import com.supernova.launcher.feed.FillSnap
import com.supernova.launcher.widget.SupernovaWidgetHostView

// "Fullscreen" cards in the feed list: their widget is sized to the
// list's whole box, padding included (CardViewBinder.fillSpace), so the
// widget alone is on the screen - the status bar goes too, which the
// activity does. They are bound again when that box changes (rotation, a
// resize, the bottom inset), and the list snaps to them as it settles
// (FillSnap). Normal cards scroll freely; with no full-page card the snap
// never targets anything.
//
// The search pill rides over the list's top. Rows leave room for it, a
// full-page card does not, and the feed opens on such a card (which the
// feed keeps last) with everything above it scrolled off: a swipe down
// brings the cards, and in the end the pill, back in with the card's top
// edge, and letting go snaps the card back to the whole screen.
class FeedFillPages(
    private val adapter: FeedAdapter,
    private val binder: CardViewBinder,
    // A card is being dragged to a new place: no snapping under it.
    private val cardHeld: () -> Boolean,
    // The corner radius a widget has on this launcher, which a card
    // pulled off the screen rounds up to.
    private val cornerRadiusPx: () -> Float = { 0f }
) {
    private var applied: CardFill.Box? = null
    // The way the list last moved: towards later items or back.
    private var forward = true
    // The list's own gap below the last row, and the room the search pill
    // takes over the list's top, its gap included.
    private var edgeBottom = 0
    private var headerSpace = 0
    private var attached: RecyclerView? = null
    private var header: View? = null
    // The drag began with the pill in: it ends on the full-page card,
    // whole screen or pill, and never flings past it.
    private var revealing = false

    // A full-page card has the whole screen right now: the status bar is
    // away only while that holds, so scrolling off the card brings it
    // back and snapping onto the card takes it away again.
    private var covered = false
    // Only changes are reported; the feed takes the opening state from
    // the cards themselves, so the status bar does not flash in and out
    // while the first layout settles.
    var onCovered: ((Boolean) -> Unit)? = null

    // The list's top and bottom gaps (the system bars among them) ride on
    // the rows instead of the list's padding, so a full-page card, which
    // takes no gap, rests against the screen's edges and not inside them.
    // headerSpace is what the search pill covers, its gap under it
    // included: every first row starts below that, a full-page card as
    // well, and that card is scrolled past it (showFirstPage) so only the
    // widget is on the screen.
    fun setEdgeGaps(bottom: Int, header: Int) {
        if (bottom == edgeBottom && header == headerSpace) return
        edgeBottom = bottom
        headerSpace = header
        attached?.let { list ->
            if (list.isComputingLayout) {
                list.post { list.invalidateItemDecorations() }
            } else {
                list.invalidateItemDecorations()
            }
        }
        syncHeader()
    }

    fun attach(list: RecyclerView, headerRow: View) {
        attached = list
        header = headerRow
        binder.fillSpace = { fillBox(list) }
        (list as? FeedRecyclerView)?.fullPageRow = { row -> isFill(list.getChildAdapterPosition(row)) }
        list.addItemDecoration(Gaps())
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val space = fillBox(list)
            if (space != applied) {
                applied = space
                // Not from inside this layout pass.
                list.post(::rebindFilled)
            }
            resizeFilled(list)
        }
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) forward = dy > 0
                syncHeader()
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, state: Int) {
                when (state) {
                    RecyclerView.SCROLL_STATE_DRAGGING -> revealing = revealOf(recyclerView) != null
                    RecyclerView.SCROLL_STATE_IDLE -> revealing = false
                    else -> Unit
                }
            }
        })
        Snap().attachToRecyclerView(list)
    }

    // The page opened: the full-page card, which the feed keeps last,
    // takes the whole screen at once, with the cards above it and the
    // search pill a scroll up away.
    // To the fullscreen page: on opening, at once, with the page already
    // there in the first frame; after a card is made fullscreen, by
    // travelling, which carries the look with it - the gaps close and
    // the corners square off on the way in (syncHeader).
    fun showFillPage(smooth: Boolean = false) {
        val position = adapter.rowsShown.indices.firstOrNull(::isFill) ?: return
        val list = attached ?: return
        (list.layoutManager as? LinearLayoutManager)?.let { lm ->
            if (smooth) {
                val scroller = object : LinearSmoothScroller(list.context) {
                    override fun getVerticalSnapPreference(): Int = SNAP_TO_START
                }
                scroller.targetPosition = position
                lm.startSmoothScroll(scroller)
            } else {
                lm.scrollToPositionWithOffset(position, 0)
                list.post {
                    lm.findViewByPosition(position)
                        ?.let { card -> if (card.top != 0) list.scrollBy(0, card.top) }
                    syncHeader()
                }
            }
        }
    }

    // The pill follows the full-page card over the top edge: off the screen
    // while the card has it, sliding back in on the card's top edge as the
    // card is pulled down. Any other card leaves the pill where it is.
    // Whether such a card has the whole screen goes out as well, for the
    // status bar to follow (FeedController).
    private fun syncHeader() {
        val view = header ?: return
        val list = attached
        val lm = list?.layoutManager
        val onScreen = if (lm == null) {
            emptyList()
        } else {
            (0 until lm.childCount).mapNotNull { lm.getChildAt(it) }
                .filter { it.bottom > 0 && isFill(lm.getPosition(it)) }
        }
        if (headerSpace > 0) {
            val offset = onScreen.minOfOrNull { it.top - headerSpace }?.coerceIn(-headerSpace, 0) ?: 0
            view.translationY = offset.toFloat()
        }
        // A full-page card is the bare screen while it has it, and a card
        // like any other once it is pulled off it: as it comes down its
        // widget takes the feed's gaps and its corners round off, and
        // going back it gives them up again. Driven by where the card
        // stands, so the drag and the snap that follows animate it.
        if (list != null) {
            val gap = list.context.dp(CardViewBinder.CARD_GAP_DP).toFloat()
            onScreen.forEach { row ->
                val widget = widgetIn(row) as? SupernovaWidgetHostView ?: return@forEach
                val pulled =
                    if (headerSpace > 0) (row.top.toFloat() / headerSpace).coerceIn(0f, 1f) else 0f
                widget.cardInset = SupernovaWidgetHostView.CardInset(
                    x = list.paddingLeft * pulled,
                    y = gap * pulled,
                    radius = cornerRadiusPx() * pulled
                )
            }
        }
        setCovered(list != null && onScreen.any { it.top <= 0 && it.bottom >= list.height })
    }

    // The full-page card has the screen edge to edge, or it no longer has:
    // told once per change, never per scrolled pixel.
    private fun setCovered(value: Boolean) {
        if (value == covered) return
        covered = value
        onCovered?.invoke(value)
    }

    // A full-page card standing down from the screen's top, near enough
    // that a release should put it back: the first card all the way down
    // to the pill fully in (the pill is its other rest), any other only
    // while the pull is small - past that the feed is being scrolled to
    // the cards above, and that is left alone.
    private fun revealOf(list: RecyclerView): View? {
        val lm = (list.layoutManager as? LinearLayoutManager)?.takeIf { headerSpace > 0 } ?: return null
        return (0 until lm.childCount)
            .mapNotNull { lm.getChildAt(it) }
            .filter { isFill(lm.getPosition(it)) }
            .firstOrNull { child ->
                val reach = if (lm.getPosition(child) == 0) headerSpace else headerSpace / 2
                child.top in 1..reach
            }
    }

    // Every laid-out full-page row is the list's height, now and after
    // any later layout: a row bound while the list was another size (or
    // before it had one) is put right on the next pass.
    private fun resizeFilled(list: RecyclerView) {
        for (index in 0 until list.childCount) {
            val child = list.getChildAt(index)
            val params = child.layoutParams
            if (!isFill(list.getChildAdapterPosition(child)) || params.height == list.height) continue
            params.height = list.height
            child.layoutParams = params
        }
    }

    private fun rebindFilled() {
        adapter.rowsShown.forEachIndexed { index, row ->
            if (row is FeedAdapter.Row.Custom && row.card.fillPage) adapter.notifyItemChanged(index)
        }
    }

    private fun isFill(position: Int): Boolean =
        (adapter.rowsShown.getOrNull(position) as? FeedAdapter.Row.Custom)?.card?.fillPage == true

    private fun fillBox(list: RecyclerView) = CardFill.Box(
        list.width,
        list.height,
        list.paddingLeft,
        list.paddingTop,
        list.paddingRight,
        list.paddingBottom
    )

    private inner class Gaps : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(
            outRect: Rect,
            view: View,
            parent: RecyclerView,
            state: RecyclerView.State
        ) {
            val position = parent.getChildAdapterPosition(view)
            if (position == RecyclerView.NO_POSITION) return
            // The first row clears the pill and its gap, a full-page card
            // like any other. Lower down, a full-page card stands off the
            // card before it by the gap any two cards have: its own row
            // has no margins, so the space is given here.
            outRect.top = when {
                position == 0 -> headerSpace
                isFill(position) -> parent.context.dp(CardViewBinder.CARD_GAP_DP)
                else -> 0
            }
            outRect.bottom = if (position == state.itemCount - 1 && !isFill(position)) edgeBottom else 0
        }
    }

    private inner class Snap : SnapHelper() {

        private fun rows(lm: RecyclerView.LayoutManager): List<Pair<FillSnap.Row, View>> =
            (0 until lm.childCount).mapNotNull { lm.getChildAt(it) }.map { child ->
                val position = lm.getPosition(child)
                val fill = isFill(position)
                FillSnap.Row(position, top(child, fill), bottom(child, fill), fill) to child
            }

        // A row's page box: the view itself plus its gaps. A full-page card
        // has no gaps and is as tall as the whole list, so its box is one
        // page exactly and snapping it to the list's top edge puts the
        // widget on the whole screen. Read off the view, never its
        // decorated edges: the room the first row leaves for the search
        // pill is a decoration, and that room is what the page scrolls
        // through to reach the screen's top.
        private fun top(child: View, fill: Boolean): Int =
            child.top - if (fill) 0 else gaps(child).first

        private fun bottom(child: View, fill: Boolean): Int =
            child.bottom + if (fill) 0 else gaps(child).second

        private fun gaps(child: View): Pair<Int, Int> {
            val margins = child.layoutParams as? ViewGroup.MarginLayoutParams
            return (margins?.topMargin ?: 0) to (margins?.bottomMargin ?: 0)
        }

        override fun calculateDistanceToFinalSnap(lm: RecyclerView.LayoutManager, targetView: View): IntArray {
            val position = lm.getPosition(targetView)
            val fill = isFill(position)
            return intArrayOf(0, top(targetView, fill) - lm.paddingTop - resting(targetView, position))
        }

        // Where a snapped row comes to rest below the list's top edge. The
        // whole screen (0) for every full-page card, except the first one
        // pulled down past half the pill: that settles with the pill fully
        // in, so a reveal is never left half way.
        private fun resting(child: View, position: Int): Int {
            if (position != 0 || headerSpace <= 0 || !isFill(position)) return 0
            return if (child.top >= headerSpace / 2) headerSpace else 0
        }

        // The first card pulled part way down, with the pill half in: a
        // release settles it, whichever way it was going. A drag that
        // began that way settles on the card wherever it got to, so the
        // pill is put away by going back to the whole screen.
        private fun revealed(lm: RecyclerView.LayoutManager): View? {
            val list = attached ?: return null
            val first = (lm as? LinearLayoutManager)?.takeIf { isFill(0) }?.findViewByPosition(0)
            return revealOf(list) ?: first?.takeIf { revealing }
        }

        override fun findSnapView(lm: RecyclerView.LayoutManager): View? {
            if (!cardHeld()) revealed(lm)?.let { return it }
            val rows = if (cardHeld()) emptyList() else rows(lm)
            val target = FillSnap.settleTarget(
                rows.map { it.first }, lm.paddingTop, lm.height - lm.paddingTop - lm.paddingBottom,
                forward, ::isFill
            )
            return rows.firstOrNull { it.first == target }?.second
        }

        override fun findTargetSnapPosition(lm: RecyclerView.LayoutManager, velocityX: Int, velocityY: Int): Int {
            val rows = rows(lm).map { it.first }
            // Nothing to snap to: the fling is the list's own, as always.
            // A fling that began with the pill in is the exception: it ends
            // on the full-page card it came from, never past it.
            return when {
                cardHeld() -> RecyclerView.NO_POSITION
                revealing -> 0
                rows.isEmpty() || adapter.rowsShown.indices.none(::isFill) -> RecyclerView.NO_POSITION
                else -> flingTarget(lm, rows, calculateScrollDistance(velocityX, velocityY)[1])
            }
        }

        private fun flingTarget(lm: RecyclerView.LayoutManager, rows: List<FillSnap.Row>, distance: Int): Int {
            val density = lm.getChildAt(0)?.resources?.displayMetrics?.density ?: 1f
            val frame = FillSnap.Frame(rows, lm.itemCount, ::isFill, lm.paddingTop, (TOLERANCE_DP * density).toInt())
            val target = FillSnap.flingTarget(frame, distance)
            return if (target == FillSnap.NONE) RecyclerView.NO_POSITION else target
        }
    }

    private companion object {
        const val TOLERANCE_DP = 2
    }
}

// The hosted widget inside a card's row, if it has one.
fun widgetIn(view: View): View? = when {
    view is android.appwidget.AppWidgetHostView -> view
    view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { widgetIn(view.getChildAt(it)) }
    else -> null
}
