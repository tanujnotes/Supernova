package com.supernova.launcher.data

// Some apps change their icon or name by switching which of their launcher
// activities is enabled, an activity-alias per look (#433). Icons placed
// before the switch name one the app no longer lists, and launched nothing.
// Each such icon is pointed at the app's launcher activity now, as Launcher3
// does: it keeps its place and its own edits, and takes
// the app's new name unless it had one of its own. An app not listed at all
// (being updated, uninstalled, its profile locked) is left alone.
object AppRetargets {

    // Whether any placed app names an activity its app no longer lists.
    fun needed(current: LauncherModel, now: List<LaunchableApp>): Boolean {
        val listing = Listing(now)
        return current.items.any { listing.stale(it) }
    }

    // [main] names an app's own launcher activity (the first the system
    // lists for it), so an app with several still picks the usual one.
    fun followed(
        current: LauncherModel,
        before: List<LaunchableApp>,
        now: List<LaunchableApp>,
        main: (packageName: String, userSerial: Long) -> String? = { _, _ -> null }
    ): LauncherModel {
        val listing = Listing(now)
        if (current.items.none { listing.stale(it) }) return current
        val oldLabels = before.associate { key(it.userSerial, it.packageName, it.className) to it.label }
        return current.copy(
            items = current.items.map { item ->
                if (!listing.stale(item)) return@map item
                val pkg = item.packageName ?: return@map item
                val choices = listing.byPackage.getValue(packageKey(item.userSerial, pkg))
                val wanted = main(pkg, item.userSerial)
                val target = choices.firstOrNull { it.className == wanted } ?: choices.first()
                // A name the icon had of its own (an imported one) stays; a
                // rename made in its Edit is kept apart, in appEdit.
                val oldLabel = oldLabels[key(item.userSerial, pkg, item.className)]
                val ownName = oldLabel != null && oldLabel != item.label
                item.copy(
                    className = target.className,
                    label = if (ownName || target.label.isBlank()) item.label else target.label
                )
            }
        )
    }

    private class Listing(now: List<LaunchableApp>) {
        val listed = now.mapTo(HashSet()) { key(it.userSerial, it.packageName, it.className) }
        val byPackage = now.groupBy { packageKey(it.userSerial, it.packageName) }

        fun stale(item: LauncherItem): Boolean {
            val pkg = item.packageName?.takeIf { item.itemType == ItemType.APP } ?: return false
            return key(item.userSerial, pkg, item.className) !in listed &&
                packageKey(item.userSerial, pkg) in byPackage
        }
    }

    private fun packageKey(userSerial: Long, packageName: String) = "$userSerial/$packageName"

    private fun key(userSerial: Long, packageName: String?, className: String?) = "$userSerial/$packageName/$className"
}
