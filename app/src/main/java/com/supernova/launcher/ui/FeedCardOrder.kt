package com.supernova.launcher.ui

import android.graphics.Canvas
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.supernova.launcher.R
import com.supernova.launcher.data.Pref
import com.supernova.launcher.feed.FeedOrder
import kotlin.math.abs

// The feed's cards put in the user's own order (#150): a long-press picks a
// card up and a drag moves it (FeedCardDrag).
class FeedCardOrder(
    private val adapter: FeedAdapter,
    private val viewModel: LauncherViewModel
) {

    // A dragged card came to rest: after the card above it, or else
    // before the one below.
    fun dropped(key: String) {
        val rows = adapter.rowsShown
        val at = rows.indexOfFirst { it.key == key }
        if (at < 0) return
        val above = rows.getOrNull(at - 1)?.key
        val below = rows.getOrNull(at + 1)?.key
        when {
            above != null -> placeNextTo(key, above, after = true)
            below != null -> placeNextTo(key, below, after = false)
        }
    }

    // Stores `key` right before or after `target` in the full order (hidden
    // built-ins and disabled cards keep their places around them).
    private fun placeNextTo(key: String, target: String, after: Boolean) {
        val order = FeedOrder.resolve(viewModel.feedOrder(), viewModel.feedCards().map { it.id })
        val moved = FeedOrder.move(order, key, target, after)
        if (moved != order) viewModel.setFeedOrder(moved)
    }

    // The held card's menu, at the point it was held. A custom card's is
    // the binder's (Edit, Resize, Fullscreen, Remove); a ready-made card's
    // has only Remove, which turns it off, with an Undo.
    fun openMenu(holder: RecyclerView.ViewHolder, key: String, at: android.graphics.PointF?) {
        if (adapter.openCardMenu(holder, at)) return
        val pref = when (key) {
            FeedOrder.MEDIA -> Pref.feedShowMedia
            FeedOrder.CALENDAR -> Pref.feedShowCalendar
            FeedOrder.CONTACTS -> Pref.feedShowContacts
            else -> return
        }
        val anchor = holder.itemView
        val label = anchor.context.getString(R.string.card_menu_remove)
        val remove = ChoiceMenu.Action(label, MenuIcon.Glyph(R.drawable.ic_menu_remove_item)) {
            viewModel.set(pref, false)
            com.google.android.material.snackbar.Snackbar
                .make(anchor.rootView, R.string.card_removed, com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                .setAction(R.string.undo) { viewModel.set(pref, true) }
                .show()
        }
        ChoiceMenu.showActions(anchor, viewModel.state.value.prefs, listOf(remove), at)
    }
}

// Long-press to pick a card up: its menu opens at once, under the finger,
// and a drag from there takes the menu away and moves the card instead.
// Letting go puts the card down; the order is stored then.
class FeedCardDrag(
    private val adapter: FeedAdapter,
    private val viewModel: LauncherViewModel,
    private val order: FeedCardOrder,
    // The card is down and settled: rows held back while it was up can come.
    private val onSettled: () -> Unit
) : ItemTouchHelper.Callback() {

    // A card is in the hand (picked up and not yet settled).
    var holding = false
        private set
    private var heldKey: String? = null
    // Rows changed places under it.
    private var reordered = false
    // The finger moved it at all; a still card opens its menu.
    private var travelled = false
    private var touchSlop = 0
    // A card was picked up during the current touch.
    private var liftedThisTouch = false
    // Where that touch went down.
    private val press = android.graphics.PointF()

    // ItemTouchHelper only takes the touch over on a move once a card is up,
    // so a finger lifted dead still left the release with whatever was
    // under it: a widget or the app tile took it as a tap and launched,
    // and the card's menu then opened over the app. Once a card is up, the
    // release is the feed's: what was under the finger gets a cancel. Added
    // after the helper's own listener, so the helper still sees it first.
    private val keepRelease = object : RecyclerView.SimpleOnItemTouchListener() {
        override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                liftedThisTouch = false
                // Where the card's menu will open: the finger, in window
                // coordinates, not the card's edge.
                val location = IntArray(2).also(rv::getLocationInWindow)
                press.set(location[0] + e.x, location[1] + e.y)
            }
            return liftedThisTouch && e.actionMasked == MotionEvent.ACTION_UP
        }
    }

    fun attach(recycler: RecyclerView) {
        touchSlop = ViewConfiguration.get(recycler.context).scaledTouchSlop
        ItemTouchHelper(this).attachToRecyclerView(recycler)
        recycler.addOnItemTouchListener(keepRelease)
    }

    // Cards move, up and down; the Add card button doesn't.
    override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
        val row = adapter.rowsShown.getOrNull(viewHolder.bindingAdapterPosition)
        return if (row?.key == null) 0 else makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)
    }

    override fun canDropOver(
        recyclerView: RecyclerView,
        current: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean {
        val rows = adapter.rowsShown
        val held = rows.getOrNull(current.bindingAdapterPosition)
        val over = rows.getOrNull(target.bindingAdapterPosition)
        return held?.key != null && over?.key != null
    }

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean {
        adapter.moveRow(viewHolder.bindingAdapterPosition, target.bindingAdapterPosition)
        reordered = true
        return true
    }

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

    override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
        super.onSelectedChanged(viewHolder, actionState)
        if (actionState != ItemTouchHelper.ACTION_STATE_DRAG || viewHolder == null) return
        holding = true
        liftedThisTouch = true
        heldKey = adapter.rowsShown.getOrNull(viewHolder.bindingAdapterPosition)?.key
        reordered = false
        travelled = false
        val view = viewHolder.itemView
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        // The menu is up as soon as the card is held, with no wait for the
        // finger: move it and the menu goes, and the drag has the card.
        heldKey?.let { order.openMenu(viewHolder, it, press) }
        // The same small growth whatever the card's size: a fraction of a
        // tall card is a lot of pixels. A fullscreen card is left alone
        // altogether - it is the screen, and there is nothing around it
        // for a lift or a fade to read against.
        if (!heldIsFullscreen(viewHolder)) {
            val lift = 1f + view.dp(LIFT_DP).toFloat() / maxOf(view.width, view.height).coerceAtLeast(1)
            view.animate().scaleX(lift).scaleY(lift).alpha(HELD_ALPHA)
                .setDuration(Animations.duration(viewModel.state.value.prefs, LIFT_MS)).start()
        }
        // Neighbours slide aside rather than jump while a card is held; the
        // feed has no item animations otherwise.
        (view.parent as? RecyclerView)?.itemAnimator = DefaultItemAnimator()
    }

    private fun heldIsFullscreen(viewHolder: RecyclerView.ViewHolder): Boolean =
        (adapter.rowsShown.getOrNull(viewHolder.bindingAdapterPosition) as? FeedAdapter.Row.Custom)
            ?.card?.fillPage == true

    override fun onChildDraw(
        c: Canvas,
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        dX: Float,
        dY: Float,
        actionState: Int,
        isCurrentlyActive: Boolean
    ) {
        super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
        if (isCurrentlyActive && abs(dY) > touchSlop && !travelled) {
            travelled = true
            ChoiceMenu.dismissCurrent()
        }
    }

    // A card put down unmoved settles at once, so its menu isn't late.
    override fun getAnimationDuration(
        recyclerView: RecyclerView,
        animationType: Int,
        animateDx: Float,
        animateDy: Float
    ): Long = if (travelled) super.getAnimationDuration(recyclerView, animationType, animateDx, animateDy) else 0L

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        val view = viewHolder.itemView
        view.animate().cancel()
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = 1f
        val key = heldKey
        holding = false
        heldKey = null
        recyclerView.itemAnimator = null
        // The menu opened when the card was picked up; a card that then
        // travelled has had it dismissed, and its new place is stored.
        if (key != null && reordered) order.dropped(key)
        onSettled()
    }

    private companion object {
        // A picked-up card grows by this much across its longest side and
        // fades to this, over this long.
        const val LIFT_DP = 6
        const val HELD_ALPHA = 0.8f
        const val LIFT_MS = 120L
    }
}
