package com.supernova.launcher.ui

import com.supernova.launcher.data.ItemType

// Which of an icon's long-press rows a screen reader is offered as actions
// (#607), and in what order: the ones used every day first, so the action
// wanted is a swipe or two away (#615). Move item and Remove lead on the
// home screen, the dock and in a folder, Add to Home in the drawer; App
// info and Edit come last.
object IconActionPlan {

    enum class Kind { MOVE_ITEM, ADD_TO_HOME, REMOVE, UNINSTALL, APP_INFO, EDIT }

    // A home, dock or folder icon, or a widget. moves: Move item is offered
    // for it; hasAppInfo: it names an app to show the info of; removable: an
    // app that didn't come with the phone. A locked desktop keeps its layout,
    // so nothing moves or is removed from it; Uninstall is the drawer's too,
    // which the lock leaves alone.
    fun placed(
        type: ItemType,
        locked: Boolean,
        moves: Boolean,
        hasAppInfo: Boolean,
        uninstallable: Boolean
    ): List<Kind> = listOfNotNull(
        Kind.MOVE_ITEM.takeIf { moves && !locked && type != ItemType.WIDGET },
        Kind.REMOVE.takeUnless { locked },
        Kind.UNINSTALL.takeIf { uninstallable && type == ItemType.APP },
        Kind.APP_INFO.takeIf { hasAppInfo && type != ItemType.FOLDER },
        Kind.EDIT.takeUnless { type == ItemType.WIDGET }
    )

    // An app in the drawer or search. toHome: its menu's Add to Home is
    // there (a desktop not locked, an app not from Private space).
    fun drawer(toHome: Boolean, uninstallable: Boolean): List<Kind> = listOfNotNull(
        Kind.ADD_TO_HOME.takeIf { toHome },
        Kind.UNINSTALL.takeIf { uninstallable },
        Kind.APP_INFO,
        Kind.EDIT
    )
}
