package com.supernova.launcher.data

import com.supernova.launcher.LauncherActivity

// Home, dock and folder icons keep their app's name from when they were
// placed. When the app goes by another one (the phone's language changed, or
// an update renamed it), the icons still under its old name take the new one;
// a name of the icon's own (an imported one, say) stays.
// An app icon with no name at all takes its app's: a hidden label is
// LauncherItem.appEdit's hideLabel, never a blank name, but imports from
// another launcher's backup used to leave folder apps with one (#610).
object AppNames {
    // A restored layout has no previous app list for followed() to compare.
    // Backups may have been made in a different language from the current one.
    private val previousSettingsNames = setOf(
        "Supernova Settings", "Supernova-Einstellungen", "Ajustes de Supernova",
        "Paramètres de Supernova", "Impostazioni Supernova", "Ustawienia Supernova",
        "Configurações do Supernova", "Настройки Supernova", "Supernova 设置"
    )

    fun restored(model: LauncherModel, ownPackage: String, launcherName: String, settingsName: String): LauncherModel {
        val items = model.items.map { item ->
            when {
                item.itemType != ItemType.APP || item.packageName != ownPackage -> item
                item.appEdit?.customLabel != null -> item
                item.className == OwnSettings.CLASS_NAME && item.label in previousSettingsNames ->
                    item.copy(label = settingsName)
                item.className == LauncherActivity::class.java.name && item.label == "Supernova" ->
                    item.copy(label = launcherName)
                else -> item
            }
        }
        return model.copy(items = items)
    }

    // App icons with a blank name that their app can give one.
    fun blanks(model: LauncherModel, apps: List<LaunchableApp>): Int {
        val names = names(apps)
        return model.items.count { blankFor(it, names) != null }
    }

    // Each of them with its app's name.
    fun filled(model: LauncherModel, apps: List<LaunchableApp>): LauncherModel {
        val names = names(apps)
        if (model.items.none { blankFor(it, names) != null }) return model
        return model.copy(
            items = model.items.map { item -> blankFor(item, names)?.let { item.copy(label = it) } ?: item }
        )
    }

    private fun names(apps: List<LaunchableApp>): Map<String, String> =
        apps.filter { it.label.isNotBlank() }.associate { key(it.userSerial, it.packageName, it.className) to it.label }

    private fun blankFor(item: LauncherItem, names: Map<String, String>): String? =
        if (item.itemType == ItemType.APP && item.label.isBlank()) {
            names[key(item.userSerial, item.packageName, item.className)]
        } else {
            null
        }

    fun followed(current: LauncherModel, before: List<LaunchableApp>, now: List<LaunchableApp>): LauncherModel {
        val old = before.associate { key(it.userSerial, it.packageName, it.className) to it.label }
        // Each renamed app's old and new name.
        val renamed = now.mapNotNull { app ->
            val key = key(app.userSerial, app.packageName, app.className)
            old[key]?.takeIf { it != app.label && app.label.isNotBlank() }?.let { key to (it to app.label) }
        }.toMap()
        if (renamed.isEmpty()) return current
        return current.copy(
            items = current.items.map { item ->
                val names = renamed[key(item.userSerial, item.packageName, item.className)]
                if (item.itemType == ItemType.APP && names?.first == item.label) {
                    item.copy(label = names.second)
                } else {
                    item
                }
            }
        )
    }

    private fun key(userSerial: Long, packageName: String?, className: String?) = "$userSerial/$packageName/$className"
}
