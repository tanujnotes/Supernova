package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerTabPagingTest {
    private val linked = DrawerTabPaging(3, isolated = false, loop = false)

    @Test
    fun pagerKeepsEveryTurnWithinTheTab() {
        assertTrue(DrawerTabPaging.canPage(page = 0, pages = 3, delta = 1))
        assertTrue(DrawerTabPaging.canPage(page = 1, pages = 3, delta = -1))
        assertTrue(DrawerTabPaging.canPage(page = 1, pages = 3, delta = 1))
        assertTrue(DrawerTabPaging.canPage(page = 2, pages = 3, delta = -1))
    }

    @Test
    fun crossingATabBoundaryIgnoresTheSavedPageInBothDirections() {
        assertFalse(DrawerTabPaging.canPage(page = 2, pages = 3, delta = 1))
        assertEquals(2, linked.adjacent(tab = 1, delta = 1))
        assertEquals(0, DrawerTabPaging.landingPage(pages = 5, delta = 1, remembered = 3))

        assertFalse(DrawerTabPaging.canPage(page = 0, pages = 5, delta = -1))
        assertEquals(1, linked.adjacent(tab = 2, delta = -1))
        assertEquals(2, DrawerTabPaging.landingPage(pages = 3, delta = -1, remembered = 1))
    }

    @Test
    fun tappingATabRestoresTheSavedPageWithinBounds() {
        assertEquals(1, DrawerTabPaging.landingPage(pages = 3, delta = 0, remembered = 1))
        assertEquals(2, DrawerTabPaging.landingPage(pages = 3, delta = 0, remembered = 5))
    }

    @Test
    fun onlyLoopTabsWrapsTheEndsOfLinkedTabs() {
        assertFalse(linked.infinitePages(true))
        assertNull(linked.adjacent(tab = 0, delta = -1))
        assertNull(linked.adjacent(tab = 2, delta = 1))
        val looping = DrawerTabPaging(3, isolated = false, loop = true)
        assertFalse(looping.infinitePages(true))
        assertEquals(2, looping.adjacent(tab = 0, delta = -1))
        assertEquals(0, looping.adjacent(tab = 2, delta = 1))
    }

    @Test
    fun isolatedAndSingleTabsKeepTheirOwnInfiniteScrollSetting() {
        for (tabs in listOf(
            DrawerTabPaging(3, isolated = true, loop = true),
            DrawerTabPaging(1, isolated = false, loop = true),
            DrawerTabPaging(0, isolated = false, loop = true)
        )) {
            assertFalse(tabs.linked)
            assertNull(tabs.adjacent(tab = 0, delta = 1))
            assertTrue(tabs.infinitePages(true))
            assertFalse(tabs.infinitePages(false))
        }
    }

    @Test
    fun emptyAndSinglePageTabsHaveAnEdgeOnBothSides() {
        for (pages in 0..1) {
            assertFalse(DrawerTabPaging.canPage(page = 0, pages = pages, delta = -1))
            assertFalse(DrawerTabPaging.canPage(page = 0, pages = pages, delta = 1))
            assertEquals(0, DrawerTabPaging.landingPage(pages, delta = -1))
            assertEquals(0, DrawerTabPaging.landingPage(pages, delta = 1))
        }
    }
}
