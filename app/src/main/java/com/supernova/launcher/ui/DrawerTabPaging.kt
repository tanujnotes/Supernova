package com.supernova.launcher.ui

// In the horizontal drawer the pages of adjacent tabs form one sequence.
// A tab with no apps still has an empty state that can be swiped either way.
internal class DrawerTabPaging(
    private val count: Int,
    isolated: Boolean,
    private val loop: Boolean
) {
    val linked = count > 1 && !isolated

    fun infinitePages(infinite: Boolean) = infinite && !linked

    fun adjacent(tab: Int, delta: Int): Int? {
        if (!linked || tab !in 0 until count) return null
        val next = tab + delta
        return if (loop) Math.floorMod(next, count) else next.takeIf { it in 0 until count }
    }

    companion object {
        fun canPage(page: Int, pages: Int, delta: Int): Boolean =
            pages > 1 && page + delta in 0 until pages

        // A tab tap may restore its saved page. A swipe always enters at
        // the edge facing the tab the user just left.
        fun landingPage(pages: Int, delta: Int, remembered: Int = 0): Int {
            val last = (pages - 1).coerceAtLeast(0)
            return when {
                delta < 0 -> last
                delta > 0 -> 0
                else -> remembered.coerceIn(0, last)
            }
        }
    }
}
