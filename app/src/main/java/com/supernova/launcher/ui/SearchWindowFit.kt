package com.supernova.launcher.ui

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

// WINDOW mode's floating search card, fitted around its pill so the pill
// sits centred in a card with no rows (#560).
internal object SearchWindowFit {
    // A status bar taller than the card's top margin moves the card down to
    // its edge rather than padding the card's inside: the padding left the
    // pill off-centre in an empty card. The pill stays where it was on
    // screen. Returns the card's top.
    fun placeTop(card: View, margin: Int, statusBar: Int): Int {
        val top = maxOf(margin, statusBar)
        val params = card.layoutParams as? ViewGroup.MarginLayoutParams ?: return top
        if (params.topMargin != top) {
            params.topMargin = top
            card.layoutParams = params
        }
        return top
    }

    // The last row's own spacing already sits under it, and the card ends
    // rowsFoot below, near its side margins. A card with no rows (every
    // zero-state list off) ends as far under the pill as it starts above it.
    fun fitFoot(results: RecyclerView, pill: View, rowsFoot: Int) {
        val gaps = pill.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val empty = (results.adapter?.itemCount ?: 0) == 0
        val foot = if (empty) (gaps.topMargin - gaps.bottomMargin).coerceAtLeast(0) else rowsFoot
        if (results.paddingBottom != foot) results.setPadding(0, 0, 0, foot)
    }

    // Runs [action] whenever the list may have gained or lost its rows.
    fun onRowCountChange(adapter: RecyclerView.Adapter<*>, action: () -> Unit) {
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = action()

            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = action()

            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = action()
        })
    }
}
