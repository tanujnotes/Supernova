package com.supernova.launcher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Build
import android.os.UserManager
import com.supernova.launcher.runLogged

// Pin-only shortcuts disappear with the launcher that pinned them (#805).
// Android can still launch an existing pin or a shortcut the app publishes.
// A failed lookup (including setup before Home access) proves nothing.
internal data class RestoredShortcuts(
    val missing: Set<String>,
    val pending: Set<String>
) {
    companion object {
        fun check(context: Context, items: List<LauncherItem>): RestoredShortcuts {
            val apps = context.getSystemService(LauncherApps::class.java)
            val users = context.getSystemService(UserManager::class.java)
            val canQuery by lazy { runCatching { apps.hasShortcutHostPermission() }.getOrDefault(false) }
            return check(items) { owner ->
                if (canQuery) available(apps, users, owner) else null
            }
        }

        // An empty set means Android confirmed there are no shortcuts. Null
        // means keep these placements and check again when Home resumes.
        internal fun check(
            items: List<LauncherItem>,
            lookup: (ShortcutPins.Owner) -> Set<String>?
        ): RestoredShortcuts {
            val missing = mutableSetOf<String>()
            val pending = mutableSetOf<String>()
            for ((owner, shortcuts) in ShortcutPins.byOwner(items)) {
                val available = lookup(owner)
                for (item in shortcuts) {
                    if (available == null) pending += item.id
                    else if (item.shortcutId !in available) missing += item.id
                }
            }
            return RestoredShortcuts(missing, pending)
        }

        private fun available(apps: LauncherApps, users: UserManager, owner: ShortcutPins.Owner): Set<String>? =
            runLogged("check restored shortcuts") {
                val user = users.getUserForSerialNumber(owner.userSerial) ?: return@runLogged null
                if (!InstalledApps.reachable(apps, users, user) || !apps.isPackageEnabled(owner.packageName, user)) {
                    return@runLogged null
                }
                var flags = LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    flags = flags or LauncherApps.ShortcutQuery.FLAG_MATCH_CACHED
                }
                val query = LauncherApps.ShortcutQuery().setPackage(owner.packageName).setQueryFlags(flags)
                apps.getShortcuts(query, user)?.mapTo(mutableSetOf()) { it.id }
            }.getOrNull()
    }
}
