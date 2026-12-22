package com.supernova.launcher.ui

import com.supernova.launcher.data.LabelOrder
import com.supernova.launcher.data.LaunchableApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// The tabs over the empty WINDOW search card, as the reference launcher has
// them (#590). The stored name is the enum's.
enum class SearchAppTab { FREQUENT, RECENT, NEW_UPDATED }

// What each tab lists. Apps level on the measure keep name order, so a tab
// never shuffles between two opens.
object SearchAppTabs {

    // A week: an install newer than this leads New/Updated, ahead of every
    // update, as the reference launcher orders it.
    const val NEW_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

    // The rows of apps under the tabs.
    const val ROWS = 2

    // The picked tab, kept device-local across opens and restarts; read
    // once, before the first open.
    class Choice(scope: CoroutineScope, private val viewModel: LauncherViewModel) {
        var tab = SearchAppTab.RECENT
            private set

        init {
            scope.launch { tab = viewModel.searchAppTab() }
        }

        fun pick(picked: SearchAppTab) {
            tab = picked
            viewModel.setSearchAppTab(picked)
        }
    }

    fun apps(
        tab: SearchAppTab,
        apps: List<LaunchableApp>,
        usage: AppUsage,
        now: Long,
        limit: Int
    ): List<LaunchableApp> = when (tab) {
        SearchAppTab.FREQUENT -> frequent(apps, usage)
        SearchAppTab.RECENT -> recent(apps, usage)
        SearchAppTab.NEW_UPDATED -> newUpdated(apps, now)
    }.take(limit.coerceAtLeast(0))

    // The stored tab, or the default for none or a name this build lacks.
    fun of(name: String?): SearchAppTab =
        SearchAppTab.entries.firstOrNull { it.name == name } ?: SearchAppTab.RECENT

    // Opened at least once, the most opened first.
    private fun frequent(apps: List<LaunchableApp>, usage: AppUsage): List<LaunchableApp> =
        byName(apps.filter { usage.count(it) > 0 }).sortedByDescending(usage::count)

    // Opened at all, the latest first.
    private fun recent(apps: List<LaunchableApp>, usage: AppUsage): List<LaunchableApp> {
        val byKey = apps.associateBy(usage.keyOf)
        return usage.recent.mapNotNull { byKey[it] }.distinct()
    }

    // This week's installs, newest first, then every app by its last
    // install or update.
    private fun newUpdated(apps: List<LaunchableApp>, now: Long): List<LaunchableApp> {
        val (fresh, rest) = byName(apps).partition { now - it.installTime in 0..NEW_WINDOW_MS }
        return fresh.sortedByDescending { it.installTime } + rest.sortedByDescending(::changed)
    }

    // A list kept from before updateTime was read has none: its install.
    private fun changed(app: LaunchableApp): Long = maxOf(app.updateTime, app.installTime)

    private fun byName(apps: List<LaunchableApp>): List<LaunchableApp> = LabelOrder.sorted(apps) { it.label }
}
