package com.supernova.launcher.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import com.supernova.launcher.databinding.ItemIconBinding
import com.supernova.launcher.databinding.PopupFolderBinding

// The views a folder's card is built from, made while the finger is still
// down on the folder. Building them after the tap was up to half of the wait
// for the card; the rest is its window, which only the tap can open.
//
// They are blank until a folder opens with them, and any folder can use them.
// So a touch that comes to nothing (a scroll, a long-press) leaves nothing
// out of date, and what it made is there for the next one.
class FolderParts(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())

    // Gives a tile made ahead its size, as the grid it ends up in would.
    private val tileParent by lazy { FrameLayout(context) }

    private var card: PopupFolderBinding? = null
    private val tiles = ArrayDeque<ItemIconBinding>()
    private var wanted = 0

    // One view at a time, so the press and whatever else is moving can draw
    // in between.
    private val next = object : Runnable {
        override fun run() {
            when {
                card == null -> card = newCard()
                tiles.size < wanted -> tiles.addLast(newTile(tileParent))
                else -> return
            }
            handler.post(this)
        }
    }

    // A finger is on a folder of this many. It waits for the press to show,
    // and for a scroll to take the touch first.
    fun prepare(count: Int) {
        wanted = count.coerceIn(0, MAX_TILES)
        handler.removeCallbacks(next)
        handler.postDelayed(next, START_MS)
    }

    // The finger is up, or a scroll has the touch.
    fun stop() = handler.removeCallbacks(next)

    fun takeCard(): PopupFolderBinding = card?.also { card = null } ?: newCard()

    fun takeTile(parent: ViewGroup): ItemIconBinding = tiles.removeFirstOrNull() ?: newTile(parent)

    // The screen has changed, and what they were made for with it.
    fun clear() {
        stop()
        card = null
        tiles.clear()
    }

    private fun newCard() = PopupFolderBinding.inflate(LayoutInflater.from(context))

    private fun newTile(parent: ViewGroup) = ItemIconBinding.inflate(LayoutInflater.from(context), parent, false)

    private companion object {
        const val START_MS = 40L

        // About a screenful; a longer folder makes the rest as it scrolls.
        const val MAX_TILES = 16
    }
}
