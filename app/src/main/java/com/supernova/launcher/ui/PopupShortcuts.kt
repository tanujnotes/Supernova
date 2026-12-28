package com.supernova.launcher.ui

import com.supernova.launcher.data.SettingEnumSerializer

@kotlinx.serialization.Serializable(with = PopupShortcutMode.Names::class)
enum class PopupShortcutMode {
    SHOW, HIDE, MINIMISED;

    object Names : SettingEnumSerializer<PopupShortcutMode>("PopupShortcutMode", entries, MINIMISED)
}

internal object PopupShortcuts {
    // Manifest and dynamic shortcuts have separate ranks. List manifest
    // actions first, then dynamic entries, using the app's order within
    // each group. Break ties by id so the order is stable across queries.
    fun <T> select(
        shortcuts: List<T>,
        manifest: (T) -> Boolean,
        rank: (T) -> Int,
        id: (T) -> String
    ): List<T> = shortcuts.sortedWith(
        compareByDescending(manifest).thenBy(rank).thenBy(id)
    )
}
