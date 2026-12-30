package com.supernova.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.ImageViewCompat
import androidx.core.widget.doAfterTextChanged
import com.supernova.launcher.R
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.SearchWindowMode
import com.supernova.launcher.databinding.ActivityLauncherBinding
import com.supernova.launcher.databinding.ViewSearchOverlayBinding
import com.supernova.launcher.runLogged
import com.supernova.launcher.search.AppSearchProvider
import com.supernova.launcher.search.ContactAction
import com.supernova.launcher.search.ContactSearchProvider
import com.supernova.launcher.search.MathSearchProvider
import com.supernova.launcher.search.SearchOrchestrator
import com.supernova.launcher.search.SearchResult
import com.supernova.launcher.search.ShortcutSearchProvider
import com.supernova.launcher.search.WebProvider
import com.supernova.launcher.search.SearchTarget
import com.supernova.launcher.search.WebSearchProvider
import com.supernova.launcher.search.prefixEnd
import com.supernova.launcher.search.viewIntent
import com.supernova.launcher.ui.theme.Styles
import com.supernova.launcher.ui.theme.SurfaceId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val WINDOW_HISTORY_LIMIT = 3

// Leave room for shortcuts and apps above the keyboard in the floating
// window (#662). Keep the full newest-first list for Clear all.
internal fun LauncherPrefs.visibleRecentQueries(queries: List<String>): List<String> = when {
    !searchHistory -> emptyList()
    searchWindowMode == SearchWindowMode.WINDOW -> queries.take(WINDOW_HISTORY_LIMIT)
    else -> queries
}

private fun View.openContact(contact: SearchResult.Contact) {
    runLogged("open contact") { context.startActivity(contact.viewIntent()) }
}

// Inline completion: when the best match starts with what was
// typed, its remaining letters appear after the caret, dimmed. Enter
// already launches that app. The ghost keeps the typed letters as
// transparent text so the remainder lands exactly where the field's
// own text ends; it stays hidden when the line would not fit, since the
// field would scroll and the ghost would not.
private fun showCompletion(ghost: android.widget.TextView, query: String, results: List<SearchResult>) {
    val result = results.firstOrNull { it is SearchResult.App } as? SearchResult.App
    val end = result?.prefixEnd(query)
    if (result == null || end == null || end >= result.app.label.length) {
        ghost.text = null
        return
    }
    val full = query + result.app.label.substring(end)
    val available = ghost.width - ghost.paddingLeft - ghost.paddingRight
    if (available > 0 && ghost.paint.measureText(full) > available) {
        ghost.text = null
        return
    }
    ghost.text = android.text.SpannableString(full).apply {
        setSpan(
            android.text.style.ForegroundColorSpan(android.graphics.Color.TRANSPARENT),
            0, query.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }
}

// Owns the global search overlay: ViewStub-lazy inflation, the orchestrator
// and its providers, the results adapter, and IME choreography. Launch paths
// route back through LauncherActivity so reveal animations and launch counts
// apply exactly as they do everywhere else.
class SearchController(
    private val binding: ActivityLauncherBinding,
    private val viewModel: LauncherViewModel,
    private val scope: CoroutineScope,
    private val onLaunchApp: (View?, LaunchableApp) -> Unit,
    private val onLaunchShortcut: (View?, SearchResult.Shortcut) -> Unit,
    // A link and the page to try when no app takes it; false when nothing
    // opened, and the search stays open.
    private val onOpenUri: (String, String?) -> Boolean,
    // The top hit's gear: the system App info page for the app.
    private val onAppInfo: (LaunchableApp) -> Unit = {},
    // Folder search (D3): cheap name hits, match-time icons, and the opener.
    private val folderHits: () -> List<com.supernova.launcher.search.FolderSearchProvider.Hit> = { emptyList() },
    private val folderIcon: (com.supernova.launcher.search.FolderSearchProvider.Hit) -> android.graphics.drawable.Drawable? = { null },
    private val onOpenFolder: (SearchResult.Folder) -> Unit = {},
    // Custom cards matched by name render as full cards; the activity builds
    // the binder so launches route (and hide the overlay) its way.
    private val cardBinder: CardViewBinder? = null,
    // The drawer's column count, which the app tiles share so they line up
    // with the drawer's grid in either orientation.
    private val drawerColumns: (() -> Int)? = null,
    // Match the drawer's icon size and row fit, including automatic rows.
    private val drawerTiles: (() -> AppDrawerAdapter.TileLook?)? = null,
    // The overlay has opened, full screen or as the inset window.
    private val onShown: (fullScreen: Boolean) -> Unit = {},
    // The overlay has closed.
    private val onHidden: () -> Unit = {},
    // Long-presses on an app, an app shortcut or a drawer folder in the
    // results, on either surface: the item's menu, and a drag to the home
    // screen.
    private val onAppLongPress: (View, LaunchableApp) -> Unit = { _, _ -> },
    private val onShortcutLongPress: (View, SearchResult.Shortcut) -> Unit = { _, _ -> },
    private val onFolderLongPress: (View, SearchResult.Folder) -> Unit = { _, _ -> },
    // The private space's row: its name while the phone has one, and its
    // icon. onOpenFolder opens it.
    private val privateSpaceLabel: () -> String? = { null },
    private val privateSpaceIcon: () -> android.graphics.drawable.Drawable? = { null }
) {

    // An app's menu rows a screen reader also gets as actions on it.
    var appActions: (LaunchableApp) -> List<IconAction> = { emptyList() }

    // A contact long-press offers Add to Home and a drag to a chosen cell.
    var onContactLongPress: (View, SearchResult.Contact) -> Unit = { _, _ -> }

    var onContactAction: (Intent) -> Unit = {}

    private var overlay: ViewSearchOverlayBinding? = null
    private var overlaySurface: Surface? = null
    private var drawerSurface: Surface? = null
    private var appliedStyle: List<Any?>? = null
    private var suppressQueryEvents = false

    // One place the results render. The drawer search is the search
    // window, so there are two: the overlay, and the app drawer's own field
    // with a results list standing in for the drawer's.
    private inner class Surface(
        val input: android.widget.EditText,
        val ghost: android.widget.TextView,
        val results: androidx.recyclerview.widget.RecyclerView,
        val cards: CardViewBinder?,
        // After an app or shortcut launch.
        private val onLaunched: () -> Unit,
        // After anything else that leaves search behind (a web search, a
        // contact, a folder, App info).
        private val onDismissed: () -> Unit,
        // What an empty query shows.
        val onEmptyQuery: (Surface) -> Unit
    ) {
        // A query that led somewhere is kept for the empty window's
        // Recent searches.
        fun afterLaunch() {
            rememberQuery(input.text?.toString().orEmpty())
            onLaunched()
        }

        fun dismiss() {
            rememberQuery(input.text?.toString().orEmpty())
            onDismissed()
        }

        var lastResults: List<SearchResult> = emptyList()
        var pendingDrawerSwap: (() -> Unit)? = null
        var appliedStyle: List<Any?>? = null
        val topHitShortcuts = TopHitShortcuts(scope, viewModel.appCatalog())
        val orchestrator: SearchOrchestrator = buildOrchestrator(cards != null)
        val adapter: SearchResultsAdapter =
            SearchResultsAdapter(viewModel.appCatalog(), adapterCallbacks(this)) {
                viewModel.state.value.pausedApps
            }.also { created ->
                cards?.let(created::setCardBinder)
                results.adapter = created
                results.itemAnimator = null
                results.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(results.context)
            }
    }

    // The app drawer's hand-off: it forwards its field's text and the IME's
    // search action, and shows the results list while a query is typed.
    interface DrawerSearch {
        fun query(text: String, onReady: () -> Unit = {})

        fun submit()
    }

    fun attachDrawer(
        input: android.widget.EditText,
        ghost: android.widget.TextView,
        results: androidx.recyclerview.widget.RecyclerView,
        cards: CardViewBinder?,
        afterLaunch: () -> Unit,
        dismiss: () -> Unit
    ): DrawerSearch {
        val surface = Surface(
            input, ghost, results, cards, afterLaunch, dismiss,
            onEmptyQuery = { it.adapter.clear() }
        )
        surface.adapter.showNoMatches = false
        drawerSurface = surface
        return object : DrawerSearch {
            override fun query(text: String, onReady: () -> Unit) {
                // The drawer hides its recent apps immediately after the first
                // query. Keep their icon position through subsequent keystrokes.
                val row = binding.drawerFrequentRow
                if (text.isBlank()) {
                    surface.adapter.drawerIconTop = null
                } else if (row.isVisible && row.isLaidOut) {
                    val cell = row.getChildAt(0)
                    surface.adapter.drawerIconTop = cell?.let { row.top + it.top + it.paddingTop }
                }
                surface.pendingDrawerSwap = onReady.takeIf { text.isNotBlank() }
                onQueryChanged(surface, text)
            }

            override fun submit() = onSearchAction(surface)
        }
    }

    // Shared between the immediate tier and the shortcut provider, so both
    // agree on which apps matched.
    private val appProvider = AppSearchProvider(
        apps = { viewModel.searchableApps() },
        launchCounts = { viewModel.launchCounts() }
    )

    var isOpen = false
        private set

    // The empty window's Recent searches, newest first; read when the
    // window opens (the store is read off the main thread).
    private var recentQueries: List<String> = emptyList()

    // The WINDOW card's picked tab (#590).
    private val appTab = SearchAppTabs.Choice(scope, viewModel)

    // Not while the keyboard is in private mode: nothing typed is kept then.
    private fun rememberQuery(query: String) {
        val trimmed = query.trim()
        val prefs = viewModel.state.value.prefs
        if (trimmed.isEmpty() || prefs.searchPrivateKeyboard || !prefs.searchHistory) return
        viewModel.recordSearch(trimmed)
        recentQueries = (listOf(trimmed) + recentQueries.filterNot { it.equals(trimmed, ignoreCase = true) })
            .take(com.supernova.launcher.data.LauncherPreferences.MAX_RECENT_SEARCHES)
    }

    private fun loadRecentQueries() {
        scope.launch {
            val loaded = viewModel.recentSearches()
            if (loaded == recentQueries) return@launch
            recentQueries = loaded
            if (isOpen && overlay?.searchInput?.text.isNullOrBlank()) showZeroState()
        }
    }

    private fun removeRecentQuery(query: String) {
        recentQueries = recentQueries - query
        scope.launch { viewModel.removeRecentSearch(query) }
        showZeroState()
    }

    private fun clearRecentQueries() {
        val cleared = recentQueries
        recentQueries = emptyList()
        scope.launch { cleared.forEach { viewModel.removeRecentSearch(it) } }
        showZeroState()
    }

    // A recent search tapped: typed back in, so its results are on screen.
    private fun runRecentQuery(query: String) {
        val input = overlay?.searchInput ?: return
        input.setText(query)
        input.setSelection(query.length)
    }

    // A pinned recent search lands here: open as usual, then type the query in
    // so the results are already on screen.
    fun open(query: String) {
        open()
        val ui = ensureInflated()
        ui.searchInput.setText(query)
        ui.searchInput.setSelection(query.length)
    }

    fun open() {
        val ui = ensureInflated()
        applyStyle(ui)
        applyImeOptions(ui)
        if (isOpen) {
            ui.searchInput.requestFocus()
            return
        }
        isOpen = true
        onShown(!windowMode())
        showZeroState()
        loadRecentQueries()
        // From the top, where Recent searches sit, whatever was scrolled to
        // last time.
        ui.searchResults.scrollToPosition(0)
        ui.root.visibility = View.VISIBLE
        ui.root.animate().cancel()
        val backdrop = binding.searchBackdrop
        backdrop.animate().cancel()
        backdrop.visibility = if (windowMode()) View.VISIBLE else View.GONE
        if (Animations.enabled(viewModel.state.value.prefs)) {
            val duration = Animations.duration(viewModel.state.value.prefs, 160L)
            ui.root.alpha = 0f
            ui.root.translationY = binding.root.dp(24f)
            ui.root.animate()
                .alpha(1f).translationY(0f)
                .setDuration(duration)
                .setInterpolator(Motion.OUT)
                .start()
            backdrop.alpha = 0f
            backdrop.animate().alpha(1f).setDuration(duration).setInterpolator(Motion.OUT).start()
        } else {
            ui.root.alpha = 1f
            ui.root.translationY = 0f
            backdrop.alpha = 1f
        }
        ui.searchInput.requestFocus()
        keyboardPending = true
        if (ui.searchInput.hasWindowFocus()) onWindowFocused()
    }

    private var keyboardPending = false

    // Search can open from a Home action before the launcher has window
    // focus. Only replay that opening request, never a dismissed keyboard.
    fun onWindowFocused() {
        if (!keyboardPending) return
        val field = overlay?.searchInput ?: return
        field.post {
            if (keyboardPending && field.hasWindowFocus()) {
                keyboardPending = false
                if (field.hasFocus() && isOpen) imm()?.showSoftInput(field, 0)
            }
        }
    }

    fun hide() {
        if (!isOpen) return
        isOpen = false
        keyboardPending = false
        overlaySurface?.topHitShortcuts?.clear()
        onHidden()
        val ui = overlay ?: return
        overlaySurface?.orchestrator?.cancel()
        suppressQueryEvents = true
        ui.searchInput.text?.clear()
        suppressQueryEvents = false
        ui.searchGhost.text = null
        ui.searchInput.clearFocus()
        imm()?.hideSoftInputFromWindow(ui.searchInput.windowToken, 0)
        ui.root.animate().cancel()
        val backdrop = binding.searchBackdrop
        backdrop.animate().cancel()
        if (Animations.enabled(viewModel.state.value.prefs)) {
            val duration = Animations.duration(viewModel.state.value.prefs, 140L)
            ui.root.animate()
                .alpha(0f).translationY(binding.root.dp(16f))
                .setDuration(duration)
                .setInterpolator(Motion.OUT)
                .withEndAction { if (!isOpen) ui.root.visibility = View.GONE }
                .start()
            if (backdrop.isVisible) {
                backdrop.animate().alpha(0f).setDuration(duration).setInterpolator(Motion.OUT)
                    .withEndAction { if (!isOpen) backdrop.visibility = View.GONE }
                    .start()
            }
        } else {
            ui.root.alpha = 0f
            ui.root.visibility = View.GONE
            backdrop.visibility = View.GONE
        }
    }

    private fun windowMode(): Boolean =
        viewModel.state.value.prefs.searchWindowMode == SearchWindowMode.WINDOW

    // The window rotated or was resized. The tiles' columns follow the
    // drawer's, which follow the width, and a query's rows were cut to the
    // old count, so a surface showing results runs its query again.
    fun onWindowResized() {
        overlaySurface?.appliedStyle = null
        drawerSurface?.appliedStyle = null
        refresh()
    }

    // What the results were made from has changed - an app hidden, renamed
    // or installed, a drawer folder renamed or refilled, often from one of
    // their own menus: a surface showing results runs its query again. Left
    // as they were, a renamed folder's row opened nothing (it goes by name).
    fun refresh() {
        // After a visibility or profile change, don't reuse the previous
        // query's shortcuts while the new set of apps is being searched.
        overlaySurface?.orchestrator?.cancel()
        drawerSurface?.orchestrator?.cancel()
        overlaySurface?.let { surface ->
            if (isOpen) onQueryChanged(surface, surface.input.text?.toString().orEmpty())
        }
        drawerSurface?.let { surface ->
            val query = surface.input.text?.toString().orEmpty()
            if (query.isNotBlank()) onQueryChanged(surface, query)
        }
    }

    // Wallpaper-palette changes arrive without a prefs emission; drop the
    // guard so the next open re-resolves the surface.
    fun invalidateStyle() {
        appliedStyle = null
        overlaySurface?.appliedStyle = null
        drawerSurface?.appliedStyle = null
        overlay?.let(::applyStyle)
    }

    private fun ensureInflated(): ViewSearchOverlayBinding {
        overlay?.let { return it }
        val root = binding.searchStub.inflate()
        val ui = ViewSearchOverlayBinding.bind(root)
        overlay = ui
        root.visibility = View.GONE
        // The floating window's surroundings: a tap there closes search,
        // where before it reached the icons and dock left showing.
        binding.searchBackdrop.setOnClickListener { hide() }

        // The window is adjustNothing and edge-to-edge, so the panel pads
        // itself out of the system bars. The keyboard overlaps the panel, but
        // the results pad past it, so their last rows scroll up above it: a
        // list that nearly fits couldn't be dragged otherwise (#284, #594).
        // WINDOW mode's card starts below the
        // status bar (its top margin clears it, #560), and it is sized by its
        // list instead of the screen: the list is capped where the keyboard
        // (or the card's own bottom gap) begins, so a short list leaves a
        // short card (#456).
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            padPanel(ui, view, insets)
            insets
        }
        root.requestApplyInsets()

        val surface = Surface(
            ui.searchInput, ui.searchGhost, ui.searchResults, cardBinder,
            onLaunched = ::hide, onDismissed = ::hide,
            onEmptyQuery = { showZeroState() }
        )
        overlaySurface = surface
        surface.adapter.onAppTab = { tab ->
            appTab.pick(tab)
            showZeroState()
        }
        SearchWindowFit.onRowCountChange(surface.adapter) { fitWindowFoot(ui) }

        // A drag on the results scrolls them and leaves the keyboard up, as
        // the reference launcher's search does, so the rows past the
        // keyboard's top (the Search with engines last) are reached while
        // typing. Taking the keyboard down on a drag left them out of reach
        // until it was gone, and grew the card under the finger (#594).

        ui.searchInput.doAfterTextChanged { text ->
            if (suppressQueryEvents) return@doAfterTextChanged
            val query = text?.toString().orEmpty()
            onQueryChanged(surface, query)
        }
        ui.searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                onSearchAction(surface)
                true
            } else {
                false
            }
        }
        return ui
    }

    private fun buildOrchestrator(hasCards: Boolean): SearchOrchestrator {
        val context = binding.root.context
        val immediate = listOf(
            MathSearchProvider(),
            appProvider,
            com.supernova.launcher.search.FolderSearchProvider(folderHits, folderIcon),
            com.supernova.launcher.search.PrivateSpaceSearchProvider(privateSpaceLabel, privateSpaceIcon),
            com.supernova.launcher.search.CardSearchProvider { viewModel.feedCards() },
            WebSearchProvider(
                provider = { com.supernova.launcher.search.WebEngine.of(viewModel.state.value.prefs) },
                chips = { SearchTarget.configured(viewModel.state.value.prefs) }
            )
        )
        val async = listOf(
            ShortcutSearchProvider(
                context = context,
                matchedApps = { query ->
                    appProvider.search(query).mapNotNull { (it as? SearchResult.App)?.app }
                },
                userForSerial = { viewModel.appCatalog().userForSerial(it) },
                iconOf = { viewModel.appCatalog().shortcutIcon(it) },
                searchableApps = { viewModel.searchableApps() },
                nonDefaultApps = { com.supernova.launcher.search.NonDefaultApps.of(context.applicationContext) },
                homeShortcuts = {
                    viewModel.state.value.model.items.mapNotNullTo(HashSet(), ShortcutSearchProvider::homeKey)
                }
            ),
            ContactSearchProvider(context.applicationContext) {
                viewModel.state.value.prefs.searchContactCards
            }
        )
        return SearchOrchestrator(
            immediateProviders = immediate,
            asyncProviders = async,
            scope = scope,
            isEnabled = { id -> providerEnabled(id, hasCards) }
        )
    }

    private fun providerEnabled(id: String, hasCards: Boolean): Boolean {
        val prefs = viewModel.state.value.prefs
        return when (id) {
            MathSearchProvider.ID -> prefs.searchCalculator
            ShortcutSearchProvider.ID -> prefs.searchShortcuts
            com.supernova.launcher.search.FolderSearchProvider.ID -> prefs.searchFolders
            com.supernova.launcher.search.CardSearchProvider.ID -> prefs.searchCards && hasCards
            ContactSearchProvider.ID -> prefs.searchContacts
            else -> true
        }
    }

    private fun onQueryChanged(surface: Surface, query: String) {
        if (query.isBlank()) {
            surface.orchestrator.cancel()
            surface.topHitShortcuts.clear()
            surface.lastResults = emptyList()
            surface.ghost.text = null
            surface.onEmptyQuery(surface)
        } else {
            styleSurface(surface)
            // Autocomplete and Enter follow the new text immediately. The
            // provider footer must never occupy a pending shortcut's slot.
            fun preview(results: List<SearchResult>) {
                surface.lastResults = results
                showCompletion(surface.ghost, query, results)
            }
            val swap = surface.pendingDrawerSwap
            surface.orchestrator.search(query, onPreview = if (swap != null) ::preview else null) { results ->
                surface.pendingDrawerSwap = null
                preview(results)
                submitResults(surface, query.trim())
                swap?.invoke()
            }
        }
    }

    private fun submitResults(surface: Surface, query: String) {
        val prefs = viewModel.state.value.prefs
        surface.adapter.submitResults(surface.lastResults, query, topHit(surface, query), prefs, prefs.searchAppsOneRow)
    }

    // The list's colors and column count, per surface and only when the
    // style actually changed: the plate's text and accent, and the POPUP
    // surface for cards (custom and the top hit), as in the feed.
    private fun styleSurface(surface: Surface) {
        val prefs = viewModel.state.value.prefs
        val columns = gridColumns()
        // Not in the key: the submit that follows every call rebinds the tiles.
        surface.adapter.tileLook = drawerTiles?.invoke()
        val key = listOf(
            prefs.styleConfig, prefs.paletteSource, prefs.paletteSeed, prefs.accentColor, prefs.customAccentColor,
            prefs.labelSize, prefs.labelColor, prefs.labelFont, prefs.labelConfig, columns,
            prefs.drawerBgOpacity, prefs.drawerBgColor
        )
        if (key == surface.appliedStyle) return
        surface.appliedStyle = key
        val styles = Styles.resolve(binding.root.context, prefs)
        val plate = styles.of(SurfaceId.DRAWER)
        val cards = styles.of(SurfaceId.CARDS)
        surface.adapter.columns = columns
        surface.adapter.setAppearance(plate.accent, plate.text, cards.surface, cards.text)
        surface.cards?.setAppearance(cards.surface, cards.text, cards.accent)
    }

    // Top hit: once the query is a few letters and the best match
    // starts with it, that app becomes a card carrying its own shortcuts.
    private fun topHit(surface: Surface, query: String): SearchResultsAdapter.TopHit? {
        val app = (surface.lastResults.firstOrNull { it is SearchResult.App } as? SearchResult.App)
            ?.takeIf { query.length >= TOP_HIT_MIN_CHARS && it.prefixEnd(query) != null }?.app
        val shortcuts = surface.topHitShortcuts.forApp(app) {
            // An earlier card can finish loading while a new query is pending.
            if (surface.pendingDrawerSwap == null) submitResults(surface, surface.input.text.toString().trim())
        }
        return app?.let { SearchResultsAdapter.TopHit(it, shortcuts) }
    }

    // The app tiles follow the drawer's column setting; automatic means as
    // many 72dp cells as fit.
    private fun gridColumns(): Int {
        drawerColumns?.let { return it().coerceAtLeast(1) }
        val prefs = viewModel.state.value.prefs
        if (prefs.drawerColumns > 0) return prefs.drawerColumns
        val metrics = binding.root.resources.displayMetrics
        return (metrics.widthPixels / (72 * metrics.density)).toInt().coerceIn(3, 8)
    }

    // Enter opens the first result, else falls through to a web search - the
    // drawer's enter-to-launch feel, extended.
    private fun onSearchAction(surface: Surface) {
        val query = surface.input.text?.toString().orEmpty().trim()
        if (query.isEmpty()) return
        when (val first = SearchResult.firstOpenable(surface.lastResults)) {
            is SearchResult.App -> {
                onLaunchApp(null, first.app)
                surface.afterLaunch()
            }
            is SearchResult.Folder -> {
                onOpenFolder(first)
                surface.dismiss()
            }
            is SearchResult.Shortcut -> {
                onLaunchShortcut(null, first)
                surface.afterLaunch()
            }
            is SearchResult.Contact -> {
                binding.root.openContact(first)
                surface.dismiss()
            }
            else -> {
                val engine = com.supernova.launcher.search.WebEngine.of(viewModel.state.value.prefs)
                if (onOpenUri(engine.searchUrl(query), null)) surface.dismiss()
            }
        }
    }

    private fun adapterCallbacks(surface: Surface) = SearchResultsAdapter.Callbacks(
        onApp = { view, app ->
            onLaunchApp(view, app)
            surface.afterLaunch()
        },
        onShortcut = { view, shortcut ->
            onLaunchShortcut(view, shortcut)
            surface.afterLaunch()
        },
        onContact = { contact ->
            binding.root.openContact(contact)
            surface.dismiss()
        },
        onContactCall = { number ->
            onContactAction(ContactAction.call(number).intent())
            surface.dismiss()
        },
        onContactMessage = { number ->
            onContactAction(ContactAction.message(number).intent())
            surface.dismiss()
        },
        onChip = { chip, query ->
            if (onOpenUri(chip.url(query), chip.fallbackUrl(query))) surface.dismiss()
        },
        onWeb = { web ->
            if (onOpenUri(web.provider.searchUrl(web.query), null)) surface.dismiss()
        },
        onCopyCalculation = ::copyToClipboard,
        onFrequentApp = { view, app ->
            onLaunchApp(view, app)
            surface.afterLaunch()
        },
        onFolder = { folder ->
            onOpenFolder(folder)
            surface.dismiss()
        },
        onAppInfo = { app ->
            onAppInfo(app)
            surface.dismiss()
        },
        onAppLongPress = onAppLongPress,
        onShortcutLongPress = onShortcutLongPress,
        onFolderLongPress = onFolderLongPress,
        onRecent = ::runRecentQuery,
        onRemoveRecent = ::removeRecentQuery,
        onClearRecents = ::clearRecentQueries
    ).also {
        it.appActions = { app -> appActions(app) }
        it.onContactLongPress = { view, contact -> onContactLongPress(view, contact) }
    }

    // The empty search window: recent searches, suggested shortcuts, the
    // recently opened apps, then - under a hairline - the drawer's folders
    // and every app that isn't in one. The floating WINDOW card has the
    // Frequent, Recent and Latest tabs with two rows of apps in place
    // of the recent apps (#590), and stops there, as the reference's window
    // does: it is not a second drawer, and it stays the size of what it
    // shows (#456).
    private fun showZeroState() {
        val prefs = viewModel.state.value.prefs
        // Each list has its own switch (#368, #509); the store keeps the
        // queries, so turning Recent searches back on brings them back.
        // Suggested apps covers the tabs too.
        val tab = appTab.tab.takeIf { windowMode() && prefs.searchRecentApps }
        val frequent = if (prefs.searchRecentApps) viewModel.suggestedApps(tab, gridColumns()) else emptyList()
        val queries = prefs.visibleRecentQueries(recentQueries)
        // Suggested shortcuts are app shortcuts too: "Search app shortcuts"
        // off leaves them out (#510).
        val shortcuts = if (prefs.searchShortcuts) {
            SuggestedShortcuts.pills(viewModel)
        } else {
            emptyList()
        }
        // Folder members live inside their folder, as in the drawer.
        // A folder inside another (#229) lives inside it too.
        val groups = if (windowMode()) {
            emptyList()
        } else {
            viewModel.drawerFolderGroups().filter { viewModel.drawerFolderHasContent(it) }
        }
        val inFolders = groups.filter { viewModel.leavesMainList(it) }.flatMapTo(HashSet()) { it.members }
        val shown = groups.filterNot { com.supernova.launcher.data.TabFolders.keyOf(it.id) in inFolders }
        val folders = shown.map { group ->
            SearchResult.Folder(
                itemId = null, groupId = group.id, label = group.name,
                icon = folderIcon(com.supernova.launcher.search.FolderSearchProvider.Hit(null, group.id, group.name))
            )
        }
        val allApps = if (windowMode()) {
            emptyList()
        } else {
            com.supernova.launcher.data.LabelOrder.sorted(
                viewModel.visibleApps().filterNot { viewModel.hiddenKey(it) in inFolders }
            ) { it.label }
        }
        val surface = overlaySurface ?: return
        styleSurface(surface)
        surface.adapter.submitZeroState(
            prefs, shortcuts, frequent, allApps, folders, queries, tab
        )
    }

    private fun copyToClipboard(value: String) {
        val context = binding.root.context
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("calculation", value))
        Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
    }

    private fun padPanel(ui: ViewSearchOverlayBinding, view: View, insets: WindowInsetsCompat) {
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        // The panel keeps its surface out to the window edges; the field
        // and the results sit in a centred column on a wide screen.
        val gutter = WideScreen.gutterPx(
            view.context, view.resources.displayMetrics.widthPixels - bars.left - bars.right
        )
        val density = view.resources.displayMetrics.density
        val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        if (windowMode()) {
            val panelTop = SearchWindowFit.placeTop(view, (WINDOW_TOP_DP * density).toInt(), bars.top)
            view.setPadding(bars.left + gutter, 0, bars.right + gutter, 0)
            val reserve = maxOf(
                (WINDOW_BOTTOM_DP * density).toInt(),
                imeHeight + (WINDOW_IME_GAP_DP * density).toInt()
            )
            val bar = ui.searchPill.layoutParams as ViewGroup.MarginLayoutParams
            val pill = bar.topMargin + bar.height + bar.bottomMargin
            val screen = (view.parent as? View)?.height?.takeIf { it > 0 }
                ?: view.resources.displayMetrics.heightPixels
            ui.searchResults.maxHeight = (screen - panelTop - pill - reserve).coerceAtLeast(0)
            fitWindowFoot(ui)
            return
        }
        // Navigation buttons (tappableElement; 0 for a gesture handle)
        // get a strip of the panel to themselves, so results never
        // scroll behind them (#324); a handle has the results run under it.
        val nav = bars.bottom
        val buttons = insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom.coerceIn(0, nav)
        view.setPadding(bars.left + gutter, bars.top, bars.right + gutter, buttons)
        val covered = (maxOf(nav, imeHeight) - buttons).coerceAtLeast(0)
        ui.searchResults.maxHeight = BoundedRecyclerView.NO_CAP
        ui.searchResults.setPadding(0, 0, 0, (RESULTS_FOOT_DP * density).toInt() + covered)
    }

    private fun fitWindowFoot(ui: ViewSearchOverlayBinding) {
        if (!windowMode()) return
        SearchWindowFit.fitFoot(ui.searchResults, ui.searchPill, binding.root.dp(WINDOW_FOOT_DP).toInt())
    }

    private fun fitSearchBar(ui: ViewSearchOverlayBinding, windowMode: Boolean) {
        ui.searchPill.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = if (windowMode) marginStart else ui.root.resources.getDimensionPixelSize(R.dimen.space_sm)
        }
        ui.searchIcon.updateLayoutParams<LinearLayout.LayoutParams> {
            val size = if (windowMode) R.dimen.space_ml else R.dimen.search_overlay_icon
            width = ui.root.resources.getDimensionPixelSize(size)
            height = width
            marginEnd = ui.root.resources.getDimensionPixelSize(if (windowMode) R.dimen.space_ms else R.dimen.space_md)
        }
    }

    private fun applyStyle(ui: ViewSearchOverlayBinding) {
        val prefs = viewModel.state.value.prefs
        val key = listOf(
            prefs.searchBarConfig, prefs.themedIcons,
            prefs.styleConfig, prefs.paletteSource, prefs.paletteSeed, prefs.accentColor, prefs.customAccentColor,
            prefs.labelSize, prefs.labelColor, prefs.labelFont, prefs.searchWindowMode,
            prefs.searchWindowHint, prefs.drawerBgOpacity, prefs.drawerBgColor
        )
        if (key == appliedStyle) return
        appliedStyle = key
        val styles = Styles.resolve(binding.root.context, prefs)
        // Search window: the plate wears the drawer's surface and the
        // pill on it the search bar's, so the two read as bar-on-drawer the
        // way the drawer's own field does. A style-picker alpha below 1.0 is
        // a deliberate user choice and passes through.
        // WINDOW mode (D2) floats the panel as a rounded inset card instead
        // of the full-screen sheet.
        val resolved = styles.of(SurfaceId.DRAWER)
        val bar = styles.of(SurfaceId.SEARCH_BAR)
        val windowMode = windowMode()
        overlaySurface?.adapter?.floatingWindow = windowMode
        fitSearchBar(ui, windowMode)
        val params = ui.root.layoutParams as? android.view.ViewGroup.MarginLayoutParams
        if (params != null) {
            val side = if (windowMode) binding.root.dp(14f).toInt() else 0
            params.leftMargin = side
            params.rightMargin = side
            params.topMargin = if (windowMode) binding.root.dp(WINDOW_TOP_DP).toInt() else 0
            params.bottomMargin = if (windowMode) binding.root.dp(WINDOW_BOTTOM_DP).toInt() else 0
            // The floating card wraps its list; the full-screen sheet fills
            // the window.
            params.height = if (windowMode) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
            ui.root.layoutParams = params
            // The inset listener caps the card's list from these margins.
            ViewCompat.requestApplyInsets(ui.root)
        }
        (ui.searchResults.layoutParams as? LinearLayout.LayoutParams)?.let { list ->
            list.height = if (windowMode) ViewGroup.LayoutParams.WRAP_CONTENT else 0
            list.weight = if (windowMode) 0f else 1f
            ui.searchResults.layoutParams = list
        }
        if (windowMode) {
            ui.root.background = com.supernova.launcher.ui.theme.SurfaceShapes.background(
                resolved.surface, null, ui.root.resources.getDimension(R.dimen.search_window_radius)
            )
            ui.root.clipToOutline = true
        } else {
            ui.root.setBackgroundColor(resolved.surface)
            ui.root.clipToOutline = false
        }
        ui.searchPill.background = windowBarBackground(prefs, bar)
        ui.searchPill.elevation = windowBarElevation(prefs)
        ui.searchInput.hint = if (prefs.searchWindowHint) binding.root.context.getString(R.string.search_hint) else null
        ui.searchInput.setTextColor(bar.text)
        ui.searchInput.setHintTextColor((0x99 shl 24) or (bar.text and 0xFFFFFF))
        ui.searchGhost.setTextColor((0x80 shl 24) or (bar.text and 0xFFFFFF))
        ui.searchGhost.typeface = ui.searchInput.typeface
        val iconTint = ColorStateList.valueOf(SearchBarButtons.iconTint(bar.text))
        ImageViewCompat.setImageTintList(ui.searchIcon, iconTint)
        overlaySurface?.let { surface ->
            surface.appliedStyle = null
            styleSurface(surface)
        }
    }

    // The home bar's shadow, as SearchBarView draws it: none on glass, which
    // would show it through (#324: the window took the bar's shape but not
    // its shadow).
    private fun windowBarElevation(prefs: com.supernova.launcher.data.LauncherPrefs): Float {
        val config = SearchBarConfig.decode(prefs.searchBarConfig).desktop
        val shadow = config.shadow && config.pane == null
        return if (shadow) binding.root.dp(BAR_SHADOW_DP) else 0f
    }

    // The window's bar is the home bar opened up: the same glass or fill,
    // radius, opacity, outline and shadow.
    private fun windowBarBackground(
        prefs: com.supernova.launcher.data.LauncherPrefs,
        bar: com.supernova.launcher.ui.theme.ResolvedSurface
    ): android.graphics.drawable.Drawable {
        val config = SearchBarConfig.decode(prefs.searchBarConfig).desktop
        val radius = binding.root.dp(config.radius.coerceIn(0, DesktopSearchBarConfig.MAX_RADIUS).toFloat())
        val alpha = (config.alpha.coerceIn(0f, 1f) * OPAQUE).toInt()
        config.pane?.let { glass -> return GlassPillDrawable(glass, radius).also { it.alpha = alpha } }
        return android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = radius
            if (config.wireframe) {
                setStroke(binding.root.dp(2f).toInt(), (alpha shl 24) or (bar.text and 0xFFFFFF))
            } else {
                setColor((alpha shl 24) or (bar.surface and 0xFFFFFF))
            }
        }
    }

    // IME_FLAG_NO_PERSONALIZED_LEARNING is applied before focus, so the flag
    // is present when the input connection starts. No full-screen keyboard
    // (a phone in landscape): the live results stay in view while typing.
    private fun applyImeOptions(ui: ViewSearchOverlayBinding) {
        val privateKeyboard = viewModel.state.value.prefs.searchPrivateKeyboard
        val target = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            (if (privateKeyboard) EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else 0)
        if (ui.searchInput.imeOptions != target) {
            ui.searchInput.imeOptions = target
        }
    }

    private fun imm(): InputMethodManager? =
        binding.root.context.getSystemService(InputMethodManager::class.java)


    private companion object {
        const val OPAQUE = 255
        // WINDOW mode's floating card: its distance from the window's top and
        // bottom edges, and the gap it keeps above
        // the keyboard.
        const val WINDOW_TOP_DP = 48f
        const val WINDOW_BOTTOM_DP = 160f
        const val WINDOW_IME_GAP_DP = 8f
        const val WINDOW_FOOT_DP = 8f
        const val RESULTS_FOOT_DP = 24f
        const val BAR_SHADOW_DP = 4f
        const val TOP_HIT_MIN_CHARS = 3
    }
}
