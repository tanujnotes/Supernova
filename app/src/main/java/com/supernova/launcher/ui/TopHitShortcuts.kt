package com.supernova.launcher.ui

import com.supernova.launcher.data.AppCatalog
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.runLogged
import com.supernova.launcher.search.SearchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// One search surface's cache and request. Changing the top hit, disabling
// shortcuts or clearing search can all make an outstanding answer stale.
internal class TopHitShortcuts(private val scope: CoroutineScope, private val catalog: AppCatalog) {
    private val cache = mutableMapOf<Pair<Long, String>, List<SearchResult.Shortcut>>()
    private var activeKey: Pair<Long, String>? = null
    private var pending: Job? = null

    fun forApp(app: LaunchableApp?, onReady: () -> Unit): List<SearchResult.Shortcut> {
        val key = app?.let { it.userSerial to it.packageName }
        if (key != activeKey) {
            pending?.cancel()
            activeKey = key
            if (app != null && key != null && key !in cache) load(app, key, onReady)
        }
        return cache[key].orEmpty()
    }

    fun clear() {
        pending?.cancel()
        pending = null
        activeKey = null
        cache.clear()
    }

    private fun load(app: LaunchableApp, key: Pair<Long, String>, onReady: () -> Unit) {
        pending = scope.launch {
            val shortcuts = withContext(Dispatchers.IO) {
                runLogged("load top search hit shortcuts") { read(app) }.getOrDefault(emptyList())
            }
            if (activeKey == key) {
                cache[key] = shortcuts
                onReady()
            }
        }
    }

    private fun read(app: LaunchableApp): List<SearchResult.Shortcut> =
        catalog.appShortcuts(app.packageName, app.userSerial)
            .take(MAX_SHORTCUTS)
            .map { shortcut ->
                SearchResult.Shortcut(
                    packageName = app.packageName,
                    shortcutId = shortcut.id,
                    label = (shortcut.shortLabel ?: shortcut.longLabel ?: shortcut.id).toString(),
                    userSerial = app.userSerial,
                    icon = catalog.shortcutIcon(shortcut)
                )
            }

    private companion object {
        const val MAX_SHORTCUTS = 6
    }
}
