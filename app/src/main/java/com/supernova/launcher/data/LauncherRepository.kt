package com.supernova.launcher.data

import android.content.Context
import android.content.res.Resources
import android.util.AtomicFile
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.supernova.launcher.R
import com.supernova.launcher.runLogged
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

class LauncherRepository(private val context: Context) {

    // encodeDefaults keeps schema fields (version, userSerial, ...) present in
    // persisted JSON even when they equal their defaults, so migrations can
    // trust what they read back.
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // flowOn keeps the whole-document JSON decode off whichever thread
    // collects; the state combine reads through this. A stored layout this
    // build can't read shows as an empty one, but stays as it is (decode).
    // The store re-emits on every write to it, a changed setting included:
    // the document is decoded only when its own text has moved.
    val modelFlow: Flow<LauncherModel> = context.supernovaStore.data
        .map { prefs -> prefs[StoreKeys.model] }
        .distinctUntilChanged()
        .map { raw -> decode(raw) ?: LauncherModel(version = CURRENT_MODEL_VERSION) }
        .distinctUntilChanged()
        .flowOn(kotlinx.coroutines.Dispatchers.Default)

    // The last document decoded, by its text: an edit starts from the
    // layout the flow has already decoded instead of decoding it again.
    @Volatile
    private var lastDecoded: Pair<String, LauncherModel>? = null

    // Null for a stored layout that doesn't decode, one written by a newer
    // build say (an older one installed over it can't read its new types).
    // Nothing is ever written over it (mutate), so installing a build that
    // can read it brings it back; a copy is kept in files/ as well.
    private fun decode(raw: String?): LauncherModel? {
        if (raw == null) return LauncherModel(version = CURRENT_MODEL_VERSION)
        val cached = lastDecoded?.takeIf { it.first == raw }?.second
        return cached ?: decodeDocument(raw)?.also { lastDecoded = raw to it }
    }

    private fun decodeDocument(raw: String): LauncherModel? {
        return runCatching { json.decodeFromString<LauncherModel>(raw) }
            .onFailure { failure ->
                // Into the shared log too: this is the failure a tester most
                // needs to be able to send.
                com.supernova.launcher.Diagnostics.caught("read the stored layout; leaving it untouched", failure)
                runCatching {
                    val copy = File(context.filesDir, "unreadable_model.json")
                    if (!copy.exists() || copy.readText() != raw) copy.writeText(raw)
                }
            }
            .getOrNull()
            ?.let(ModelMigrations::migrate)
    }

    // The retired folder A-Z setting (StoreKeys.retiredFolderSortAz): left
    // on, every folder is sorted once so none looks different; either way
    // the key goes. Not over a layout this build can't read.
    suspend fun retireFolderSortAz() {
        lock.withLock {
            val values = context.supernovaStore.data.first()
            val on = values[StoreKeys.retiredFolderSortAz] ?: return
            val current = decode(values[StoreKeys.model]) ?: return
            val sorted = if (on) FolderSort.allSorted(current) else current
            context.supernovaStore.edit { prefs ->
                if (sorted != current) prefs[StoreKeys.model] = json.encodeToString(sorted)
                prefs.remove(StoreKeys.retiredFolderSortAz)
            }
        }
    }

    // False while the stored layout can't be decoded: nothing may act on the
    // empty stand-in, like the widget sweep freeing every id it doesn't see.
    suspend fun modelReadable(): Boolean = decode(context.supernovaStore.data.first()[StoreKeys.model]) != null

    suspend fun addAppToWorkspace(
        app: LaunchableApp,
        page: Int,
        cellX: Int,
        cellY: Int,
        cols: Int,
        rows: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList(),
        mergeFolders: Boolean = true,
        mergeTargetId: String? = null
    ) {
        val item = LauncherItem(
            id = id(),
            itemType = ItemType.APP,
            container = ContainerType.WORKSPACE,
            page = page,
            cellX = cellX,
            cellY = cellY,
            workspaceX = workspaceX,
            workspaceY = workspaceY,
            label = app.label,
            packageName = app.packageName,
            className = app.className,
            userSerial = app.userSerial
        )
        addNewWorkspaceItem(item, cols, rows, displace, mergeFolders, mergeTargetId)
    }

    // A new install on the first free cell of the first page with one,
    // checked and placed under the lock: every open screen's view model
    // hears the same install, and only the first to get here adds it.
    suspend fun autoAddApp(app: LaunchableApp, cols: Int, rows: Int) {
        mutateFitted(cols, rows) { current -> AutoAdd.place(current, app, id(), cols, rows) }
    }

    suspend fun addShortcutToWorkspace(
        app: LaunchableApp,
        shortcutId: String,
        label: String,
        page: Int,
        cellX: Int,
        cellY: Int,
        cols: Int,
        rows: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        iconBase64: String? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList(),
        mergeFolders: Boolean = true,
        mergeTargetId: String? = null
    ) {
        val item = LauncherItem(
            id = id(),
            itemType = ItemType.SHORTCUT,
            container = ContainerType.WORKSPACE,
            page = page,
            cellX = cellX,
            cellY = cellY,
            workspaceX = workspaceX,
            workspaceY = workspaceY,
            label = label,
            packageName = app.packageName,
            className = app.className,
            shortcutId = shortcutId,
            userSerial = app.userSerial,
            iconBase64 = iconBase64
        )
        addNewWorkspaceItem(item, cols, rows, displace, mergeFolders, mergeTargetId)
    }

    // A drawer folder placed on the home screen: a new folder with the
    // group's name and icon, holding the apps and folders given, in their
    // order. The copy is the home screen's own; the drawer group stays as
    // it is.
    suspend fun addFolderToWorkspace(
        group: DrawerGroup,
        contents: List<FolderCopy>,
        page: Int,
        cellX: Int,
        cellY: Int,
        cols: Int,
        rows: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList()
    ) {
        if (contents.isEmpty()) return
        val folder = group.withIconOn(
            LauncherItem(
                id = id(),
                itemType = ItemType.FOLDER,
                container = ContainerType.WORKSPACE,
                page = page,
                cellX = cellX,
                cellY = cellY,
                workspaceX = workspaceX,
                workspaceY = workspaceY,
                label = group.name,
                hideLabel = group.hideLabel
            )
        )
        val members = FolderFromDrawer.items(folder.id, contents, ::id)
        mutateFitted(cols, rows) { withNewFolder(it, folder, members, displace, cols, rows) }
    }

    // A launcher action, an activity, or a legacy created shortcut: a SHORTCUT
    // item carrying an intentUri (and an optional snapshot icon) rather than an
    // app-shortcut id. launchItem routes on the uri.
    suspend fun addIntentItemToWorkspace(
        intentUri: String,
        label: String,
        iconBase64: String?,
        page: Int,
        cellX: Int,
        cellY: Int,
        cols: Int,
        rows: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList()
    ) {
        val item = LauncherItem(
            id = id(),
            itemType = ItemType.SHORTCUT,
            container = ContainerType.WORKSPACE,
            page = page,
            cellX = cellX,
            cellY = cellY,
            workspaceX = workspaceX,
            workspaceY = workspaceY,
            label = label,
            intentUri = intentUri,
            iconBase64 = iconBase64
        )
        addNewWorkspaceItem(item, cols, rows, displace, mergeFolders = false)
    }

    suspend fun addAppToDock(app: LaunchableApp, rank: Int, cols: Int, rows: Int, preferredPage: Int = 0) {
        addNewItemToDock(
            LauncherItem(
                id = id(),
                itemType = ItemType.APP,
                container = ContainerType.DOCK,
                rank = rank,
                label = app.label,
                packageName = app.packageName,
                className = app.className,
                userSerial = app.userSerial
            ),
            emptyList(), rank, cols, rows, preferredPage
        )
    }

    suspend fun addShortcutToDock(
        app: LaunchableApp,
        shortcutId: String,
        label: String,
        iconBase64: String?,
        rank: Int,
        cols: Int,
        rows: Int,
        preferredPage: Int = 0
    ) {
        addNewItemToDock(
            LauncherItem(
                id = id(),
                itemType = ItemType.SHORTCUT,
                container = ContainerType.DOCK,
                rank = rank,
                label = label,
                packageName = app.packageName,
                className = app.className,
                shortcutId = shortcutId,
                userSerial = app.userSerial,
                iconBase64 = iconBase64
            ),
            emptyList(), rank, cols, rows, preferredPage
        )
    }

    suspend fun addFolderToDock(
        group: DrawerGroup,
        contents: List<FolderCopy>,
        rank: Int,
        cols: Int,
        rows: Int,
        preferredPage: Int = 0
    ) {
        if (contents.isEmpty()) return
        val folder = group.withIconOn(
            LauncherItem(
                id = id(), itemType = ItemType.FOLDER, container = ContainerType.DOCK, rank = rank, label = group.name,
                hideLabel = group.hideLabel
            )
        )
        addNewItemToDock(
            folder, FolderFromDrawer.items(folder.id, contents, ::id), rank, cols, rows, preferredPage
        )
    }

    // A new item into a dock slot, with its folder members if it is a folder.
    private suspend fun addNewItemToDock(
        item: LauncherItem,
        members: List<LauncherItem>,
        rank: Int,
        cols: Int,
        rows: Int,
        preferredPage: Int
    ) {
        mutateFitted(cols, rows) { withNewDockItem(it, item, members, rank, cols, rows, preferredPage) }
    }

    suspend fun moveItemToWorkspace(
        itemId: String,
        page: Int,
        cellX: Int,
        cellY: Int,
        cols: Int,
        rows: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList(),
        mergeFolders: Boolean = true,
        mergeTargetId: String? = null
    ) {
        mutateFitted(cols, rows) { original ->
            val current = applyDisplacement(original, displace, itemId, cols, rows) ?: original
            val moving = current.items.firstOrNull { it.id == itemId } ?: return@mutateFitted original
            val target = mergeTarget(current, page, cellX, cellY, itemId, mergeTargetId)

            // Folder semantics win over collision: dropping onto an icon or
            // folder merges as before. Reorder drops (mergeFolders = false)
            // land beside the target instead - the caller already ruled the
            // hover outside the folder centre zone.
            val next = when {
                mergeFolders && target != null && target.itemType == ItemType.FOLDER &&
                    NestedFolders.canHold(current.items, target.id, moving) ->
                    moveIntoFolderModel(current, moving, target.id)
                mergeFolders && target != null && isFolderEligible(moving) && isFolderEligible(target) ->
                    createNewFolderModel(current, moving, target)
                else -> {
                    val moved = moving.copy(
                        container = ContainerType.WORKSPACE,
                        page = page,
                        cellX = cellX,
                        cellY = cellY,
                        workspaceX = workspaceX?.coerceIn(0f, 1f),
                        workspaceY = workspaceY?.coerceIn(0f, 1f),
                        folderId = null,
                        rank = 0
                    )
                    // Occupied destination: relocate to the nearest free
                    // cell, or bounce the drop entirely (with any
                    // displacement undone) when the page is full.
                    val placed = resolvePlacement(current, moved, cols, rows) ?: return@mutateFitted original
                    current.copy(items = current.items.map { if (it.id == placed.id) placed else it })
                }
            }
            // An app taken out of a folder may leave too little of it to
            // stay a folder.
            if (moving.container == ContainerType.FOLDER) withSparseFolderDissolved(next, moving.folderId) else next
        }
    }

    suspend fun moveItemToDock(itemId: String, rank: Int) {
        mutate { current -> movedToDock(current, itemId, rank) }
    }

    // The app list went from [before] to [now]: see AppNames and
    // AppRetargets. Icons left on a switched-off activity are looked for on
    // every scan, not only on a change: one may have been left so while the
    // launcher wasn't running, or by an older version. So are app icons an
    // older import left with no name (AppNames.filled, #610).
    suspend fun followApps(
        before: List<LaunchableApp>,
        now: List<LaunchableApp>,
        main: (packageName: String, userSerial: Long) -> String?
    ) {
        AppKeyMoves.moves(before, now).takeIf { it.isNotEmpty() }?.let { moveAppKeys(it) }
        val model = modelFlow.first()
        if (before == now && !AppRetargets.needed(model, now) && AppNames.blanks(model, now) == 0) return
        mutate { current ->
            AppNames.filled(AppNames.followed(AppRetargets.followed(current, before, now, main), before, now), now)
        }
    }

    // What the drawer keeps by activity, moved to the one an app swapped to:
    // its drawer edit in the layout, the rest in the settings. A layout this
    // build can't read is left as it is, as mutate leaves it.
    private suspend fun moveAppKeys(moves: Map<String, String>) = withContext(Dispatchers.Default) {
        lock.withLock {
            context.supernovaStore.edit { prefs ->
                prefs[StoreKeys.model]?.let(::decode)?.let { model ->
                    val overrides = AppKeyMoves.movedOverrides(model.appOverrides, moves)
                    if (overrides != model.appOverrides) {
                        prefs[StoreKeys.model] = json.encodeToString(model.copy(appOverrides = overrides))
                    }
                }
                AppKeyMoves.moveSettings(prefs, moves)
            }
        }
    }

    // A drop on the middle of a dock icon: into the folder there, or a new
    // folder of the two. An item from the drawer comes in new.
    suspend fun mergeIntoDock(item: LauncherItem, rank: Int) {
        mutate { current ->
            val moving = current.items.firstOrNull { it.id == item.id } ?: item
            DockFolders.merged(current, moving, rank, id(), context.getString(R.string.folder))
        }
    }

    suspend fun moveItemIntoFolder(itemId: String, folderId: String) {
        mutate { current ->
            val moving = current.items.firstOrNull { it.id == itemId } ?: return@mutate current
            if (!NestedFolders.canHold(current.items, folderId, moving)) return@mutate current
            moveIntoFolderModel(current, moving, folderId)
        }
    }

    // Select apps' result, in one change: the ticked apps come in as new items
    // (drawer copies), the unticked ones go, and a folder left too small gives
    // way.
    suspend fun applyFolderChecklist(folderId: String, added: List<LaunchableApp>, removedIds: Set<String>) {
        mutate { current ->
            FolderChecklist.applied(current, folderId, added.map { app -> app to id() }, removedIds)
        }
    }

    suspend fun renameFolder(folderId: String, name: String) {
        mutate { current ->
            current.copy(
                items = current.items.map {
                    if (it.id == folderId && it.itemType == ItemType.FOLDER) it.copy(label = name.trim()) else it
                }
            )
        }
    }

    // A placed shortcut's own label (a pinned shortcut, a launcher action,
    // a picked activity). An app icon's rename is an app override instead.
    suspend fun renameShortcut(itemId: String, label: String) {
        val name = label.trim()
        if (name.isEmpty()) return
        mutate { current ->
            current.copy(
                items = current.items.map {
                    if (it.id == itemId && it.itemType == ItemType.SHORTCUT) it.copy(label = name) else it
                }
            )
        }
    }

    // A shortcut's own Edit, saved in one write: its name (blank keeps the
    // one it has), hidden label, custom icon, shape and style. An empty edit
    // is stored as none.
    suspend fun editShortcut(itemId: String, label: String, edit: AppOverride) {
        mutate { current ->
            current.copy(items = current.items.map { ShortcutEdits.apply(it, itemId, label, edit) })
        }
    }

    suspend fun removeItem(itemId: String) {
        mutate { current -> ItemRemoval.removed(current, itemId) }
    }

    // Undo for a removal: re-adds the captured items verbatim. The first
    // workspace item goes back to its original cell when free, else the
    // nearest free cell; folder members re-attach by their kept folderId.
    // Items whose ids still exist (double-undo, races) are skipped.
    // dockSlots: the dock's slots over all its pages (count x pages).
    suspend fun restoreItems(items: List<LauncherItem>, cols: Int, rows: Int, dockSlots: Int) {
        mutateFitted(cols, rows) { current -> restored(current, items, cols, rows, dockSlots) }
    }

    // A home or dock folder moved into the drawer (FolderToDrawer): it leaves
    // the home screen and its groups come in with one write, so neither side
    // is ever saved without the other. Null, and nothing changed, when it
    // holds no app a drawer group can.
    suspend fun moveFolderToDrawer(folderId: String, target: DrawerTarget, cols: Int, rows: Int): FolderMove? {
        val unnamed = context.getString(R.string.folder)
        var moved: MovedFolder? = null
        mutateFitted(
            cols, rows,
            groups = { stored -> moved?.let { FolderToDrawer.withGroupsAdded(stored, it.groups, target) } ?: stored }
        ) { current ->
            moved = FolderToDrawer.moved(current, folderId, target, unnamed, DrawerGroup::newId)
            moved?.home ?: current
        }
        return moved?.move
    }

    // Undo of that move, with one write too: its groups go, and the home
    // screen gets back what it took away or changed, as it was.
    suspend fun undoFolderMove(move: FolderMove, cols: Int, rows: Int, dockSlots: Int) {
        mutateFitted(
            cols, rows,
            groups = { stored -> FolderToDrawer.withGroupsRemoved(stored, move.groupIds) }
        ) { current -> ItemRemoval.replaced(current, move.items, cols, rows, dockSlots) }
    }

    // Undo of a removal that dissolved the folder: what took the folder's
    // place gives way, and the folder comes back as it was.
    suspend fun replaceItems(items: List<LauncherItem>, cols: Int, rows: Int, dockSlots: Int) {
        mutateFitted(cols, rows) { current -> ItemRemoval.replaced(current, items, cols, rows, dockSlots) }
    }

    suspend fun addWidget(
        page: Int,
        cellX: Int,
        cellY: Int,
        cols: Int,
        rows: Int,
        appWidgetId: Int,
        provider: String,
        label: String,
        spanX: Int,
        spanY: Int,
        // Neighbours a drag previewed aside; re-validated like every other
        // displacement, and dropped wholesale if the layout moved on.
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList(),
        // The provider's profile, so a restore finds a work widget again.
        userSerial: Long = 0L
    ) {
        val widget = LauncherItem(
            id = id(),
            itemType = ItemType.WIDGET,
            container = ContainerType.WORKSPACE,
            page = page,
            cellX = cellX,
            cellY = cellY,
            spanX = spanX.coerceAtLeast(1),
            spanY = spanY.coerceAtLeast(1),
            appWidgetId = appWidgetId,
            widgetProvider = provider,
            label = label,
            userSerial = userSerial
        )
        mutateFitted(cols, rows) { original ->
            val current = applyDisplacement(original, displace, null, cols, rows) ?: original
            // The widget is already bound by now, so if the layout changed
            // while it was being configured, keep it at the requested spot as
            // a last resort rather than dropping it.
            val placed = resolvePlacement(current, widget, cols, rows) ?: widget
            current.copy(items = current.items + placed)
        }
    }

    // Provider/grid constraint validation happens in the UI layer (WidgetSizing);
    // the repository enforces only occupancy and the >=1 floor. The anchor cell
    // moves along with the span when resizing from the top or left edge.
    // False when the resize was refused (nothing saved), so the caller can
    // put the widget and its frame back.
    // rect is in cells, on half cells with the subgrid on.
    suspend fun resizeWidget(itemId: String, rect: WorkspaceGeometry.CellRect, cols: Int, rows: Int): Boolean {
        var saved = false
        mutateFitted(cols, rows) { current ->
            val widget = current.items.firstOrNull { it.id == itemId && it.itemType == ItemType.WIDGET }
                ?: return@mutateFitted current
            val width = (rect.right - rect.left).coerceIn(MIN_WIDGET_SPAN, cols.toFloat())
            val height = (rect.bottom - rect.top).coerceIn(MIN_WIDGET_SPAN, rows.toFloat())
            val left = rect.left.coerceIn(0f, cols - width)
            val top = rect.top.coerceIn(0f, rows - height)
            val area = WorkspaceGeometry.CellRect(left, top, left + width, top + height)
            // Items already under the widget were let in there (widget
            // overlap, overlap when placing); like the frame's room check,
            // the resize only has to keep clear of the rest. Counted, they
            // refused every resize, shrinking included.
            val underneath = WorkspaceGeometry.idsOverlapping(
                current, widget.page, WorkspaceGeometry.itemRect(widget, cols, rows), cols, rows
            )
            if (!WorkspaceGeometry.isAreaFree(
                    current, widget.page, area, cols, rows, underneath + widget.id,
                    ignoreItems = WorkspaceGeometry.allowPlacementOverlap
                )
            ) {
                return@mutateFitted current
            }
            saved = true
            current.copy(
                items = current.items.map {
                    if (it.id == itemId) WorkspaceGeometry.widgetOn(it, area) else it
                }
            )
        }
        return saved
    }

    suspend fun setWidgetPadding(itemId: String, paddingDp: Int?) {
        mutate { current ->
            current.copy(
                items = current.items.map {
                    if (it.id == itemId && it.itemType == ItemType.WIDGET) {
                        it.copy(widgetPadding = paddingDp?.coerceIn(0, MAX_WIDGET_PADDING_DP))
                    } else {
                        it
                    }
                }
            )
        }
    }

    // Long-press > Large icon / Normal icon. Nothing changes where the
    // page has no room for it (the caller says so first).
    suspend fun setIconSize(itemId: String, large: Boolean, cols: Int, rows: Int) {
        mutateFitted(cols, rows) { current -> LargeIcons.withIconSize(current, itemId, large, cols, rows) ?: current }
    }

    suspend fun restackItem(itemId: String, toFront: Boolean) {
        mutate { current ->
            current.copy(items = WorkspaceGeometry.restacked(current.items, itemId, toFront))
        }
    }

    suspend fun setFolderSwipeToOpen(folderId: String, on: Boolean) {
        mutate { current ->
            current.copy(
                items = current.items.map {
                    if (it.id == folderId && it.itemType == ItemType.FOLDER) it.copy(swipeToOpen = on) else it
                }
            )
        }
    }

    suspend fun setFolderHideLabel(folderId: String, hide: Boolean) {
        mutate { current ->
            current.copy(
                items = current.items.map {
                    if (it.id == folderId && it.itemType == ItemType.FOLDER) it.copy(hideLabel = hide) else it
                }
            )
        }
    }

    suspend fun setSwipeAction(itemId: String, component: String?, label: String?, down: Boolean = false) {
        mutate { current ->
            current.copy(
                items = current.items.map {
                    when {
                        it.id != itemId -> it
                        down -> it.copy(swipeActionDown = component, swipeLabelDown = label)
                        else -> it.copy(swipeAction = component, swipeLabel = label)
                    }
                }
            )
        }
    }

    // One past every page shown, items on pages past pageCount included:
    // counted from pageCount alone, such a layout added a page nobody saw,
    // and edit mode's "+" then waited for it for the rest of the session.
    suspend fun addPage() {
        mutate { current ->
            val shown = maxOf(
                current.pageCount,
                (current.items.filter { it.container == ContainerType.WORKSPACE }.maxOfOrNull { it.page } ?: -1) + 1
            )
            current.copy(pageCount = (shown + 1).coerceAtMost(MAX_PAGES))
        }
    }

    // A new empty page before the first (#376): every page and the home page
    // move one along. Nothing at the page limit.
    suspend fun addPageFirst() {
        mutate { current ->
            val shown = maxOf(
                current.pageCount,
                (current.items.filter { it.container == ContainerType.WORKSPACE }.maxOfOrNull { it.page } ?: -1) + 1
            )
            if (shown >= MAX_PAGES) return@mutate current
            current.copy(
                pageCount = shown + 1,
                defaultPage = current.defaultPage + 1,
                items = current.items.map {
                    if (it.container == ContainerType.WORKSPACE) it.copy(page = it.page + 1) else it
                }
            )
        }
    }

    // False when the page wasn't removed: it holds something, or is the last.
    suspend fun removePage(page: Int): Boolean {
        var removed = false
        mutate { current ->
            val occupied = current.items.any { it.container == ContainerType.WORKSPACE && it.page == page }
            if (current.pageCount <= 1 || occupied || page !in 0 until current.pageCount) return@mutate current
            removed = true
            current.copy(
                pageCount = current.pageCount - 1,
                defaultPage = (if (current.defaultPage > page) current.defaultPage - 1 else current.defaultPage)
                    .coerceIn(0, current.pageCount - 2),
                items = current.items.map {
                    if (it.container == ContainerType.WORKSPACE && it.page > page) it.copy(page = it.page - 1) else it
                }
            )
        }
        return removed
    }

    // The page and everything on it (#215); null when nothing went (the only
    // page). Widget host ids are the caller's to release.
    suspend fun removePageWithItems(page: Int): RemovedPage? {
        var removed: RemovedPage? = null
        mutate { current ->
            val result = PageRemoval.removed(current, page) ?: return@mutate current
            removed = result.second
            result.first
        }
        return removed
    }

    suspend fun restorePage(removed: RemovedPage) {
        mutate { current -> PageRemoval.restored(current, removed) }
    }

    // Empty pages past the one allowed go (emptyPagesToRemove). The pages
    // after each one move down. Returns the pages removed, by their old
    // numbers, in order.
    suspend fun removeEmptyPages(keep: Set<Int>): List<Int> {
        var removed = emptyList<Int>()
        mutate { current ->
            removed = emptyPagesToRemove(current, keep)
            withoutPages(current, removed)
        }
        return removed
    }

    suspend fun movePage(from: Int, to: Int) {
        mutate { current ->
            if (from == to || from !in 0 until current.pageCount || to !in 0 until current.pageCount) {
                return@mutate current
            }
            fun remap(page: Int): Int = when {
                page == from -> to
                from < to && page in (from + 1)..to -> page - 1
                to < from && page in to until from -> page + 1
                else -> page
            }
            current.copy(
                defaultPage = remap(current.defaultPage),
                items = current.items.map {
                    if (it.container == ContainerType.WORKSPACE) it.copy(page = remap(it.page)) else it
                }
            )
        }
    }

    suspend fun setDefaultPage(page: Int) {
        mutate { current -> current.copy(defaultPage = page.coerceIn(0, current.pageCount - 1)) }
    }

    // Widgets are bound for the launcher's own user: the picker lists only
    // that profile's providers, and widget items don't record a user.
    private val ownUserSerial: Long by lazy {
        context.getSystemService(android.os.UserManager::class.java)
            ?.getSerialNumberForUser(android.os.Process.myUserHandle()) ?: 0L
    }

    suspend fun removeItemsForPackage(packageName: String, userSerial: Long) {
        mutate { current -> PackageRemoval.applied(current, packageName, userSerial, ownUserSerial) }
    }

    suspend fun setAppOverride(key: String, transform: (AppOverride) -> AppOverride) {
        mutate { current ->
            val updated = transform(current.appOverrides[key] ?: AppOverride())
            current.copy(
                appOverrides = if (updated.isEmpty()) {
                    current.appOverrides - key
                } else {
                    current.appOverrides + (key to updated)
                }
            )
        }
    }

    suspend fun clearAppOverride(key: String) {
        mutate { current -> current.copy(appOverrides = current.appOverrides - key) }
    }

    // One placed app's own Edit (AppItemEdits): `label` is the app's own
    // name, what the copy shows with no name of its own; null edit = none.
    suspend fun setItemAppEdit(itemId: String, label: String, edit: AppOverride?) {
        mutate { current ->
            current.copy(items = current.items.map { item ->
                if (item.id == itemId && item.itemType == ItemType.APP) {
                    item.copy(label = label, appEdit = edit)
                } else {
                    item
                }
            })
        }
    }

    // A folder's Sort: its apps ranked A-Z, an order it then keeps.
    suspend fun sortFolder(folderId: String) {
        mutate { FolderSort.sorted(it, folderId) }
    }

    // An app moved inside the open folder: the members in the order it shows.
    suspend fun reorderFolder(folderId: String, orderedIds: List<String>) {
        mutate { FolderSort.reordered(it, folderId, orderedIds) }
    }

    suspend fun setFolderIconRaw(folderId: String, raw: Boolean) {
        mutate { current ->
            current.copy(items = current.items.map { item ->
                if (item.id == folderId) item.copy(iconRaw = raw) else item
            })
        }
    }

    suspend fun setFolderIcon(folderId: String, pack: String?, drawableName: String?, base64: String? = null) {
        mutate { current ->
            current.copy(items = current.items.map { item ->
                if (item.id == folderId) {
                    item.copy(customIconPack = pack, customIconName = drawableName, iconBase64 = base64)
                } else {
                    item
                }
            })
        }
    }

    suspend fun resetCustomIcons(kinds: Set<CustomIcons.Kind>) {
        mutate { CustomIcons.reset(it, kinds) }
    }

    suspend fun resetHiddenLabels(apps: List<LaunchableApp>) {
        mutate { HiddenLabels.reset(it, apps) }
    }

    // Feed cards (model v5). Upsert-by-id so the editor's save path is one
    // call for both create and edit. An existing card keeps its slot: the
    // stored order is the feed's order within each group, and a pin/edit
    // must not shuffle it.
    suspend fun upsertFeedCard(card: com.supernova.launcher.feed.FeedCard) {
        mutate { current ->
            val cards = current.feedCards
            val saved = if (cards.any { it.id == card.id }) {
                cards.map { if (it.id == card.id) card else it }
            } else {
                cards + card
            }
            // One card at a time fills the page: the one just saved takes
            // it from whichever card had it.
            current.copy(
                feedCards = if (card.fillPage) {
                    saved.map { if (it.id == card.id) it else it.copy(fillPage = false) }
                } else {
                    saved
                }
            )
        }
    }

    // The card's key stays in feedOrder, so an Undo puts it back where it
    // stood; the next reorder drops it.
    suspend fun removeFeedCard(cardId: String) {
        mutate { current ->
            current.copy(feedCards = current.feedCards.filterNot { it.id == cardId })
        }
    }

    // Undo after a delete: the card back in its old slot of the list.
    suspend fun restoreFeedCard(card: com.supernova.launcher.feed.FeedCard, index: Int) {
        mutate { current ->
            val cards = current.feedCards.filterNot { it.id == card.id }.toMutableList()
            cards.add(index.coerceIn(0, cards.size), card)
            current.copy(feedCards = cards)
        }
    }

    // The feed's new card order. The cards list is put in the same order,
    // so the drawer, search and the Cards page list them as the feed does.
    suspend fun setFeedOrder(keys: List<String>) {
        mutate { current ->
            val order = com.supernova.launcher.feed.FeedOrder.resolve(keys, current.feedCards.map { it.id })
            val rank = order.withIndex().associate { it.value to it.index }
            current.copy(
                feedOrder = order,
                feedCards = current.feedCards.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
            )
        }
    }

    // The layout follows the ids Android's own restore re-bound (see
    // WidgetHostRestore): the widgets it describes are already live and still
    // hold their settings. False while the layout can't be read, so the map
    // is kept for a later start rather than dropped.
    suspend fun adoptRestoredWidgetIds(
        oldToNew: Map<Int, Int>,
        widgetBound: (appWidgetId: Int, provider: String?) -> Boolean
    ): Boolean {
        if (!modelReadable()) return false
        mutate { current -> RestoredWidgets.withRemappedIds(current, oldToNew, widgetBound) }
        return true
    }

    // Sets a bound widget as a card's featured content. The old host id (if
    // any) is freed by the caller before this runs.
    // A widget restored without a live id has one again.
    suspend fun setWidgetId(itemId: String, appWidgetId: Int) {
        mutate { current ->
            current.copy(
                items = current.items.map {
                    if (it.id == itemId && it.itemType == ItemType.WIDGET) it.copy(appWidgetId = appWidgetId) else it
                }
            )
        }
    }

    // A widget bound to a card. Add card's Widget saves nothing until the
    // widget is bound, so a card that doesn't exist yet is made here, at the
    // end of the feed (a cancelled pick leaves no empty card behind), and
    // made as a new widget card is: without its background.
    suspend fun setCardWidget(cardId: String, appWidgetId: Int, provider: String) {
        mutate { current ->
            val known = current.feedCards.any { it.id == cardId }
            val cards = current.feedCards.takeIf { known }
                ?: (current.feedCards + com.supernova.launcher.feed.FeedCard.newWidgetCard(cardId))
            current.copy(feedCards = cards.map { card ->
                if (card.id == cardId) {
                    card.copy(
                        featuredType = com.supernova.launcher.feed.FeaturedType.WIDGET.name,
                        featuredTarget = appWidgetId.toString(),
                        appWidgetId = appWidgetId,
                        widgetProvider = provider
                    )
                } else {
                    card
                }
            })
        }
    }

    // Rolling local snapshots so a bad layout edit is recoverable without the
    // user having exported anything. Kept out of the export path's way.
    private val autoBackupDir: File get() = File(context.filesDir, "auto_backups")

    // Whether the snapshot was written.
    suspend fun writeAutoBackup(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            runLogged("write automatic backup") {
                writeAutoBackup(context.supernovaStore.data.first())
            }.isSuccess
        }
    }

    private fun writeAutoBackup(values: Preferences) {
        val payload = encodeBackup(values)
        check(autoBackupDir.isDirectory || autoBackupDir.mkdirs()) { "couldn't create the backup directory" }
        val written = File(autoBackupDir, "layout-${System.currentTimeMillis()}-${id()}.json")
        writeAtomically(written, payload)
        // The newest by name are kept, but never at the cost of the one
        // just written: a clock set back names it older than the rest, and
        // the snapshot taken before a reset or an import must survive.
        autoBackups().filter { it != written }.drop(AUTO_BACKUP_KEEP - 1).forEach { it.delete() }
    }

    fun autoBackups(): List<File> =
        autoBackupDir.listFiles { file -> file.isFile && AUTO_BACKUP_NAME.matches(file.name) }
            ?.sortedByDescending { it.name.removeSuffix(".json") }.orEmpty()

    suspend fun exportBackup(): String = withContext(Dispatchers.IO) {
        encodeBackup(context.supernovaStore.data.first())
    }

    private fun encodeBackup(values: Preferences): String {
        val model = checkNotNull(decode(values[StoreKeys.model])) { "the current layout is unreadable" }
        val payload = BackupPayload(
            exportedAtEpochMs = System.currentTimeMillis(),
            model = model,
            prefs = LauncherPreferences.decode(values)
        )
        return json.encodeToString(payload)
    }

    // A manual restore can recover an unreadable layout. Keep its raw document
    // for a newer build without rotating out a usable snapshot.
    private fun snapshotBeforeReplace(values: Preferences) {
        val raw = values[StoreKeys.model]
        if (raw != null && decode(raw) == null) {
            writeAtomically(File(context.filesDir, "unreadable_model.json"), raw)
            return
        }
        writeAutoBackup(values)
    }

    private fun writeAtomically(file: File, contents: String) {
        val atomic = AtomicFile(file)
        val output = atomic.startWrite()
        try {
            output.write(contents.toByteArray())
            output.fd.sync()
        } catch (failure: java.io.IOException) {
            atomic.failWrite(output)
            throw failure
        }
        atomic.finishWrite(output)
        check(file.isFile) { "couldn't finalize ${file.name}" }
    }

    data class ImportResult(
        val restored: Int,
        val droppedMissingApps: Int,
        val widgetsNeedingRebind: Int,
        // Another launcher's items Super Launcher has no place for.
        val leftOut: Int = 0
    ) {
        // What an import tells the user, a sentence for each count:
        // "Restored 12 items. Skipped 1 missing app." Before it is
        // confirmed, the first says what it will restore.
        fun summary(res: Resources, preview: Boolean = false): String {
            val total = if (preview) R.plurals.backup_preview_count else R.plurals.backup_imported_count
            return listOf(
                total to restored,
                R.plurals.backup_dropped_apps to droppedMissingApps,
                R.plurals.backup_widgets_rebind to widgetsNeedingRebind,
                R.plurals.backup_left_out to leftOut
            ).filter { (text, count) -> text == total || count > 0 }
                .joinToString(" ") { (text, count) -> res.getQuantityString(text, count, count) }
        }
    }

    suspend fun importBackup(
        raw: String,
        isInstalled: (packageName: String, userSerial: Long) -> Boolean,
        // Whether this id is still bound here, to this provider: a backup of
        // this same install, with its widget still up.
        widgetBound: (appWidgetId: Int, provider: String?) -> Boolean,
        // Off when there is nothing to keep (an unreadable store, emptied):
        // its empty snapshot would push a real backup out.
        snapshotFirst: Boolean = true,
        preview: Boolean = false
    ): ImportResult {
        val payload = runCatching { json.decodeFromString<BackupPayload>(raw) }.getOrElse {
            throw com.supernova.launcher.data.imports.UnreadableBackupException(R.string.import_not_a_backup)
        }
        val named = AppNames.restored(
            payload.model, context.packageName, context.getString(R.string.app_label),
            context.getString(R.string.settings_launcher_label)
        )
        val migrated = withRetiredFolderSort(raw, payload.copy(model = named))
        return restore(migrated, isInstalled, widgetBound, snapshotFirst, preview)
    }

    // A backup from before the folder A-Z setting was retired, taken with it
    // on: its folders come back sorted, as they showed.
    private fun withRetiredFolderSort(raw: String, payload: BackupPayload): BackupPayload {
        val on = runCatching {
            val prefs = json.parseToJsonElement(raw).jsonObject["prefs"]?.jsonObject
            prefs?.get("folderSortAz")?.jsonPrimitive?.booleanOrNull
        }.getOrNull() == true
        return if (on) payload.copy(model = FolderSort.allSorted(payload.model)) else payload
    }

    // Another launcher's home screen in place of this one: its icons, folders
    // and widgets where they were, the grids sized to hold them. Everything
    // else stays Super Launcher's: the other settings, per-app looks, feed cards.
    internal suspend fun importLayout(
        layout: com.supernova.launcher.data.imports.ForeignLayout,
        currentPrefs: LauncherPrefs,
        phone: com.supernova.launcher.data.imports.LayoutConverter.Phone,
        widgetBound: (appWidgetId: Int, provider: String?) -> Boolean,
        preview: Boolean = false
    ): ImportResult {
        val converted = com.supernova.launcher.data.imports.LayoutConverter.convert(layout, currentPrefs, phone)
        if (converted.items.isEmpty()) {
            throw com.supernova.launcher.data.imports.UnreadableBackupException(R.string.import_nothing_to_bring)
        }
        val payload = BackupPayload(
            exportedAtEpochMs = System.currentTimeMillis(),
            model = modelFlow.first().copy(
                items = converted.items, pageCount = converted.pageCount, defaultPage = converted.defaultPage
            ),
            prefs = converted.prefs
        )
        val restored = restore(payload, phone.installed, widgetBound, preview = preview)
        return restored.copy(
            droppedMissingApps = restored.droppedMissingApps + converted.missing, leftOut = converted.skipped
        )
    }

    private suspend fun restore(
        payload: BackupPayload,
        isInstalled: (packageName: String, userSerial: Long) -> Boolean,
        widgetBound: (appWidgetId: Int, provider: String?) -> Boolean,
        snapshotFirst: Boolean = true,
        preview: Boolean = false
    ): ImportResult {
        val migrated = ModelMigrations.migrate(payload.model)

        // Apps that vanished since the backup would render as dead icons.
        val missing = migrated.items.filter { item ->
            (item.itemType == ItemType.APP || item.itemType == ItemType.SHORTCUT) &&
                item.packageName?.let { !isInstalled(it, item.userSerial) } ?: false
        }.map { it.id }.toSet()

        val kept = migrated.items.filterNot { it.id in missing }
        // A folder left empty goes, and one that held only that folder too.
        // Another launcher's folder of only folders or widgets arrives empty.
        val validated = RestoredWidgets.withStaleCleared(
            migrated.copy(items = NestedFolders.withEmptyFoldersRemoved(kept)),
            widgetBound
        )
        val restoredPrefs = if (widgetBound(payload.prefs.searchBarWidgetId, payload.prefs.searchBarWidgetProvider)) {
            payload.prefs
        } else {
            payload.prefs.copy(searchBarWidgetId = 0, searchBarWidgetProvider = "")
        }

        if (!preview) applyRestore(validated, restoredPrefs, snapshotFirst)

        return ImportResult(
            restored = validated.items.size,
            droppedMissingApps = missing.size,
            widgetsNeedingRebind = RestoredWidgets.needingRebind(validated) +
                if (payload.prefs.searchBarWidgetId != 0 && restoredPrefs.searchBarWidgetId == 0) 1 else 0
        )
    }

    private suspend fun applyRestore(model: LauncherModel, restoredPrefs: LauncherPrefs, snapshotFirst: Boolean) {
        lock.withLock {
            context.supernovaStore.edit { prefs ->
                if (snapshotFirst) snapshotBeforeReplace(prefs)
                prefs[StoreKeys.model] = json.encodeToString(model)
                LauncherPreferences.writeAll(prefs, restoredPrefs)
                prefs.remove(StoreKeys.retiredFolderSortAz)
            }
        }
        ShortcutPins.repin(context, model.items)
    }

    // Both checks run under the layout lock, after the apps for the new
    // grid have been resolved. A home edit or import may have landed since.
    private val defaultLayout = DefaultLayoutSeed()

    suspend fun seedDefaultLayout(items: List<LauncherItem>) {
        mutate { current -> defaultLayout.plant(current, items) }
    }

    suspend fun replantDefaultLayout(items: List<LauncherItem>) {
        mutate { current -> defaultLayout.replant(current, items) }
    }

    // Settings > Reset to default. The auto-backup snapshot goes first so the
    // reset itself is recoverable from Automatic backups; then one atomic edit
    // replaces the model document and every LauncherPrefs key. Device-local
    // keys (launch counts, onboarding/home-prompt flags, dock page state,
    // search recents) are deliberately untouched. Host widget ids of the
    // removed widgets are deleted by the caller, which can reach the host by
    // id; the next launcher create's sweepOrphanWidgetIds would reclaim them
    // regardless.
    suspend fun resetToDefaults(fresh: LauncherPrefs) {
        lock.withLock {
            context.supernovaStore.edit { target ->
                snapshotBeforeReplace(target)
                target[StoreKeys.model] = json.encodeToString(LauncherModel(version = CURRENT_MODEL_VERSION))
                LauncherPreferences.writeAll(target, fresh)
            }
        }
    }

    // A placed widget onto `rect` (in cells, half ones included), clear of
    // what a drag previewed aside; an occupied spot sends it to the nearest
    // free whole cells.
    suspend fun moveWidget(
        itemId: String,
        page: Int,
        rect: WorkspaceGeometry.CellRect,
        cols: Int,
        rows: Int,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList()
    ) {
        mutateFitted(cols, rows) { original ->
            val current = applyDisplacement(original, displace, itemId, cols, rows) ?: original
            val moving = current.items.firstOrNull { it.id == itemId && it.itemType == ItemType.WIDGET }
                ?: return@mutateFitted original
            val moved = WorkspaceGeometry.widgetOn(moving.copy(page = page), rect)
            val placed = resolvePlacement(current, moved, cols, rows) ?: return@mutateFitted original
            current.copy(items = current.items.map { if (it.id == placed.id) placed else it })
        }
    }

    private suspend fun addNewWorkspaceItem(
        item: LauncherItem,
        cols: Int,
        rows: Int,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList(),
        mergeFolders: Boolean = true,
        mergeTargetId: String? = null
    ) {
        mutateFitted(cols, rows) { original ->
            val current = applyDisplacement(original, displace, null, cols, rows) ?: original
            val target = mergeTarget(current, item.page, item.cellX, item.cellY, null, mergeTargetId)

            when {
                mergeFolders && target != null && target.itemType == ItemType.FOLDER && isFolderEligible(item) ->
                    moveIntoFolderModel(
                        current.copy(items = current.items + item),
                        item,
                        target.id
                    )
                mergeFolders && target != null && isFolderEligible(item) && isFolderEligible(target) ->
                    createNewFolderModel(current, item, target)
                else -> {
                    val placed = resolvePlacement(current, item, cols, rows) ?: return@mutateFitted original
                    current.copy(items = current.items + placed)
                }
            }
        }
    }

    // Keeps the item where it asked to be if that area is free; otherwise
    // relocates it to the nearest free cell (cell-centred), or returns null
    // when the page has no room at all.
    private fun moveIntoFolderModel(current: LauncherModel, moving: LauncherItem, folderId: String): LauncherModel {
        val nextRank = (current.items.filter { it.folderId == folderId }.maxOfOrNull { it.rank } ?: -1) + 1
        return current.copy(
            items = current.items.map {
                if (it.id == moving.id) {
                    it.copy(
                        container = ContainerType.FOLDER,
                        folderId = folderId,
                        workspaceX = null,
                        workspaceY = null,
                        rank = nextRank
                    )
                } else {
                    it
                }
            }
        )
    }

    // The item a folder drop merges with. The hover picks it by where icons
    // are drawn - their float centres - which after a grid change, or with
    // the subgrid, is not their stored cell; matching the drop cell merged
    // with another icon, or with none while the hovered one pulsed. So the
    // caller names it when it knows it, and the cell is only the fallback.
    private fun mergeTarget(
        current: LauncherModel,
        page: Int,
        cellX: Int,
        cellY: Int,
        excludeId: String?,
        targetId: String?
    ): LauncherItem? = if (targetId != null) {
        current.items.firstOrNull {
            it.id == targetId && it.id != excludeId && it.container == ContainerType.WORKSPACE && it.page == page
        }
    } else {
        current.items.firstOrNull {
            it.container == ContainerType.WORKSPACE && it.page == page && it.cellX == cellX && it.cellY == cellY &&
                it.id != excludeId
        }
    }

    // The new folder takes the target icon's place exactly, float position
    // included, rather than the drop's cell.
    private fun createNewFolderModel(
        current: LauncherModel,
        moving: LauncherItem,
        target: LauncherItem
    ): LauncherModel {
        val folderId = id()
        val folder = LauncherItem(
            id = folderId,
            itemType = ItemType.FOLDER,
            container = ContainerType.WORKSPACE,
            page = target.page,
            cellX = target.cellX,
            cellY = target.cellY,
            workspaceX = target.workspaceX,
            workspaceY = target.workspaceY,
            // A folder made on a large icon is as large.
            spanX = target.spanX,
            spanY = target.spanY,
            label = context.getString(R.string.folder)
        )

        val itemsWithoutTarget = current.items.filterNot { it.id == target.id }
        val itemsWithMoving = if (itemsWithoutTarget.any { it.id == moving.id }) {
            itemsWithoutTarget
        } else {
            itemsWithoutTarget + moving
        }

        val result = itemsWithMoving.map {
            when (it.id) {
                target.id -> it
                moving.id -> it.copy(
                    container = ContainerType.FOLDER,
                    folderId = folderId,
                    workspaceX = null,
                    workspaceY = null,
                    rank = 1
                )
                else -> it
            }
        }.filterNot { it.id == target.id } + target.copy(
            container = ContainerType.FOLDER,
            folderId = folderId,
            workspaceX = null,
            workspaceY = null,
            rank = 0
        ) + folder

        return current.copy(items = result)
    }

    // Off the main thread: callers launch on the view model's (main) scope,
    // and DataStore runs the edit in the caller's context, so every drop,
    // resize and edit encoded the whole layout there.
    // groups: the drawer groups' side of an edit that changes both, saved
    // with the layout or, when the layout doesn't change, not at all.
    private suspend fun mutate(
        groups: ((List<DrawerGroup>) -> List<DrawerGroup>)? = null,
        block: (LauncherModel) -> LauncherModel
    ) {
        withContext(Dispatchers.Default) {
            lock.withLock {
                // Never over a layout this build couldn't read: an edit to the
                // empty stand-in would replace it for good.
                val current = decode(context.supernovaStore.data.first()[StoreKeys.model]) ?: return@withLock
                val next = AppItemEdits.stampNew(current, LargeIcons.withSmallIconsOffDesktop(block(current)))
                if (next == current) return@withLock
                context.supernovaStore.edit { prefs ->
                    prefs[StoreKeys.model] = json.encodeToString(next)
                    if (groups != null) LauncherPreferences.editDrawerGroups(prefs, groups)
                }
            }
        }
    }

    // A layout edit on the grid in use: it starts from the layout as shown
    // (WorkspaceGeometry.fitted), and saves the fitted spots only once
    // something changes.
    private suspend fun mutateFitted(
        cols: Int,
        rows: Int,
        groups: ((List<DrawerGroup>) -> List<DrawerGroup>)? = null,
        block: (LauncherModel) -> LauncherModel
    ) {
        mutate(groups) { current ->
            val shown = WorkspaceGeometry.fitted(current, cols, rows)
            val next = block(shown)
            if (next == shown) current else next
        }
    }

    private fun id(): String = UUID.randomUUID().toString()

    companion object {
        // One lock for the process, not one per repository: every open
        // screen's view model has its own repository, and each read-modify-
        // write has to see the others' writes or one of them is lost.
        private val lock = Mutex()

        // One empty page may stay, never more: a page kept clear on purpose
        // (wallpaper, room to drop onto). The home page and the pages in keep
        // (the one in view, being filled) are never taken; when one of them is
        // empty it is the one, and every other empty page goes. Otherwise the
        // last empty page stays and the ones before it go.
        internal fun emptyPagesToRemove(model: LauncherModel, keep: Set<Int>): List<Int> {
            val occupied = model.items.filter { it.container == ContainerType.WORKSPACE }.map { it.page }.toSet()
            // The pager shows a page for every item, whatever pageCount says.
            val count = maxOf(model.pageCount, (occupied.maxOrNull() ?: -1) + 1)
            val empty = (0 until count).filter { it !in occupied }
            val spared = keep + model.defaultPage
            val removable = empty.filter { it !in spared }
            return if (empty.any { it in spared }) removable else removable.dropLast(1)
        }

        internal fun withoutPages(model: LauncherModel, pages: List<Int>): LauncherModel {
            if (pages.isEmpty()) return model
            val count = maxOf(
                model.pageCount,
                (model.items.filter { it.container == ContainerType.WORKSPACE }.maxOfOrNull { it.page } ?: -1) + 1
            )
            fun shifted(page: Int) = page - pages.count { it < page }
            return model.copy(
                pageCount = (count - pages.size).coerceAtLeast(1),
                defaultPage = shifted(model.defaultPage).coerceIn(0, (count - pages.size - 1).coerceAtLeast(0)),
                items = model.items.map {
                    if (it.container == ContainerType.WORKSPACE) it.copy(page = shifted(it.page)) else it
                }
            )
        }

        // Applies reorder displacements before the dragged item is placed. Every
        // displaced item's new spot is re-validated against the (possibly stale)
        // model this write actually sees; any mismatch abandons the whole
        // displacement rather than corrupting the layout.
        internal fun applyDisplacement(
            current: LauncherModel,
            displace: List<WorkspaceGeometry.ReorderMove>,
            movingId: String?,
            cols: Int,
            rows: Int
        ): LauncherModel? {
            if (displace.isEmpty()) return current
            val byId = displace.associateBy { it.itemId }
            if (!displace.all { m -> current.items.any { it.id == m.itemId } }) return null

            val updated = current.copy(
                items = current.items.map { item ->
                    val m = byId[item.id] ?: return@map item
                    if (item.itemType == ItemType.WIDGET && item.halfCells) {
                        return@map WorkspaceGeometry.widgetOn(
                            item, WorkspaceGeometry.displaced(WorkspaceGeometry.itemRect(item, cols, rows), m)
                        )
                    }
                    val newCellX = (item.cellX + m.dCellX).coerceIn(0, (cols - item.spanX).coerceAtLeast(0))
                    val newCellY = (item.cellY + m.dCellY).coerceIn(0, (rows - item.spanY).coerceAtLeast(0))
                    if (item.workspaceX == null || item.workspaceY == null || item.itemType == ItemType.WIDGET) {
                        item.copy(cellX = newCellX, cellY = newCellY)
                    } else if (m.snapToCell) {
                        val (wx, wy) = WorkspaceGeometry.cellCenteredPosition(
                            newCellX, newCellY, cols, rows, item.spanX to item.spanY
                        )
                        item.copy(cellX = newCellX, cellY = newCellY, workspaceX = wx, workspaceY = wy)
                    } else {
                        // A pushed subgrid icon keeps its fractional offset.
                        item.copy(
                            cellX = newCellX,
                            cellY = newCellY,
                            workspaceX = (item.workspaceX + m.dCellX / cols.toFloat()).coerceIn(0f, 1f),
                            workspaceY = (item.workspaceY + m.dCellY / rows.toFloat()).coerceIn(0f, 1f)
                        )
                    }
                }
            )
            val valid = displace.all { m ->
                val item = updated.items.first { it.id == m.itemId }
                WorkspaceGeometry.isAreaFree(
                    updated, item.page, WorkspaceGeometry.itemRect(item, cols, rows),
                    cols, rows, setOfNotNull(item.id, movingId)
                )
            }
            return if (valid) updated else null
        }


        // addFolderToWorkspace's model change, pure for tests: the neighbours
        // make room as the drop's preview showed, then the folder takes its
        // spot or the nearest free one - never merged into what it lands
        // on, as a folder can go into no folder, nor make one with an icon.
        // A page with no room leaves the model as it was.
        internal fun withNewFolder(
            original: LauncherModel,
            folder: LauncherItem,
            members: List<LauncherItem>,
            displace: List<WorkspaceGeometry.ReorderMove>,
            cols: Int,
            rows: Int
        ): LauncherModel {
            val current = applyDisplacement(original, displace, null, cols, rows) ?: original
            val placed = resolvePlacement(current, folder, cols, rows) ?: return original
            return current.copy(items = current.items + placed + members)
        }

        // addNewItemToDock's model change, pure for tests. An icon already
        // in the slot moves out to a real free cell: on the page in view,
        // else any page. With no room anywhere the drop is refused.
        internal fun withNewDockItem(
            current: LauncherModel,
            item: LauncherItem,
            members: List<LauncherItem>,
            rank: Int,
            cols: Int,
            rows: Int,
            preferredPage: Int
        ): LauncherModel {
            val displaced = current.items.firstOrNull {
                it.container == ContainerType.DOCK && it.rank == rank
            }
            val movedOut = if (displaced == null) {
                current.items
            } else {
                // It used to try page 0 alone and, that full, sat at cell
                // (0,0) on top of another icon.
                val pages = listOf(preferredPage) + (0 until current.pageCount).filter { it != preferredPage }
                val (page, cell) = pages.firstNotNullOfOrNull { page ->
                    WorkspaceGeometry.findFreeCell(current, page, 1, 1, cols, rows)?.let { page to it }
                } ?: return current
                current.items.map {
                    if (it.id == displaced.id) {
                        it.copy(
                            container = ContainerType.WORKSPACE,
                            page = page,
                            cellX = cell.first,
                            cellY = cell.second,
                            workspaceX = null,
                            workspaceY = null,
                            rank = 0
                        )
                    } else {
                        it
                    }
                }
            }
            return current.copy(items = movedOut + item + members)
        }

        private fun resolvePlacement(
            current: LauncherModel,
            item: LauncherItem,
            cols: Int,
            rows: Int
        ): LauncherItem? {
            val rect = WorkspaceGeometry.itemRect(item, cols, rows)
            val exclude = setOf(item.id)
            // Overlap-when-placing keeps the requested spot whenever it is inside
            // the grid, occupied or not.
            if (WorkspaceGeometry.isAreaFree(
                    current, item.page, rect, cols, rows, exclude,
                    ignoreItems = WorkspaceGeometry.allowPlacementOverlap
                )
            ) {
                return item
            }

            // A widget on half cells settles on whole ones when it has to
            // move somewhere else.
            val (spanX, spanY) = WorkspaceGeometry.wholeSpans(rect)
            val cell = WorkspaceGeometry.nearestFreeCell(
                model = current,
                page = item.page,
                nearCellX = (rect.left + rect.right) / 2f,
                nearCellY = (rect.top + rect.bottom) / 2f,
                spanX = if (item.itemType == ItemType.WIDGET) spanX else item.spanX,
                spanY = if (item.itemType == ItemType.WIDGET) spanY else item.spanY,
                cols = cols,
                rows = rows,
                excludeIds = exclude
            ) ?: return null

            return if (item.itemType == ItemType.WIDGET) {
                WorkspaceGeometry.widgetOn(item, WorkspaceGeometry.cellRect(cell.first, cell.second, spanX, spanY))
            } else if (item.workspaceX == null || item.workspaceY == null) {
                item.copy(cellX = cell.first, cellY = cell.second)
            } else {
                val (centerX, centerY) = WorkspaceGeometry.cellCenteredPosition(
                    cell.first, cell.second, cols, rows, item.spanX to item.spanY
                )
                item.copy(cellX = cell.first, cellY = cell.second, workspaceX = centerX, workspaceY = centerY)
            }
        }

        // restoreItems' model change (undo of a removal), pure for tests. A
        // page item goes back to its spot or the nearest free one. A dock
        // item goes back to its slot if that is still free, else to the
        // first free slot, else to the nearest free cell of the home page.
        // Keeping the original spot is the last resort, rather than
        // dropping the undo.
        internal fun restored(
            current: LauncherModel,
            items: List<LauncherItem>,
            cols: Int,
            rows: Int,
            dockSlots: Int
        ): LauncherModel {
            val existing = current.items.map { it.id }.toSet()
            val toRestore = items.filter { it.id !in existing }
            if (toRestore.isEmpty()) return current
            val takenRanks = current.items.filter { it.container == ContainerType.DOCK }.map { it.rank }.toMutableSet()
            val placed = toRestore.map { item ->
                when (item.container) {
                    ContainerType.WORKSPACE -> resolvePlacement(current, item, cols, rows) ?: item
                    ContainerType.DOCK -> when {
                        takenRanks.add(item.rank) -> item
                        else -> (0 until dockSlots).firstOrNull { it !in takenRanks }
                            ?.let { rank -> takenRanks.add(rank); item.copy(rank = rank) }
                            ?: resolvePlacement(
                                current,
                                item.copy(
                                    container = ContainerType.WORKSPACE, page = current.defaultPage,
                                    cellX = 0, cellY = 0, workspaceX = null, workspaceY = null, rank = 0
                                ),
                                cols, rows
                            )
                            ?: item
                    }
                    ContainerType.FOLDER -> item
                }
            }
            return current.copy(items = current.items + placed)
        }

        private fun isFolderEligible(item: LauncherItem): Boolean {
            return item.itemType == ItemType.APP || item.itemType == ItemType.SHORTCUT
        }

        // moveItemToDock's model change, pure so the swaps can be tested.
        internal fun movedToDock(current: LauncherModel, itemId: String, rank: Int): LauncherModel {
            val moving = current.items.firstOrNull { it.id == itemId } ?: return current
            // Widgets live on pages only: the dock would host one squeezed
            // into a single slot, stretching the whole row's height.
            if (moving.itemType == ItemType.WIDGET) return current
            val swapTarget = current.items.firstOrNull {
                it.container == ContainerType.DOCK && it.rank == rank && it.id != moving.id
            }
            // The icon in the slot trades places with the one dropped on it,
            // wherever that came from: another dock slot, a page cell (free
            // now), or a folder, whose place it takes. Only the page cell is
            // the dragged item's page and cell; a dock or folder item's are
            // left over from long ago and may overlap or no longer exist.
            if (swapTarget != null && moving.container == ContainerType.FOLDER &&
                !(moving.folderId?.let { NestedFolders.canHold(current.items, it, swapTarget) } ?: false)
            ) {
                // The slot's folder can't go where the item came from (into
                // itself): leave both where they are.
                return current
            }
            val moved = current.copy(
                items = current.items.map {
                    when {
                        it.id == moving.id -> it.copy(
                            container = ContainerType.DOCK,
                            workspaceX = null,
                            workspaceY = null,
                            rank = rank,
                            folderId = null
                        )
                        swapTarget != null && it.id == swapTarget.id -> when (moving.container) {
                            ContainerType.DOCK -> it.copy(rank = moving.rank)
                            ContainerType.FOLDER -> it.copy(
                                container = ContainerType.FOLDER,
                                folderId = moving.folderId,
                                workspaceX = null,
                                workspaceY = null,
                                rank = moving.rank
                            )
                            else -> it.copy(
                                container = ContainerType.WORKSPACE,
                                page = moving.page,
                                cellX = moving.cellX,
                                cellY = moving.cellY,
                                workspaceX = moving.workspaceX,
                                workspaceY = moving.workspaceY,
                                rank = 0,
                                folderId = null
                            )
                        }
                        else -> it
                    }
                }
            )
            // Out of a folder into an empty slot leaves the folder an app
            // short. A trade puts the slot's icon in the app's place, and
            // the folder stays as full as it was.
            return if (moving.container == ContainerType.FOLDER && swapTarget == null) {
                withSparseFolderDissolved(moved, moving.folderId)
            } else {
                moved
            }
        }

        // A folder an app has just been taken out of, with one app or none
        // left in it, gives way: the last app takes the
        // folder's place - its cell, or its dock slot - and an empty folder
        // simply goes. The folder's own name and icon go with it.
        internal fun withSparseFolderDissolved(current: LauncherModel, folderId: String?): LauncherModel {
            val folder = current.items.firstOrNull { it.id == folderId && it.itemType == ItemType.FOLDER }
                ?: return current
            val members = current.items.filter { it.container == ContainerType.FOLDER && it.folderId == folder.id }
            if (members.size > 1) return current
            val last = members.singleOrNull()?.copy(
                container = folder.container,
                page = folder.page,
                cellX = folder.cellX,
                cellY = folder.cellY,
                workspaceX = folder.workspaceX,
                workspaceY = folder.workspaceY,
                // A large folder's last app is as large.
                spanX = folder.spanX,
                spanY = folder.spanY,
                rank = folder.rank,
                // Into the folder that held this one, if one did (#369).
                folderId = folder.folderId
            )
            // In the folder's place in the list too, which is its place in
            // the page's stacking.
            val next = current.copy(
                items = current.items.mapNotNull {
                    when (it.id) {
                        folder.id -> last
                        last?.id -> null
                        else -> it
                    }
                }
            )
            // An empty folder gone from inside another leaves that one an
            // item short, which may be too few for it as well.
            return if (last == null && folder.container == ContainerType.FOLDER) {
                withSparseFolderDissolved(next, folder.folderId)
            } else {
                next
            }
        }

        private const val AUTO_BACKUP_KEEP = 5
        private val AUTO_BACKUP_NAME = Regex("layout-\\d+(?:-[0-9a-f-]+)?\\.json")
        // The narrowest a widget resizes to: half a cell, on the subgrid.
        private const val MIN_WIDGET_SPAN = 0.5f
        // Shared with the surfaces that offer an add-page control. The
        // reference launcher has no limit (#453: still adding at 27 pages);
        // this only stops a runaway, such as an import's stray page number.
        const val MAX_PAGES = 100
        // The top of the Widget padding bar, which a widget's own padding
        // shares.
        const val MAX_WIDGET_PADDING_DP = 24
    }
}

// Older automatic backups have no unique suffix after the timestamp.
internal fun autoBackupTime(name: String): Long? =
    name.removePrefix("layout-").removeSuffix(".json").substringBefore('-').toLongOrNull()
