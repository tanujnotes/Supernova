package com.supernova.launcher.ui

import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherRepository

// The page turns of a screen reader's Move item (MoveItemMode), as a drag's
// (#616): a scroll turns to the page before or after, and past the last one
// a new empty page is added and turned to, as a drag held at the edge adds
// one. One the move added and left empty goes again when the move is
// cancelled, so a move that changed nothing leaves no page behind.
class MovePages(private val host: Host) {

    interface Host {
        // The page shown, counted from zero, and how many there are.
        val shownPage: Int
        val pageCount: Int
        fun model(): LauncherModel
        fun showPage(page: Int)
        // A page after the last; it arrives with a later model (pagesChanged).
        fun addPage()
        // Takes the page away if it is still empty.
        fun removePage(page: Int)
    }

    // A page asked for, and what runs once it is shown. wanted: false once
    // the move ended before it came, so it goes as it arrives.
    private class Asked(val page: Int, val shown: (Int) -> Unit, var wanted: Boolean = true)

    private var asked: Asked? = null
    private var added: Int? = null

    // shown hears the page turned to, once it is in view. False when there
    // is none: before the first, or past the last when the last is already
    // empty (the item can go there) or at the page limit.
    fun turn(forward: Boolean, shown: (Int) -> Unit): Boolean {
        val page = host.shownPage + if (forward) 1 else -1
        when {
            // A page on its way: the turn to it is under way.
            asked != null -> Unit
            page in 0 until host.pageCount -> {
                host.showPage(page)
                shown(page)
            }
            canAdd(page) -> {
                asked = Asked(page, shown)
                host.addPage()
            }
            else -> return false
        }
        return true
    }

    // The page one past the last, below the limit, after a page with
    // something on it.
    private fun canAdd(page: Int): Boolean {
        val count = host.pageCount
        return page == count && count < LauncherRepository.MAX_PAGES &&
            host.model().items.any { it.container == ContainerType.WORKSPACE && it.page == count - 1 }
    }

    // A new model is shown: the page asked for, once it is there, is turned
    // to, or taken away again if the move is over.
    fun pagesChanged() {
        val pending = asked?.takeIf { it.page < host.pageCount } ?: return
        asked = null
        if (pending.wanted) {
            added = pending.page
            host.showPage(pending.page)
            pending.shown(pending.page)
        } else {
            host.removePage(pending.page)
        }
    }

    // The move is over. dropped: the item went somewhere; a page added for it
    // then stays to the empty-page rule, as after a drag. Otherwise it goes.
    fun ended(dropped: Boolean) {
        asked?.wanted = false
        val page = added ?: return
        added = null
        if (!dropped) host.removePage(page)
    }
}
