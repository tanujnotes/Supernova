package com.supernova.launcher.data

// Home, dock and folder icons keep their app's name from when they were
// placed. When the app goes by another one (the phone's language changed, or
// an update renamed it), the icons still under its old name take the new one;
// a name of the icon's own (an imported one, say) stays.
object AppNames {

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
