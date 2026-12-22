package com.supernova.launcher.data

// "Reset hidden labels": every app, folder and shortcut whose label was hidden
// in its own Edit shows it again, in the drawer and on every placed copy. Only
// the hidden flag goes; names, icons, shapes, styles and swipe actions stay, as
// Reset custom icons leaves labels alone. Placed folders are counted and reset
// here, drawer folders in the view model.
// Launcher actions have no per-item hidden label. An app icon left with no
// name, as older imports left folder apps (#610), shows no label either
// though nothing hides it: it counts as an app here and takes its app's name.
object HiddenLabels {

    data class Count(val apps: Int, val shortcuts: Int, val folders: Int = 0) {
        val total: Int get() = apps + folders + shortcuts
    }

    fun count(model: LauncherModel, apps: List<LaunchableApp> = emptyList()): Count = Count(
        apps = model.appOverrides.values.count { it.hideLabel } + model.items.count { it.appEdit?.hideLabel == true } +
            AppNames.blanks(model, apps),
        shortcuts = model.items.count { it.shortcutEdit?.hideLabel == true },
        folders = model.items.count { it.hideLabel }
    )

    fun reset(model: LauncherModel, apps: List<LaunchableApp> = emptyList()): LauncherModel = AppNames.filled(
        model,
        apps
    ).let(::shown)

    private fun shown(model: LauncherModel): LauncherModel = model.copy(
        appOverrides = model.appOverrides
            .mapValues { (_, override) -> override.copy(hideLabel = false) }
            .filterValues { !it.isEmpty() },
        items = model.items.map { item ->
            val edit = item.shortcutEdit
            val own = item.appEdit
            when {
                item.hideLabel -> item.copy(hideLabel = false)
                edit?.hideLabel == true ->
                    item.copy(shortcutEdit = edit.copy(hideLabel = false).takeUnless { it.isEmpty() })
                own?.hideLabel == true -> item.copy(appEdit = own.copy(hideLabel = false).takeUnless { it.isEmpty() })
                else -> item
            }
        }
    )
}
