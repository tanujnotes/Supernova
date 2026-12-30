package com.supernova.launcher.ui

import android.app.Application
import android.appwidget.AppWidgetHostView
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.supernova.launcher.AppGraph
import com.supernova.launcher.R
import com.supernova.launcher.appGraph
import com.supernova.launcher.data.imports.withPacks
import com.supernova.launcher.data.AppCatalog
import com.supernova.launcher.data.AppItemEdits
import com.supernova.launcher.data.AppChange
import com.supernova.launcher.data.AppOverride
import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.CustomIcons
import com.supernova.launcher.data.CustomShapeSpec
import com.supernova.launcher.data.DeviceProfile
import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.DrawerGroupEdit
import com.supernova.launcher.data.DrawerGroupOrder
import com.supernova.launcher.data.DrawerGroupType
import com.supernova.launcher.data.DrawerTarget
import com.supernova.launcher.data.FolderCopy
import com.supernova.launcher.data.FolderFromDrawer
import com.supernova.launcher.data.FolderMove
import com.supernova.launcher.data.GroupPick
import com.supernova.launcher.data.HiddenLabels
import com.supernova.launcher.data.IconPack
import com.supernova.launcher.data.IconShape
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LabelOrder
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherPreferences
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.LauncherRepository
import com.supernova.launcher.data.PausedApps
import com.supernova.launcher.data.Pref
import com.supernova.launcher.data.PrefWrite
import com.supernova.launcher.data.PrefSpec
import com.supernova.launcher.data.PrivateSpace
import com.supernova.launcher.data.TabFolders
import com.supernova.launcher.data.WorkspaceGeometry
import com.supernova.launcher.data.GalleryIconCodec
import com.supernova.launcher.data.imports.BackupFiles
import com.supernova.launcher.data.imports.LayoutConverter
import com.supernova.launcher.data.imports.PickedBackup
import com.supernova.launcher.gesture.Gesture
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.gesture.GestureDefaults
import com.supernova.launcher.onboarding.DefaultLayoutBuilder
import com.supernova.launcher.ui.ScrollEffect
import com.supernova.launcher.runLogged
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class LauncherViewModel(
    application: Application,
    private val repository: LauncherRepository,
    private val preferences: LauncherPreferences,
    private val catalog: AppCatalog
) : AndroidViewModel(application) {

    // Each activity keeps its own view model, but all of them share the
    // app's one repository, preferences and catalog (and so its one icon
    // cache): see AppGraph.
    class Factory(private val graph: AppGraph) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LauncherViewModel(graph.application, graph.repository, graph.preferences, graph.catalog) as T
    }

    private val appsFlow = MutableStateFlow(emptyList<LaunchableApp>())
    private val privateSpaceFlow = MutableStateFlow<PrivateSpace?>(null)
    private val pausedAppsFlow = MutableStateFlow(PausedApps())
    private val currentPageFlow = MutableStateFlow(0)
    // Above init: the startup scan reads it from a background thread that can
    // get there before the constructor reaches a later line.
    private val appListCache by lazy { com.supernova.launcher.data.AppListCache(getApplication()) }
    // Launch counts for most-used sort; device-local, collected eagerly.
    private var launchCounts: Map<String, Int> = emptyMap()
    private var recentLaunches: List<String> = emptyList()
    // Bumped whenever either of those moves. Launches stay out of state (each
    // would re-render every screen), so the rows that list them - the
    // drawer's frequent row, the feed's - watch this to catch up while open.
    private val launches = MutableStateFlow(0)
    val launchGeneration: StateFlow<Int> = launches

    // Bumped when the icon pack changes so the workspace redraws cached icons.
    private val iconGeneration = MutableStateFlow(0)

    // Rescan requests. The Boolean is "run it now": an icon-config change is
    // one the user is waiting to see, while package callbacks can wait for
    // their burst to settle. Only the newest pending ask is kept
    // (DROP_OLDEST), which is what coalesces a burst; replay = 1 so an ask
    // made before the collector below has subscribed still lands.
    private val refreshRequests = MutableSharedFlow<Boolean>(
        replay = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    // What state holds until the first real one: not loaded, but with the
    // settings as the process last read them rather than the defaults. A
    // screen that took the default accent color from here drew itself, then
    // found the real one and started over - on every cold start, and every
    // time Settings opened.
    private val placeholderState = LauncherUiState(prefs = preferences.latest ?: LauncherPrefs())

    val state = combine(
        repository.modelFlow,
        preferences.flow,
        combine(appsFlow, privateSpaceFlow, pausedAppsFlow, ::Triple),
        currentPageFlow,
        iconGeneration
    ) { model, prefs, (apps, privateSpace, pausedApps), page, generation ->
        LauncherUiState(
            model = model,
            prefs = prefs,
            apps = apps,
            privateSpace = privateSpace,
            pausedApps = pausedApps,
            currentPage = page,
            iconGeneration = generation,
            loaded = true,
            // 0 means the icon configuration has not been applied yet, so
            // nothing has been warmed; see the startup scan in init.
            iconsReady = generation > 0
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, placeholderState)

    // A setting's write: off the main thread, fire and forget. Every plain
    // setter below is one of these.
    // A write that fails (a full disk) is noted, not a crash on every tap.
    private fun persist(block: suspend () -> Unit) {
        viewModelScope.launch { com.supernova.launcher.runLogged("save to the settings store") { block() } }
    }

    // Any one setting: viewModel.set(Pref.gridRows, 7). The settings that
    // need more than their own key written keep a function of their own.
    fun <T : Any> set(spec: PrefSpec<T>, value: T) = persist { preferences.set(spec, value) }

    // OK commits both orientations together, even if Settings closes while
    // DataStore is still processing an earlier write (#760).
    fun setDrawerGrid(rows: Int, columns: Int, rowsLand: Int, columnsLand: Int) = persist {
        withContext(kotlinx.coroutines.NonCancellable) {
            preferences.setAll(
                listOf(
                    PrefWrite(Pref.drawerRows, rows),
                    PrefWrite(Pref.drawerColumns, columns),
                    PrefWrite(Pref.drawerRowsLand, rowsLand),
                    PrefWrite(Pref.drawerColumnsLand, columnsLand)
                )
            )
        }
    }

    // Several settings in one write (the first run's looks). With replant,
    // the planted first-run layout is built again for the grid they set; not
    // once the first run is done, as a restored backup marks it.
    fun setAll(writes: List<PrefWrite<*>>, replant: Boolean = false) = persist {
        preferences.setAll(writes)
        if (replant && !preferences.onboardingDone()) {
            val prefs = preferences.snapshot()
            val items = withContext(Dispatchers.Default) {
                DefaultLayoutBuilder.buildItems(
                    getApplication(), catalog, prefs.gridCols, prefs.gridRows, prefs.dockCount
                )
            }
            repository.replantDefaultLayout(items)
        }
    }

    private var appliedIconPack: String? = null
    private var appliedIconShape: IconShape? = null
    private var appliedIconShapeCustom: String? = null
    private var appliedReshape: com.supernova.launcher.data.ReshapeLegacy? = null
    private var appliedSizeNormalize: Boolean? = null
    private var appliedShadow: Boolean? = null
    private var appliedGlass: com.supernova.launcher.data.PaneGlass? = null
    // Themed-icon colors depend on the whole palette, so track a signature.
    private var appliedThemedSig: String? = null
    private var appliedNight: Boolean? = null
    @Volatile private var drawnLook: com.supernova.launcher.ui.theme.IconLook? = null
    // One look refresh at a time, so one change redraws once however many
    // signals bring it.
    private val lookRefresh = kotlinx.coroutines.sync.Mutex()
    // Set while the session's snapshot is written and once it is in; a
    // failed write clears it, and the tries are counted.
    private var autoBackupWritten = false
    private var autoBackupTries = 0
    private var shortcutsRepinned = false

    // Whether each of the two icon-configuration collectors has applied its
    // first emission. The startup scan waits for both: a warm that runs
    // before applyIconPack / applyIconShape / applyOverrides is thrown away
    // by their evictAll, and the workspace would draw the stock icons it
    // produced only to replace them a moment later.
    @Volatile private var prefsApplied = false
    @Volatile private var overridesApplied = false
    private val configApplied = CompletableDeferred<Unit>()
    // Held so onCleared can remove exactly this view model's listener from
    // the shared catalog.
    private val appChangeListener: (AppChange) -> Unit

    init {
        // The one place the app list is enumerated. A single collector makes
        // the scans single-file and ordered: before this, every package
        // callback launched its own coroutine, so a Play Store batch ran a
        // full enumeration per app and an older scan finishing last could
        // overwrite a newer list.
        viewModelScope.launch(Dispatchers.Default) {
            refreshRequests.collect { immediate ->
                // Package changes arrive in bursts, so let the burst settle
                // and enumerate once over the result. Deliberately a plain
                // delay rather than Flow.debounce: debounce is still
                // @FlowPreview in coroutines 1.8.1 and this codebase opts in
                // to nothing. It also starves the rescan while a long burst
                // keeps arriving, where this scans every COALESCE_MS.
                if (!immediate) delay(REFRESH_COALESCE_MS)
                doRefresh()
            }
        }
        // The icon configuration's two collectors and the startup scan they
        // release run off the main thread from the start. On a cold start the
        // main thread is busy building the activity and its first frames for
        // most of a second; a collector resumed there waited all of it before
        // the first-frame warm could even begin, so the home screen came up
        // empty and its icons arrived late (#463: home after the system had
        // killed the launcher behind a video app). Off it, the warm runs while
        // the activity is built.
        viewModelScope.launch(Dispatchers.Default) {
            // Under the look lock: refreshThemedIcons applies the look too,
            // from the main thread.
            preferences.flow.collect { prefs -> lookRefresh.withLock {
                WorkspaceGeometry.allowWidgetOverlap = prefs.widgetOverlap
                WorkspaceGeometry.allowPlacementOverlap = prefs.overlapWhenPlacing
                val packChanged = prefs.iconPack != appliedIconPack
                val shapeChanged = prefs.iconShape != appliedIconShape ||
                    prefs.iconShapeCustom != appliedIconShapeCustom
                val reshape = com.supernova.launcher.data.ReshapeLegacy.fromPrefs(prefs)
                val normalizeChanged = reshape != appliedReshape
                val sizeNormalizeChanged = prefs.iconNormalization != appliedSizeNormalize
                val shadowChanged = prefs.iconShadow != appliedShadow
                val iconGlass = com.supernova.launcher.data.GlassPrefs.icons(prefs)
                val glassChanged = iconGlass != appliedGlass
                val themedSig = themedIconSignature(prefs)
                val themedChanged = themedSig != appliedThemedSig
                val resolution = iconResolution(prefs)
                val resolutionChanged = resolution != appliedResolution
                val largeResolution = largeIconResolution(prefs, resolution)
                val largeResolutionChanged = largeResolution != appliedLargeResolution
                val night = isNightMode(prefs)
                val nightChanged = night != appliedNight
                val changes = listOf(
                    packChanged, shapeChanged, normalizeChanged, sizeNormalizeChanged, shadowChanged,
                    glassChanged, themedChanged, resolutionChanged, largeResolutionChanged, nightChanged
                )
                if (changes.none { it }) return@collect
                appliedResolution = resolution
                appliedLargeResolution = largeResolution
                appliedIconPack = prefs.iconPack
                appliedIconShape = prefs.iconShape
                appliedIconShapeCustom = prefs.iconShapeCustom
                appliedReshape = reshape
                appliedSizeNormalize = prefs.iconNormalization
                appliedShadow = prefs.iconShadow
                appliedGlass = iconGlass
                appliedThemedSig = themedSig
                appliedNight = night
                // A themed-color change that dropped no icon (Themed icons
                // off) has nothing to redraw.
                val redraw = withContext(Dispatchers.Default) {
                    // Before the pack: a pack loads in the mode and palette
                    // it is set to.
                    val lookChanged = applyLook(prefs)
                    if (packChanged) catalog.applyIconPack(prefs.iconPack)
                    if (shapeChanged) {
                        catalog.applyIconShape(
                            prefs.iconShape,
                            CustomShapeSpec.decode(prefs.iconShapeCustom)
                        )
                    }
                    if (normalizeChanged || sizeNormalizeChanged) {
                        catalog.applyReshapeLegacy(reshape, prefs.iconNormalization)
                    }
                    if (shadowChanged) catalog.applyIconShadow(prefs.iconShadow)
                    if (glassChanged) {
                        catalog.applyIconGlass(iconGlass)
                    }
                    if (resolutionChanged) catalog.applyIconResolution(resolution)
                    if (largeResolutionChanged) catalog.applyLargeIconResolution(largeResolution)
                    lookChanged || packChanged || shapeChanged || normalizeChanged ||
                        sizeNormalizeChanged || shadowChanged ||
                        glassChanged || resolutionChanged || largeResolutionChanged
                }
                // The first emission is the startup configuration: it applies
                // it and stops there, leaving the enumeration, the warm and
                // the single generation bump to the startup scan. Only a
                // LATER change rescans and redraws on its own - and the user
                // is watching for that one, so it skips the coalescing wait.
                val firstConfig = !prefsApplied
                prefsApplied = true
                signalConfigAppliedIfReady()
                if (!firstConfig && redraw) {
                    // What the home screen shows draws before it rebinds, so
                    // it changes at once rather than icon by icon; the rest
                    // follows in the refresh's warm (#288).
                    warmHomeFirst()
                    requestRefresh(immediate = true)
                    iconGeneration.update { it + 1 }
                }
            } }
        }
        // Both flows re-emit on every store write; only a real move counts.
        viewModelScope.launch {
            preferences.launchCountsFlow.distinctUntilChanged().collect {
                launchCounts = it
                launches.value += 1
            }
        }
        viewModelScope.launch {
            // Labs' Clear icon cache, asked for from whichever activity:
            // the first value is only where the store stands.
            preferences.iconCacheClearsFlow.drop(1).collect {
                withContext(Dispatchers.Default) { catalog.clearIconCache() }
                requestRefresh(immediate = true)
                iconGeneration.value += 1
            }
        }
        viewModelScope.launch {
            preferences.recentLaunchesFlow.distinctUntilChanged().collect {
                recentLaunches = it
                launches.value += 1
            }
        }
        // Smart folders are on by default, so the category folders are made
        // automatically; the toggle and the install hook regenerate them, so
        // this first pass only covers a store that has none yet.
        viewModelScope.launch {
            val ready = state.first { it.loaded && it.apps.isNotEmpty() }
            if (ready.prefs.smartFolders && drawerGroups().none { it.smart }) regenerateSmartFolders()
            translateSmartFolders()
        }
        viewModelScope.launch(Dispatchers.Default) {
            repository.modelFlow.map { it.appOverrides }.distinctUntilChanged().collect { overrides ->
                catalog.applyOverrides(overrides)
                // As above: the first emission only settles the overrides.
                val firstConfig = !overridesApplied
                overridesApplied = true
                signalConfigAppliedIfReady()
                if (!firstConfig) iconGeneration.update { it + 1 }
            }
        }
        appChangeListener = { change ->
            // Only the enumeration is coalesced. Everything below stays
            // immediate: an uninstall has to clear its items now, and a new
            // install's auto-add and smart-folder placement both run their
            // own fresh lookups rather than waiting on appsFlow.
            requestRefresh(immediate = false)
            SearchMarks.forget()
            when (change) {
                is AppChange.Removed -> {
                    viewModelScope.launch(Dispatchers.Default) { catalog.invalidatePackages(listOf(change.packageName)) }
                    viewModelScope.launch { repository.removeItemsForPackage(change.packageName, change.userSerial) }
                }
                is AppChange.Added -> {
                    maybeAutoAddToHome(change.packageName, change.userSerial)
                    // New installs slot into their smart folder while enabled.
                    if (state.value.prefs.smartFolders) {
                        viewModelScope.launch { regenerateSmartFolders() }
                    }
                }
                is AppChange.Updated -> {
                    // The screens draw an updated app's new icon once the
                    // rescan has it: nothing else about the app changed, so
                    // no list or signature would have moved. In that order:
                    // the old icons (and, for the icon pack in use, the old
                    // pack) go first, then a rescan is asked for, whose
                    // redraw so always follows them.
                    viewModelScope.launch(Dispatchers.Default) {
                        catalog.invalidatePackages(change.packageNames)
                        catalog.onPackagesUpdated(change.packageNames)
                        iconsStale = true
                        requestRefresh(immediate = false)
                    }
                }
                // Only how its icons look: the rescan above finds it.
                AppChange.Suspension -> Unit
            }
        }
        catalog.registerAppChangeListener(appChangeListener)
        // Startup: one enumeration and one warm, run once both icon-config
        // collectors have applied their first emission. This is the only
        // thing that moves the generation off 0, so it is also what lets the
        // workspace bind at all.
        viewModelScope.launch(Dispatchers.Default) {
            configApplied.await()
            runStartupScan()
        }
        // Safety valve for a warm that takes too long (a big icon pack, a
        // large work profile): let the workspace draw anyway.
        //
        // It waits for the configuration first, deliberately. A main-thread
        // icon render takes AppCatalog's renderLock, and applyIconPack holds
        // that lock for the whole appfilter parse - so flipping early during
        // a slow pack would park the main thread on the lock rather than
        // produce an earlier frame. The second wait is the last resort: if
        // the configuration never arrives at all, a workspace drawn with
        // stock icons still beats one that never draws.
        viewModelScope.launch {
            delay(STARTUP_VALVE_MS)
            withTimeoutOrNull(STARTUP_VALVE_GIVE_UP_MS) { configApplied.await() }
            iconGeneration.compareAndSet(0, 1)
        }
    }

    private fun signalConfigAppliedIfReady() {
        if (prefsApplied && overridesApplied) configApplied.complete(Unit)
    }

    // The icons the first frame actually draws: the dock, the default page,
    // and the members of any folder on either - a folder's icon is drawn from
    // its members, so they are first-frame work too.
    //
    // Built straight from the model, exactly as the workspace builds them
    // (LauncherActivity.viewForItem turns each item into its own
    // LaunchableApp), so warming these needs no app-list enumeration.
    private fun firstFrameApps(model: com.supernova.launcher.data.LauncherModel): List<LaunchableApp> {
        val front = model.items.filter {
            it.container == ContainerType.DOCK ||
                (it.container == ContainerType.WORKSPACE && it.page == model.defaultPage)
        }
        // Those inside folders inside them too: a nested folder's preview
        // draws its own members (#369).
        val members = front.filter { it.itemType == ItemType.FOLDER }
            .flatMap { com.supernova.launcher.data.NestedFolders.contents(model.items, it.id) }
        return (front + members).mapNotNull { item ->
            val pkg = item.packageName ?: return@mapNotNull null
            val cls = item.className ?: return@mapNotNull null
            LaunchableApp(pkg, cls, item.label, item.userSerial)
        }
    }

    // The home screen's front icons, drawn ahead of a redraw's rebind.
    private suspend fun warmHomeFirst() {
        catalog.warmIcons(firstFrameApps(repository.modelFlow.first()))
    }

    // Every app the home screen shows, on any page, in the dock or in their
    // folders, the front ones first: a redraw warms them before the drawer.
    private fun homeApps(model: com.supernova.launcher.data.LauncherModel): List<LaunchableApp> {
        val rest = model.items.filter {
            it.itemType == ItemType.APP &&
                (it.container == ContainerType.WORKSPACE || it.container == ContainerType.FOLDER)
        }.mapNotNull { item ->
            val pkg = item.packageName ?: return@mapNotNull null
            val cls = item.className ?: return@mapNotNull null
            LaunchableApp(pkg, cls, item.label, item.userSerial)
        }
        return (firstFrameApps(model) + rest).distinctBy { "${it.userSerial}/${it.packageName}/${it.className}" }
    }

    // The single enumeration the first frame waits for. What the first frame
    // shows is warmed BEFORE the workspace is allowed to bind, so those binds
    // are cache hits; the rest of the drawer warms behind the drawn frame.
    private suspend fun runStartupScan() {
        // What the first frame shows, warmed first and on its own. The full
        // enumeration below is the drawer's, and the workspace must not wait
        // on it: it costs ~350-750 ms on a 58-app device, and the home screen
        // needs a handful of icons it can already name from the model.
        catalog.warmIcons(firstFrameApps(repository.modelFlow.first()))
        iconGeneration.compareAndSet(0, 1)

        // The list as the last run left it, so a drawer opened now has its
        // apps while they are listed afresh: with a few hundred apps that
        // takes seconds, and the drawer was empty until it was done.
        if (appsFlow.value.isEmpty()) appsFlow.value = appListCache.load()

        // Behind the drawn frame: the list the drawer needs, and every other
        // icon. The first-frame icons are cache hits here.
        val apps = catalog.listLaunchableApps()
        repository.followApps(appsFlow.value, apps, ::mainActivityOf)
        privateSpaceFlow.value = catalog.privateSpace()
        pausedAppsFlow.value = catalog.pausedApps()
        appsFlow.value = apps
        appListCache.save(apps)
        pruneUninstalled(apps)
        catalog.warmIcons(apps)
    }

    // An app's own launcher activity, the first the system lists for it.
    private fun mainActivityOf(packageName: String, userSerial: Long): String? =
        catalog.mainActivityFor(packageName, userSerial)?.className

    // Catching up on uninstalls the launcher missed (its process was gone
    // when the app went): an item whose app is no longer installed goes, as
    // it does on onPackageRemoved. Only apps the scan didn't list are asked
    // about, and isUninstalled keeps anything that may come back.
    private suspend fun pruneUninstalled(apps: List<LaunchableApp>) {
        val listed = apps.mapTo(HashSet()) { "${it.userSerial}/${it.packageName}" }
        repository.modelFlow.first().items.asSequence()
            .filter { it.itemType == ItemType.APP || it.itemType == ItemType.SHORTCUT }
            .mapNotNull { item -> item.packageName?.let { it to item.userSerial } }
            .distinct()
            .filter { (pkg, serial) -> "$serial/$pkg" !in listed && catalog.isUninstalled(pkg, serial) }
            .toList()
            .forEach { (pkg, serial) -> repository.removeItemsForPackage(pkg, serial) }
    }

    // Auto-add: an app newly installed in the launcher's own profile lands
    // on the first page with a free cell, or a new last page, when the pref
    // is on.
    private fun maybeAutoAddToHome(packageName: String, userSerial: Long) {
        if (userSerial != catalog.ownSerial) return
        viewModelScope.launch(Dispatchers.Default) {
            val prefs = preferences.flow.first()
            if (!prefs.autoAddApps) return@launch
            val app = catalog.mainActivityFor(packageName, userSerial) ?: return@launch
            repository.autoAddApp(app, prefs.gridCols, prefs.gridRows)
        }
    }

    // The private space locking or unlocking, work apps pausing or turning
    // back on, or either profile coming or going: their apps show or vanish
    // with it.
    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = requestRefresh(immediate = true)
    }

    init {
        registerProfileReceiver()
        // A retired setting still has something to settle in the store.
        persist { repository.retireFolderSortAz() }
    }

    private fun registerProfileReceiver() {
        val filter = IntentFilter().apply {
            // The work profile's own broadcasts: Android 15's profile ones
            // below only come with private space support, which not every
            // phone has. Both arriving coalesce into one rescan or two.
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            // There is no private space before Android 15.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                addAction(Intent.ACTION_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
                addAction(Intent.ACTION_PROFILE_ADDED)
                addAction(Intent.ACTION_PROFILE_REMOVED)
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            getApplication(), profileReceiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    fun privateSpace(): PrivateSpace? = state.value.privateSpace

    fun setPrivateSpaceLocked(locked: Boolean) = viewModelScope.launch(Dispatchers.Default) {
        catalog.setPrivateSpaceLocked(locked)
        // The broadcast follows; this covers a refused request too.
        requestRefresh(immediate = true)
    }

    fun isPrivateSerial(userSerial: Long): Boolean = state.value.privateSpace?.userSerial == userSerial

    // Work apps paused: the Work tab shows a card that turns them back on
    // in their place.
    fun workPaused(): Boolean = state.value.pausedWorkProfiles.isNotEmpty()

    fun setWorkPaused(paused: Boolean) = viewModelScope.launch(Dispatchers.Default) {
        catalog.setWorkPaused(paused)
        // The broadcast follows; this covers a refused request too.
        requestRefresh(immediate = true)
    }

    override fun onCleared() {
        runCatching { getApplication<Application>().unregisterReceiver(profileReceiver) }
        catalog.unregisterAppChangeListener(appChangeListener)
        super.onCleared()
    }

    fun appCatalog(): AppCatalog = catalog

    fun setCurrentPage(page: Int) {
        currentPageFlow.value = page
    }

    // Ask for a rescan; the collector in init decides when it runs.
    private fun requestRefresh(immediate: Boolean) {
        refreshRequests.tryEmit(immediate)
    }

    // The enumeration itself. Only ever called from the single collector, so
    // two scans can never be in flight at once and a slow one can't finish
    // last and overwrite a newer list.
    private suspend fun doRefresh() {
        val stale = iconsStale
        iconsStale = false
        val apps = catalog.listLaunchableApps()
        repository.followApps(appsFlow.value, apps, ::mainActivityOf)
        privateSpaceFlow.value = catalog.privateSpace()
        pausedAppsFlow.value = catalog.pausedApps()
        appsFlow.value = apps
        appListCache.save(apps)
        pruneUninstalled(apps)
        // Pre-warm off the main thread so binds become cache hits; the
        // render lock keeps this safe alongside main-thread misses. The home
        // screen's icons first, after a redraw (#288); all hits otherwise.
        catalog.warmIcons(homeApps(repository.modelFlow.first()) + apps)
        if (stale) iconGeneration.value += 1
    }

    // An app was updated since the last scan: its icon may have changed.
    @Volatile private var iconsStale = false

    fun workspaceItems(page: Int): List<LauncherItem> {
        return state.value.model.items.filter { it.container == ContainerType.WORKSPACE && it.page == page }
    }

    fun dockItems(): List<LauncherItem> {
        return state.value.model.items.filter { it.container == ContainerType.DOCK }.sortedBy { it.rank }
    }

    private var appliedResolution = 0f
    private var appliedLargeResolution = 0f

    // The largest icon size any surface draws at, rounded up to a fifth so a
    // size slider's drag re-renders at a few steps rather than every tick.
    // A Large icon's copy is rendered on its own (largeIconResolution); one
    // on the home screen used to raise every icon to it, so the cache held a
    // fifth as many.
    private fun iconResolution(prefs: com.supernova.launcher.data.LauncherPrefs): Float {
        val scales = listOf(
            prefs.iconScale,
            if (prefs.dockMatchDesktop) prefs.iconScale else prefs.dockIconScale,
            if (prefs.drawerMatchDesktop) prefs.iconScale else prefs.drawerIconScale,
            if (prefs.folderMatchDesktop) prefs.iconScale else prefs.folderIconScale
        )
        val largest = scales.maxOrNull()?.coerceIn(1f, MAX_ICON_RESOLUTION) ?: 1f
        return kotlin.math.ceil(largest * 5f - 0.001f) / 5f
    }

    // A Large icon fills its 2x2 block, about two and a half times the
    // desktop size, rounded up to a fifth as iconResolution is.
    private fun largeIconResolution(prefs: com.supernova.launcher.data.LauncherPrefs, normal: Float): Float {
        val large = (prefs.iconScale * LARGE_ICON_RESOLUTION).coerceIn(1f, LARGE_ICON_RESOLUTION)
        return maxOf(normal, kotlin.math.ceil(large * 5f - 0.001f) / 5f)
    }

    // Called as the launcher's activity is created: a Display size change
    // recreates it (the view model survives), and icons rendered for the
    // old density are drawn again.
    fun onDisplayDensity(densityDpi: Int) {
        viewModelScope.launch(Dispatchers.Default) {
            if (catalog.applyDensity(densityDpi)) {
                requestRefresh(immediate = true)
                iconGeneration.value += 1
            }
        }
    }

    // The language the app list was last made in, as the launcher was created.
    private var language: String? = null

    // Called as onDisplayDensity is, for a language change, the phone's or
    // Super Launcher's own: apps are listed again under their names in it, and
    // the smart folders take theirs.
    fun onLanguage(tags: String) {
        val changed = language != null && language != tags
        language = tags
        if (!changed) return
        requestRefresh(immediate = true)
        viewModelScope.launch { translateSmartFolders() }
    }

    // Signature over everything themed-icon colors depend on, so a palette or
    // theme change re-tints monochrome icons even though no icon-shape pref moved.
    private fun themedIconSignature(prefs: com.supernova.launcher.data.LauncherPrefs): String {
        val night = isNightMode(prefs)
        return "${prefs.themedIcons}|${prefs.themedIconsAutogen}|${prefs.paletteSource}|${prefs.paletteSeed}|" +
            "${prefs.accentColor}|${prefs.customAccentColor}|${prefs.themeMode}|$night"
    }

    // The launcher's own dark or light, Schedule's and Auto's windows
    // included, not the system's.
    private fun isNightMode(prefs: com.supernova.launcher.data.LauncherPrefs): Boolean =
        com.supernova.launcher.ui.theme.ThemeEngine.isNight(getApplication(), prefs)

    // The launcher can turn dark or light, or the palette change, with no
    // pref changing: the system's dark mode, Schedule's and Auto's
    // boundaries, the system's colors, the wallpaper. Judged by the colors
    // themselves, so a signal that changed none of them redraws nothing.
    fun refreshThemedIcons() {
        if (!prefsApplied) return
        viewModelScope.launch {
            lookRefresh.withLock {
                if (refreshLook(state.value.prefs)) iconGeneration.value += 1 else return@launch
            }
            // Nothing else warms after a theme flip: the drawer drew its
            // icons one by one as it was opened.
            withContext(Dispatchers.Default) {
                catalog.warmIcons(homeApps(repository.modelFlow.first()) + appsFlow.value)
            }
        }
    }

    private suspend fun refreshLook(prefs: com.supernova.launcher.data.LauncherPrefs): Boolean {
        appliedThemedSig = themedIconSignature(prefs)
        appliedNight = isNightMode(prefs)
        return withContext(Dispatchers.Default) {
            applyLook(prefs).also { if (it) warmHomeFirst() }
        }
    }

    // Gives the catalog the mode, palette and themed colors as they now are
    // (a day/night icon pack swaps halves too, #288). True when the icons on
    // screen are out of date.
    private fun applyLook(prefs: com.supernova.launcher.data.LauncherPrefs): Boolean {
        val look = iconLook(prefs)
        val packEvicted = catalog.applyNight(isNightMode(prefs), look.systemColors)
        val themedEvicted =
            catalog.applyThemedIcons(prefs.themedIcons, look.plate, look.glyph, prefs.themedIconsAutogen)
        val outdated = look.outdates(drawnLook, prefs.themedIcons, prefs.iconPack.isNotBlank())
        drawnLook = look
        return packEvicted || themedEvicted || outdated
    }

    private fun iconLook(prefs: com.supernova.launcher.data.LauncherPrefs): com.supernova.launcher.ui.theme.IconLook {
        val (plate, glyph) = themedIconColors(prefs)
        return com.supernova.launcher.ui.theme.IconLook(
            plate, glyph, com.supernova.launcher.ui.theme.SystemColors.key(getApplication())
        )
    }

    // Android's themed-icon colors from the palette (ThemedColors): a tonal
    // plate with a contrasting tinted glyph, flipped for dark mode.
    private fun themedIconColors(prefs: com.supernova.launcher.data.LauncherPrefs): Pair<Int, Int> {
        val app = getApplication<Application>()
        val night = isNightMode(prefs)
        val palette = com.supernova.launcher.ui.theme.PaletteFactory.resolve(
            com.supernova.launcher.ui.theme.ThemedColors.inMode(app, night),
            prefs.paletteSource,
            prefs.paletteSeed,
            fallbackSeed = com.supernova.launcher.ui.theme.ThemeEngine.accentColor(app, prefs)
        )
        val themed = com.supernova.launcher.ui.theme.ThemedColors
        return themed.plate(night).of(palette) to themed.glyph(night).of(palette)
    }

    fun folderMembers(folderId: String): List<LauncherItem> {
        return state.value.model.items.filter { it.container == ContainerType.FOLDER && it.folderId == folderId }.sortedBy { it.rank }
    }

    // Everything inside a folder, the folders inside it and theirs (#369).
    fun folderContents(folderId: String): List<LauncherItem> =
        com.supernova.launcher.data.NestedFolders.contents(state.value.model.items, folderId)

    // The apps and shortcuts inside a folder at any depth: what its badge sums.
    fun folderLeaves(folderId: String): List<LauncherItem> =
        com.supernova.launcher.data.NestedFolders.leaves(state.value.model.items, folderId)

    // The app a swipe-to-open folder's tap launches: the first one its window
    // shows.
    fun folderFirstMember(folderId: String): LauncherItem? = folderMembers(folderId).firstOrNull()

    fun setFolderSwipeToOpen(folderId: String, on: Boolean) = persist { repository.setFolderSwipeToOpen(folderId, on) }

    // What overlaps a placed item from below and above on its page.
    fun stacking(item: LauncherItem): WorkspaceGeometry.Stacking {
        val current = state.value
        return WorkspaceGeometry.stacking(current.model, item, current.prefs.gridCols, current.prefs.gridRows)
    }

    fun restackItem(itemId: String, toFront: Boolean) = persist { repository.restackItem(itemId, toFront) }

    // Long-press > Large icon / Normal icon. False, and nothing written,
    // when the page has no room for a large one.
    fun setIconSize(itemId: String, large: Boolean): Boolean {
        val current = state.value
        val cols = current.prefs.gridCols
        val rows = current.prefs.gridRows
        val shown = WorkspaceGeometry.fitted(current.model, cols, rows)
        if (com.supernova.launcher.data.LargeIcons.withIconSize(shown, itemId, large, cols, rows) == null) return false
        persist { repository.setIconSize(itemId, large, cols, rows) }
        return true
    }

    // A widget's padding in dp: its own, or the Widget padding setting's.
    fun widgetPaddingDp(item: LauncherItem): Int = item.widgetPadding ?: state.value.prefs.widgetPadding

    // Null goes back to following the setting.
    fun setWidgetPadding(itemId: String, paddingDp: Int?) = persist { repository.setWidgetPadding(itemId, paddingDp) }

    fun addAppToWorkspace(
        app: LaunchableApp,
        page: Int,
        cellX: Int,
        cellY: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList(),
        mergeFolders: Boolean = true,
        mergeTargetId: String? = null
    ) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            repository.addAppToWorkspace(
                app, page, cellX, cellY, prefs.gridCols, prefs.gridRows,
                workspaceX, workspaceY, displace, mergeFolders, mergeTargetId
            )
        }
    }

    fun addShortcutToWorkspace(
        app: LaunchableApp,
        shortcutId: String,
        label: String,
        page: Int,
        cellX: Int,
        cellY: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        iconBase64: String? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList(),
        mergeFolders: Boolean = true,
        mergeTargetId: String? = null
    ) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            repository.addShortcutToWorkspace(
                app, shortcutId, label, page, cellX, cellY, prefs.gridCols, prefs.gridRows,
                workspaceX, workspaceY, iconBase64, displace, mergeFolders, mergeTargetId
            )
        }
    }

    fun addShortcutToDock(
        app: LaunchableApp,
        shortcutId: String,
        label: String,
        iconBase64: String?,
        rank: Int,
        preferredPage: Int = 0
    ) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            repository.addShortcutToDock(
                app, shortcutId, label, iconBase64, rank, prefs.gridCols, prefs.gridRows, preferredPage
            )
        }
    }

    // A drawer folder's copy on the home screen or in the dock: the apps
    // given, and the folders inside it with theirs (FolderFromDrawer).
    private fun folderCopy(group: DrawerGroup, apps: List<LaunchableApp>): List<FolderCopy> =
        FolderFromDrawer.contents(group) {
            drawerFolderContents(it, if (it.id == group.id) apps else drawerFolderApps(it))
        }

    fun addFolderToWorkspace(
        group: DrawerGroup,
        apps: List<LaunchableApp>,
        page: Int,
        cellX: Int,
        cellY: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList()
    ) {
        val prefs = state.value.prefs
        val contents = folderCopy(group, apps)
        viewModelScope.launch {
            repository.addFolderToWorkspace(
                group, contents, page, cellX, cellY, prefs.gridCols, prefs.gridRows, workspaceX, workspaceY, displace
            )
        }
    }

    fun addFolderToDock(group: DrawerGroup, apps: List<LaunchableApp>, rank: Int, preferredPage: Int = 0) {
        val prefs = state.value.prefs
        val contents = folderCopy(group, apps)
        viewModelScope.launch {
            repository.addFolderToDock(group, contents, rank, prefs.gridCols, prefs.gridRows, preferredPage)
        }
    }

    fun addIntentItemToWorkspace(
        intentUri: String,
        label: String,
        iconBase64: String?,
        page: Int,
        cellX: Int,
        cellY: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList()
    ) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            repository.addIntentItemToWorkspace(
                intentUri, label, iconBase64, page, cellX, cellY,
                prefs.gridCols, prefs.gridRows, workspaceX, workspaceY, displace
            )
        }
    }

    fun addAppToDock(app: LaunchableApp, rank: Int, preferredPage: Int = 0) {
        val prefs = state.value.prefs
        viewModelScope.launch { repository.addAppToDock(app, rank, prefs.gridCols, prefs.gridRows, preferredPage) }
    }

    // A placed widget onto `rect` (in cells, half ones included).
    fun moveWidget(
        itemId: String,
        page: Int,
        rect: WorkspaceGeometry.CellRect,
        displace: List<WorkspaceGeometry.ReorderMove>
    ) {
        val prefs = state.value.prefs
        viewModelScope.launch { repository.moveWidget(itemId, page, rect, prefs.gridCols, prefs.gridRows, displace) }
    }

    fun moveItemToWorkspace(
        itemId: String,
        page: Int,
        cellX: Int,
        cellY: Int,
        workspaceX: Float? = null,
        workspaceY: Float? = null,
        displace: List<WorkspaceGeometry.ReorderMove> = emptyList(),
        mergeFolders: Boolean = true,
        mergeTargetId: String? = null
    ) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            repository.moveItemToWorkspace(
                itemId, page, cellX, cellY, prefs.gridCols, prefs.gridRows,
                workspaceX, workspaceY, displace, mergeFolders, mergeTargetId
            )
        }
    }

    fun moveItemToDock(itemId: String, rank: Int) = persist {
        repository.moveItemToDock(itemId, rank, state.value.prefs.dockCount)
    }

    fun mergeIntoDock(item: LauncherItem, rank: Int) = persist { repository.mergeIntoDock(item, rank) }

    fun moveIntoFolder(itemId: String, folderId: String) = persist { repository.moveItemIntoFolder(itemId, folderId) }

    fun applyFolderChecklist(folderId: String, added: List<LaunchableApp>, removedIds: Set<String>) =
        persist { repository.applyFolderChecklist(folderId, added, removedIds) }

    fun removeItem(itemId: String) = persist { repository.removeItem(itemId) }

    fun renameFolder(folderId: String, name: String) = persist { repository.renameFolder(folderId, name) }

    fun sortFolder(folderId: String) = persist { repository.sortFolder(folderId) }

    fun reorderFolder(folderId: String, orderedIds: List<String>) =
        persist { repository.reorderFolder(folderId, orderedIds) }

    fun addWidget(widget: LauncherItem, displace: List<WorkspaceGeometry.ReorderMove>) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            repository.addWidget(widget, prefs.gridCols, prefs.gridRows, displace, prefs.dockCount)
        }
    }

    // Every host id the model still references: workspace/dock items plus
    // feed-card featured widgets. sweepOrphanWidgetIds reclaims the rest, so
    // omitting a source here would delete its live widgets.
    // Every host id something still points at: widgets on the pages, widget
    // cards, and the search bar's Replace widget, which lives in a pref. The
    // orphan sweep deletes whatever this leaves out, so it must be complete,
    // and it is null while the layout can't be read: then nobody knows.
    suspend fun persistedWidgetIds(): Set<Int>? {
        if (!repository.modelReadable()) return null
        val model = repository.modelFlow.first()
        val searchBarWidget = preferences.snapshot().searchBarWidgetId
        return (model.items.mapNotNull { it.appWidgetId } +
            model.feedCards.mapNotNull { it.appWidgetId } +
            listOfNotNull(searchBarWidget.takeIf { it != 0 })).toSet()
    }

    // The widgets Android's own restore re-bound under fresh ids: the layout
    // and the search bar's replaced widget follow the map, and come up live
    // with the settings their apps kept. False while the layout can't be
    // read - the map then waits for a later start instead of being dropped.
    suspend fun adoptRestoredWidgetIds(oldToNew: Map<Int, Int>): Boolean {
        val bound = widgetBoundCheck()
        if (!repository.adoptRestoredWidgetIds(oldToNew, bound)) return false
        val prefs = preferences.snapshot()
        val moved = oldToNew[prefs.searchBarWidgetId]
        if (moved != null && bound(moved, prefs.searchBarWidgetProvider)) {
            preferences.setSearchBarWidget(moved, prefs.searchBarWidgetProvider)
        }
        return true
    }

    fun setWidgetId(itemId: String, appWidgetId: Int) = persist { repository.setWidgetId(itemId, appWidgetId) }

    fun resizeWidget(
        itemId: String,
        rect: WorkspaceGeometry.CellRect,
        onRefused: () -> Unit = {},
        onSaved: () -> Unit = {}
    ) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            val saved = repository.resizeWidget(itemId, rect, prefs.gridCols, prefs.gridRows, prefs.dockCount)
            if (saved) onSaved() else onRefused()
        }
    }

    fun setDesktopPadding(horizontal: Int, vertical: Int) = persist { preferences.setDesktopPadding(horizontal, vertical) }

    // Keep newly assigned ids out of any sweep that began before the save.
    private val searchBarWidgetCommitIds = mutableSetOf<Int>()

    internal fun isSearchBarWidgetCommittedHere(id: Int): Boolean = id in searchBarWidgetCommitIds

    fun setSearchBarWidget(id: Int, provider: String, expectedId: Int? = null) {
        if (id != 0) searchBarWidgetCommitIds += id
        viewModelScope.launch {
            withContext(kotlinx.coroutines.NonCancellable) {
                val context = getApplication<Application>()
                val host = com.supernova.launcher.widget.SupernovaWidgetHost(
                    context, com.supernova.launcher.widget.SupernovaWidgetHost.HOST_ID
                )
                val saved = runLogged("save search bar widget") {
                    preferences.setSearchBarWidget(id, provider, expectedId)
                }
                val unused = saved.getOrElse { id }
                if (unused != 0 && (saved.isFailure || unused != id)) {
                    runLogged("release search bar widget") { host.deleteAppWidgetId(unused) }
                }
                if (saved.isFailure) {
                    android.widget.Toast.makeText(
                        context, R.string.widget_bind_failed, android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    // Rewrites one context's slice of the labelConfig document. The transform
    // sees the stored override (values kept while switched off); an all-null
    // or switched-off one inherits the desktop labels.
    fun setLabelFont(context: LabelContext, key: String) {
        if (context != LabelContext.DESKTOP) {
            updateLabelOverride(context) { it.copy(font = key) }
            return
        }
        val builtIn = LabelFont.entries.firstOrNull { it.name == key }
        val config = LabelConfig.decode(state.value.prefs.labelConfig)
        setAll(listOf(
            PrefWrite(Pref.labelFont, builtIn ?: LabelFont.CUSTOM),
            PrefWrite(Pref.labelConfig, config.copy(desktopFont = key.takeIf { builtIn == null }).encode())
        ))
    }

    fun updateLabelOverride(context: LabelContext, transform: (LabelOverride) -> LabelOverride) {
        val prefs = state.value.prefs
        val config = LabelConfig.decode(prefs.labelConfig)
        val updated = config.with(context, transform(config.stored(context)))
        viewModelScope.launch { preferences.set(Pref.labelConfig, updated.encode()) }
    }

    fun setFolderShowCount(value: Boolean) = persist { preferences.setFolderShowCount(value) }

    fun setThemeSchedule(startMinute: Int, endMinute: Int) = persist { preferences.setThemeSchedule(startMinute, endMinute) }

    fun setPopupActionIcons(value: Boolean) = persist { preferences.setPopupActionIcons(value) }

    fun clearIconCache() = persist { preferences.requestIconCacheClear() }

    // Labs' Export PNG: the drawn item, held across a recreate while the
    // file picker is open (LauncherActivity.exportPngLauncher).
    var pendingExportPng: android.graphics.Bitmap? = null

    // A widget part way through being added (LauncherActivity's
    // PendingWidget), held across a recreate while the system's bind or the
    // widget's own setup screen is up.
    var pendingWidgetAdd: Any? = null

    // Where a shortcut row dragged out of the add sheet was dropped, held
    // across a recreate while the app's shortcut screen is up
    // (ShortcutPlacer).
    var pendingShortcutCell: ShortcutPlacer.DropCell? = null

    fun feedCards(): List<com.supernova.launcher.feed.FeedCard> = state.value.model.feedCards

    fun upsertFeedCard(card: com.supernova.launcher.feed.FeedCard) = persist { repository.upsertFeedCard(card) }

    fun removeFeedCard(cardId: String) = persist { repository.removeFeedCard(cardId) }

    fun restoreFeedCard(card: com.supernova.launcher.feed.FeedCard, index: Int) =
        persist { repository.restoreFeedCard(card, index) }

    fun feedOrder(): List<String> = state.value.model.feedOrder

    fun setFeedOrder(keys: List<String>) = persist { repository.setFeedOrder(keys) }

    fun setCardWidget(cardId: String, appWidgetId: Int, provider: String) = persist { repository.setCardWidget(cardId, appWidgetId, provider) }

    // Undo-remove: puts the captured item (plus folder members) back.
    fun restoreItems(items: List<LauncherItem>) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            val slots = prefs.dockCount * prefs.dockPages.coerceAtLeast(1)
            repository.restoreItems(items, prefs.gridCols, prefs.gridRows, slots, prefs.dockCount)
        }
    }

    // Undo of an app's removal from a two-app folder, which dissolved it:
    // the app left behind gives way, and the folder comes back whole.
    fun restoreFolder(items: List<LauncherItem>) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            val dockSlots = prefs.dockCount * prefs.dockPages.coerceAtLeast(1)
            repository.replaceItems(items, prefs.gridCols, prefs.gridRows, dockSlots)
        }
    }

    // A home or dock folder moved into the drawer (FolderToDrawer). onMoved
    // hears it once it is saved; not when the folder holds no app a drawer
    // group can, and nothing moved.
    fun moveFolderToDrawer(folderId: String, target: DrawerTarget, onMoved: (FolderMove) -> Unit) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            repository.moveFolderToDrawer(folderId, target, prefs.gridCols, prefs.gridRows)?.let(onMoved)
        }
    }

    // The move's Undo: the groups go (and their places in a tab), and the
    // home screen comes back as it was.
    fun undoFolderMove(move: FolderMove) {
        val prefs = state.value.prefs
        viewModelScope.launch {
            val dockSlots = prefs.dockCount * prefs.dockPages.coerceAtLeast(1)
            repository.undoFolderMove(move, prefs.gridCols, prefs.gridRows, dockSlots)
        }
    }

    // Snapshot for search ranking and the frequent-apps strip.
    fun launchCounts(): Map<String, Int> = launchCounts

    suspend fun recentSearches(): List<String> = preferences.recentSearches()

    fun recordSearch(query: String) = persist { preferences.recordSearch(query) }

    suspend fun removeRecentSearch(query: String) = preferences.removeRecentSearch(query)

    fun persistDockPage(page: Int) = persist { preferences.setDockPageState(page) }

    suspend fun restoredDockPage(): Int = preferences.restoredDockPage()

    fun setGestureBinding(gesture: Gesture, binding: GestureBinding) {
        viewModelScope.launch {
            preferences.setGestureBinding(gesture.name, GestureDefaults.encode(gesture, binding))
        }
    }

    fun gestureBindings(): Map<Gesture, GestureBinding> =
        GestureDefaults.decode(state.value.prefs.gestureBindings)

    fun shortcutsFor(packageName: String, userSerial: Long): List<android.content.pm.ShortcutInfo> =
        catalog.shortcutsFor(packageName, userSerial)

    fun setIconShape(shape: IconShape) = persist { preferences.set(Pref.iconShape, shape) }

    fun setScrollEffect(effect: ScrollEffect) = persist { preferences.set(Pref.scrollEffect, effect) }

    fun setAppHidden(app: LaunchableApp, hidden: Boolean) = persist { preferences.setAppHidden(hiddenKey(app), hidden) }

    fun isAppHidden(app: LaunchableApp): Boolean = hiddenKey(app) in state.value.prefs.hiddenApps

    // Drawer visibility is per launchable activity, not per package: some apps
    // ship several entries and users hide them individually.
    fun hiddenKey(app: LaunchableApp): String = "${app.userSerial}/${app.packageName}/${app.className}"

    // Every list but the private space's own tab and search leaves its apps
    // out: they can't go home, into folders or onto gestures, which would
    // still show or open them once the space is locked.
    fun visibleApps(): List<LaunchableApp> {
        val current = state.value
        val hidden = current.prefs.hiddenApps
        // Launch counts only order the usage sorts: keyed on them always,
        // every app launch re-sorted the whole list at the next open.
        val sort = current.prefs.drawerSort
        val byUsage = sort == com.supernova.launcher.ui.DrawerSort.MOST_USED ||
            sort == com.supernova.launcher.ui.DrawerSort.RECENTLY_USED
        val inputs = listOf(
            current.apps, hidden, current.model.appOverrides, sort,
            launchCounts.takeIf { byUsage }, recentLaunches.takeIf { byUsage },
            java.util.Locale.getDefault()
        )
        visibleAppsMemo?.takeIf { it.matches(inputs) }?.let { return it.value.first }
        val apps = sortedApps(withOverrides(current.apps.filterNot { it.privateSpace || hiddenKey(it) in hidden }))
        visibleAppsMemo = Memo(inputs, apps to apps.map(::hiddenKey))
        return apps
    }

    // visibleApps() with each app's key beside it, by position.
    private fun visibleAppKeys(): Pair<List<LaunchableApp>, List<String>> {
        val apps = visibleApps()
        return visibleAppsMemo?.value?.takeIf { it.first === apps } ?: (apps to apps.map(::hiddenKey))
    }

    // A drawer tab switch asks for the visible apps once per folder and tab
    // (#278), and each answer sorted every app with a Collator: kept while
    // what it is made from is the same objects.
    private class Memo<T>(val inputs: List<Any?>, val value: T) {
        fun matches(now: List<Any?>): Boolean =
            inputs.size == now.size && inputs.indices.all { inputs[it] === now[it] }
    }

    @Volatile private var visibleAppsMemo: Memo<Pair<List<LaunchableApp>, List<String>>>? = null
    @Volatile private var drawerGroupsMemo: Memo<List<DrawerGroup>>? = null

    // Listed only while the space is unlocked (AppCatalog).
    fun privateApps(): List<LaunchableApp> {
        val hidden = state.value.prefs.hiddenApps
        return sortedApps(withOverrides(state.value.apps.filter { it.privateSpace && hiddenKey(it) !in hidden }))
    }

    // The apps search matches: the drawer's and the unlocked private
    // space's, plus the hidden ones when the user wants them found.
    fun searchableApps(): List<LaunchableApp> =
        (if (state.value.prefs.searchHiddenApps) appsForPicking() else visibleApps()) + privateApps()

    // Every app, hidden ones too, under the names the user gave them: what a
    // gesture or icon swipe can open.
    fun appsForPicking(): List<LaunchableApp> =
        sortedApps(withOverrides(state.value.apps.filterNot { it.privateSpace }))

    private fun withOverrides(apps: List<LaunchableApp>): List<LaunchableApp> {
        val overrides = state.value.model.appOverrides
        return apps.map { app ->
            val override = overrides[hiddenKey(app)] ?: return@map app
            app.copy(
                label = override.customLabel ?: app.label,
                hideLabel = override.hideLabel
            )
        }
    }

    // What a placed item shows: a shortcut's own edit, or an app copy's own
    // name and hidden label with its own icon or else the drawer's
    // (AppItemEdits).
    fun overrideFor(item: LauncherItem): AppOverride? {
        if (item.itemType == ItemType.SHORTCUT) return item.shortcutEdit
        return AppItemEdits.effective(item, state.value.model.appOverrides)
    }

    // An app copy's Edit: saved on the item, the drawer's icon left out
    // when it is unchanged so the copy keeps following it. Reset (null)
    // gives the copy back the app's own name and the drawer's icon.
    fun setItemAppEdit(item: LauncherItem, app: LaunchableApp, edit: AppOverride?) {
        val drawer = state.value.model.appOverrides[hiddenKey(app)]
        val stored = edit?.let { AppItemEdits.stored(it, drawer) }
        persist { repository.setItemAppEdit(item.id, rawLabelOf(app), stored) }
    }

    fun overrideFor(app: LaunchableApp): AppOverride =
        state.value.model.appOverrides[hiddenKey(app)] ?: AppOverride()

    // The catalog's label, ignoring any rename override.
    fun rawLabelOf(app: LaunchableApp): String =
        state.value.apps.firstOrNull {
            it.packageName == app.packageName && it.className == app.className &&
                it.userSerial == app.userSerial
        }?.label ?: app.label

    fun renameShortcut(itemId: String, label: String) = persist { repository.renameShortcut(itemId, label) }

    fun editShortcut(itemId: String, label: String, edit: AppOverride) =
        persist { repository.editShortcut(itemId, label, edit) }

    fun setAppOverride(app: LaunchableApp, transform: (AppOverride) -> AppOverride) {
        val key = hiddenKey(app)
        viewModelScope.launch {
            // The drawer entry's edit. Placed copies keep their own names
            // and hidden labels; those with no icon of their own draw its icon.
            val after = transform(state.value.model.appOverrides[key] ?: AppOverride())
            repository.setAppOverride(key) { after }
        }
    }

    fun setFolderIcon(folderId: String, pack: String?, drawableName: String?, base64: String? = null) = persist { repository.setFolderIcon(folderId, pack, drawableName, base64) }

    fun setFolderIconRaw(folderId: String, raw: Boolean) = persist { repository.setFolderIconRaw(folderId, raw) }

    fun customIcons(): CustomIcons.Count {
        val count = CustomIcons.count(state.value.model)
        return count.copy(folders = count.folders + drawerGroups().count { it.hasCustomIcon })
    }

    // Drawer folders and tabs go with the placed folders (FOLDERS).
    fun resetCustomIcons(kinds: Set<CustomIcons.Kind>) = persist {
        repository.resetCustomIcons(kinds)
        if (CustomIcons.Kind.FOLDERS !in kinds) return@persist
        preferences.updateDrawerGroups { groups ->
            groups.map {
                if (!it.hasCustomIcon) return@map it
                it.copy(iconPack = null, iconName = null, iconBase64 = null, iconRaw = false)
            }
        }
    }

    fun setFolderHideLabel(folderId: String, hide: Boolean) =
        persist { repository.setFolderHideLabel(folderId, hide) }

    // As a custom icon does, this makes a smart folder the user's.
    fun setGroupHideLabel(id: String, hide: Boolean) = editGroup(id) { it.copy(hideLabel = hide, smart = false) }

    fun hiddenLabels(): HiddenLabels.Count {
        val count = HiddenLabels.count(state.value.model, state.value.apps)
        return count.copy(folders = count.folders + drawerGroups().count { it.hideLabel })
    }

    // Drawer folders go with the placed ones.
    fun resetHiddenLabels() = persist {
        repository.resetHiddenLabels(state.value.apps)
        preferences.updateDrawerGroups { groups -> groups.map { it.copy(hideLabel = false) } }
    }

    // As a rename does, a custom icon makes a smart folder the user's, or the
    // next regeneration would drop it.
    fun setGroupIcon(id: String, icon: DrawerGroup) = persist {
        preferences.updateDrawerGroups { groups ->
            groups.map {
                if (it.id == id) {
                    it.copy(
                        smart = false, iconPack = icon.iconPack, iconName = icon.iconName,
                        iconBase64 = icon.iconBase64, iconRaw = icon.iconRaw
                    )
                } else {
                    it
                }
            }
        }
    }

    suspend fun packDrawableNames(packPackage: String): List<String> =
        withContext(Dispatchers.Default) { catalog.listPackDrawables(packPackage) }

    // By the label the drawer shows. The catalog comes A-Z by the apps' own
    // labels, which left a renamed app filed under its old name - and out
    // of the A-Z rail's reach.
    private fun sortedApps(apps: List<LaunchableApp>): List<LaunchableApp> =
        DrawerOrder.sorted(apps, state.value.prefs.drawerSort, usage())

    private fun usage(): AppUsage = AppUsage(launchCounts, recentLaunches, ::hiddenKey)

    // The apps opened most recently (search's row of them, and the drawer's
    // top row). Until there is any recency to go on, the most-launched stand
    // in.
    fun recentApps(limit: Int): List<LaunchableApp> = DrawerOrder.recentRow(visibleApps(), usage(), limit)

    // The empty search window's apps: a row of the recent ones, or with a
    // tab (the WINDOW card, #590) two rows of that tab's.
    fun suggestedApps(tab: SearchAppTab?, columns: Int): List<LaunchableApp> = if (tab == null) {
        recentApps(columns)
    } else {
        SearchAppTabs.apps(tab, visibleApps(), usage(), System.currentTimeMillis(), columns * SearchAppTabs.ROWS)
    }

    suspend fun searchAppTab(): SearchAppTab = SearchAppTabs.of(preferences.searchAppTab())

    fun setSearchAppTab(tab: SearchAppTab) = persist { preferences.setSearchAppTab(tab.name) }

    fun noteLaunch(app: LaunchableApp) = persist { preferences.recordLaunch(hiddenKey(app)) }

    fun personalApps(): List<LaunchableApp> = visibleApps().filterNot { it.work }

    fun workApps(): List<LaunchableApp> = visibleApps().filter { it.work }

    // A paused work profile counts too, so its tab stays to turn it back on.
    fun hasWorkApps(): Boolean =
        workPaused() || state.value.apps.any { it.work }

    fun drawerGroups(): List<DrawerGroup> {
        val stored = listOf(state.value.prefs.drawerGroups)
        drawerGroupsMemo?.takeIf { it.matches(stored) }?.let { return it.value }
        val groups = state.value.prefs.drawerGroups.mapNotNull(DrawerGroup::decode)
            .sortedWith(compareBy<DrawerGroup> { it.order }.then(LabelOrder.by { it.name }))
        drawerGroupsMemo = Memo(stored, groups)
        return groups
    }

    // TAB groups drive the tab bar; FOLDER groups render as drawer folders.
    fun drawerTabGroups(): List<DrawerGroup> =
        drawerGroups().filter { it.type == DrawerGroupType.TAB }

    fun drawerFolderGroups(): List<DrawerGroup> =
        drawerGroups().filter { it.type == DrawerGroupType.FOLDER }

    // Whether a group's apps leave the All/Personal list: the group's own
    // Keep apps in main app tab choice, else the old rule - a folder's apps
    // always left, a tab's only with the old global Isolate tabs switch on.
    fun leavesMainList(group: DrawerGroup): Boolean =
        group.keepInMain?.not() ?: when (group.type) {
            DrawerGroupType.FOLDER -> true
            DrawerGroupType.TAB -> state.value.prefs.drawerIsolateTabs
        }

    // Every key a TAB-type group takes out of the All/Personal list: its
    // apps', and its drawer folders' (TabFolders).
    // None while the tab bar is hidden: those tabs can't be opened (#327).
    fun isolatedTabKeys(): Set<String> {
        if (!drawerTabBarShown()) return emptySet()
        return drawerGroups()
            .filter { it.type == DrawerGroupType.TAB && leavesMainList(it) }
            .flatMapTo(mutableSetOf()) { it.members }
    }

    // The drawer folders a list shows: a tab's own, or for the main list
    // (null) every folder no tab took out of it.
    // A folder inside another folder (#229) shows there, not on the main list.
    fun drawerFoldersFor(tab: DrawerGroup?): List<DrawerGroup> {
        val folders = drawerFolderGroups()
        return if (tab == null) {
            TabFolders.onMainList(folders, isolatedTabKeys() + TabFolders.nestedKeys(folders, ::leavesMainList))
        } else {
            TabFolders.inTab(tab, folders)
        }
    }

    // The drawer folders a drawer folder holds that have something to show.
    fun drawerFolderFolders(group: DrawerGroup): List<DrawerGroup> {
        val folders = drawerFolderGroups()
        return TabFolders.heldBy(group, folders).filter { hasFolderContent(it, folders) }
    }

    // Whether a drawer folder shows: an app of its own, or a folder inside
    // it that has one.
    fun drawerFolderHasContent(group: DrawerGroup): Boolean = hasFolderContent(group, drawerFolderGroups())

    private fun hasFolderContent(group: DrawerGroup, folders: List<DrawerGroup>): Boolean =
        TabFolders.hasContent(group, folders) { drawerFolderApps(it).isNotEmpty() }

    // The card and preview share the manual order. For unranked members
    // keep the drawer's usual sort, mixing folders with apps only when
    // sorted by name without folders first.
    fun drawerFolderContents(
        group: DrawerGroup,
        apps: List<LaunchableApp>,
        nested: Boolean = true
    ): List<GroupPick> {
        val folders = if (nested) drawerFolderFolders(group).map(GroupPick::Folder) else emptyList()
        val items = apps.map(GroupPick::App)
        if (folders.isEmpty()) return DrawerGroupOrder.orderedMembers(group, items, ::memberKey)
        val prefs = state.value.prefs
        val byName = prefs.drawerSort == DrawerSort.ALPHA || prefs.drawerSort == DrawerSort.ALPHA_REVERSE
        val defaults = if (byName && !prefs.drawerFoldersFirst) {
            val descending = prefs.drawerSort == DrawerSort.ALPHA_REVERSE
            LabelOrder.sorted(folders + items, descending) { it.label }
        } else {
            LabelOrder.sorted(folders) { it.label } + items
        }
        return DrawerGroupOrder.orderedMembers(group, defaults, ::memberKey)
    }

    fun reorderDrawerFolder(id: String, keys: List<String>) {
        editGroup(id) { DrawerGroupOrder.reorderMembers(it, keys) }
    }

    // Like any edit, it makes a smart folder the user's: regenerating the
    // smart ones would otherwise put the folder back without the choice.
    fun setGroupKeepInMain(group: DrawerGroup, keep: Boolean) {
        editGroup(group.id) { it.copy(keepInMain = keep, smart = false) }
    }

    fun setGroupType(group: DrawerGroup, type: DrawerGroupType) {
        // A user retype of a smart group takes ownership of it, so the smart
        // toggle can no longer silently delete their customization. A group
        // that never chose whether its apps stay in the main list keeps what
        // it did before, which its old type decided.
        editGroup(group.id) { retyped(it, type) }
    }

    private fun retyped(group: DrawerGroup, type: DrawerGroupType): DrawerGroup =
        group.copy(
            type = type, smart = false, keepInMain = group.keepInMain ?: !leavesMainList(group),
            // A tab always shows its name.
            hideLabel = group.hideLabel && type == DrawerGroupType.FOLDER
        )

    // One group changed against what is stored, not against the caller's
    // copy of it; see LauncherPreferences.updateDrawerGroups.
    private fun editGroup(id: String, change: (DrawerGroup) -> DrawerGroup) {
        viewModelScope.launch {
            preferences.updateDrawerGroups { groups -> groups.map { if (it.id == id) change(it) else it } }
        }
    }

    // Storage separates a group's fields with '|'; a name holding one would
    // lose the group's apps.
    private fun groupName(raw: String): String = raw.trim().replace('|', '/')

    // The name the group goes by afterwards (unchanged for an empty or same
    // name). Another group may have it too: groups are found by id.
    // keepInMain, when given, is the group's Keep apps in main app tab
    // choice, saved with the name (a tab's Edit dialog).
    fun renameGroup(group: DrawerGroup, newName: String, keepInMain: Boolean? = null): String {
        val name = groupName(newName).ifEmpty { group.name }
        val keptNow = !leavesMainList(group)
        val keep = keepInMain?.takeIf { it != keptNow }
        if (name != group.name || keep != null) {
            viewModelScope.launch {
                // One edit, so the group is never briefly missing (the
                // drawer's tabs would rebuild without it).
                preferences.updateDrawerGroups { groups -> DrawerGroupEdit.apply(groups, group.id, name, keep) }
            }
        }
        return name
    }

    // Swaps the group with the next one of its own type in that direction,
    // then reassigns sequential orders: tabs and folders are separate lists
    // (the tab bar, the drawer's folders, the Drawer groups page), and a move
    // across one of the other type changed nothing anyone could see.
    fun moveGroup(id: String, delta: Int) {
        viewModelScope.launch {
            preferences.updateDrawerGroups { stored ->
                val groups = stored.sortedWith(compareBy<DrawerGroup> { it.order }.then(LabelOrder.by { it.name }))
                    .toMutableList()
                val index = groups.indexOfFirst { it.id == id }
                val target = if (index < 0) null else generateSequence(index + delta) { it + delta }
                    .takeWhile { it in groups.indices }
                    .firstOrNull { groups[it].type == groups[index].type }
                if (target == null) return@updateDrawerGroups stored
                groups[index] = groups[target].also { groups[target] = groups[index] }
                groups.mapIndexed { position, group -> group.copy(order = position) }
            }
        }
    }

    // A drag on the Drawer groups page: one type's groups (their ids) in a
    // new order.
    fun setGroupOrder(type: DrawerGroupType, ids: List<String>) {
        viewModelScope.launch {
            preferences.updateDrawerGroups { DrawerGroupOrder.reordered(it, type, ids) }
        }
    }

    // A drag on the Drawer groups page that may carry a group from one card
    // to the other (#267): both kinds' order, any group in the other list
    // retyped as the group page's Show as does. A tab turned folder is no
    // tab to open the drawer on.
    fun arrangeGroups(tabs: List<String>, folders: List<String>) {
        viewModelScope.launch {
            preferences.updateDrawerGroups { DrawerGroupOrder.arranged(it, tabs, folders, ::retyped) }
        }
        if (state.value.prefs.drawerDefaultTab in folders) set(Pref.drawerDefaultTab, "")
    }

    // Undo of a delete on the Drawer groups page: the group back out of
    // before, the list as it stood when it was deleted.
    fun restoreGroup(before: List<DrawerGroup>, id: String) {
        viewModelScope.launch {
            preferences.updateDrawerGroups { DrawerGroupOrder.restored(it, before, id) }
        }
    }

    fun appsInGroup(group: DrawerGroup?): List<LaunchableApp> {
        if (group == null) return visibleApps()
        val (visible, keys) = visibleAppKeys()
        return visible.filterIndexed { index, _ -> keys[index] in group.members }
    }

    // A group's Select apps rows: [apps], and first the drawer folders it
    // can hold - each one with something to show, and any it already holds,
    // so an emptied one can still be let go. A folder can hold folders too
    // (#229), but never itself or one it sits inside.
    fun groupPicks(group: DrawerGroup, apps: List<LaunchableApp>): List<GroupPick> {
        val all = drawerFolderGroups()
        val folders = all.filter { folder ->
            val fits = group.type == DrawerGroupType.TAB || TabFolders.canHold(group, folder, all)
            fits && (hasFolderContent(folder, all) || isPicked(GroupPick.Folder(folder), group))
        }
        return folders.map(GroupPick::Folder) + apps.map(GroupPick::App)
    }

    fun isPicked(pick: GroupPick, group: DrawerGroup): Boolean = memberKey(pick) in group.members

    fun memberKey(pick: GroupPick): String = when (pick) {
        is GroupPick.App -> hiddenKey(pick.app)
        is GroupPick.Folder -> TabFolders.keyOf(pick.group.id)
    }

    // With the tab bar hidden there is no Work tab to hold the work apps:
    // they stay on the drawer's one list (#327).
    fun workTabActive(): Boolean =
        state.value.prefs.drawerWorkTab && hasWorkApps() && drawerTabBarShown()

    // Hidden, the bar leaves the drawer one list of every app: no tab, the
    // Work tab included, can take apps out of it where nobody can reach them.
    fun drawerTabBarShown(): Boolean = state.value.prefs.drawerTabBar != DrawerTabBar.NONE

    // A drawer folder's apps as the All list shows them: with the Work tab
    // on, a work app stays in that tab, out of the personal folders.
    fun drawerFolderApps(group: DrawerGroup): List<LaunchableApp> {
        val apps = appsInGroup(group)
        return if (workTabActive()) apps.filterNot { it.work } else apps
    }

    // A checklist's Save: every changed tick in one write. Picking a smart
    // folder's apps makes it the user's, as a retype does.
    fun setGroupMembership(groupId: String, changes: Map<GroupPick, Boolean>) {
        val add = changes.filterValues { it }.keys.map(::memberKey).toSet()
        val remove = changes.filterValues { !it }.keys.map(::memberKey).toSet()
        editGroup(groupId) { it.copy(members = it.members - remove + add, smart = false) }
    }

    // The new group ('|' can't be in its name), or null, and nothing
    // created, when the name is empty. Another group may have the name.
    fun createGroup(
        name: String,
        type: DrawerGroupType = DrawerGroupType.TAB,
        keepInMain: Boolean = false,
        initialApp: LaunchableApp? = null
    ): DrawerGroup? {
        val clean = groupName(name)
        if (clean.isEmpty()) return null
        val members = initialApp?.let { setOf(hiddenKey(it)) }.orEmpty()
        val group = DrawerGroup(clean, members, type = type, keepInMain = keepInMain, id = DrawerGroup.newId())
        viewModelScope.launch { preferences.saveDrawerGroup(group) }
        return group
    }

    fun removeGroup(group: DrawerGroup) {
        val id = group.id
        viewModelScope.launch {
            // One edit: the group goes, and so does its place in any tab.
            preferences.updateDrawerGroups { groups -> TabFolders.forgotten(groups.filterNot { it.id == id }, id) }
            // A smart folder the user deleted stays deleted as apps install
            // (smart folders are generated, and dismissed, by category).
            if (group.smart) preferences.dismissSmartGroup(LauncherPreferences.smartKey(group))
        }
    }

    // Smart Folders: FOLDER groups generated from on-device categories. The
    // toggle owns the whole lifecycle - on generates, off removes only groups
    // carrying the smart marker. Turning them on again brings back the ones
    // the user deleted, too.
    fun setSmartFolders(value: Boolean) {
        viewModelScope.launch {
            preferences.set(Pref.smartFolders, value)
            if (value) {
                preferences.clearDismissedSmartGroups()
                regenerateSmartFolders()
            } else {
                preferences.removeSmartGroups()
            }
        }
    }

    // freshInstall: the one pass a new install makes as the wizard opens (see
    // seedDefaultLayout). It creates only the folders that start small; the
    // bigger categories are dismissed, as if the user had deleted them, so
    // no later pass brings them back. After that the folders are the user's:
    // they grow as apps install, and turning Smart Folders on again brings
    // the big ones back too.
    private suspend fun regenerateSmartFolders(freshInstall: Boolean = false) {
        val generated = withContext(Dispatchers.Default) {
            val hidden = state.value.prefs.hiddenApps
            // Fresh enumeration: the install hook fires before appsFlow updates.
            val apps = catalog.listLaunchableApps().filterNot { it.privateSpace || hiddenKey(it) in hidden }
                // With the Work tab on, work apps live there and stay out of
                // the folders on the personal list.
                .filter { !state.value.prefs.drawerWorkTab || !it.work }
            // Apps the user already placed in a folder group stay theirs.
            val claimed = drawerGroups()
                .filter { it.type == DrawerGroupType.FOLDER && !it.smart }
                .flatMap { it.members }
                .toSet()
            val byCategory = linkedMapOf<com.supernova.launcher.data.SmartCategory, MutableSet<String>>()
            apps.forEach { app ->
                val key = hiddenKey(app)
                if (key in claimed) return@forEach
                val category = com.supernova.launcher.data.AppCategories.categoryOf(
                    app.packageName, catalog.appCategory(app.packageName)
                ) ?: return@forEach
                byCategory.getOrPut(category) { mutableSetOf() }.add(key)
            }
            byCategory.filterValues { it.size >= SMART_FOLDER_MIN_APPS }.map { (category, members) ->
                DrawerGroup(
                    name = smartFolderName(category),
                    members = members,
                    type = DrawerGroupType.FOLDER,
                    smart = true,
                    id = category.key
                )
            }
        }
        val (kept, tooBig) = generated.partition {
            !freshInstall || it.members.size <= SMART_FOLDER_FRESH_INSTALL_MAX_APPS
        }
        // The store drops the dismissed ones itself, in the same edit.
        preferences.replaceSmartGroups(kept, dismiss = tooBig.mapTo(mutableSetOf()) { it.id })
    }

    private fun smartFolderName(category: com.supernova.launcher.data.SmartCategory): String =
        getApplication<Application>().getString(com.supernova.launcher.ui.settings.EnumLabels.of(category))

    // After a language change, here or while the launcher wasn't running.
    private suspend fun translateSmartFolders() {
        val names = com.supernova.launcher.data.SmartCategory.entries.associate { it.key to smartFolderName(it) }
        preferences.updateDrawerGroups { LauncherPreferences.withSmartNames(it, names) }
    }

    suspend fun availableIconPacks(): List<IconPack> =
        withContext(Dispatchers.Default) { catalog.availableIconPacks() }

    fun setSwipeAction(itemId: String, component: String?, label: String?, down: Boolean = false) = persist { repository.setSwipeAction(itemId, component, label, down) }

    fun addPage() = persist { repository.addPage() }

    fun addPageFirst() = persist { repository.addPageFirst() }

    fun removePage(page: Int, onRemoved: (() -> Unit)? = null) =
        viewModelScope.launch { if (repository.removePage(page)) onRemoved?.invoke() }

    // A page with its content (#215); onRemoved hears what went, for Undo.
    fun removePageWithItems(page: Int, onRemoved: (com.supernova.launcher.data.RemovedPage) -> Unit) =
        viewModelScope.launch { repository.removePageWithItems(page)?.let(onRemoved) }

    fun restorePage(removed: com.supernova.launcher.data.RemovedPage) =
        persist { repository.restorePage(removed) }

    // onRemoved hears the pages that went (old numbers), when any did.
    fun removeEmptyPages(keep: Set<Int>, onRemoved: (List<Int>) -> Unit) {
        viewModelScope.launch {
            val removed = repository.removeEmptyPages(keep)
            if (removed.isNotEmpty()) onRemoved(removed)
        }
    }

    fun movePage(from: Int, to: Int) = persist { repository.movePage(from, to) }

    fun setDefaultPage(page: Int) = persist { repository.setDefaultPage(page) }

    suspend fun homePromptShown(): Boolean = preferences.homePromptShown()

    suspend fun markHomePromptShown() = preferences.markHomePromptShown()

    // Onboarding gate (device-local, like homePromptShown).
    suspend fun onboardingDone(): Boolean = preferences.onboardingDone()

    suspend fun markOnboardingDone() = preferences.markOnboardingDone()

    suspend fun markOnboardingComplete() = preferences.markOnboardingComplete()

    // Grandfathering check for the onboarding gate: any persisted layout item
    // marks this install as pre-onboarding. Reads the store directly because
    // the state snapshot may not have loaded yet at activity onCreate.
    suspend fun hasModelItems(): Boolean = repository.modelFlow.first().items.isNotEmpty()

    // The wizard plants the fresh-install layout as it opens; items it
    // planted don't make an install older than onboarding.
    suspend fun defaultLayoutSeeded(): Boolean = preferences.defaultLayoutSeeded()

    // The home screen a fresh install starts with (see
    // DefaultLayoutBuilder): on a phone, the device's phone, messages, maps,
    // browser and camera apps in the dock with the search bar under them,
    // and a few apps and Super Settings on the first page; on a tablet,
    // the default tablet dock. The first-run wizard plants it as it opens. Planted once per install, and only over a layout that
    // is still empty: an import brought its own arrangement. The drawer's
    // first smart folders come with it, the small ones only. True when this
    // call planted it.
    suspend fun seedDefaultLayout(): Boolean {
        if (!preferences.claimDefaultLayoutSeed() || repository.modelFlow.first().items.isNotEmpty()) return false
        val prefs = preferences.snapshot()
        val items = withContext(Dispatchers.Default) {
            DefaultLayoutBuilder.buildItems(getApplication(), catalog, prefs.gridCols, prefs.gridRows, prefs.dockCount)
        }
        repository.seedDefaultLayout(items)
        placeDefaultSearchBar()
        if (prefs.smartFolders) regenerateSmartFolders(freshInstall = true)
        return true
    }

    // The default home-screen bar: the pill under the dock
    // icons, in the fresh style (DesktopSearchBarConfig.FRESH). Never touches a
    // bar the user has already placed. Reads the store rather than the state
    // snapshot, which may not have loaded yet on the wizard's first frame.
    suspend fun placeDefaultSearchBar() {
        val config = SearchBarConfig.decode(preferences.snapshot().searchBarConfig)
        if (SearchBarPlacement.fromName(config.desktop.placement) != SearchBarPlacement.NONE) return
        preferences.set(Pref.searchBarConfig, config.copy(desktop = DesktopSearchBarConfig.FRESH).encode())
    }

    // Back to what a fresh install on this screen starts with: its grid and
    // the default search bar, over an empty home screen.
    suspend fun resetToDefaults() = withContext(Dispatchers.IO) {
        repository.resetToDefaults(
            DeviceProfile.forDevice(getApplication()).applyTo(LauncherPrefs()).copy(
                searchBarConfig = SearchBarConfig(desktop = DesktopSearchBarConfig.FRESH).encode()
            )
        )
    }

    suspend fun exportBackup(): String = repository.exportBackup()

    fun autoBackups(): List<java.io.File> = repository.autoBackups()

    // One snapshot per session, taken once the real layout has loaded. A
    // failed write gets one more try, on a later change, not one on every
    // change after it: each failure is a crash-log entry.
    fun writeAutoBackupOnce() {
        if (autoBackupWritten || autoBackupTries >= AUTO_BACKUP_TRIES) return
        autoBackupWritten = true
        autoBackupTries++
        viewModelScope.launch {
            autoBackupWritten = repository.writeAutoBackup()
        }
    }

    // Once per session, with the real layout loaded: the home screen's app
    // shortcuts pinned again where a pin went missing - a layout restored
    // before this launcher held the home role couldn't pin them then.
    fun repinShortcutsOnce() {
        if (shortcutsRepinned) return
        shortcutsRepinned = true
        val items = state.value.model.items
        viewModelScope.launch(Dispatchers.IO) {
            com.supernova.launcher.data.ShortcutPins.repin(getApplication(), items)
        }
    }

    // The prefs for the snapshot come from the store: onboarding can import
    // before this view model's state has loaded them.
    // Off the main thread: the decode, an install check per item and the
    // snapshot write are no work for it.
    // A backup file the user picked: Super Launcher's own, or another launcher's,
    // whose home screen is brought over.
    // Read first, import after: the user confirms in between, told whether the
    // file replaces settings too or only the home screen.
    internal suspend fun readBackupFile(uri: android.net.Uri): PickedBackup = withContext(Dispatchers.IO) {
        BackupFiles.read(getApplication(), uri)
    }

    internal suspend fun importPicked(picked: PickedBackup, preview: Boolean = false): LauncherRepository.ImportResult =
        withContext(Dispatchers.IO) { importPickedNow(picked, preview) }

    private suspend fun importPickedNow(picked: PickedBackup, preview: Boolean): LauncherRepository.ImportResult =
        when (picked) {
            is PickedBackup.Own -> repository.importBackup(
                picked.json, ::isInstalled, widgetBoundCheck(), preview = preview
            )
            is PickedBackup.Other -> importOther(picked.layout, preview)
        }

    private suspend fun importOther(
        layout: com.supernova.launcher.data.imports.ForeignLayout,
        preview: Boolean
    ): LauncherRepository.ImportResult {
        val app = getApplication<Application>()
        val icons = app.appGraph.iconPacks
        val packs = icons.availablePacks().map { it.packageName }.toSet()
        val resolved = com.supernova.launcher.data.imports.PhonePalette.applied(app, layout)
        val phone = LayoutConverter.Phone(
            activityFor = catalog::launchActivity,
            appName = appNames(),
            encodeIcon = { GalleryIconCodec.encodeBackup(it) },
            encodeAdaptiveIcon = GalleryIconCodec::encodeBackup,
            hasPackDrawable = { pkg, name -> pkg in packs && icons.drawable(pkg, name) != null },
            widgetName = ::widgetName,
            widgetPadding = ::defaultWidgetPadding,
            actionLabel = { app.getString(com.supernova.launcher.ui.settings.EnumLabels.of(it)) },
            installed = ::isInstalled,
            groupNames = importGroupNames()
        )
        return repository.importLayout(
            resolved.copy(iconLook = resolved.iconLook?.withPacks { it in packs }),
            preferences.snapshot(), phone, widgetBoundCheck(), preview = preview
        )
    }

    // Installed apps' names, for imported icons that come with none (#610):
    // the loaded list, or the phone's when onboarding imports before it is.
    private fun appNames(): (String, String, Long) -> String? {
        val names by lazy {
            state.value.apps.ifEmpty { catalog.listLaunchableApps() }
                .associate { "${it.userSerial}/${it.packageName}/${it.className}" to it.label }
        }
        return { packageName, className, userSerial -> names["$userSerial/$packageName/$className"] }
    }

    private fun importGroupNames(): com.supernova.launcher.data.imports.GroupNames {
        val app = getApplication<Application>()
        return com.supernova.launcher.data.imports.GroupNames(
            folder = app.getString(R.string.folder),
            tab = app.getString(R.string.group_type_tab),
            categories = mapOf(
                "phone" to app.getString(R.string.import_tab_contacts),
                "internet" to app.getString(R.string.import_tab_internet),
                "games" to app.getString(R.string.category_games),
                "media" to app.getString(R.string.import_tab_media),
                "utility" to app.getString(R.string.import_tab_utilities),
                "settings" to app.getString(R.string.settings)
            )
        )
    }

    private fun isInstalled(packageName: String, userSerial: Long): Boolean =
        catalog.isInstalled(packageName, userSerial)

    // The name of an installed widget, by its provider's "package/class".
    private fun widgetName(provider: String, userSerial: Long): String? {
        val component = android.content.ComponentName.unflattenFromString(provider)
        val app = getApplication<Application>()
        return catalog.userForSerial(userSerial)
            ?.let { android.appwidget.AppWidgetManager.getInstance(app).getInstalledProvidersForProfile(it) }
            ?.firstOrNull { it.provider == component }
            ?.loadLabel(app.packageManager)
    }

    // The backup stores a toggle for Android's default widget padding.
    // Super Launcher's host removes that padding and uses a single inset in dp.
    private fun defaultWidgetPadding(provider: String): Int? {
        val component = android.content.ComponentName.unflattenFromString(provider) ?: return null
        val app = getApplication<Application>()
        val padding = AppWidgetHostView.getDefaultPaddingForWidget(app, component, null)
        return (padding.left / app.resources.displayMetrics.density).roundToInt()
    }

    // Whether a widget id is still bound here, to that provider.
    private fun widgetBoundCheck(): (Int, String?) -> Boolean {
        val manager = android.appwidget.AppWidgetManager.getInstance(getApplication())
        val hostIds = com.supernova.launcher.widget.SupernovaWidgetHost(
            getApplication(), com.supernova.launcher.widget.SupernovaWidgetHost.HOST_ID
        ).appWidgetIds.toSet()
        return { id, provider ->
            id in hostIds && provider != null &&
                manager.getAppWidgetInfo(id)?.provider?.flattenToString() == provider
        }
    }

    data class FreeSpot(val page: Int, val cellX: Int, val cellY: Int)

    // Where a tapped "Add to Home" puts something: the page given when it has
    // room, else the next page with room (then the ones before it), else a
    // new page after the last, which the pager shows once the item is on it.
    // Null only when no page has room and no more pages can be added.
    fun freeSpotFrom(page: Int, spanX: Int = 1, spanY: Int = 1): FreeSpot? {
        val current = state.value
        val model = current.model
        val shown = maxOf(
            1,
            model.pageCount,
            (model.items.filter { it.container == ContainerType.WORKSPACE }.maxOfOrNull { it.page } ?: -1) + 1
        )
        val start = page.coerceIn(0, shown - 1)
        for (p in (start until shown) + (0 until start)) {
            firstFreeWorkspaceCell(p, spanX, spanY)?.let { return FreeSpot(p, it.first, it.second) }
        }
        val fits = spanX <= current.prefs.gridCols && spanY <= current.prefs.gridRows
        return if (fits && shown < LauncherRepository.MAX_PAGES) FreeSpot(shown, 0, 0) else null
    }

    // Null when the page has no free area of the requested size.
    fun firstFreeWorkspaceCell(page: Int, spanX: Int = 1, spanY: Int = 1): Pair<Int, Int>? {
        val current = state.value
        return WorkspaceGeometry.findFreeCell(
            model = current.model,
            page = page,
            spanX = spanX,
            spanY = spanY,
            cols = current.prefs.gridCols,
            rows = current.prefs.gridRows
        )
    }

    private companion object {
        // The session's automatic backup: the first write and one retry.
        const val AUTO_BACKUP_TRIES = 2
        // The icon size settings' top.
        const val MAX_ICON_RESOLUTION = 2f
        // A large icon fills its 2x2 block (largeIconBoxPx), about two and a
        // half to three times the desktop size: rendered at 2.5, it stays
        // sharp without every icon in the cache growing past that.
        const val LARGE_ICON_RESOLUTION = 2.5f
        // How long a package-callback rescan waits for its burst to settle.
        const val REFRESH_COALESCE_MS = 300L
        // How long the first frame may wait for the startup warm before the
        // workspace is allowed to draw regardless.
        const val STARTUP_VALVE_MS = 1500L
        // ...and how much longer it then waits for the icon configuration
        // itself, before drawing with whatever the catalog has.
        const val STARTUP_VALVE_GIVE_UP_MS = 3500L
        // Categories with fewer apps than this don't earn a smart folder.
        const val SMART_FOLDER_MIN_APPS = 3
        // ...and on a fresh install, nor do ones with more than this.
        const val SMART_FOLDER_FRESH_INSTALL_MAX_APPS = 4
    }
}
