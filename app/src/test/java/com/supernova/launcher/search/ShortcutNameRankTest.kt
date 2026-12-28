package com.supernova.launcher.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutNameRankTest {
    @Test
    fun readingsRespectShortcutWordBoundaries() {
        assertEquals(2, ShortcutSearchProvider.nameRank("写真", "shashin"))
        assertEquals(3, ShortcutSearchProvider.nameRank("My 写真", "しゃしん"))
        assertNull(ShortcutSearchProvider.nameRank("新写真", "shashin"))
    }

    @Test
    fun foldersKeepLiteralResultsFirstAndLimitIconLoads() {
        val labels = listOf("写真", "My Shashin", "Shashin", "写真集", "写真帳")
        val loaded = mutableListOf<String>()
        val provider = FolderSearchProvider(
            { labels.map { FolderSearchProvider.Hit(it, null, it) } },
            { loaded.add(it.label); null }
        )
        assertEquals(4, provider.search("shashin").size)
        assertEquals(listOf("Shashin", "My Shashin", "写真", "写真集"), loaded)
    }

    @Test
    fun labelStartRanksFirst() {
        assertEquals(0, ShortcutSearchProvider.nameRank("Alice Smith", "ali"))
    }

    @Test
    fun laterWordRanksSecond() {
        assertEquals(1, ShortcutSearchProvider.nameRank("New incognito tab", "incog"))
        assertEquals(1, ShortcutSearchProvider.nameRank("Note to self", "SELF"))
    }

    @Test
    fun midWordIsNoMatch() {
        assertNull(ShortcutSearchProvider.nameRank("Alice Smith", "mith"))
        assertNull(ShortcutSearchProvider.nameRank("", "a"))
    }
}
