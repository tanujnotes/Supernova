package com.supernova.launcher.ui

import android.os.Bundle
import android.view.View
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat

// One of a long-press menu's everyday rows - Edit, App info, Remove,
// Uninstall - offered to a screen reader as an action on the icon too, so it
// takes no trip through the menu (#607). run is the code the row runs.
class IconAction(@IdRes val id: Int, @StringRes val label: Int, val run: () -> Unit)

object IconActions {

    fun addTo(host: View, info: AccessibilityNodeInfoCompat, actions: List<IconAction>) =
        actions.forEach { info.addAction(AccessibilityActionCompat(it.id, host.context.getString(it.label))) }

    // True when the action was one of these, and it ran.
    fun perform(actions: List<IconAction>, action: Int): Boolean {
        val picked = actions.firstOrNull { it.id == action } ?: return false
        picked.run()
        return true
    }

    // For an icon with no delegate of its own. The actions are worked out
    // when the screen reader asks, so they follow the desktop lock and the
    // menu's own settings as its rows do, and cost a bound icon nothing.
    fun attach(view: View, actions: () -> List<IconAction>) {
        ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                addTo(host, info, actions())
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean =
                perform(actions(), action) || super.performAccessibilityAction(host, action, args)
        })
    }
}
