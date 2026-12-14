package com.supernova.launcher.ui

import com.supernova.launcher.data.LauncherPrefs

// Every pref the drawer's style pass (DrawerController.applyStyle) reads: a
// prefs emission with the same key changes nothing there and is skipped.
// Background blur was left out, so a blur-only change waited for another
// pref (opacity) to move before the drawer took it (#628).
object DrawerStyleKey {

    // iconScale: the drawer's icon size as the controller resolves it (its
    // own, or the desktop's when it follows that).
    fun of(prefs: LauncherPrefs, iconScale: Float): List<Any?> = listOf(
        prefs.drawerStyle, prefs.drawerColumns, prefs.drawerRows,
        prefs.drawerColumnsLand, prefs.drawerRowsLand,
        prefs.drawerBgOpacity, prefs.drawerBgBlur,
        prefs.drawerFastScroller, prefs.drawerBgColor,
        prefs.styleConfig, prefs.paletteSource, prefs.paletteSeed, prefs.themedIcons,
        prefs.searchBarConfig, prefs.drawerTabBar, prefs.drawerTabStyle, prefs.drawerTabAlign,
        prefs.drawerScrubberColor,
        prefs.drawerActionButtons, prefs.drawerTransition,
        prefs.drawerInfiniteScroll, prefs.drawerPageEffect,
        // The scrubber's visibility and direction follow the sort.
        prefs.drawerSort,
        // The automatic column count and the page rows follow the icon size
        // (columnCount, syncPages).
        iconScale,
        prefs.drawerPaddingH, prefs.drawerPaddingV
    )
}
