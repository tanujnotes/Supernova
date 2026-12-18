package com.supernova.launcher.data

// Android can restore the wizard's saved state after process death, even
// when the home screen has been edited in the meantime (#678). Keep the
// actual items it planted in memory only. A grid change may replace just
// those items, in this process, while they are still untouched.
internal class DefaultLayoutSeed {
    private var planted: List<LauncherItem>? = null

    fun plant(current: LauncherModel, items: List<LauncherItem>): LauncherModel {
        if (current.items.isNotEmpty() || items.isEmpty()) return current
        planted = items
        return current.copy(items = items)
    }

    fun replant(current: LauncherModel, items: List<LauncherItem>): LauncherModel {
        if (current.items != planted || items.isEmpty()) return current
        planted = items
        return current.copy(items = items)
    }
}
