package com.supernova.launcher.data

import com.supernova.launcher.search.WebProvider
import com.supernova.launcher.ui.AnimationSpeed
import com.supernova.launcher.ui.BadgePosition
import com.supernova.launcher.ui.DockBgStyle
import com.supernova.launcher.ui.DrawerSort
import com.supernova.launcher.ui.DrawerStyle
import com.supernova.launcher.ui.DrawerTabAlign
import com.supernova.launcher.ui.DrawerTabBar
import com.supernova.launcher.ui.DrawerTabContent
import com.supernova.launcher.ui.DrawerTabStyle
import com.supernova.launcher.ui.DrawerTransition
import com.supernova.launcher.ui.FolderMode
import com.supernova.launcher.ui.FolderPreviewStyle
import com.supernova.launcher.ui.FolderScroll
import com.supernova.launcher.ui.IndicatorStyle
import com.supernova.launcher.ui.LabelFont
import com.supernova.launcher.ui.LaunchAnimation
import com.supernova.launcher.ui.PopupMenuStyle
import com.supernova.launcher.ui.PopupShortcutMode
import com.supernova.launcher.ui.ScrollEffect
import com.supernova.launcher.ui.NavBarButtons
import com.supernova.launcher.ui.StatusBarIcons
import com.supernova.launcher.ui.theme.AccentColor
import com.supernova.launcher.ui.theme.PaletteSourceMode
import com.supernova.launcher.ui.theme.ThemeMode
import kotlinx.serialization.Serializable

@Serializable
enum class ItemType {
    APP,
    FOLDER,
    WIDGET,
    SHORTCUT
}

@Serializable
enum class ContainerType {
    WORKSPACE,
    DOCK,
    FOLDER
}

@Serializable
data class LauncherItem(
    val id: String,
    val itemType: ItemType,
    val container: ContainerType = ContainerType.WORKSPACE,
    val page: Int = 0,
    val cellX: Int = 0,
    val cellY: Int = 0,
    val workspaceX: Float? = null,
    val workspaceY: Float? = null,
    val spanX: Int = 1,
    val spanY: Int = 1,
    val rank: Int = 0,
    val label: String = "",
    val packageName: String? = null,
    val className: String? = null,
    val folderId: String? = null,
    val appWidgetId: Int? = null,
    val widgetProvider: String? = null,
    val shortcutId: String? = null,
    // UserManager serial; 0 = primary user, so legacy persisted items resolve correctly
    val userSerial: Long = 0L,
    // Swipe-up action bound to this icon, as "pkg/cls" of the app to launch
    val swipeAction: String? = null,
    val swipeLabel: String? = null,
    // Swipe-down twin of swipeAction/swipeLabel; same encoding.
    val swipeActionDown: String? = null,
    val swipeLabelDown: String? = null,
    // Folders only, "Swipe to open folder": a tap launches the first
    // app in the folder and a swipe up opens it. A swipe-up action the folder
    // holds is kept, unused, until this goes off again.
    val swipeToOpen: Boolean = false,
    // Widgets only, per-widget padding: this widget's inset in dp
    // inside its cells. Null follows the Widget padding setting.
    val widgetPadding: Int? = null,
    // Widgets only: cellX/cellY/spanX/spanY count half cells, for a widget
    // placed or sized with subgrid positioning on. WorkspaceGeometry.itemRect
    // reads it; nothing else should use those four fields raw.
    val halfCells: Boolean = false,
    // Custom icon override for folders: a drawable inside an icon pack.
    val customIconPack: String? = null,
    val customIconName: String? = null,
    // Set on SHORTCUT items that are not app shortcuts: a launcher action
    // ("supernova://action/..." - see gesture/ActionShortcut) or an explicit
    // intent to fire (Intent.toUri(URI_INTENT_SCHEME), e.g. an activity or a
    // legacy created shortcut). Default-supplied so older items and backups
    // decode unchanged; launchItem routes on it before the app-shortcut path.
    val intentUri: String? = null,
    // Inline base64 PNG icon (GalleryIconCodec) for items with no app to draw
    // an icon from - activities and legacy shortcuts snapshot theirs here so
    // backups stay self-contained. Launcher actions use a built-in vector.
    val iconBase64: String? = null,
    // Folders only, Edit's Reshape switched off: the custom icon (a pack
    // drawable or a photo) is drawn as it is, not fitted to the icon shape.
    val iconRaw: Boolean = false,
    // Shortcuts that aren't launcher actions: what the item's own Edit
    // changed - hidden label, a custom icon (pack drawable, app icon or
    // photo), shape and style. Its label stays in `label`; the shortcut's
    // own picture stays in iconBase64 and comes back when the custom icon
    // is reset.
    val shortcutEdit: AppOverride? = null,
    // APP items only: this copy's own edit from its Edit on the home screen,
    // the dock or a folder. Its name and hidden label are the copy's own; an
    // icon, shape or style set here is too, and with none set the copy draws
    // the drawer's (appOverrides) - see AppItemEdits.
    val appEdit: AppOverride? = null,
    // Folders only, Edit's Hide label: the icon shows no label. The name
    // stays, for the open folder, search and screen readers. Apps and
    // shortcuts keep theirs in appEdit and shortcutEdit.
    val hideLabel: Boolean = false
) {
    // The label as drawn under the icon. A folder's hidden one is blank, not
    // gone, so it keeps its line and the icon stays level with its row.
    val shownLabel: String get() = if (hideLabel) "" else label
}

// Per-app customization, keyed "userSerial/pkg/cls" in LauncherModel: the
// drawer entry's. A placed copy of the app draws its icon too unless it has
// an icon of its own (LauncherItem.appEdit); names and hidden labels are each
// copy's own.
@Serializable
data class AppOverride(
    val customLabel: String? = null,
    val hideLabel: Boolean = false,
    // IconShape name; null = follow the global shape.
    val iconShape: String? = null,
    // A drawable inside an installed icon pack; both or neither.
    val iconPackPackage: String? = null,
    val iconDrawableName: String? = null,
    // A user-picked gallery image, center-cropped and stored as base64 PNG so
    // backups carry it. Mutually exclusive with the pack icon fields.
    val iconBase64: String? = null,
    // Per-app icon variant when no explicit icon is set: THEMED (system
    // monochrome) or ORIGINAL (the app's own icon, unshaped); null = default.
    val iconVariant: String? = null
) {
    fun isEmpty(): Boolean =
        customLabel == null && !hideLabel && iconShape == null &&
            iconPackPackage == null && iconDrawableName == null && iconBase64 == null &&
            iconVariant == null
}

const val CURRENT_MODEL_VERSION = 6

@Serializable
data class LauncherModel(
    // Default stays 1: legacy persisted JSON omits the field entirely, so an
    // absent version must decode as v1 for migrations to run.
    val version: Int = 1,
    val items: List<LauncherItem> = emptyList(),
    val pageCount: Int = 1,
    val defaultPage: Int = 0,
    val appOverrides: Map<String, AppOverride> = emptyMap(),
    // v5: custom feed-page cards (see feed/FeedCards.kt).
    val feedCards: List<com.supernova.launcher.feed.FeedCard> = emptyList(),
    // The feed's card order, built-in cards included (feed/FeedOrder.kt);
    // empty = the order it always had. Default-supplied, so no migration.
    val feedOrder: List<String> = emptyList()
)

@Serializable
data class LauncherPrefs(
    // Phone grid, 5 columns by 6 rows (see DeviceProfile).
    val gridRows: Int = 6,
    val gridCols: Int = 5,
    val dockCount: Int = 5,
    val iconScale: Float = 1f,
    val showLabels: Boolean = true,
    val wallpaperScroll: Boolean = true,
    // WallpaperScrollMode name adding REVERSE; "" derives from the legacy
    // wallpaperScroll flag (true = ON) so old configs and backups keep their
    // meaning without a migration.
    val wallpaperScrollMode: String = "",
    val iconPack: String = "",
    val scrollEffect: ScrollEffect = ScrollEffect.NONE,
    val iconShape: IconShape = IconShape.SYSTEM,
    // JSON CustomShapeSpec backing IconShape.CUSTOM; "" = default 25% ROUND.
    val iconShapeCustom: String = "",
    val subgrid: Boolean = false,
    val badges: Boolean = false,
    val badgeCounts: Boolean = false,
    // "" = legacy-derive from badgeCounts; else DOTS/NUMERIC/DYNAMIC.
    val badgeStyle: String = "",
    // Empty = badges on every app; else only these "userSerial/pkg/cls" keys.
    val badgeApps: Set<String> = emptySet(),
    val hiddenApps: Set<String> = emptySet(),
    val gestureBindings: Set<String> = emptySet(),
    // Drawer tabs as "Name|key1,key2,..." entries; the All tab is implicit.
    val drawerGroups: Set<String> = emptySet(),
    // Line by default.
    val pageIndicatorStyle: IndicatorStyle = IndicatorStyle.DOTS,
    // The indicator only shows while the page moves; off keeps it up.
    val pageIndicatorAutoHide: Boolean = true,
    // Indicator color; "" draws it in the labels' color, as the swipe
    // arrow is.
    val pageIndicatorColor: String = "",
    val infiniteScroll: Boolean = false,
    // A page left with nothing on it goes once a drag ends or the pager
    // leaves it; the home page and the page in view always stay.
    val removeEmptyPages: Boolean = true,
    // Workspace page padding in dp per axis. None across: the
    // columns span the whole width, 216px apiece on a 1080px phone.
    val desktopPaddingH: Int = 0,
    val desktopPaddingV: Int = 12,
    val desktopLocked: Boolean = false,
    // Unlocked from edit mode's padlock or the "locked" message, the layout
    // locks again after the next app launch or screen off (#539).
    val desktopAutoRelock: Boolean = true,
    val dockEnabled: Boolean = true,
    // Dock rank space is page * dockCount + slot; extra pages swipe in place.
    val dockPages: Int = 1,
    val dockBgStyle: DockBgStyle = DockBgStyle.NONE,
    val dockBgOpacity: Float = 0.3f,
    // The dock background's corner radius, in dp.
    val dockBgRadius: Int = 14,
    // How strongly the wallpaper blurs behind the dock background, 0-100;
    // 0 is off, the default. Only offered on a One UI model that blurs
    // behind views (SamsungBlur).
    val dockBgBlur: Int = 0,
    // A dock extending behind navigation follows the screen's bottom
    // corners and keeps the chosen radius at the top.
    val dockBgBehindNav: Boolean = false,
    // Above navigation, the background can be inset or span the full
    // width. Both use the chosen radius on all four corners.
    val dockBgPadding: Boolean = false,
    // Off by default: dock icons go unlabelled.
    val dockLabels: Boolean = false,
    val dockIconScale: Float = 1f,
    val widgetOverlap: Boolean = false,
    // Placement drops may land on occupied cells (grid bounds still apply);
    // auto-placement (new apps, pins) keeps looking for free cells.
    val overlapWhenPlacing: Boolean = false,
    // Inset in dp applied inside each widget's cell-derived frame.
    val widgetPadding: Int = 0,
    val drawerStyle: DrawerStyle = DrawerStyle.VERTICAL_GRID,
    // 0 = derive from screen width (the pre-setting behavior).
    val drawerColumns: Int = 0,
    // Rows for the paged drawer style; 0 = derive from the sheet height.
    val drawerRows: Int = 0,
    // The landscape grid (#472), set apart from the portrait one as the
    // reference does. 0 = Auto: the portrait counts, scaled to the wider,
    // shorter window (DrawerController.columnCount / pageRows).
    val drawerColumnsLand: Int = 0,
    val drawerRowsLand: Int = 0,
    // Opening the drawer focuses search and shows the IME; the keyboard goes
    // back down with the sheet on close.
    val drawerAutoKeyboard: Boolean = true,
    // Paged drawer style only, the Horizontal Scroll group:
    // wrap past the last page, and the effect used between pages.
    val drawerInfiniteScroll: Boolean = false,
    val drawerPageEffect: ScrollEffect = ScrollEffect.NONE,
    // How the drawer arrives: SLIDE_UP/ZOOM/FADE (DrawerTransition names).
    val drawerTransition: DrawerTransition = DrawerTransition.SLIDE_UP,
    // Where the group tab bar renders: TOP/BOTTOM/NONE (DrawerTabBar names).
    // NONE hides tabs entirely, so the drawer always shows the All list.
    val drawerTabBar: DrawerTabBar = DrawerTabBar.TOP,
    // Tab type: CLASSIC (a bar under the label) or BUBBLE (a pill
    // behind it); DrawerTabStyle names.
    val drawerTabStyle: DrawerTabStyle = DrawerTabStyle.CLASSIC,
    // What each tab shows (DrawerTabContent names), and where the tabs sit
    // in their row (DrawerTabAlign names).
    val drawerTabContent: DrawerTabContent = DrawerTabContent.LABEL,
    val drawerTabAlign: DrawerTabAlign = DrawerTabAlign.START,
    // Isolate tabs: a sideways swipe on the list stays on the tab.
    val drawerTabsNoSwipe: Boolean = false,
    val drawerTabsLoop: Boolean = false,
    // The top row over the drawer list: the recently opened apps.
    val drawerFrequentRow: Boolean = true,
    // Keep the scroll position across close/reopen instead of resetting to top.
    val drawerRememberPosition: Boolean = false,
    // Hide the drawer when an app is launched from it, which is the default;
    // false keeps it open behind the launched app.
    val drawerAutoClose: Boolean = true,
    // FOLDER-type groups render before apps in the drawer grid; false merges
    // them into the list alphabetically.
    val drawerFoldersFirst: Boolean = true,
    // Auto-generate FOLDER groups from on-device app categories.
    val smartFolders: Boolean = true,
    // Smart folders the user deleted, or a fresh install left out as too big,
    // by name: regenerating on an install leaves them out. Turning Smart
    // Folders on again clears it.
    val smartFoldersDismissed: Set<String> = emptySet(),
    val drawerIconScale: Float = 1f,
    // Extra padding around the drawer's app list, in dp per axis: the
    // columns share out what the sides leave, the rows what top and bottom
    // leave.
    val drawerPaddingH: Int = 0,
    val drawerPaddingV: Int = 0,
    // When on, the drawer follows iconScale and its scale slider hides. On
    // by default.
    val drawerMatchDesktop: Boolean = true,
    val drawerBgOpacity: Float = 1f,
    // How strongly the wallpaper blurs behind the open drawer, 0-100; 0 is
    // off, the default. Only offered where the phone can blur behind a
    // window (WindowBlur.isSupported).
    val drawerBgBlur: Int = 0,
    // On by default.
    val drawerFastScroller: Boolean = true,
    // Overscrolling past the bottom of the drawer list opens global search.
    val drawerPullToSearch: Boolean = false,
    // Open App Drawer options, for a swipe up bound to the drawer: a
    // small arrow above the dock that hints at the swipe, and a haptic tick
    // when the swipe starts pulling the drawer in. The arrow starts off
    // and the tick on.
    val drawerSwipeIndicator: Boolean = false,
    val drawerSwipeHaptic: Boolean = true,
    // Expand notifications option (the gear by Swipe down): a tick as
    // a swipe down pulls the shade. On by default.
    val swipeDownHaptic: Boolean = true,
    // Fast-scroller active-letter color; "" follows the drawer accent.
    val drawerScrubberColor: String = "",
    // The buttons inside the drawer search field (comma-joined
    // SearchBarChip names, see SearchBarButtons); "" = none. Play Store
    // until changed.
    val drawerActionButtons: String = "PLAY_STORE",
    // Apps living in TAB-type drawer groups leave the All tab (tab
    // isolation); folder-type groups always did.
    val drawerIsolateTabs: Boolean = false,
    val drawerSort: DrawerSort = DrawerSort.ALPHA,
    // The sort button at the top of the drawer's list. Off by default.
    val drawerSortButtons: Boolean = false,
    // On by default; it only shows with a work profile.
    val drawerWorkTab: Boolean = true,
    // Name of the group tab selected on open ("" = All), and whether the
    // implicit All tab is suppressed once groups exist.
    val drawerDefaultTab: String = "",
    val drawerHideAllTab: Boolean = false,
    val labelSize: Int = 12,
    // Per-context (dock/drawer/folder) label overrides as one JSON document
    // (see ui/LabelConfig); "" = every context inherits the desktop labels.
    val labelConfig: String = "",
    // "" = default white; else #AARRGGBB.
    val labelColor: String = "",
    val labelShadow: Boolean = false,
    val drawerLabels: Boolean = true,
    val folderLabels: Boolean = true,
    val iconNormalize: Boolean = false,
    // ReshapeLegacy name (OFF/AUTO/ON); "" derives from the legacy
    // iconNormalize flag (true = AUTO, the old rescale-only behavior).
    // ON additionally bakes a plate behind raw legacy icons
    // ("Reshape legacy icons"), on out of the box.
    val reshapeLegacy: String = "ON",
    // Normalize icon size (#332): with Reshape legacy Off, legacy icons and
    // a pack's art shrink to the Material icon guidelines. On out of the
    // box, as in the reference.
    val iconNormalization: Boolean = true,
    // On by default. The shadow falls outside the icon, which keeps
    // its size (ShadowedIconDrawable).
    val iconShadow: Boolean = true,
    // Icon backgrounds as glass: OFF, or CLEAR for glass as iconGlassFrost
    // and iconGlassTint set it. FROSTED and SMOKED are the styles from before
    // those two, read as their Frost and Tint until one changes
    // (GlassPrefs.icons).
    val iconGlass: IconGlass = IconGlass.OFF,
    // How frosted the icons' glass is, 0 (clear) to 100 (frosted).
    val iconGlassFrost: Int = 0,
    // The colour over the icons' glass as ARGB hex, its opacity in it;
    // "" = none.
    val iconGlassTint: String = "",
    // A short bar under any icon that has a swipe action bound. An icon swipe
    // is invisible without it, so it stays on by default; it only ever draws
    // on icons that actually carry one.
    val iconSwipeIndicator: Boolean = true,
    // Draw adaptive icons' monochrome layer, palette-tinted (API 33+).
    val themedIcons: Boolean = false,
    // Synthesize a monochrome layer for apps that ship none (D8). On, so
    // Themed icons alone themes every app.
    val themedIconsAutogen: Boolean = true,
    // Screen-lock mechanism: ACCESSIBILITY (default), DEVICE_ADMIN or ROOT.
    val lockMethod: LockMethod = LockMethod.ACCESSIBILITY,
    val badgeColor: String = "",
    val badgePosition: BadgePosition = BadgePosition.TOP_RIGHT,
    val badgeScale: Float = 1f,
    // Numeric dots' number color; "" = white.
    val badgeTextColor: String = "",
    // Numeric dots' corners, 0 = square .. 100 = round (Corner radius).
    val badgeCornerRadius: Int = BadgeLimits.CORNER_ROUND,
    // A thin dark ring around every badge (Outline).
    val badgeOutline: Boolean = true,
    // The badge centred near the icon's corner, half outside it (#250).
    val badgeOnCorner: Boolean = false,
    val folderPreviewStyle: FolderPreviewStyle = FolderPreviewStyle.GRID,
    // Draw the first member large in the preview, remaining members small.
    val folderPrioritizeFirst: Boolean = false,
    // 0 = derive from member count.
    val folderColumns: Int = 0,
    val folderCloseOnLaunch: Boolean = true,
    // Scale of member icons inside the open folder window; matchDesktop
    // follows iconScale instead and hides the slider.
    val folderIconScale: Float = 1f,
    val folderMatchDesktop: Boolean = false,
    // Title text in the open folder window (the edit button stays).
    val folderShowName: Boolean = true,
    // The folder window's app count, between its name and its menu button.
    val folderShowCount: Boolean = false,
    // WINDOW = anchored popup card; IMMERSIVE = full-screen folder (FolderMode).
    val folderMode: FolderMode = FolderMode.WINDOW,
    // Drop shadow under the folder card. Off flattens it onto the wallpaper,
    // which is what a translucent folder surface usually wants.
    val folderShadow: Boolean = true,
    // The open folder's window as glass in place of its colour and shadow:
    // OFF, or CLEAR for glass as folderGlassFrost and folderGlassTint set it.
    // FROSTED and SMOKED are the styles it had before those two, read as
    // their Frost and Tint until one changes (GlassPrefs.folder).
    val folderGlass: IconGlass = IconGlass.OFF,
    // How frosted the window's glass is, 0 (clear) to 100 (frosted).
    val folderGlassFrost: Int = 0,
    // The colour over the window's glass as ARGB hex, its opacity in it;
    // "" = none.
    val folderGlassTint: String = "",
    // How much the window's glass blurs what lies behind it, in percent,
    // where the phone blurs (FolderBlur); 0 = none.
    val folderGlassBlur: Int = 0,
    // VERTICAL scrolls the folder grid; HORIZONTAL, the default, pages it
    // (FolderScroll).
    val folderScroll: FolderScroll = FolderScroll.HORIZONTAL,
    // IconShape name clipping the folder preview plate; "" = the default
    // rounded plate.
    val folderIconShape: String = "",
    // 2dp FOLDER-accent stroke around the plate.
    val folderIconOutline: Boolean = false,
    // Plate uses the resolved FOLDER window surface instead of the
    // translucent default plate.
    val folderMatchWindowColor: Boolean = false,
    // The folder icon plate while it doesn't match the window; "" = the
    // see-through white default.
    val folderPlateColor: String = "",
    // Badge folder icons with the summed unread count of their members.
    val folderBadges: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    // SCHEDULE mode's dark window, minutes since midnight; end < start wraps
    // past midnight (defaults: 19:00-07:00).
    val themeScheduleStart: Int = 1140,
    val themeScheduleEnd: Int = 420,
    val accentColor: AccentColor = AccentColor.BLUE,
    // Remember the last custom RGB even while a preset is selected.
    val customAccentColor: Int = android.graphics.Color.WHITE,
    // "" = follow the theme; else #AARRGGBB.
    val drawerBgColor: String = "",
    val folderBgColor: String = "",
    // Style engine: where tonal palettes come from (SYSTEM/WALLPAPER/CUSTOM),
    // the CUSTOM seed as #RRGGBB, and per-surface overrides as one JSON
    // document (see ui/theme/StyleConfig).
    val paletteSource: PaletteSourceMode = PaletteSourceMode.SYSTEM,
    val paletteSeed: String = "",
    val styleConfig: String = "",
    // Corner clip radius for widget host views in dp; 0 = no clip.
    val widgetCornerRadius: Int = 16,
    val showScrims: Boolean = false,
    val wallpaperZoom: Boolean = true,
    // New installs go on the home screen. On by default.
    val autoAddApps: Boolean = true,
    val labelFont: LabelFont = LabelFont.DEFAULT,
    // One line everywhere by default: a wrapped name reads as a
    // broken word ("OpenWeathe" over "r"). Per-surface overrides in
    // labelConfig can still allow two lines.
    val labelSingleLine: Boolean = true,
    // With two-line labels, drawer and folder rows keep room for a second
    // line even when none of their labels wraps, so every row of icons is
    // spaced the same (#347). Off by default. labelEvenRows is v0.2.9's one
    // switch for both, read as both until either page's switch is used
    // (LabelStyler.evenRowsWrites).
    val labelEvenRows: Boolean = false,
    val drawerEvenRows: Boolean = false,
    val folderEvenRows: Boolean = false,
    val dockInfiniteScroll: Boolean = false,
    // When on, the dock follows iconScale and the dock scale slider hides.
    // On by default.
    val dockMatchDesktop: Boolean = true,
    // The dock draws over the workspace instead of reserving bottom space.
    val dockOverlay: Boolean = false,
    val dockAutoClose: Boolean = false,
    val dockRememberPosition: Boolean = false,
    // Extra padding inside the dock bar, in dp per axis.
    val dockPaddingH: Int = 0,
    val dockPaddingV: Int = 0,
    // Global search: web engine (WebProvider name) and per-provider toggles.
    val searchWebProvider: WebProvider = WebProvider.GOOGLE,
    // The search URL for the Custom engine, %s where the query goes.
    val searchWebCustomUrl: String = "",
    val searchContacts: Boolean = false,
    val searchShortcuts: Boolean = true,
    // Folder names (workspace and drawer groups) as search results. Off by
    // default.
    val searchFolders: Boolean = false,
    // Search window presentation: IMMERSIVE (full-screen, the original) or
    // WINDOW (floating rounded card).
    val searchWindowMode: SearchWindowMode = SearchWindowMode.IMMERSIVE,
    // App results as one horizontal strip instead of vertical rows. On by
    // default.
    val searchAppsOneRow: Boolean = true,
    // Contacts as cards with call/message actions instead of plain rows. On
    // by default; it only matters once contact search is on.
    val searchContactCards: Boolean = true,
    // Custom cards match by name and render as full cards in the results.
    val searchCards: Boolean = true,
    val searchCalculator: Boolean = true,
    // Apps hidden from the drawer still turn up in search. Off by default.
    val searchHiddenApps: Boolean = false,
    // Recent searches: kept and shown in the empty search window (#368).
    val searchHistory: Boolean = true,
    // The recently opened apps in the empty search window (#509).
    val searchRecentApps: Boolean = true,
    // Sets IME_FLAG_NO_PERSONALIZED_LEARNING on the search field. On by
    // default.
    val searchPrivateKeyboard: Boolean = true,
    // The "Search" text in the search window's empty field (#324), as the
    // drawer field's own switch. On by default.
    val searchWindowHint: Boolean = true,
    // Long-pressing a recent search offers to keep it as a home-screen
    // shortcut that re-runs the query.
    val searchQueryShortcuts: Boolean = true,
    // Replace (the search-bar menu): an app widget standing in for the
    // built-in desktop bar. 0 = the built-in bar. The id dies with the host,
    // so a restore keeps the provider and re-binds.
    val searchBarWidgetId: Int = 0,
    val searchBarWidgetProvider: String = "",
    // Which alternate-target chips the results row offers, in order
    // (SearchChip names); "" = the built-in four, "NONE" = no presets.
    val searchChips: String = "",
    // User-defined targets, including unchecked ones, as a JSON list.
    val customSearchChips: String = "",
    // Pressing home while already on the default page opens search. Kept for
    // compat: homeButtonAction supersedes it ("" derives from this flag).
    val homeSearch: Boolean = false,
    // Home re-press action (HomeButtonAction); "" = derive from homeSearch.
    // The app drawer by default.
    val homeButtonAction: String = "OPEN_DRAWER",
    // On: the first home press returns to the main page and only a second one
    // runs the action (the behavior before this pref existed). Off runs the
    // action straight away, wherever the workspace was.
    val homeButtonOnMainPage: Boolean = true,
    // On (the default): Home from an app, from recents or the screen turning
    // off goes to the default page. Off keeps the page the user left (#317).
    val homeReturnToDefaultPage: Boolean = true,
    // Desktop/drawer search bar configuration as one JSON document (see
    // ui/SearchBarConfig); "" = defaults (no desktop bar, local drawer filter).
    val searchBarConfig: String = "",
    // Old stores and backups only have the switch. Keep shortcuts hidden
    // for anyone who switched them off before the three-way choice.
    val popupShortcuts: Boolean = true,
    val popupShortcutMode: PopupShortcutMode =
        if (popupShortcuts) PopupShortcutMode.MINIMISED else PopupShortcutMode.HIDE,
    // Notification title/text lines at the top of the item popup menu.
    val popupNotifications: Boolean = true,
    // App-shortcut rows render inside a rounded inner card (C3). On by
    // default.
    val popupCardBg: Boolean = true,
    // "Visually group shortcuts": the shortcut and notification rows
    // stand apart from the menu as tiles of their own.
    val popupGroupShortcuts: Boolean = false,
    // The menu's own actions (Remove, Widgets, App info...) as one row of
    // icons, named by their tooltips, instead of a labelled row each.
    val popupActionIcons: Boolean = false,
    // Long-press menu layout (ui/PopupMenuStyle name): BLOCK/PILLS/ANDROID12.
    val popupStyle: PopupMenuStyle = PopupMenuStyle.BLOCK,
    // Optional popup rows (ui/SupernovaPopupMenu PopupRows tokens, comma
    // joined). "" = defaults; "NONE" = explicitly none.
    val popupItemsHome: String = "",
    val popupItemsDrawer: String = "",
    // Top drop-target bar (Remove / App info / Uninstall) during item drags.
    // Top drop-target bar (Remove / App info / Uninstall) during item drags.
    // Off by default: it was removed once by choice, so it returns opt-in.
    val dropTargets: Boolean = false,
    // Undo snackbar after a workspace item removal.
    val undoRemove: Boolean = true,
    // Master animation kill switch consulted via ui/Animations.enabled.
    val disableAnimations: Boolean = false,
    // Playback speed multiplier (ui/AnimationSpeed): RELAXED or FAST.
    val animationSpeed: AnimationSpeed = AnimationSpeed.RELAXED,
    // App-launch transition style (ui/LaunchAnimation name). REVEAL is the
    // pre-phase-6 clip-reveal behavior; Adaptive icon is the default.
    val launchAnimation: LaunchAnimation = LaunchAnimation.ADAPTIVE_ICON,
    val hideStatusBar: Boolean = false,
    // The default is Automatic. The stored name AUTO means Follow theme.
    val darkStatusIcons: StatusBarIcons = StatusBarIcons.WALLPAPER,
    val transparentNav: Boolean = true,
    // Nav bar button tint (ui/NavBarButtons); AUTO follows the theme.
    val navBarButtons: NavBarButtons = NavBarButtons.AUTO,
    // The status bar's twin of transparentNav: off paints it black over the
    // wallpaper instead of letting the wallpaper through.
    val transparentStatus: Boolean = true,
    // Allow the launcher activity to rotate to landscape.
    val homeRotation: Boolean = false,
    // HomeOrientation name (DEFAULT/AUTO_ROTATE/PORTRAIT/LANDSCAPE); ""
    // derives from the legacy homeRotation flag (true = AUTO_ROTATE).
    val homeOrientation: String = "",
    // Feed page (Phase 7): master toggle, the left-edge-swipe open path, and
    // which built-in sections/cards render. Calendar/contacts stay off by
    // default because they are permission-gated. The page itself starts on.
    val feedEnabled: Boolean = true,
    val feedEdgeSwipe: Boolean = true,
    val feedShowSearch: Boolean = true,
    // The wallpaper's blur behind the feed page, as drawerBgBlur is the
    // drawer's; 0 is off, the default.
    val feedBgBlur: Int = 0,
    // The shade over the wallpaper behind the feed, an ARGB string;
    // "" is the default, half-opaque black (Pref.FEED_SHADE_DEFAULT).
    val feedShadeColor: String = "",
    // The buttons at the feed bar's right end, as drawerActionButtons; the
    // date and Settings (the Feed page) until changed.
    val feedBarButtons: String = "DATE,SETTINGS",
    val feedShowFrequent: Boolean = true,
    // A strip of app shortcuts pulled from the most-launched apps (D7).
    val feedShowShortcuts: Boolean = true,
    val feedShowMedia: Boolean = true,
    val feedShowCalendar: Boolean = false,
    val feedShowContacts: Boolean = false,
    // How many rows of suggested-shortcut pills the feed shows
    // ("Suggested shortcuts rows"), 1..3.
    val feedShortcutRows: Int = 1,
    // Labs used to be hidden until volume down was held on the settings
    // root; it is always listed since 2026-11-11 and this is no longer read.
    // Kept so the key 0.1.8 stored stays a known setting (PrefRegistryTest).
    val labsEnabled: Boolean = false,
    // Labs' switches.
    // The app's component name in its edit sheet, for icon theme makers.
    val labsShowComponent: Boolean = false,
    // Export PNG in a desktop item's long-press menu.
    val labsExportPng: Boolean = false,
    // The grid pickers offer GridLimits' big sizes.
    val labsBigGrid: Boolean = false
)

object BadgeLimits {
    // badgeCornerRadius at its roundest: a circle, the look before the
    // setting existed.
    const val CORNER_ROUND = 100
}

// How a drawer group renders: a filter tab (the original behavior) or a
// folder icon inside the drawer grid.
enum class DrawerGroupType {
    TAB,
    FOLDER;

    companion object {
        fun fromName(name: String?): DrawerGroupType =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: TAB
    }
}

data class DrawerGroup(
    val name: String,
    val members: Set<String>,
    val order: Int = Int.MAX_VALUE,
    val type: DrawerGroupType = DrawerGroupType.TAB,
    // Set on groups generated by Smart Folders so disabling the feature can
    // remove exactly those and leave user-created groups alone.
    val smart: Boolean = false,
    // "Keep apps in main app tab": true leaves the group's apps in the
    // All list as well, false takes them out of it. Null is a group from
    // before the choice existed, which keeps its old behaviour: a folder's
    // apps leave the list, a tab's follow the old global Isolate tabs switch
    // (see LauncherViewModel.leavesMainList).
    val keepInMain: Boolean? = null,
    // A folder's own icon, as a placed folder has: a pack drawable (both or
    // neither) or a picked photo, and Reshape off in iconRaw.
    val iconPack: String? = null,
    val iconName: String? = null,
    val iconBase64: String? = null,
    val iconRaw: Boolean = false,
    // The group's identity: what tabs (folder keys), the default tab and
    // every edit look it up by. The name is only a label, so two groups may
    // share one. A group stored before ids existed has its name as its id,
    // which is what tabs and the default tab already hold for it; a new
    // group gets a fresh one (newId).
    val id: String = name,
    // A folder's Hide label, as a placed folder has (LauncherItem.hideLabel).
    // Never set on a tab.
    val hideLabel: Boolean = false,
    // Keys in manual order after a drag. Unranked members follow in drawer order.
    val memberOrder: List<String> = emptyList()
) {
    // As LauncherItem.shownLabel.
    val shownLabel: String get() = if (hideLabel) "" else name

    val hasCustomIcon: Boolean get() = iconName != null || !iconBase64.isNullOrEmpty()

    // A home or dock folder made from this drawer folder (Add to Home, or
    // a drag) wears the same icon: the pack drawable, else the photo, and
    // Reshape as it was set.
    fun withIconOn(folder: LauncherItem): LauncherItem {
        if (!hasCustomIcon) return folder
        val packIcon = iconName != null
        return folder.copy(
            customIconPack = iconPack.takeIf { packIcon },
            customIconName = iconName,
            iconBase64 = iconBase64.takeIf { !packIcon },
            iconRaw = iconRaw
        )
    }


    // "Name|key1,key2|order|type|smart|keep" - the order segment is absent in
    // pre-v2 entries and decodes as MAX_VALUE, which sorts after explicitly
    // ordered groups. The type (v5) and smart (v5) segments are absent in
    // older entries and decode as TAB/user-created; old builds split('|') and
    // read parts 0..2, so a FOLDER group degrades to a TAB there. The keep
    // segment is "keep", "move" or absent (null). A custom icon adds pack,
    // name, "raw" and photo after it; none of them can hold a "|". An id
    // other than the name comes next; an entry without one has its name as
    // its id, so groups stored before ids keep the identity tabs hold them by.
    // "hide" follows the id. An optional manual order uses the same keys
    // as membership, dropping removed members on any group edit.
    fun encode(): String {
        val base = "$name|${members.joinToString(",")}|$order|${type.name}|${if (smart) SMART_MARKER else ""}"
        val keep = when (keepInMain) {
            null -> ""
            true -> KEEP_MARKER
            false -> MOVE_MARKER
        }
        val raw = if (iconRaw) RAW_MARKER else ""
        val icon = "${iconPack.orEmpty()}|${iconName.orEmpty()}|$raw|${iconBase64.orEmpty()}"
        val manual = memberOrder.filter { it in members }.joinToString(",")
        return when {
            manual.isNotEmpty() -> "$base|$keep|$icon|$id|${if (hideLabel) HIDE_MARKER else ""}|$manual"
            hideLabel -> "$base|$keep|$icon|$id|$HIDE_MARKER"
            // An id other than the name follows the segments before it.
            id != name -> "$base|$keep|$icon|$id"
            hasCustomIcon -> "$base|$keep|$icon"
            keepInMain == null -> base
            else -> "$base|$keep"
        }
    }

    companion object {
        const val SMART_MARKER = "smart"
        private const val KEEP_FIELD = 5
        private const val KEEP_MARKER = "keep"
        private const val MOVE_MARKER = "move"
        private const val ICON_PACK_FIELD = 6
        private const val ICON_NAME_FIELD = 7
        private const val ICON_RAW_FIELD = 8
        private const val ICON_PHOTO_FIELD = 9
        private const val ID_FIELD = 10
        private const val HIDE_LABEL_FIELD = 11
        private const val MEMBER_ORDER_FIELD = 12
        private const val RAW_MARKER = "raw"
        private const val HIDE_MARKER = "hide"
        private const val ID_PREFIX = "#"

        // A fresh id: "#" and 12 random hex digits, never a ',' or
        // '|'. A group named exactly that from before ids is not a concern.
        fun newId(): String =
            ID_PREFIX + java.util.UUID.randomUUID().toString().replace("-", "").take(ID_LENGTH)

        private const val ID_LENGTH = 12

        fun decode(raw: String): DrawerGroup? {
            val parts = raw.split('|')
            val name = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
            val members = parts.getOrNull(1).orEmpty()
                .split(',')
                .filter { it.isNotBlank() }
                .toSet()
            val order = parts.getOrNull(2)?.toIntOrNull() ?: Int.MAX_VALUE
            val type = DrawerGroupType.fromName(parts.getOrNull(3))
            val smart = parts.getOrNull(4) == SMART_MARKER
            val keepInMain = when (parts.getOrNull(KEEP_FIELD)) {
                KEEP_MARKER -> true
                MOVE_MARKER -> false
                else -> null
            }
            return DrawerGroup(
                name, members, order, type, smart, keepInMain,
                iconPack = parts.getOrNull(ICON_PACK_FIELD)?.ifEmpty { null },
                iconName = parts.getOrNull(ICON_NAME_FIELD)?.ifEmpty { null },
                iconBase64 = parts.getOrNull(ICON_PHOTO_FIELD)?.ifEmpty { null },
                iconRaw = parts.getOrNull(ICON_RAW_FIELD) == RAW_MARKER,
                id = parts.getOrNull(ID_FIELD)?.takeIf { it.isNotBlank() } ?: name,
                hideLabel = parts.getOrNull(HIDE_LABEL_FIELD) == HIDE_MARKER,
                memberOrder = parts.getOrNull(MEMBER_ORDER_FIELD)?.split(',')
                    ?.filter { it in members }?.distinct().orEmpty()
            )
        }
    }
}

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAtEpochMs: Long,
    val model: LauncherModel,
    val prefs: LauncherPrefs
)

// Serializable for AppListCache, the drawer's list kept between runs.
@Serializable
data class LaunchableApp(
    val packageName: String,
    val className: String,
    val label: String,
    val userSerial: Long = 0L,
    val installTime: Long = 0L,
    // When the package was last installed or updated (equal to installTime
    // for one never updated): search's New/Updated tab.
    val updateTime: Long = 0L,
    // Resolved from the app's override so list surfaces can honor it.
    val hideLabel: Boolean = false,
    // In the private space: drawer and search only, never the home screen.
    val privateSpace: Boolean = false,
    // In a work profile: the drawer's Work tab. A clone profile's apps
    // (dual apps) are not work apps and stay on the personal list.
    val work: Boolean = false
)

data class PrivateSpace(
    val userSerial: Long,
    val locked: Boolean,
    // The system setting that hides the space's entry point while locked.
    val hiddenWhenLocked: Boolean
)
