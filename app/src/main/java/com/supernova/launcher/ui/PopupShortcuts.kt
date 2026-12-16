package com.supernova.launcher.ui

internal object PopupShortcuts {
    private const val MAX_SHORTCUTS = 4

    // Manifest and dynamic shortcuts have separate ranks. List manifest
    // actions first, then dynamic entries, using the app's order within
    // each group. Break ties by id so query order can't change the cut.
    fun <T> select(
        shortcuts: List<T>,
        manifest: (T) -> Boolean,
        rank: (T) -> Int,
        id: (T) -> String
    ): List<T> = shortcuts.sortedWith(
        compareByDescending(manifest).thenBy(rank).thenBy(id)
    ).take(MAX_SHORTCUTS)
}
