package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PopupShortcutsTest {
    private data class Entry(val id: String, val rank: Int, val manifest: Boolean = false)

    private fun selected(entries: List<Entry>) =
        PopupShortcuts.select(entries, Entry::manifest, Entry::rank, Entry::id).map { it.id }

    @Test
    fun ranksEachGroupAndKeepsAllShortcuts() {
        val entries = listOf(
            Entry("third", 2), Entry("second", 1), Entry("camera", 1, true),
            Entry("first", 0), Entry("compose", 0, true)
        )
        assertEquals(listOf("compose", "camera", "first", "second", "third"), selected(entries))
    }

    @Test
    fun tiedRanksAreIndependentOfQueryOrder() {
        val entries = listOf(Entry("a", 0), Entry("b", 1), Entry("c", 2), Entry("e", 3), Entry("d", 3))
        assertEquals(listOf("a", "b", "c", "d", "e"), selected(entries))
        assertEquals(selected(entries), selected(entries.reversed()))
    }
}
