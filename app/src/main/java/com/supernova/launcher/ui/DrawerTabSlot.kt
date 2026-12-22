package com.supernova.launcher.ui

// The drawer's tab bar in order: the main (All) tab,
// the user's group tabs, then Work, then Private, so the first swipe from
// All reaches the user's own first tab (#587). The drawer, its settings
// preview and the Drawer groups page all build their bars from here.
sealed class DrawerTabSlot<out T> {
    data object All : DrawerTabSlot<Nothing>()
    data class Group<T>(val group: T) : DrawerTabSlot<T>()
    data object Work : DrawerTabSlot<Nothing>()
    data object Private : DrawerTabSlot<Nothing>()

    companion object {
        fun <T> order(all: Boolean, groups: List<T>, work: Boolean, private: Boolean): List<DrawerTabSlot<T>> =
            buildList {
                if (all) add(All)
                groups.forEach { add(Group(it)) }
                if (work) add(Work)
                if (private) add(Private)
            }
    }
}
