package com.supernova.launcher.data

import androidx.datastore.preferences.core.MutablePreferences

// An app that swaps one launcher activity for another to change its icon or
// name (an activity-alias per look, #433) would leave behind what the drawer
// keeps by activity: whether it is hidden, its tabs and folders, its drawer
// icon and name, its badge choice. Those follow it to the new activity.
//
// Only a swap moves them: some of the app's activities went since the last
// list and exactly one new one came. An app that only drops one of its
// entries, keeping another it had all along, moves nothing, so a hidden
// entry it dropped can't hide the app itself.
object AppKeyMoves {

    // Each gone activity's key, "serial/pkg/cls", to the one that came.
    fun moves(before: List<LaunchableApp>, now: List<LaunchableApp>): Map<String, String> {
        if (before.isEmpty() || before == now) return emptyMap()
        val was = before.groupBy({ packageKey(it) }, ::key).mapValues { it.value.toSet() }
        return now.groupBy({ packageKey(it) }, ::key).flatMap { (pkg, keys) ->
            val had = was[pkg].orEmpty()
            val gone = had - keys.toSet()
            val came = keys.toSet() - had
            if (gone.isEmpty() || came.size != 1) emptyList() else gone.map { it to came.single() }
        }.toMap()
    }

    fun movedSet(keys: Set<String>, moves: Map<String, String>): Set<String> =
        keys.mapTo(LinkedHashSet()) { moves[it] ?: it }

    fun movedGroups(groups: List<DrawerGroup>, moves: Map<String, String>): List<DrawerGroup> =
        groups.map { group ->
            if (group.members.none { it in moves }) group else group.copy(
                members = movedSet(group.members, moves),
                memberOrder = group.memberOrder.map { moves[it] ?: it }.distinct()
            )
        }

    // A drawer edit the new activity already has stays; the old one goes.
    fun movedOverrides(overrides: Map<String, AppOverride>, moves: Map<String, String>): Map<String, AppOverride> {
        if (overrides.keys.none { it in moves }) return overrides
        val kept = overrides.filterKeys { it !in moves }
        val carried = overrides.filterKeys { it in moves }.mapKeys { moves.getValue(it.key) }
        return carried + kept
    }

    // The settings' share of it, inside the edit that writes the layout's.
    fun moveSettings(prefs: MutablePreferences, moves: Map<String, String>) {
        listOf(Pref.hiddenApps.key, Pref.badgeApps.key).forEach { key ->
            prefs[key]?.let { prefs[key] = movedSet(it, moves) }
        }
        LauncherPreferences.editDrawerGroups(prefs) { movedGroups(it, moves) }
    }

    private fun packageKey(app: LaunchableApp) = "${app.userSerial}/${app.packageName}"

    private fun key(app: LaunchableApp) = "${app.userSerial}/${app.packageName}/${app.className}"
}
