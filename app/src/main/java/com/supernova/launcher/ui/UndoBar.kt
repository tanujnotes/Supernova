package com.supernova.launcher.ui

import android.view.View
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import com.supernova.launcher.R

// The Undo bar, one at a time. A removal made while the bar is up takes that
// bar over (its text, its Undo and a fresh full time) rather than replacing
// it (#570). A replaced bar is gone for a few frames before the next one
// shows: Material takes it down, then adds, lays out and fades in the new
// one. Animations cover that gap; with them off the bar flashes instead.
class UndoBar {

    // One removal's part: `onUndo` puts it back; `onEnd` runs once its bar is
    // gone or the next removal has taken the bar over. `last` is false when a
    // later removal's bar follows on.
    class Entry(val onUndo: () -> Unit, val onEnd: (event: Int, last: Boolean) -> Unit)

    private class Showing(val bar: Snackbar, val host: View, val elevation: Float, var entry: Entry) {
        // Undo was pressed: the bar is on its way out, not one to take over.
        var undone = false

        fun canTakeOver(host: View): Boolean = host === this.host && !undone && bar.isShownOrQueued
    }

    private var showing: Showing? = null

    // A removal's Undo is waiting.
    val isUp: Boolean get() = showing != null

    // `setup` places the bar (anchor, elevation); it runs again on a bar
    // taken over, from the bar's own resting state.
    fun show(host: View, text: CharSequence, duration: Int, entry: Entry, setup: (Snackbar) -> Unit = {}) {
        val current = showing?.takeIf { it.canTakeOver(host) }
        if (current != null) {
            val previous = current.entry
            current.entry = entry
            previous.onEnd(BaseTransientBottomBar.BaseCallback.DISMISS_EVENT_CONSECUTIVE, false)
            current.bar.setText(text).setDuration(duration)
            current.bar.anchorView = null
            current.bar.view.elevation = current.elevation
            setup(current.bar)
            // Already showing: this only starts its time again.
            current.bar.show()
            return
        }
        val bar = Snackbar.make(host, text, duration)
        val next = Showing(bar, host, bar.view.elevation, entry)
        bar.setAction(R.string.undo) {
            next.undone = true
            next.entry.onUndo()
        }
        bar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                val last = showing === next
                if (last) showing = null
                next.entry.onEnd(event, last)
            }
        })
        setup(bar)
        showing = next
        bar.show()
    }
}
