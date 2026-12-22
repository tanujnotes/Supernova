package com.supernova.launcher.ui

import com.supernova.launcher.ui.PageAnnouncements.Change
import org.junit.Assert.assertEquals
import org.junit.Test

class PageAnnouncementsTest {
    @Test
    fun onlyTurnsWithinAnOpenPagerUseTheShortTitle() {
        val pager = PageAnnouncements()
        assertEquals(Change.ENTRY, pager.select(1, 3))
        assertEquals(Change.SAME, pager.select(1, 3))
        assertEquals(Change.TURN, pager.select(2, 3))
        assertEquals(Change.SAME, pager.select(2, 3))
        assertEquals(Change.TURN, pager.select(0, 3))
        assertEquals(Change.ENTRY, pager.select(0, 3, entering = true))
    }

    @Test
    fun folderOpeningAlreadyNamedTheFirstPage() {
        val folder = PageAnnouncements(initialPage = 0)
        assertEquals(Change.TURN, folder.select(1, 2))
        assertEquals(Change.SAME, folder.select(1, 2))
        assertEquals(Change.TURN, folder.select(0, 2))
    }

    @Test
    fun pageCountAndAddPageChangesKeepFullContext() {
        val pager = PageAnnouncements()
        assertEquals(Change.ENTRY, pager.select(0, 1))
        assertEquals(Change.ENTRY, pager.select(0, 2))
        assertEquals(Change.ENTRY, pager.select(null, 2))
        assertEquals(Change.ENTRY, pager.select(1, 2))
    }
}
