package com.supernova.launcher.ui

// A pager can select the initial page again after layout, or recenter a
// looping page. Only a change of logical page is a turn (#650).
internal class PageAnnouncements(initialPage: Int? = null) {
    enum class Change { ENTRY, TURN, SAME }

    private var current = initialPage
    private var count = 0

    fun select(page: Int?, pages: Int, entering: Boolean = false): Change {
        val change = when {
            entering -> Change.ENTRY
            page == current && pages == count -> Change.SAME
            current == null || page == null || page == current || pages <= 1 -> Change.ENTRY
            else -> Change.TURN
        }
        current = page
        count = pages
        return change
    }
}
