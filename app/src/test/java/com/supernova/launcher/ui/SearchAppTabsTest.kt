package com.supernova.launcher.ui

import com.supernova.launcher.data.LaunchableApp
import org.junit.Assert.assertEquals
import org.junit.Test

// The empty search window's Frequent, Recent and New/Updated tabs (#590).
class SearchAppTabsTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    private fun app(label: String, installed: Long = 0L, updated: Long = 0L, serial: Long = 0L) = LaunchableApp(
        packageName = "pkg.$label", className = "Main", label = label,
        installTime = installed, updateTime = updated, userSerial = serial
    )

    private fun key(app: LaunchableApp) = "${app.userSerial}/${app.packageName}"

    private fun usage(counts: Map<LaunchableApp, Int> = emptyMap(), recent: List<LaunchableApp> = emptyList()) =
        AppUsage(counts.mapKeys { key(it.key) }, recent.map(::key), ::key)

    private fun tab(tab: SearchAppTab, apps: List<LaunchableApp>, usage: AppUsage = usage(), limit: Int = 10) =
        SearchAppTabs.apps(tab, apps, usage, now, limit).map { it.label }

    private val bank = app("Bank")
    private val camera = app("Camera")
    private val maps = app("maps")
    private val zoom = app("Zoom")

    @Test
    fun frequentIsTheMostOpenedFirstAndLeavesOutTheNeverOpened() {
        val counts = mapOf(zoom to 3, bank to 5, maps to 3)
        assertEquals(
            listOf("Bank", "maps", "Zoom"),
            tab(SearchAppTab.FREQUENT, listOf(zoom, camera, bank, maps), usage(counts))
        )
    }

    @Test
    fun recentIsTheLatestOpenedFirst() {
        val usage = usage(recent = listOf(maps, bank, zoom))
        assertEquals(listOf("maps", "Bank", "Zoom"), tab(SearchAppTab.RECENT, listOf(zoom, camera, bank, maps), usage))
    }

    // A hidden app, a private-space app or an uninstalled one is not in the
    // list the window passes, so its launches don't bring it back.
    @Test
    fun aTabListsOnlyTheAppsItIsGiven() {
        val usage = usage(counts = mapOf(bank to 9, maps to 1), recent = listOf(bank, maps))
        assertEquals(listOf("maps"), tab(SearchAppTab.RECENT, listOf(maps, zoom), usage))
        assertEquals(listOf("maps"), tab(SearchAppTab.FREQUENT, listOf(maps, zoom), usage))
    }

    // The work profile's copy of an app is an app of its own.
    @Test
    fun aWorkCopyCountsApartFromThePersonalOne() {
        val work = app("Bank", serial = 10)
        val usage = usage(counts = mapOf(work to 4, bank to 2), recent = listOf(work, bank))
        assertEquals(listOf(work, bank), SearchAppTabs.apps(SearchAppTab.FREQUENT, listOf(bank, work), usage, now, 10))
        assertEquals(listOf(work, bank), SearchAppTabs.apps(SearchAppTab.RECENT, listOf(bank, work), usage, now, 10))
    }

    @Test
    fun newUpdatedPutsThisWeeksInstallsBeforeAnyUpdate() {
        val apps = listOf(
            app("Old", installed = 10 * day, updated = 10 * day),
            app("Updated today", installed = 20 * day, updated = now - 1000),
            app("New", installed = now - 3 * day, updated = now - 3 * day),
            app("Newer", installed = now - day, updated = now - day),
            app("Updated last month", installed = 5 * day, updated = 70 * day),
            app("Installed last week", installed = now - 8 * day, updated = now - 8 * day)
        )
        assertEquals(
            listOf("Newer", "New", "Updated today", "Installed last week", "Updated last month", "Old"),
            tab(SearchAppTab.NEW_UPDATED, apps)
        )
    }

    // An app list kept from an older build has no update times.
    @Test
    fun newUpdatedFallsBackToTheInstallTime() {
        val apps = listOf(
            app("A", installed = 30 * day), app("B", installed = 50 * day), app("C", installed = 40 * day)
        )
        assertEquals(listOf("B", "C", "A"), tab(SearchAppTab.NEW_UPDATED, apps))
    }

    @Test
    fun appsLevelOnTheMeasureKeepNameOrder() {
        val apps = listOf(zoom, maps, bank)
        assertEquals(listOf("Bank", "maps", "Zoom"), tab(SearchAppTab.NEW_UPDATED, apps))
        assertEquals(
            listOf("Bank", "maps", "Zoom"),
            tab(SearchAppTab.FREQUENT, apps, usage(mapOf(zoom to 2, maps to 2, bank to 2)))
        )
    }

    @Test
    fun aTabStopsAtTheLimit() {
        val usage = usage(recent = listOf(zoom, maps, bank, camera))
        assertEquals(
            listOf("Zoom", "maps"),
            tab(SearchAppTab.RECENT, listOf(bank, camera, maps, zoom), usage, limit = 2)
        )
    }

    @Test
    fun anUnknownStoredTabIsRecent() {
        assertEquals(SearchAppTab.RECENT, SearchAppTabs.of(null))
        assertEquals(SearchAppTab.RECENT, SearchAppTabs.of("POPULAR"))
        assertEquals(SearchAppTab.NEW_UPDATED, SearchAppTabs.of("NEW_UPDATED"))
    }
}
