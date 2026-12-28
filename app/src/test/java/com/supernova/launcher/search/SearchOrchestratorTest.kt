package com.supernova.launcher.search

import com.supernova.launcher.data.LaunchableApp
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchOrchestratorTest {

    private class FakeProvider(
        override val id: String,
        private val results: (String) -> List<SearchResult>
    ) : SearchProvider {
        var searchCount = 0
            private set

        override fun search(query: String): List<SearchResult> {
            searchCount++
            return results(query)
        }
    }

    private fun webResult(query: String) = SearchResult.Web(query, WebEngine(WebProvider.GOOGLE))

    private fun calcResult(query: String) = SearchResult.Calculation(query, "42")

    private fun shortcutResult(label: String) =
        SearchResult.Shortcut("com.a", "id", label, 0L, icon = null)

    private fun orchestrator(
        scope: TestScope,
        immediate: List<SearchProvider>,
        async: List<SearchProvider>,
        isEnabled: (String) -> Boolean = { true }
    ): SearchOrchestrator {
        // The TestScope itself, not backgroundScope: advanceUntilIdle doesn't
        // process background-only work in coroutines-test 1.8, and every
        // orchestrator job here either completes or is cancelled, so runTest
        // never waits on a leak.
        val dispatcher = StandardTestDispatcher(scope.testScheduler)
        return SearchOrchestrator(
            immediateProviders = immediate,
            asyncProviders = async,
            scope = scope,
            backgroundDispatcher = dispatcher,
            mainDispatcher = dispatcher,
            isEnabled = isEnabled
        )
    }

    @Test
    fun immediateTierDeliversSynchronously() = runTest {
        val immediate = FakeProvider("web") { listOf(webResult(it)) }
        val subject = orchestrator(this, listOf(immediate), emptyList())

        var delivered: List<SearchResult>? = null
        subject.search("cats") { delivered = it }

        // No scheduler advance: the immediate tier ran on the caller.
        assertEquals(listOf<SearchResult>(webResult("cats")), delivered)
    }

    @Test
    fun asyncTierMergesIntoASecondDelivery() = runTest {
        val immediate = FakeProvider("web") { listOf(webResult(it)) }
        val async = FakeProvider("shortcuts") { listOf(shortcutResult("Compose")) }
        val subject = orchestrator(this, listOf(immediate), listOf(async))

        val deliveries = mutableListOf<List<SearchResult>>()
        subject.search("co") { deliveries.add(it) }
        advanceUntilIdle()

        assertEquals(2, deliveries.size)
        // Merged list is sectioned: shortcut before web despite arriving later.
        assertEquals(
            listOf(shortcutResult("Compose"), webResult("co")),
            deliveries.last()
        )
    }

    @Test
    fun drawerReplacesDisjointShortcutSetsWithoutShowingTheFooterInBetween() = runTest {
        val apps = FakeProvider("apps") { listOf(SearchResult.App(LaunchableApp(it, "Main", it))) }
        val web = FakeProvider("web") { listOf(webResult(it)) }
        val first = shortcutResult("My apps")
        val second = shortcutResult("Andrew").copy(shortcutId = "second")
        val shortcuts = FakeProvider("shortcuts") { if (it == "a") listOf(first) else listOf(second) }
        val subject = orchestrator(this, listOf(apps, web), listOf(shortcuts))
        val painted = mutableListOf<List<SearchResult>>()
        for ((query, expected) in listOf("a" to first, "an" to second, "a" to first)) {
            val before = painted.size
            var preview: List<SearchResult> = emptyList()
            subject.search(query, onPreview = { preview = it }) { painted.add(it) }
            assertEquals(query, (SearchResult.firstOpenable(preview) as SearchResult.App).app.label)
            assertEquals(before, painted.size)
            advanceUntilIdle()
            assertEquals(before + 1, painted.size)
            assertEquals(listOf(expected, webResult(query)), painted.last().takeLast(2))
        }
    }

    @Test
    fun drawerDeliversEmptyOrUnchangedAnswersOnceAndSkipsCancelledQueries() = runTest {
        val web = FakeProvider("web") { listOf(webResult(it)) }
        val row = shortcutResult("Andrew")
        val shortcuts = FakeProvider("shortcuts") { if (it.startsWith("an")) listOf(row) else emptyList() }
        val subject = orchestrator(this, listOf(web), listOf(shortcuts))
        val painted = mutableListOf<List<SearchResult>>()
        fun type(query: String) = subject.search(query, onPreview = {}) { painted.add(it) }
        type("a")
        type("an")
        advanceUntilIdle()
        type("and")
        advanceUntilIdle()
        type("xyz")
        advanceUntilIdle()
        type("an")
        subject.cancel()
        advanceUntilIdle()
        assertEquals(
            listOf(listOf(row, webResult("an")), listOf(row, webResult("and")), listOf(webResult("xyz"))),
            painted
        )
    }

    @Test
    fun drawerClearsImmediatelyAndNeverWaitsForDisabledProviders() = runTest {
        val web = FakeProvider("web") { listOf(webResult(it)) }
        val shortcuts = FakeProvider("shortcuts") { listOf(shortcutResult("Andrew")) }
        val subject = orchestrator(this, listOf(web), listOf(shortcuts)) { it != "shortcuts" }
        val painted = mutableListOf<List<SearchResult>>()
        for (query in listOf("an", "")) {
            subject.search(query, onPreview = { error("No pending providers") }) { painted.add(it) }
        }
        assertEquals(listOf(listOf(webResult("an")), emptyList()), painted)
    }

    @Test
    fun typingAndBackspacingNeverDropAStillMatchingShortcut() = runTest {
        val kept = shortcutResult("New tab")
        val removed = shortcutResult("New event").copy(shortcutId = "event")
        val web = FakeProvider("web") { listOf(webResult(it)) }
        val shortcuts = FakeProvider("shortcuts") { if (it == "ne") listOf(kept, removed) else listOf(kept) }
        val subject = orchestrator(this, listOf(web), listOf(shortcuts))
        subject.search("ne") {}
        advanceUntilIdle()

        val deliveries = mutableListOf<List<SearchResult>>()
        subject.search("New t") { deliveries.add(it) }
        assertEquals(listOf(kept, webResult("New t")), deliveries.single())
        advanceUntilIdle()
        assertEquals(1, deliveries.size)

        subject.search("ne") { deliveries.add(it) }
        assertEquals(listOf(kept, webResult("ne")), deliveries.last())
        advanceUntilIdle()
        assertEquals(listOf(kept, removed, webResult("ne")), deliveries.last())
    }

    @Test
    fun anEmptyLookupRemovesARetainedShortcutAndUnrelatedQueriesNeverShowIt() = runTest {
        val row = shortcutResult("New tab")
        val shortcuts = FakeProvider("shortcuts") { if (it == "ne") listOf(row) else emptyList() }
        val subject = orchestrator(this, emptyList(), listOf(shortcuts))
        subject.search("ne") {}
        advanceUntilIdle()
        subject.search("xyz") { assertTrue(it.isEmpty()) }
        val deliveries = mutableListOf<List<SearchResult>>()
        subject.search("new") { deliveries.add(it) }
        assertEquals(listOf(row), deliveries.single())
        advanceUntilIdle()
        assertTrue(deliveries.last().isEmpty())
        subject.search("ne") { assertTrue(it.isEmpty()) }
        subject.cancel()
    }

    @Test
    fun shortcutReuseEndsWhenDisabledClearedOrCancelled() = runTest {
        val shortcuts = FakeProvider("shortcuts") { listOf(shortcutResult("New tab")) }
        var enabled = true
        val subject = orchestrator(this, emptyList(), listOf(shortcuts)) { enabled }
        for (reset in listOf<() -> Unit>({ subject.cancel() }, { subject.search("") {} }, { enabled = false })) {
            subject.search("ne") {}
            advanceUntilIdle()
            reset()
            subject.search("new") { assertTrue(it.isEmpty()) }
            subject.cancel()
        }
    }

    @Test
    fun aShortOrMidWordMatchRequiresTheSameAppAndProfile() {
        val row = shortcutResult("Compose")
        val app = LaunchableApp(row.packageName, "Main", "Mail")
        fun retained(query: String, match: LaunchableApp) = ShortcutSearchProvider.matching(
            listOf(row), query, listOf(SearchResult.App(match))
        )
        assertEquals(listOf(row), retained("pos", app))
        assertTrue(retained("pos", app.copy(userSerial = 1)).isEmpty())
        assertTrue(retained("c", app.copy(packageName = "other")).isEmpty())
        assertEquals(listOf(row), retained("co", app.copy(packageName = "other")))
    }

    @Test
    fun japaneseMidWordReadingsStayWithinTheMatchedAppAndProfile() {
        val row = shortcutResult("新写真")
        val app = LaunchableApp(row.packageName, "Main", "Camera")
        fun retained(match: LaunchableApp) = ShortcutSearchProvider.matching(
            listOf(row), "shashin", listOf(SearchResult.App(match))
        )
        assertEquals(listOf(row), retained(app))
        assertTrue(retained(app.copy(userSerial = 1)).isEmpty())
        assertTrue(retained(app.copy(packageName = "other")).isEmpty())
    }

    @Test
    fun newQueryCancelsThePreviousAsyncPass() = runTest {
        val async = FakeProvider("shortcuts") { listOf(shortcutResult(it)) }
        val subject = orchestrator(this, emptyList(), listOf(async))

        val firstDeliveries = mutableListOf<List<SearchResult>>()
        subject.search("first") { firstDeliveries.add(it) }
        // Restart before the async pass gets to run.
        val secondDeliveries = mutableListOf<List<SearchResult>>()
        subject.search("second") { secondDeliveries.add(it) }
        advanceUntilIdle()

        // The first query's async merge never lands; the second's does.
        assertEquals(1, firstDeliveries.size)
        assertTrue(firstDeliveries.single().isEmpty())
        assertEquals(
            listOf<SearchResult>(shortcutResult("second")),
            secondDeliveries.last()
        )
    }

    @Test
    fun cancelDropsAnInFlightPass() = runTest {
        val async = FakeProvider("shortcuts") { listOf(shortcutResult(it)) }
        val subject = orchestrator(this, emptyList(), listOf(async))

        val deliveries = mutableListOf<List<SearchResult>>()
        subject.search("query") { deliveries.add(it) }
        subject.cancel()
        advanceUntilIdle()

        assertEquals(1, deliveries.size)
    }

    @Test
    fun disabledProvidersAreSkipped() = runTest {
        val calc = FakeProvider("math") { listOf(calcResult(it)) }
        val web = FakeProvider("web") { listOf(webResult(it)) }
        val contacts = FakeProvider("contacts") {
            listOf(SearchResult.Contact(1L, "key", "Ada", photo = null))
        }
        val subject = orchestrator(
            this, listOf(calc, web), listOf(contacts),
            isEnabled = { it != "math" && it != "contacts" }
        )

        val deliveries = mutableListOf<List<SearchResult>>()
        subject.search("1+1") { deliveries.add(it) }
        advanceUntilIdle()

        assertEquals(listOf(listOf<SearchResult>(webResult("1+1"))), deliveries)
        assertEquals(0, calc.searchCount)
        assertEquals(0, contacts.searchCount)
    }

    @Test
    fun blankQueryDeliversEmptyAndSkipsProviders() = runTest {
        val web = FakeProvider("web") { listOf(webResult(it)) }
        val subject = orchestrator(this, listOf(web), emptyList())

        var delivered: List<SearchResult>? = null
        subject.search("   ") { delivered = it }
        advanceUntilIdle()

        assertEquals(emptyList<SearchResult>(), delivered)
        assertEquals(0, web.searchCount)
    }

    @Test
    fun resultsAreSectionedInDisplayOrder() = runTest {
        val jumbled = FakeProvider("web") {
            listOf(
                SearchResult.ProviderChips(it),
                webResult(it),
                SearchResult.App(com.supernova.launcher.data.LaunchableApp("com.a", "com.a.M", "A")),
                calcResult(it)
            )
        }
        val subject = orchestrator(this, listOf(jumbled), emptyList())

        var delivered: List<SearchResult> = emptyList()
        subject.search("q") { delivered = it }

        assertTrue(delivered[0] is SearchResult.Calculation)
        assertTrue(delivered[1] is SearchResult.App)
        assertTrue(delivered[2] is SearchResult.Web)
        assertTrue(delivered[3] is SearchResult.ProviderChips)
    }

    @Test
    fun throwingProviderIsIsolated() = runTest {
        val broken = FakeProvider("broken") { throw IllegalStateException("boom") }
        val web = FakeProvider("web") { listOf(webResult(it)) }
        val subject = orchestrator(this, listOf(broken, web), emptyList())

        var delivered: List<SearchResult>? = null
        subject.search("q") { delivered = it }

        assertEquals(listOf<SearchResult>(webResult("q")), delivered)
    }
}
