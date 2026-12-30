package com.supernova.launcher.data.imports

import com.supernova.launcher.data.AppOverride
import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.LauncherRepository
import com.supernova.launcher.data.Pref
import com.supernova.launcher.data.PrefSpec
import com.supernova.launcher.gesture.ActionShortcut
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.ui.SearchBarConfig
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

// Another launcher's home screen as Super Launcher items and settings: every icon,
// folder and widget on the page and cells it had, the dock in its slots, and
// the grids sized to hold them. Settings the backup says nothing about stay
// as they are.
internal object LayoutConverter {

    class Result(
        val items: List<LauncherItem>,
        val pageCount: Int,
        val defaultPage: Int,
        val prefs: LauncherPrefs,
        // Things Super Launcher has no place for: a folder
        // in a folder, an action it doesn't have.
        val skipped: Int,
        // Widgets whose app is not on this phone.
        val missing: Int
    ) {
        // Preview only counts placed items. Defer drawer picture decoding
        // until confirmation and keep edits the backup leaves alone.
        fun model(
            current: LauncherModel,
            drawerEdits: DrawerEdits?,
            phone: Phone,
            preview: Boolean
        ): LauncherModel {
            val edits = drawerEdits?.takeUnless { preview }
            return current.copy(
                items = items, pageCount = pageCount, defaultPage = defaultPage,
                appOverrides = edits?.merged(current.appOverrides, phone) ?: current.appOverrides
            )
        }
    }

    // What the conversion has to ask the phone: one question each, every
    // one with an answer for tests.
    @Suppress("LongParameterList")
    class Phone(
        // The activity to launch for an app whose own is gone or unnamed.
        val activityFor: (packageName: String, className: String?, userSerial: Long) -> String? =
            { _, className, _ -> className },
        // An installed app's own name, null where it isn't known.
        val appName: (packageName: String, className: String, userSerial: Long) -> String? = { _, _, _ -> null },
        // A kept icon as the text LauncherItem.iconBase64 holds.
        val encodeIcon: (ByteArray) -> String? = { null },
        val encodeAdaptiveIcon: (background: ByteArray, foreground: ByteArray) -> String? = { _, _ -> null },
        val hasPackDrawable: (pack: String, drawable: String) -> Boolean = { _, _ -> false },
        // The widget's name, null where its app is not installed.
        val widgetName: (provider: String, userSerial: Long) -> String? = { provider, _ -> provider },
        // The default inset in dp for a widget with padding enabled.
        val widgetPadding: (provider: String) -> Int? = { null },
        val actionLabel: (GestureAction) -> String = { it.name },
        // Whether the app is on this phone, for the drawer's tabs and folders.
        val installed: (packageName: String, userSerial: Long) -> Boolean = { _, _ -> true },
        val groupNames: GroupNames = GroupNames(),
        val newId: () -> String = { UUID.randomUUID().toString() }
    )

    fun convert(layout: ForeignLayout, base: LauncherPrefs, phone: Phone = Phone()): Result {
        val maker = ItemMaker(phone)
        val prefs = layout.homePrefs?.appliedTo(base, maker::binding) ?: base
        return Placement(DrawerFolderItems.expanded(layout), prefs, maker).result()
    }

    private fun dockWidth(item: ForeignItem): Int =
        if (item.kind == ForeignKind.WIDGET) ceil(item.spanX).toInt().coerceAtLeast(1) else 1

    // Where everything goes.
    private class Placement(val layout: ForeignLayout, val base: LauncherPrefs, val maker: ItemMaker) {
        val desktop = layout.items.filter { it.place == ForeignPlace.DESKTOP }
        val dock = layout.items.filter { it.place == ForeignPlace.DOCK }
        val members = layout.items.filter { it.place == ForeignPlace.FOLDER }.groupBy { it.parentId }
        val out = ArrayList<LauncherItem>()
        var skipped = 0
        var halfCells = false
        val pages = pageNumbers()
        val cols = gridSize(layout.grid.cols ?: base.gridCols, desktop.maxOfOrNull { it.x + it.spanX })
        val rows = gridSize(layout.grid.rows ?: base.gridRows, desktop.maxOfOrNull { it.y + it.spanY })
        val dockCount = Pref.dockCount.clamped(
            max(layout.grid.dockSlots ?: base.dockCount, dock.maxOfOrNull { slot(it) + dockWidth(it) } ?: 1)
        )

        fun result(): Result {
            desktop.forEach { item -> pages[item.page]?.let { page -> place(item, onDesktop(item, page)) } }
            val dockPages = placeDock()
            // What sat in a folder that is itself nowhere.
            val folders = layout.items
                .filter { it.kind == ForeignKind.FOLDER && it.place != ForeignPlace.FOLDER }
                .map { it.id }
            skipped += members.filterKeys { it !in folders }.values.sumOf { it.size }
            // A widget whose app is gone was counted as it was passed over.
            val leftOut = skipped + layout.unread - maker.missing
            val shown = shownPages()
            val items = out.map { item ->
                if (item.container == ContainerType.WORKSPACE) item.copy(page = shown[item.page] ?: 0) else item
            }
            val pageCount = max(shown.values.maxOfOrNull { it + 1 } ?: 1, layout.grid.pageCount ?: 1)
                .coerceIn(1, LauncherRepository.MAX_PAGES)
            // A numbered page can be Home even if it has no icons.
            val home = if (layout.literalPages) {
                layout.homePage.takeIf { it in 0 until pageCount }
            } else {
                pages[layout.homePage]?.let(shown::get)
            } ?: 0
            return Result(items, pageCount, home, prefs(dockPages), leftOut, maker.missing)
        }

        // Where each page ends up. Real page numbers stay; ids that only
        // order the pages close up once more, over a page that got nothing.
        private fun shownPages(): Map<Int, Int> {
            val used = out.filter { it.container == ContainerType.WORKSPACE }.map { it.page }.distinct().sorted()
            return if (layout.literalPages) {
                pages.values.associateWith { it }
            } else {
                used.withIndex().associate { it.value to it.index }
            }
        }

        // A backup with the drawer's tabs and folders has them as that
        // launcher sorted them: Smart Folders go off, so no folder made here
        // sorts the same apps a second time.
        private fun prefs(dockPages: Int): LauncherPrefs {
            val grid = layout.grid
            val groups = layout.groups
            val looked = layout.folderLook?.appliedTo(base) ?: base
            val windowed = layout.folderWindow?.appliedTo(looked) ?: looked
            val iconed = layout.iconLook?.appliedTo(windowed) ?: windowed
            val search = layout.searchPlacement?.let { placement ->
                val bars = SearchBarConfig.decode(base.searchBarConfig)
                bars.copy(desktop = bars.desktop.copy(placement = placement.name)).encode()
            }
            return iconed.copy(
                searchBarConfig = search ?: base.searchBarConfig,
                gridCols = cols,
                gridRows = rows,
                dockCount = dockCount,
                dockPages = Pref.dockPages.clamped(dockPages),
                dockEnabled = base.dockEnabled || dock.isNotEmpty(),
                subgrid = base.subgrid || grid.subgrid || halfCells,
                drawerColumns = count(grid.drawerCols, Pref.drawerColumns, base.drawerColumns),
                drawerRows = count(grid.drawerRows, Pref.drawerRows, base.drawerRows),
                drawerColumnsLand = count(grid.drawerColsLand, Pref.drawerColumnsLand, base.drawerColumnsLand),
                drawerRowsLand = count(grid.drawerRowsLand, Pref.drawerRowsLand, base.drawerRowsLand),
                folderColumns = grid.folderCols?.let { Pref.folderColumns.clamped(max(1, it)) } ?: base.folderColumns,
                smartFolders = base.smartFolders && groups == null,
                drawerGroups = groups?.let { DrawerGroupConverter.merged(it, base.drawerGroups, maker.phone) }
                    ?: base.drawerGroups
            )
        }

        // Page numbers as Super Launcher counts them. Ids that only order the
        // pages close up; real page numbers keep their gaps, past the last
        // page Super Launcher can have they are left out.
        private fun pageNumbers(): Map<Int, Int> {
            val used = desktop.map { it.page }.distinct().sorted()
            val numbered = if (layout.literalPages) {
                used.filter { it >= 0 }.associateWith { it }
            } else {
                used.withIndex().associate { it.value to it.index }
            }
            val kept = numbered.filterValues { it < LauncherRepository.MAX_PAGES }
            skipped += desktop.count { it.page !in kept }
            return kept
        }

        private fun gridSize(stated: Int, reach: Float?): Int =
            Pref.gridCols.clamped(max(stated, ceil((reach ?: 0f) - EDGE).toInt()))

        private fun slot(item: ForeignItem): Int = item.x.roundToInt().coerceAtLeast(0)

        // The item where the given copy puts it, with what a folder holds;
        // no copy, and it and they are left out.
        private fun place(source: ForeignItem, placed: LauncherItem?) {
            val inside = members[source.id].orEmpty().takeIf { source.kind == ForeignKind.FOLDER }.orEmpty()
            if (placed == null) {
                skipped += 1 + inside.size
            } else {
                out += placed
                val made = inside.sortedWith(compareBy({ it.rank }, { it.y }, { it.x }))
                    .mapNotNull { member -> member.takeIf { it.kind !in NOT_IN_FOLDERS }?.let(maker::make) }
                skipped += inside.size - made.size
                made.forEachIndexed { rank, member ->
                    out += member.copy(container = ContainerType.FOLDER, folderId = placed.id, rank = rank)
                }
            }
        }

        private fun onDesktop(item: ForeignItem, page: Int): LauncherItem? {
            val x = halves(item.x)
            val y = halves(item.y)
            val onCells = x % 2 == 0 && y % 2 == 0
            return maker.make(item)?.copy(page = page)?.let { made ->
                when {
                    item.kind == ForeignKind.WIDGET -> widgetOn(made, x, y, halves(item.spanX), halves(item.spanY))
                    onCells -> made.copy(cellX = x / 2, cellY = y / 2)
                    else -> {
                        halfCells = true
                        made.copy(
                            cellX = x / 2,
                            cellY = y / 2,
                            workspaceX = (x / 2f + HALF) / cols,
                            workspaceY = (y / 2f + HALF) / rows
                        )
                    }
                }
            }
        }

        // A widget on its cells, given in half cells: whole ones where
        // every edge sits on one.
        private fun widgetOn(made: LauncherItem, x: Int, y: Int, spanX: Int, spanY: Int): LauncherItem {
            val w = spanX.coerceAtLeast(1)
            val h = spanY.coerceAtLeast(1)
            val whole = listOf(x, y, w, h).all { it % 2 == 0 }
            // Like an icon off its cells, it turns Subgrid positioning on,
            // which it is resized in (#536).
            if (!whole) halfCells = true
            val unit = if (whole) 2 else 1
            return made.copy(
                cellX = x / unit, cellY = y / unit, spanX = w / unit, spanY = h / unit, halfCells = !whole
            )
        }

        // Keep each item in its slots or use the closest free run on its page.
        private fun placeDock(): Int {
            val taken = HashSet<Int>()
            var lastPage = 0
            dock.sortedWith(compareBy({ it.page }, { slot(it) })).forEach { item ->
                val page = item.page.coerceAtLeast(0)
                val width = dockWidth(item)
                val free = (0..dockCount - width)
                    .filter { start -> (start until start + width).none { page * dockCount + it in taken } }
                    .minByOrNull { abs(it - slot(item)) }
                val fits = item.kind != ForeignKind.WIDGET || item.spanY <= 1f
                val docks = fits && page < Pref.dockPages.clamped(page + 1)
                val made = item.takeIf { docks && free != null }?.let(maker::make)
                if (made != null && free != null) {
                    val rank = page * dockCount + free
                    taken.addAll(rank until rank + width)
                    lastPage = max(lastPage, page)
                }
                val rank = page * dockCount + (free ?: 0)
                place(item, made?.copy(container = ContainerType.DOCK, rank = rank, spanX = width))
            }
            return lastPage + 1
        }
    }

    // One of the other launcher's items as Super Launcher's own, not yet anywhere.
    private class ItemMaker(val phone: Phone) {
        var missing = 0
            private set

        // Null for what Super Launcher can't hold.
        fun make(item: ForeignItem): LauncherItem? {
            val start = LauncherItem(
                id = phone.newId(), itemType = ItemType.APP, label = item.title, userSerial = item.userSerial
            )
            return made(item, start)?.let { made ->
                // A shortcut the user gave a blank name showed no label.
                val hidden = made.itemType == ItemType.SHORTCUT && item.ownTitle == true && item.title.isBlank()
                val titled = if (hidden) made.copy(shortcutEdit = AppOverride(hideLabel = true)) else made
                withSwipes(titled, item)
            }
        }

        private fun withSwipes(made: LauncherItem, item: ForeignItem): LauncherItem {
            val opens = made.itemType == ItemType.FOLDER && item.swipeToOpen
            val hasSwipe = opens || item.swipeUp != null || item.swipeDown != null
            if (!hasSwipe || made.itemType == ItemType.WIDGET) return made
            val up = item.swipeUp?.let(::swipe)
            val down = item.swipeDown?.let(::swipe)
            return made.copy(
                swipeToOpen = opens,
                swipeAction = up?.target, swipeLabel = up?.label,
                swipeActionDown = down?.target, swipeLabelDown = down?.label
            )
        }

        private class Swipe(val target: String, val label: String)

        // As the swipe picker stores them: a launcher action, an app or
        // shortcut with its profile, or an intent made by another app.
        private fun swipe(source: ForeignSwipe): Swipe? {
            val binding = binding(source) ?: return null
            val target = when (binding.action) {
                GestureAction.LAUNCH_APP, GestureAction.LAUNCH_SHORTCUT, GestureAction.LAUNCH_INTENT ->
                    binding.payload
                else -> ActionShortcut.encode(binding.action, binding.payload)
            }
            return target?.let { Swipe(it, binding.label ?: phone.actionLabel(binding.action)) }
        }

        // Icon swipes, home gestures and the Home button all use the same
        // named intents. Resolve the app and profile before replacing a binding.
        fun binding(source: ForeignSwipe): GestureBinding? {
            val intent = source.intent
            val name = intent.extras[OWN_ACTION]
            return if (name != null) {
                ownAction(name, intent.extras[PAGE_NUMBER])?.copy(label = source.label)
            } else {
                appBinding(source)
            }
        }

        private fun appBinding(source: ForeignSwipe): GestureBinding? {
            val intent = source.intent
            val serial = source.userSerial
            val pkg = intent.targetPackage?.takeIf { phone.installed(it, serial) } ?: return null
            val shortcut = intent.extras["shortcut_id"]?.takeIf { it.isNotBlank() }
            val cls = phone.activityFor(pkg, intent.component?.second, serial)
            val label = source.label ?: cls?.let { phone.appName(pkg, it, serial) } ?: pkg
            return when {
                shortcut != null -> GestureBinding(GestureAction.LAUNCH_SHORTCUT, "$pkg|$shortcut@$serial", label)
                intent.action == ACTION_MAIN || intent.action == null ->
                    cls?.let { GestureBinding(GestureAction.LAUNCH_APP, "$pkg/$it@$serial", label) }
                serial == 0L -> GestureBinding(GestureAction.LAUNCH_INTENT, intent.uri, label)
                else -> null
            }
        }

        private fun made(item: ForeignItem, start: LauncherItem): LauncherItem? =
            when (item.kind) {
                // A folder keeps an icon only where it was given one.
                ForeignKind.FOLDER ->
                    start.copy(itemType = ItemType.FOLDER, iconBase64 = item.icon?.let(phone.encodeIcon))
                ForeignKind.WIDGET -> widget(item, start)
                ForeignKind.APP -> app(item, start)
                ForeignKind.APP_SHORTCUT -> appShortcut(item, start)
                ForeignKind.INTENT -> intent(item, start)
            }

        private fun widget(item: ForeignItem, start: LauncherItem): LauncherItem? {
            val provider = item.widgetProvider?.takeIf { IntentText.component(it) != null }
            val name = provider?.let { phone.widgetName(it, item.userSerial) }
            if (provider != null && name == null) missing++
            return name?.let {
                val padding = when (item.widgetPadded) {
                    true -> phone.widgetPadding(provider)?.let(Pref.widgetPadding::clamped)
                    false -> 0
                    null -> null
                }
                start.copy(
                    itemType = ItemType.WIDGET, widgetProvider = provider, widgetPadding = padding,
                    label = item.title.ifEmpty { it }
                )
            }
        }

        // A blank title is its app's name (#610), unless it is a name the
        // user gave it: a blank one of those hid the label, which here is the
        // copy's Hide label.
        private fun app(item: ForeignItem, start: LauncherItem): LauncherItem? {
            val pkg = item.intent?.targetPackage
            val cls = pkg?.let { phone.activityFor(it, item.intent.component?.second, item.userSerial) }
            return cls?.let {
                val blank = item.title.isBlank()
                start.copy(
                    packageName = pkg,
                    className = it,
                    label = if (blank) phone.appName(pkg, it, item.userSerial).orEmpty() else item.title,
                    appEdit = AppOverride(hideLabel = true).takeIf { blank && item.ownTitle == true }
                )
            }
        }

        private fun appShortcut(item: ForeignItem, start: LauncherItem): LauncherItem? {
            val pkg = item.intent?.targetPackage
            val id = item.shortcutId?.takeIf { it.isNotEmpty() }
            return if (pkg == null || id == null) {
                null
            } else {
                start.copy(
                    itemType = ItemType.SHORTCUT,
                    packageName = pkg,
                    className = phone.activityFor(pkg, item.intent.component?.second, item.userSerial),
                    shortcutId = id,
                    iconBase64 = item.icon?.let(phone.encodeIcon)
                )
            }
        }

        private fun intent(item: ForeignItem, start: LauncherItem): LauncherItem? {
            val intent = item.intent
            val ownAction = intent?.extras?.get(OWN_ACTION)
            return when {
                intent == null -> null
                // One of the other launcher's own actions: Super Launcher's twin
                // of it, or nothing.
                ownAction != null -> ownAction(ownAction, intent.extras[PAGE_NUMBER])?.let {
                    start.copy(itemType = ItemType.SHORTCUT, intentUri = ActionShortcut.encode(it.action, it.payload))
                }
                // An app's own entry, kept as an intent.
                intent.action == ACTION_MAIN && CATEGORY_LAUNCHER in intent.categories && intent.component != null ->
                    app(item, start)
                else -> start.copy(
                    itemType = ItemType.SHORTCUT, intentUri = intent.uri, iconBase64 = item.icon?.let(phone.encodeIcon)
                )
            }
        }
    }

    private fun halves(cells: Float): Int = (cells * 2f).roundToInt().coerceAtLeast(0)

    // The launcher's own settings screen is named after it, so by its ending.
    // Its page jump keeps its 0-based page; one with no page goes to the
    // home page, as it does there.
    private fun ownAction(name: String, page: String?): GestureBinding? {
        if (name == GOTO_SCREEN) {
            val index = page?.toIntOrNull()?.coerceAtLeast(0)
            return if (index == null) {
                GestureBinding(GestureAction.DEFAULT_PAGE)
            } else {
                GestureBinding(GestureAction.JUMP_TO_PAGE, index.toString())
            }
        }
        val action = OWN_ACTIONS[name] ?: GestureAction.OPEN_SETTINGS.takeIf { name.endsWith("_SETTINGS") }
        return action?.let { GestureBinding(it) }
    }

    private val OWN_ACTIONS = mapOf(
        "VOICE_SEARCH" to GestureAction.VOICE_SEARCH,
        "APP_DRAWER" to GestureAction.OPEN_DRAWER,
        "APP_SEARCH" to GestureAction.OPEN_SEARCH,
        "TEXT_SEARCH" to GestureAction.OPEN_SEARCH,
        "EXPAND_STATUS_BAR" to GestureAction.EXPAND_NOTIFICATIONS,
        "EXPAND_STATUS_SETTINGS_BAR" to GestureAction.QUICK_SETTINGS,
        "SHOW_RECENT_APPS" to GestureAction.RECENTS,
        "SHOW_PREVIEWS" to GestureAction.DESKTOP_PREVIEWS,
        "SCREEN_OFF" to GestureAction.LOCK_SCREEN,
        "GOTO_DEFAULT_SCREEN" to GestureAction.DEFAULT_PAGE,
        "TOGGLE_DOCK" to GestureAction.TOGGLE_DOCK,
        "TOGGLE_STATUS_BAR" to GestureAction.TOGGLE_STATUS_BAR,
        "ASSIST" to GestureAction.ASSISTANT
    )
    private val NOT_IN_FOLDERS = setOf(ForeignKind.FOLDER, ForeignKind.WIDGET)
    private const val EDGE = 0.05f
    private const val HALF = 0.5f
    private const val OWN_ACTION = "LAUNCHER_ACTION"
    private const val GOTO_SCREEN = "GOTO_SCREEN"
    private const val PAGE_NUMBER = "PAGE_NUMBER"
    private const val ACTION_MAIN = "android.intent.action.MAIN"
    private const val CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER"
}

// A count the backup states, held to the setting's range; the setting as it
// was where the backup says nothing.
private fun count(stated: Int?, spec: PrefSpec<Int>, kept: Int): Int =
    stated?.let { spec.clamped(max(1, it)) } ?: kept
