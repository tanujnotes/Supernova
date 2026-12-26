package com.supernova.launcher.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.supernova.launcher.search.WebProvider
import com.supernova.launcher.ui.AnimationSpeed
import com.supernova.launcher.ui.DrawerSort
import com.supernova.launcher.ui.DrawerTabBar
import com.supernova.launcher.ui.FolderMode
import com.supernova.launcher.ui.FolderScroll
import com.supernova.launcher.ui.LabelFont
import com.supernova.launcher.ui.LaunchAnimation
import com.supernova.launcher.ui.PopupMenuStyle
import com.supernova.launcher.ui.ScrollEffect
import com.supernova.launcher.ui.NavBarButtons
import com.supernova.launcher.ui.StatusBarIcons
import com.supernova.launcher.ui.theme.PaletteSourceMode
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.reflect.full.primaryConstructor

// Guards the bug class where a preference exists but silently falls out of
// backup/restore: the payload must round-trip every field, and writeAll must
// persist one key per LauncherPrefs property.
class BackupRoundTripTest {
    @Test
    fun automaticBackupDatesReadBothFileNames() {
        val time = 1700000000000L
        for (name in listOf("layout-$time.json", "layout-$time-abc-123.json")) {
            assertEquals(time, autoBackupTime(name))
        }
        org.junit.Assert.assertNull(autoBackupTime("layout-invalid.json"))
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // Every field deliberately non-default so a dropped field can't hide
    // behind a default value.
    private fun nonDefaultPrefs() = LauncherPrefs(
        gridRows = 7,
        gridCols = 6,
        dockCount = 4,
        iconScale = 1.25f,
        showLabels = false,
        wallpaperScroll = false,
        wallpaperScrollMode = "REVERSE",
        iconPack = "com.example.iconpack",
        scrollEffect = ScrollEffect.CUBE,
        iconShape = IconShape.HEXAGON,
        iconShapeCustom = """{"radii":[10,20,30,40],"cuts":["ROUND","CUT","SQUIRCLE","ROUND"]}""",
        subgrid = true,
        badges = true,
        badgeCounts = true,
        badgeStyle = "DYNAMIC",
        badgeApps = setOf("0/com.a/com.a.Main"),
        iconShadow = true,
        iconGlass = IconGlass.SMOKED,
        iconSwipeIndicator = false,
        themedIcons = true,
        themedIconsAutogen = false,
        lockMethod = LockMethod.DEVICE_ADMIN,
        hiddenApps = setOf("0/com.a/com.a.Main"),
        gestureBindings = setOf("SWIPE_UP:OPEN_SETTINGS", "DOUBLE_TAP:LOCK_SCREEN"),
        drawerGroups = setOf("Games|0/com.a/com.a.Main"),
        drawerRows = 4,
        drawerAutoKeyboard = true,
        drawerTabBar = DrawerTabBar.BOTTOM,
        drawerFrequentRow = true,
        drawerSort = DrawerSort.RECENTLY_USED,
        drawerSortButtons = true,
        drawerRememberPosition = true,
        drawerAutoClose = false,
        drawerFoldersFirst = false,
        smartFolders = true,
        smartFoldersDismissed = setOf("Games"),
        folderMode = FolderMode.IMMERSIVE,
        folderScroll = FolderScroll.HORIZONTAL,
        folderIconShape = "CIRCLE",
        folderIconOutline = true,
        folderMatchWindowColor = true,
        folderBadges = true,
        paletteSource = PaletteSourceMode.WALLPAPER,
        paletteSeed = "#336699",
        styleConfig = """{"surfaces":{"DRAWER":{"alpha":0.8}}}""",
        widgetCornerRadius = 8,
        pageIndicatorColor = "#FF1E88E5",
        showScrims = true,
        wallpaperZoom = false,
        autoAddApps = false,
        labelFont = LabelFont.SERIF,
        labelConfig = """{"dock":{"size":10},"folder":{"shadow":true}}""",
        labelSingleLine = false,
        labelEvenRows = true,
        dockInfiniteScroll = true,
        dockMatchDesktop = true,
        dockOverlay = true,
        dockAutoClose = true,
        dockRememberPosition = true,
        dockPaddingH = 8,
        dockPaddingV = 4,
        drawerPaddingH = 16,
        drawerPaddingV = 10,
        searchWebProvider = WebProvider.DUCKDUCKGO,
        searchContacts = true,
        searchShortcuts = false,
        searchFolders = false,
        searchWindowMode = SearchWindowMode.WINDOW,
        searchAppsOneRow = true,
        searchContactCards = true,
        searchCards = false,
        searchCalculator = false,
        searchHiddenApps = true,
        searchHistory = false,
        searchRecentApps = false,
        searchPrivateKeyboard = true,
        searchWindowHint = false,
        homeSearch = true,
        homeButtonAction = "EXPAND_NOTIFICATIONS",
        searchBarConfig = """{"desktop":{"placement":"DOCK_ABOVE","chips":["VOICE","DATE"]}}""",
        popupShortcuts = false,
        popupNotifications = false,
        popupCardBg = true,
        popupGroupShortcuts = true,
        popupStyle = PopupMenuStyle.PILLS,
        popupItemsHome = "PLAY_STORE,CLOSE_APP",
        popupItemsDrawer = "NONE",
        dropTargets = true,
        undoRemove = false,
        disableAnimations = true,
        animationSpeed = AnimationSpeed.FAST,
        launchAnimation = LaunchAnimation.SLIDE_UP,
        hideStatusBar = true,
        darkStatusIcons = StatusBarIcons.LIGHT,
        navBarButtons = NavBarButtons.DARK,
        transparentNav = false,
        homeRotation = true,
        homeOrientation = "LANDSCAPE",
        themeScheduleStart = 1200,
        themeScheduleEnd = 360,
        overlapWhenPlacing = true,
        reshapeLegacy = "ON",
        drawerPullToSearch = true,
        drawerSwipeIndicator = true,
        drawerSwipeHaptic = false,
        drawerScrubberColor = "#FF00FF00",
        drawerActionButtons = "DATE,SETTINGS",
        feedBarButtons = "VOICE",
        drawerIsolateTabs = true,
        folderPrioritizeFirst = true,
        folderIconScale = 1.3f,
        folderMatchDesktop = true,
        folderShowName = false,
        drawerMatchDesktop = true,
        dockBgBehindNav = true,
        feedEnabled = true,
        feedEdgeSwipe = false,
        feedShowSearch = false,
        feedShowFrequent = false,
        feedShowShortcuts = true,
        feedShowMedia = false,
        feedShowCalendar = true,
        feedShowContacts = true,
        feedShortcutRows = 3,
        labsEnabled = true,
        labsShowComponent = true,
        labsExportPng = true,
        labsBigGrid = true
    )

    // A pinned app shortcut with its own Edit: hidden label and a picked
    // icon ride along with its own picture.
    private val editedShortcut = LauncherItem(
        id = "pinned",
        itemType = ItemType.SHORTCUT,
        container = ContainerType.FOLDER,
        folderId = "folder",
        label = "Call Mum",
        packageName = "com.d",
        className = "com.d.Main",
        shortcutId = "contact-7",
        iconBase64 = "BBBB",
        shortcutEdit = AppOverride(
            hideLabel = true, iconShape = "CIRCLE", iconPackPackage = "com.pack", iconDrawableName = "phone",
            iconVariant = "THEMED"
        )
    )

    private fun sampleModel() = LauncherModel(
        version = CURRENT_MODEL_VERSION,
        items = listOf(
            LauncherItem(
                id = "app",
                itemType = ItemType.APP,
                page = 1,
                cellX = 2,
                cellY = 3,
                label = "App",
                packageName = "com.a",
                className = "com.a.Main",
                userSerial = 10L,
                swipeAction = "com.b/com.b.Main",
                swipeLabel = "B",
                swipeActionDown = "com.c/com.c.Main",
                swipeLabelDown = "C"
            ),
            LauncherItem(
                id = "folder",
                itemType = ItemType.FOLDER,
                page = 1,
                cellX = 0,
                cellY = 0,
                label = "Games",
                swipeToOpen = true
            ),
            LauncherItem(
                id = "widget",
                itemType = ItemType.WIDGET,
                spanX = 2,
                spanY = 2,
                appWidgetId = 42,
                widgetProvider = "com.w/com.w.Provider",
                widgetPadding = 12
            ),
            // A launcher-action item and an activity item exercise the new
            // intentUri/iconBase64 fields through the backup round-trip.
            LauncherItem(
                id = "action",
                itemType = ItemType.SHORTCUT,
                page = 0,
                cellX = 0,
                cellY = 0,
                label = "Open drawer",
                intentUri = "supernova://action/OPEN_DRAWER"
            ),
            LauncherItem(
                id = "activity",
                itemType = ItemType.SHORTCUT,
                page = 0,
                cellX = 1,
                cellY = 0,
                label = "Some activity",
                intentUri = "intent:#Intent;component=com.x/.Act;end",
                iconBase64 = "AAAA"
            )
        ) + editedShortcut,
        pageCount = 3,
        defaultPage = 1
    )

    @Test
    fun backupPayloadRoundTripsEveryField() {
        val payload = BackupPayload(
            exportedAtEpochMs = 1_722_000_000_000,
            model = sampleModel(),
            prefs = nonDefaultPrefs()
        )
        val decoded = json.decodeFromString<BackupPayload>(json.encodeToString(BackupPayload.serializer(), payload))
        assertEquals(payload, decoded)
    }

    // A backup written before this session's fields existed must still decode:
    // omitted prefs fall back to their defaults and omitted item fields to null,
    // so an older export imports without loss or crash.
    @Test
    fun backupOmittingNewFieldsDecodesToDefaults() {
        val raw = """
            {"version":1,"exportedAtEpochMs":1,
             "model":{"version":5,"items":[
               {"id":"a","itemType":"APP","label":"A","packageName":"p","className":"c"}
             ],"pageCount":1,"defaultPage":0},
             "prefs":{"gridRows":5,"gridCols":4,"popupNotifications":false}}
        """.trimIndent()
        val decoded = json.decodeFromString<BackupPayload>(raw)
        // New item fields default to null.
        val item = decoded.model.items.single()
        assertEquals(null, item.intentUri)
        assertEquals(null, item.iconBase64)
        assertEquals(false, decoded.prefs.popupNotifications)
        // New prefs fall back to their declared defaults.
        assertEquals(false, decoded.prefs.themedIcons)
        assertEquals(false, decoded.prefs.folderBadges)
        assertEquals(true, decoded.prefs.popupShortcuts)
        assertEquals(LockMethod.ACCESSIBILITY, decoded.prefs.lockMethod)
        assertEquals(com.supernova.launcher.ui.AnimationSpeed.RELAXED, decoded.prefs.animationSpeed)
        assertEquals(0, decoded.prefs.dockPaddingH)
        assertEquals(0, decoded.prefs.drawerPaddingH)
        assertEquals(0, decoded.prefs.drawerPaddingV)
    }

    // The top row's own order was retired (#164): a backup or store that
    // still holds it reads as if it weren't there, and the sort button
    // keeps the choice stored with it.
    @Test
    fun theRetiredTopRowOrderIsIgnored() {
        val raw = """
            {"version":1,"exportedAtEpochMs":1,
             "model":{"version":5,"items":[],"pageCount":1,"defaultPage":0},
             "prefs":{"drawerTopRowSort":"INSTALL_DATE","drawerSortButtons":true}}
        """.trimIndent()
        assertEquals(true, json.decodeFromString<BackupPayload>(raw).prefs.drawerSortButtons)

        val store = mutablePreferencesOf(
            androidx.datastore.preferences.core.stringPreferencesKey("drawer_top_row_sort") to "ALPHA",
            Pref.drawerSortButtons.key to true
        )
        assertEquals(true, LauncherPreferences.decode(store).drawerSortButtons)
        assertEquals(false, LauncherPreferences.decode(mutablePreferencesOf()).drawerSortButtons)
    }

    @Test
    fun writeAllPersistsOneKeyPerPrefsField() {
        val target = mutablePreferencesOf()
        LauncherPreferences.writeAll(target, nonDefaultPrefs())

        val fieldCount = LauncherPrefs::class.primaryConstructor!!.parameters.size
        assertEquals(
            "writeAll must persist exactly one key per LauncherPrefs field; " +
                "a new pref was probably added without a writeAll line",
            fieldCount,
            target.asMap().size
        )
    }

    // A grid set with Labs' Big grid size options on has to come back from
    // a backup or preset as it was: clamped to the normal limits, its items
    // would sit off the grid.
    @Test
    fun writeAllKeepsBigGridSizes() {
        val target = mutablePreferencesOf()
        LauncherPreferences.writeAll(
            target,
            nonDefaultPrefs().copy(
                gridRows = GridLimits.DESKTOP_BIG,
                gridCols = 16,
                dockCount = GridLimits.DOCK_BIG,
                drawerColumns = GridLimits.DRAWER_COLUMNS_BIG,
                drawerRows = GridLimits.DRAWER_ROWS_BIG,
                folderColumns = GridLimits.FOLDER_COLUMNS_BIG
            )
        )
        assertEquals(GridLimits.DESKTOP_BIG, target[Pref.gridRows.key])
        assertEquals(16, target[Pref.gridCols.key])
        assertEquals(GridLimits.DOCK_BIG, target[Pref.dockCount.key])
        assertEquals(GridLimits.DRAWER_COLUMNS_BIG, target[Pref.drawerColumns.key])
        assertEquals(GridLimits.DRAWER_ROWS_BIG, target[Pref.drawerRows.key])
        assertEquals(GridLimits.FOLDER_COLUMNS_BIG, target[Pref.folderColumns.key])
    }

    @Test
    fun writeAllPersistsTheValuesItWasGiven() {
        val target = mutablePreferencesOf()
        val prefs = nonDefaultPrefs()
        LauncherPreferences.writeAll(target, prefs)

        assertEquals(7, target[Pref.gridRows.key])
        assertEquals(6, target[Pref.gridCols.key])
        assertEquals(4, target[Pref.dockCount.key])
        assertEquals(1.25f, target[Pref.iconScale.key])
        assertEquals(false, target[Pref.showLabels.key])
        assertEquals(false, target[Pref.wallpaperScroll.key])
        assertEquals("com.example.iconpack", target[Pref.iconPack.key])
        assertEquals("CUBE", target[Pref.scrollEffect.key])
        assertEquals("HEXAGON", target[Pref.iconShape.key])
        assertEquals(true, target[Pref.subgrid.key])
        assertEquals(true, target[Pref.badges.key])
        assertEquals(true, target[Pref.badgeCounts.key])
        assertEquals(prefs.hiddenApps, target[Pref.hiddenApps.key])
        assertEquals(prefs.gestureBindings, target[Pref.gestureBindings.key])
        assertEquals(prefs.drawerGroups, target[Pref.drawerGroups.key])
    }

    @Test
    fun aWidgetKeepsItsIdOnlyWhileItIsStillBoundToItsProvider() {
        val model = LauncherModel(
            items = listOf(
                LauncherItem(id = "live", itemType = ItemType.WIDGET, appWidgetId = 7, widgetProvider = "a/.B"),
                LauncherItem(id = "stale", itemType = ItemType.WIDGET, appWidgetId = 8, widgetProvider = "a/.C")
            ),
            feedCards = listOf(
                com.supernova.launcher.feed.FeedCard(id = "card", appWidgetId = 9, widgetProvider = "a/.D")
            )
        )
        val cleared = RestoredWidgets.withStaleCleared(model) { id, provider -> id == 7 && provider == "a/.B" }
        assertEquals(7, cleared.items[0].appWidgetId)
        assertEquals(null, cleared.items[1].appWidgetId)
        assertEquals("a/.C", cleared.items[1].widgetProvider)
        assertEquals(null, cleared.feedCards[0].appWidgetId)
        assertEquals("a/.D", cleared.feedCards[0].widgetProvider)
        assertEquals(2, RestoredWidgets.needingRebind(cleared))
    }

    @Test
    fun widgetsFollowTheIdsAndroidsOwnRestoreReBound() {
        val model = LauncherModel(
            items = listOf(
                LauncherItem(id = "moved", itemType = ItemType.WIDGET, appWidgetId = 7, widgetProvider = "a/.B"),
                LauncherItem(id = "notInMap", itemType = ItemType.WIDGET, appWidgetId = 8, widgetProvider = "a/.C"),
                LauncherItem(id = "otherProvider", itemType = ItemType.WIDGET, appWidgetId = 9, widgetProvider = "a/.D")
            ),
            feedCards = listOf(
                com.supernova.launcher.feed.FeedCard(id = "card", appWidgetId = 10, widgetProvider = "a/.E")
            )
        )
        val map = mapOf(7 to 70, 9 to 90, 10 to 100)
        // 90 came back bound to something else: that item keeps its dead id
        // and its placeholder rather than showing a stranger's widget.
        val remapped = RestoredWidgets.withRemappedIds(model, map) { id, provider ->
            (id == 70 && provider == "a/.B") || (id == 100 && provider == "a/.E")
        }
        assertEquals(70, remapped.items[0].appWidgetId)
        assertEquals(8, remapped.items[1].appWidgetId)
        assertEquals(9, remapped.items[2].appWidgetId)
        assertEquals(100, remapped.feedCards[0].appWidgetId)
        assertEquals(model, RestoredWidgets.withRemappedIds(model, emptyMap()) { _, _ -> true })
    }
}
