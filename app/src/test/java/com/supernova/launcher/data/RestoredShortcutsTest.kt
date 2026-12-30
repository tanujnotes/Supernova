package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RestoredShortcutsTest {
    private fun shortcut(id: String, serial: Long = 0L) =
        LauncherItem(id, ItemType.SHORTCUT, packageName = "publisher", shortcutId = id, userSerial = serial)

    @Test
    fun checksEachPublisherOnceAndCountsEachMissingPlacement() {
        val missing = shortcut("gone")
        val items = listOf(
            shortcut("pinned"), shortcut("dynamic"), shortcut("manifest"), missing,
            missing.copy(id = "second", container = ContainerType.DOCK),
            missing.copy(id = "otherProfile", userSerial = 10)
        )
        val queries = mutableListOf<ShortcutPins.Owner>()
        val checked = RestoredShortcuts.check(items) { owner ->
            queries += owner
            if (owner.userSerial == 0L) setOf("pinned", "dynamic", "manifest") else setOf("gone")
        }
        assertEquals(setOf("gone", "second"), checked.missing)
        assertEquals(emptySet<String>(), checked.pending)
        assertEquals(listOf(0L, 10L), queries.map { it.userSerial })
    }

    @Test
    fun keepsInaccessibleShortcutsAndSkipsOnlyConfirmedMissingOnes() {
        val items = listOf(shortcut("gone"), shortcut("locked", 10))
        val first = RestoredShortcuts.check(items) { if (it.userSerial == 0L) emptySet() else null }
        assertEquals(setOf("gone"), first.missing)
        assertEquals(setOf("locked"), first.pending)
        val later = RestoredShortcuts.check(items.filter { it.id in first.pending }) { setOf("locked") }
        assertEquals(RestoredShortcuts(emptySet(), emptySet()), later)
    }

    @Test
    fun neverChecksStoredIntentsOrOrdinaryApps() {
        val items = listOf(
            shortcut("url").copy(intentUri = "https://example.com"),
            shortcut("activity").copy(intentUri = "intent:#Intent;component=app/.Main;end"),
            shortcut("app").copy(itemType = ItemType.APP),
            shortcut("legacy").copy(shortcutId = null)
        )
        val checked = RestoredShortcuts.check(items) { error("no Android shortcut to check") }
        assertEquals(RestoredShortcuts(emptySet(), emptySet()), checked)
    }
}
