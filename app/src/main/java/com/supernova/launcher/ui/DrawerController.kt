package com.supernova.launcher.ui

import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.core.graphics.createBitmap
import androidx.core.view.doOnLayout
import androidx.core.view.isGone
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.tabs.TabLayout
import com.supernova.launcher.R
import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.IconThread
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.PausedApps
import com.supernova.launcher.runLogged
import com.supernova.launcher.search.AppSearchProvider
import com.supernova.launcher.databinding.ActivityLauncherBinding
import com.supernova.launcher.ui.theme.Styles
import com.supernova.launcher.ui.theme.SurfaceId
import kotlin.math.abs
import kotlin.math.roundToInt

// Owns the app drawer: sheet behavior, adapter, tabs, style, search, and the
// fast scroller. LauncherActivity supplies item behavior (launch, long-press)
// and forwards state emissions.
class DrawerController(
    private val binding: ActivityLauncherBinding,
    private val viewModel: LauncherViewModel,
    // The wallpaper's blur rides the same progress as its scrim.
    private val wallpaperBlur: WindowBlur.Source,
    private val decorateIcon: (Drawable?, LaunchableApp) -> Drawable?,
    private val onAppClick: (View?, LaunchableApp) -> Unit,
    private val onAppLongPress: (View, LaunchableApp) -> Unit,
    private val onWebSearch: (String) -> Unit,
    // Empty-state "Search with" marks hand off to the same opener the overlay
    // uses, so a drawer search and a global one end up in the same place.
    private val onChipSearch: (com.supernova.launcher.search.SearchTarget, String) -> Unit,
    private val onGlobalSearch: () -> Unit,
    // Pull to search: the search window over the drawer, which stays open
    // under it as it was (#619).
    private val onPullSearch: () -> Unit,
    // FOLDER-type groups: icon composition and tap handling live in the
    // activity, which owns FolderPopup and the icon pipeline.
    // The last argument runs once member icons it had to leave out are in;
    // null draws every member now.
    private val buildFolderIcon: (DrawerGroup, List<LaunchableApp>, (() -> Unit)?) -> Drawable,
    // A drawer folder's badge (its members' summed count), applied at bind
    // so a count moving needs no new composition.
    private val decorateFolderIcon: (Drawable, List<LaunchableApp>) -> Drawable = { icon, _ -> icon },
    private val onFolderClick: (View, DrawerGroup, List<LaunchableApp>) -> Unit,
    // A folder long-pressed: its menu, and a drag to the home screen.
    private val onFolderLongPress: (View, DrawerGroup, List<LaunchableApp>) -> Unit,
    // A tab's menu, anchored to the tab: a group tab's (its group as
    // stored), or the All tab's (null). Handed back, so a drag of the tab
    // can close it.
    private val onTabMenu: (View, DrawerGroup?) -> SupernovaPopupMenu? = { _, _ -> null },
    // An empty group tab's "Select apps": the picker for that group.
    private val onSelectTabApps: (DrawerGroup) -> Unit = {},
    // A group tab's picked icon (pack, app icon or photo), null for none.
    private val customTabIcon: (DrawerGroup) -> Drawable? = { null },
    // The search bar held: its menu (Paste, Search bar settings), anchored
    // to the pill.
    private val onSearchBarLongPress: (View) -> Unit = {}
) {

    // An app's menu rows a screen reader also gets as actions on it.
    var appActions: (LaunchableApp) -> List<IconAction> = { emptyList() }

    // Tab identity: null = All (or Personal when the work tab is on).
    private object WorkTab

    // The private space's own container: its apps show nowhere else in the
    // drawer, and its bar locks, unlocks and opens its settings.
    private object PrivateTab

    val adapter = newCellAdapter()

    // A group tab held and moved along the bar: the group tabs in a new order.
    // The selected tab's indicator colour, which a tab drag hides meanwhile.
    private var tabIndicatorColor = 0
    // The bar's label colour, which a tab's focus highlight takes (tabFocus).
    private var tabFocusColor = android.graphics.Color.WHITE
    private val tabReorder = TabReorder(
        binding.drawerTabs,
        indicatorColor = { tabIndicatorColor },
        animationMs = { Animations.duration(viewModel.state.value.prefs, it) }
    ) { names ->
        viewModel.setGroupOrder(com.supernova.launcher.data.DrawerGroupType.TAB, names)
    }

    private fun newCellAdapter(): AppDrawerAdapter = AppDrawerAdapter(
        appCatalog = viewModel.appCatalog(),
        decorateIcon = decorateIcon,
        decorateFolderIcon = { icon, folder -> decorateFolderIcon(icon, folder.members) },
        onClick = { view, app -> onAppClick(view, app) },
        onLongPress = onAppLongPress,
        onWebSearch = { onWebSearch(binding.drawerSearch.text?.toString().orEmpty().trim()) },
        onChip = { chip, query -> onChipSearch(chip, query) },
        onFolderClick = { view, folder -> onFolderClick(view, folder.group, folder.members) },
        onFolderLongPress = { view, folder -> onFolderLongPress(view, folder.group, folder.members) }
    ).apply {
        appActions = { this@DrawerController.appActions(it) }
        onFolderTouched = { folder, down -> this@DrawerController.onFolderTouched?.invoke(folder.members.size, down) }
    }

    // The search field's background; mutated in place by applyStyle so the
    // config's radius/fill survive re-styles.
    private val searchPill = GradientDrawable()
    private val drawerBackground = binding.drawerSheet.background.mutate() as GradientDrawable
    private var drawerRadii = ScreenCorners.NONE.drawerRadii(context.dp(FALLBACK_CORNER_DP))

    private val behavior: BottomSheetBehavior<LinearLayout> =
        BottomSheetBehavior.from(binding.drawerSheet).apply {
            isHideable = true
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_HIDDEN
            peekHeight = 0
        }

    // Fires as the sheet starts to open or close, a swipe's close included
    // (and again as a swipe's settles); the activity drives the wallpaper
    // zoom from it, so the two move together.
    var onOpenStateChanged: ((Boolean) -> Unit)? = null

    // What the home views were to a screen reader before an open hid them;
    // empty while they show. Every open and close passes through here.
    private val homeReaderImportance = HashMap<View, Int>()

    // Open, a screen reader reads the drawer alone, and says so: the home
    // screen, its dock and widgets stay laid out behind it, only faded, and
    // its focus reached them. A pull still under the finger is neither (#605).
    private fun openStateChanged(open: Boolean) {
        val sheet = binding.drawerSheet
        if (open) {
            updatePageTitle(entering = sheet.accessibilityPaneTitle == null)
        } else {
            sheet.accessibilityPaneTitle = null
            windowTitle = null
        }
        if (open && homeReaderImportance.isEmpty()) {
            for (view in homeViews) {
                homeReaderImportance[view] = view.importantForAccessibility
                view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        } else if (!open) {
            for ((view, importance) in homeReaderImportance) view.importantForAccessibility = importance
            homeReaderImportance.clear()
        }
        onOpenStateChanged?.invoke(open)
    }

    private val drawerPages = PageAnnouncements()
    var windowTitle: String? = null
        private set

    private fun updatePageTitle(entering: Boolean) {
        val pages = pagerAdapter.pages.size
        val paged = currentStyle == DrawerStyle.PAGED_GRID && binding.drawerPager.visibility == View.VISIBLE
        val page = if (paged && pages > 1) binding.drawerPager.currentItem % pages else null
        val change = drawerPages.select(page, pages, entering)
        if (change == PageAnnouncements.Change.SAME) return
        windowTitle = if (page == null) context.getString(R.string.settings_section_drawer) else {
            context.getString(R.string.drawer_pane_title_page, page + 1, pages)
        }
        binding.drawerSheet.accessibilityPaneTitle = if (page != null && change == PageAnnouncements.Change.TURN) {
            context.getString(R.string.page_desc, page + 1, pages)
        } else windowTitle
    }

    // A folder of this many was touched, or let go of.
    var onFolderTouched: ((Int, Boolean) -> Unit)? = null

    private var populated = false
    private var needsRefresh = false
    // A badge moved while the sheet was closed; the next open rebinds rows.
    private var badgesStale = false
    // Icons re-rendered while the sheet was closed; the list rebinds.
    private var iconsStale = false
    // The field's Date button, if on; each open brings it up to today.
    private var dateButton: android.widget.TextView? = null
    private var suppressFilterEvents = false
    // Mirrors the IME inset so a drag-dismiss knows whether there was a
    // keyboard to take down with the sheet.
    private var imeVisible = false
    // Set when a drag took the keyboard away; the sheet settling back open
    // (rather than dismissing) puts it back.
    private var imeSuspended = false
    private var swipeKeyboard: DrawerImeAnimation? = null
    // A keyboard request still waiting on the field (see showKeyboard): the
    // tries left before it gives up, and until when (uptime ms) a window
    // that had no focus yet may still pick it up when focus arrives.
    private var keyboardTriesLeft = 0
    private var keyboardFocusDeadline = 0L
    private val keyboardRetry = Runnable { tryShowKeyboard() }
    // Checks after an accepted request that the keyboard really came up, and
    // the asks it has left if not (see verifyKeyboard).
    private var keyboardChecksLeft = 0
    private val keyboardCheck = Runnable { verifyKeyboard() }
    private var transition = DrawerTransition.SLIDE_UP
    // Where the open choreography last drew everything (0 = closed, 1 =
    // open); the pull, the slides and the sheet's own drag all feed it. See
    // DrawerOpenCurve.
    private var progress = 0f
        set(value) {
            // Only the display clips the corners when fully open.
            if ((value >= 1f) != (field >= 1f)) {
                drawerBackground.cornerRadii = if (value >= 1f) null else drawerRadii
            }
            field = value
        }
    private var progressAnimator: android.animation.ValueAnimator? = null
    // Last progress the desktop and scrim were drawn at, so a park from an
    // already-closed state leaves views something else may be animating alone.
    private var homeProgress = -1f
    // The drawer's own part of that, and the search window's hold on it
    // (holdHomeForSearch); the desktop is drawn at the larger.
    private var drawerHomeProgress = 0f
    private var searchHold = 0f
    private var searchHoldAnimator: android.animation.ValueAnimator? = null
    private val expansion = DrawerExpansion()
    private var selectedTab: Any? = null
    // The tab showing, by position, so a newly picked one knows which side
    // it slides in from; -1 before the bar has one.
    private var shownTabIndex = -1
    // +1 or -1 while a swipe's tab change is being applied, else 0 (a tap).
    private var swipeDirection = 0
    // Set while a swipe's landing picks the tab: the list is already where
    // the new tab slid in, so it changes in place (TabSwipeDrag).
    private var swipeLanding = false
    // Set while rebuildTabs picks the tab: no change the user made, no slide.
    private var rebuildingTabs = false
    private var renderedTabsKey: String? = null
    private var renderedDefaultTab: String? = null
    private var appliedStyle: List<Any?>? = null
    private var currentStyle = DrawerStyle.VERTICAL_GRID
    // The drawer's search is the search window. With the search controller
    // attached, a query swaps the drawer's list for the shared results view
    // (the top hit, tiles with the match in bold, "Search with") and the
    // field completes inline; an empty field brings the list back. Without
    // it the drawer falls back to filtering its own list.
    var externalSearch: SearchController.DrawerSearch? = null
    private var searchingExternally = false
    private var tabsHiddenForSearch = false
    // Search bar placement, field visibility and the global-on-tap reroute.
    private var homePlacement = SearchBarPlacement.NONE
    private var searchFieldVisible = true
    private var searchGlobalOnTap = false
    // BOTTOM placement: the IME would cover the field (the window never
    // resizes), so while it is up the sheet pads clear of it and the row
    // rests on the keyboard, with the list ending above the row. Below API 30
    // the keyboard's height isn't reported, so a focused field goes to the
    // top of the sheet instead and the rest moves down under it, as at TOP.
    // Moved by translation: taking the row out of the sheet would take the
    // focus, and the keyboard, too.
    private var searchAtBottom = false
    private var keyboardHeight = 0
    private var searchRowLifted = false

    private var tabSwipe: TabSwipeDrag? = null

    // Every press, before it finds its view: a tab swipe's settle still
    // running ends, so a quick second swipe reaches the list (#542).
    fun onPress() {
        tabSwipe?.settle?.end()
    }

    private fun tabPaging(): DrawerTabPaging {
        val prefs = viewModel.state.value.prefs
        return DrawerTabPaging(binding.drawerTabs.tabCount, prefs.drawerTabsNoSwipe, prefs.drawerTabsLoop)
    }

    private fun tabSwipeable(): Boolean {
        if (binding.drawerTabs.visibility != View.VISIBLE || !tabPaging().linked) return false
        return currentStyle != DrawerStyle.PAGED_GRID || binding.drawerSearch.text.isNullOrEmpty()
    }

    // TabSwipeDrag gives a physical side. Match the pager's page order in RTL.
    private fun tabDelta(side: Int): Int {
        val rtl = binding.drawerPager.layoutDirection == View.LAYOUT_DIRECTION_RTL
        return if (currentStyle == DrawerStyle.PAGED_GRID && rtl) -side else side
    }

    private fun canTurnPage(delta: Int): Boolean {
        if (currentStyle != DrawerStyle.PAGED_GRID) return false
        val pager = binding.drawerPager
        return pager.scrollState != androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE ||
            DrawerTabPaging.canPage(pager.currentItem, pagerAdapter.pages.size, delta)
    }

    // The list and the pager (including a single page) share the same tab
    // drag. An empty paged tab shows the list with its empty state.
    private fun attachTabSwipe() {
        // From the first layout on, so the All tab's is known before the
        // first swipe. The header rides in the list in a holder of its own,
        // which is what the list stacks.
        listHeader.addOnLayoutChangeListener { header, _, _, _, _, _, _, _, _ ->
            val holder = header.parent as? View
            if (holder != null && holder.parent === binding.drawerRecycler) recordHeaderHeight(holder.height)
        }
        binding.drawerRecycler.addOnItemTouchListener(
            TabSwipeDrag(
                binding.drawerListContainer,
                object : TabSwipeDrag.Host {
                    override fun swipeable() = tabSwipeable()

                    override fun canPage(delta: Int) = canTurnPage(tabDelta(delta))

                    override fun hasTab(delta: Int) = adjacentTab(delta) != null

                    override fun onOffset(offset: Float) = followTabSwipe(offset)

                    override fun onLanded(delta: Int) {
                        swipeLanding = true
                        selectAdjacentTab(delta)
                        swipeLanding = false
                        // In place either way, also with no change after all
                        // (the bar changed under the finger).
                        slideInTab(0)
                    }

                    override fun animate() = Animations.enabled(viewModel.state.value.prefs)

                    override fun onMoving(moving: Boolean) {
                        if (moving) {
                            // A tap's slide-in cut short leaves its fade and
                            // layer, which would clip the neighbour beside it.
                            binding.drawerListContainer.alpha = 1f
                            binding.drawerListContainer.setLayerType(View.LAYER_TYPE_NONE, null)
                        }
                        showFastScroller(!moving)
                    }

                    // A sheet already on the move stays with the finger.
                    override fun holdSheet(hold: Boolean) {
                        behavior.isDraggable = !hold || behavior.state == BottomSheetBehavior.STATE_DRAGGING
                    }

                    override fun closeOnFling(rv: RecyclerView): (() -> Unit)? {
                        val atTop = rv === binding.drawerRecycler && !rv.canScrollVertically(-1)
                        val settled = isExpanded && !isClosing && !isPulling && progressAnimator == null
                        val search = pullToSearch || searchOver || searchingExternally
                        if (!atTop || !settled || search) return null
                        return { behavior.state = BottomSheetBehavior.STATE_HIDDEN }
                    }

                    override fun putSheetBack() {
                        if (behavior.state != BottomSheetBehavior.STATE_DRAGGING) return
                        // The list's scroll ends first: its end settles the
                        // sheet closed, and this turns it round.
                        binding.drawerRecycler.stopNestedScroll(androidx.core.view.ViewCompat.TYPE_TOUCH)
                        behavior.state = BottomSheetBehavior.STATE_EXPANDED
                    }
                }
            ).also {
                tabSwipe = it
                (binding.drawerPager.getChildAt(0) as? RecyclerView)?.addOnItemTouchListener(it)
            }
        )
    }

    // The neighbouring tab's list, beside the drawer's while a swipe moves
    // it, so the tab comes in with the finger the way a home page does. A
    // list of its own in the list's container, a width to that side; the
    // sheet stops clipping the container meanwhile, so it shows there.
    private var peekList: EdgeFadeRecyclerView? = null
    private var peekAdapter: AppDrawerAdapter? = null
    private var peekIndex = -1
    private var peekDelta = 0
    // The All tab's list header height (top row, sort strip), as last laid
    // out: with no snapshot of it, the neighbour's list starts that far
    // down, so its apps sit where they will once the tab lands.
    private var allHeaderPx = 0

    private fun followTabSwipe(offset: Float) {
        val container = binding.drawerListContainer
        val delta = if (offset < 0) 1 else -1
        val next = if (offset == 0f) null else adjacentTab(delta)
        if (next == null) {
            hideTabPeek()
            return
        }
        val peek = showTabPeek(next, tabDelta(delta))
        peek.translationX = delta * container.width.toFloat()
        moveTabIndicator(next, abs(offset) / container.width.coerceAtLeast(1))
    }

    private fun showTabPeek(index: Int, delta: Int): EdgeFadeRecyclerView {
        val peek = peekList ?: newTabPeek()
        binding.drawerSheet.clipChildren = false
        // Two looping tabs can show different pages of the same neighbour.
        if (index != peekIndex || delta != peekDelta || peek.visibility != View.VISIBLE) {
            peekIndex = index
            peekDelta = delta
            bindTabPeek(peek, binding.drawerTabs.getTabAt(index)?.tag, delta)
            peek.visibility = View.VISIBLE
        }
        return peek
    }

    private fun hideTabPeek() {
        val peek = peekList ?: return
        if (peek.isGone) return
        peek.visibility = View.GONE
        peekIndex = -1
        binding.drawerSheet.clipChildren = true
        // The bar's indicator back under the selected tab.
        val tabs = binding.drawerTabs
        if (tabs.selectedTabPosition >= 0) tabs.setScrollPosition(tabs.selectedTabPosition, 0f, false)
    }

    private fun newTabPeek(): EdgeFadeRecyclerView {
        val recycler = binding.drawerRecycler
        val peek = EdgeFadeRecyclerView(context).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            clipToPadding = false
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            // Only ever looked at: the touch stays with the drawer's list.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            visibility = View.GONE
        }
        val adapter = newCellAdapter()
        peek.adapter = adapter
        // Spare tiles made while the drawer is idle, so the neighbour doesn't
        // inflate a screenful on a swipe's first frame. A pool of its own:
        // a tile belongs to the adapter that made it.
        val columns = columnCount(viewModel.state.value.prefs)
        adapter.sizePool(peek.recycledViewPool, columns)
        adapter.prefillPool(peek, columns)
        binding.drawerListContainer.addView(peek, binding.drawerListContainer.indexOfChild(recycler) + 1)
        peekList = peek
        peekAdapter = adapter
        return peek
    }

    // The All tab's header as it last showed, drawn as the neighbour's: the
    // header is one view, and while another tab shows its top row is gone.
    private var allHeaderSnapshot: android.graphics.Bitmap? = null
    private val peekHeader by lazy {
        android.widget.ImageView(context).apply {
            scaleType = android.widget.ImageView.ScaleType.MATRIX
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    // Taken as the All tab is left; kept as it was when it had scrolled
    // out of sight.
    private fun snapshotAllHeader() {
        val holder = listHeader.parent as? View ?: return
        if (holder.parent !== binding.drawerRecycler || holder.width <= 0 || holder.height <= 0) return
        val reuse = allHeaderSnapshot?.takeIf { it.width == holder.width && it.height == holder.height }
        val bitmap = reuse ?: createBitmap(holder.width, holder.height)
        bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
        holder.draw(android.graphics.Canvas(bitmap))
        allHeaderSnapshot = bitmap
    }

    private fun recordHeaderHeight(px: Int) {
        if (selectedTab == null) allHeaderPx = px
    }

    // The sort strip the neighbour's list draws over its apps. A group
    // tab's header is only that strip (the top row is the All tab's), and
    // the drawer's own is one view, in its list. Room left for it instead
    // came from the last laid-out header height, which a same-height header
    // never reported: the tab came in flush at the top and the strip
    // pushed its apps down once it landed (#464).
    private val peekSortBars by lazy {
        DrawerSortBars(context, View(context), viewModel).apply {
            listBar.layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    // Whether the All tab's header holds the top row (updateFrequentRow).
    private fun allTopRowShows(prefs: LauncherPrefs): Boolean =
        prefs.drawerFrequentRow && viewModel.recentApps(columnCount(prefs)).isNotEmpty()

    // The header a tab's list shows when it is at most the sort strip: any
    // group tab, and the All tab without its top row. Null for no strip.
    private fun peekStrip(prefs: LauncherPrefs): View? {
        if (!prefs.drawerSortButtons || !binding.drawerSearch.text.isNullOrBlank()) return null
        peekSortBars.show(prefs, topRow = false, list = true)
        peekSortBars.applyColors(Styles.resolve(context, prefs).of(SurfaceId.DRAWER).text)
        return peekSortBars.listBar
    }

    // The neighbour's header and the room left over it: the All tab's
    // header from its snapshot, else room for its top row; otherwise the
    // sort strip, drawn.
    private fun bindPeekHeader(adapter: AppDrawerAdapter, tab: Any?, prefs: LauncherPrefs): Int {
        val snapshot = allHeaderSnapshot.takeIf { tab == null && allHeaderPx > 0 && it?.height == allHeaderPx }
        if (snapshot != null) {
            peekHeader.setImageBitmap(snapshot)
            // The holder it rides in is a FrameLayout, which measures with
            // margins.
            peekHeader.layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, snapshot.height
            )
        }
        val roomForTopRow = snapshot == null && tab == null && allTopRowShows(prefs)
        adapter.setHeader(
            when {
                snapshot != null -> peekHeader
                roomForTopRow -> null
                else -> peekStrip(prefs)
            }
        )
        return if (roomForTopRow) allHeaderPx else 0
    }

    // The swipe preview and the selected tab must start at the same row.
    private fun bindTabPeek(peek: EdgeFadeRecyclerView, tab: Any?, delta: Int) {
        val prefs = viewModel.state.value.prefs
        val list = binding.drawerRecycler
        val adapter = peekAdapter ?: return
        val paged = currentStyle == DrawerStyle.PAGED_GRID
        val columns = if (currentStyle == DrawerStyle.VERTICAL_LIST) 1 else columnCount(prefs)
        val header = if (paged) 0 else bindPeekHeader(adapter, tab, prefs)
        peek.setPadding(list.paddingLeft, list.paddingTop + header, list.paddingRight, list.paddingBottom)
        peek.fadeTop = list.fadeTop
        peek.fadeBottom = list.fadeBottom
        if (paged) {
            adapter.setHeader(null)
            configurePage(adapter, columns)
        } else {
            adapter.displayMode = this.adapter.displayMode
            adapter.tileWidthPx = this.adapter.tileWidthPx
            adapter.tileHeightPx = this.adapter.tileHeightPx
            adapter.tileContentPx = this.adapter.tileContentPx
            adapter.tileCompactPx = this.adapter.tileCompactPx
            lastDisplay?.let { adapter.setDisplay(it.first, it.second, it.third) }
        }
        val manager = peek.layoutManager as? DrawerLayoutManager
        if (manager == null || manager.spanCount != columns) {
            peek.layoutManager = DrawerLayoutManager(context, columns).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int): Int = adapter.spanSizeAt(position, spanCount)
                }
            }
        }
        val content = tabContent(tab, prefs)
        adapter.emptyState = content.emptyState
        adapter.submit(content.apps, content.folders, prefs.drawerFoldersFirst, listOrder(prefs), replace = true)
        if (paged) {
            val pages = adapter.items().chunked(pageRows(prefs) * columns)
            adapter.submitPage(pages.getOrNull(DrawerTabPaging.landingPage(pages.size, delta)).orEmpty())
            peek.scrollToPosition(0)
        } else {
            restoreTabList(peek, tab)
        }
    }

    // The bar's indicator slides with the swipe, as a pager's tabs do, and
    // stays put for a wrap past the end (Loop tabs).
    private fun moveTabIndicator(next: Int, fraction: Float) {
        val tabs = binding.drawerTabs
        val current = tabs.selectedTabPosition
        if (current < 0 || abs(next - current) != 1) return
        val f = fraction.coerceIn(0f, 1f)
        if (next > current) {
            tabs.setScrollPosition(current, f, false)
        } else {
            tabs.setScrollPosition(next, 1f - f, false)
        }
    }

    // The tab that way from the selected one, or null at an end with Loop
    // tabs off.
    private fun adjacentTab(side: Int): Int? {
        val delta = tabDelta(side)
        // A drag can reverse after leaving a page edge.
        if (canTurnPage(delta)) return null
        return tabPaging().adjacent(binding.drawerTabs.selectedTabPosition, delta)
    }

    private fun selectAdjacentTab(delta: Int) {
        val next = adjacentTab(delta) ?: return
        // The swipe's own way, so a wrap still slides in from the side the
        // finger came from rather than from the far end.
        swipeDirection = tabDelta(delta)
        binding.drawerTabs.getTabAt(next)?.select()
    }

    // A tab the user switches to slides in from its side and fades up:
    // from the right for a later tab (or a swipe left), from the left for
    // an earlier one. Not while the drawer is still opening, a query
    // filters the list, or Super Launcher's animations are off.
    //
    // A swipe's tab (TabSwipeDrag) has already slid in beside the list: the
    // list takes its place and the neighbour goes.
    private fun slideInTab(direction: Int) {
        val prefs = viewModel.state.value.prefs
        val list = binding.drawerListContainer
        list.animate().cancel()
        val filtering = searchingExternally || binding.drawerSearch.text?.isNotEmpty() == true
        val still = !Animations.enabled(prefs) || progress < 1f || list.width == 0
        val inPlace = swipeLanding || direction == 0
        if (inPlace || still || filtering) {
            list.translationX = 0f
            list.alpha = 1f
            list.setLayerType(View.LAYER_TYPE_NONE, null)
            hideTabPeek()
            showFastScroller(true)
            return
        }
        showFastScroller(false)
        // A layer for the fade: without one, every frame drew the whole list
        // offscreen (about 20ms a frame on the Samsung).
        list.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        list.translationX = direction * list.width * TAB_SLIDE_FRACTION
        list.alpha = 0f
        list.animate().setDuration(Animations.duration(prefs, TAB_SLIDE_MS))
            .setInterpolator(Motion.OUT)
            .translationX(0f).alpha(1f)
            .withEndAction {
                list.setLayerType(View.LAYER_TYPE_NONE, null)
                showFastScroller(true)
            }
            .start()
    }

    // The fast scrollbar rides in the list's container, so a tab's slide
    // would carry it sideways: gone while the list moves, back once it is
    // in place.
    private fun showFastScroller(show: Boolean) {
        val scroller = binding.drawerFastScroller
        scroller.animate().cancel()
        if (show) {
            scroller.animate().alpha(1f).setInterpolator(Motion.OUT)
                .setDuration(Animations.duration(viewModel.state.value.prefs, FAST_SCROLLER_FADE_MS))
                .start()
        } else {
            scroller.alpha = 0f
        }
    }

    // Pulling past either end opens the search window over the drawer.
    private var pullToSearch = false

    // The search window is up over the drawer (pull to search), or has just
    // gone and its keyboard is still on its way down. That keyboard is the
    // window's: the drawer kept making room for it, and its list and search
    // row jumped under the window and back as it went (#619).
    private var searchOver = false
    private var searchLeaving = false

    fun coverWithSearch(covered: Boolean) {
        if (covered == searchOver) return
        searchOver = covered
        searchLeaving = !covered
        // Keep the tab and scroll position for Back, but don't draw a second
        // grid through translucent search results or let it take reader focus.
        val sheet = binding.drawerSheet
        if (isVisible && !isClosing) {
            sheet.alpha = if (covered) 0f else 1f
        }
        sheet.importantForAccessibility = if (covered) {
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        } else {
            View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
    }

    private fun attachPullToSearch() {
        binding.drawerRecycler.addOnItemTouchListener(newPullToSearchListener())
    }

    // Observe before the parent pager can intercept a diagonal move and
    // cancel the page's close listener. Always deliver the lift to release it.
    private val pageGuard = PageSwipeGuard(binding.drawerPager, drawer = true) {
        windowTitle != null && binding.drawerPager.isShown && !isClosing
    }

    fun onPageTouch(event: MotionEvent) = pageGuard.onTouch(event)

    // The paged style's swipe down to close. The sheet behavior closes the
    // other styles through their list's nested scrolls, but a page doesn't
    // scroll, and the behavior's own grab never finds the sheet under the
    // finger (the full-screen drag layer sits above it), so a swipe down on
    // the pages left the drawer open. Once a drag reads as down, the page
    // hands it to the sheet as a close pull (beginClosePull). A pull that
    // turns sideways goes back.
    // Lint can't follow the tracker into finish(), which recycles it on
    // every lift and cancel.
    @android.annotation.SuppressLint("Recycle")
    private fun newPageSwipeClose(): RecyclerView.OnItemTouchListener {
        // The slop the other styles' sheet starts at: at half of it, the dip
        // a page swipe can start with closed the drawer (#427). Zoom and Fade
        // close outright, with nothing to take back, so they wait until the
        // drag is as long as one that turns the page.
        val config = android.view.ViewConfiguration.get(context)
        val slop = config.scaledTouchSlop
        val outrightSlop = config.scaledPagingTouchSlop
        var downX = 0f
        var downY = 0f
        var pulling = false
        var velocity: android.view.VelocityTracker? = null
        // In screen coordinates: the page rides down with the sheet, so in
        // its own the finger hardly moves and every lift read as no fling.
        fun track(e: MotionEvent) {
            val screen = MotionEvent.obtain(e)
            screen.setLocation(e.rawX, e.rawY)
            velocity?.addMovement(screen)
            screen.recycle()
        }
        fun finish(rv: RecyclerView, cancelled: Boolean) {
            val tracker = velocity
            tracker?.computeCurrentVelocity(VELOCITY_UNITS_MS)
            if (pulling) endPull(tracker?.yVelocity ?: 0f, cancelled)
            pulling = false
            tracker?.recycle()
            velocity = null
            rv.parent?.requestDisallowInterceptTouchEvent(false)
        }
        return object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX
                        downY = e.rawY
                        pulling = false
                        velocity?.recycle()
                        velocity = android.view.VelocityTracker.obtain()
                        track(e)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        track(e)
                        val dx = e.rawX - downX
                        val dy = e.rawY - downY
                        val closeSlop = if (transition == DrawerTransition.SLIDE_UP) slop else outrightSlop
                        val vertical = PageSwipeGuard.isVerticalSwipe(dx, dy, closeSlop.toFloat(), pageGuard.exploring)
                        if (dy > closeSlop && vertical == true) {
                            // Keep a downward pull with the page until
                            // search or the sheet takes the lift.
                            pulling = !pullToSearch && beginClosePull()
                            if (pulling || pullToSearch) rv.parent?.requestDisallowInterceptTouchEvent(true)
                            if (pulling) pullTo(-dy)
                            return pulling
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finish(rv, cancelled = false)
                }
                return false
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
                track(e)
                when (e.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - downX
                        val dy = e.rawY - downY
                        if (pulling &&
                            PageSwipeGuard.isVerticalSwipe(dx, dy, slop.toFloat(), pageGuard.exploring) == false
                        ) {
                            // The page keeps the touch until the lift. Let
                            // go of now, the hidden widget sheet (edit
                            // mode's) could take it and slide up.
                            pulling = false
                            endPull(0f)
                        }
                        if (pulling) pullTo(-dy)
                    }
                    MotionEvent.ACTION_UP -> finish(rv, cancelled = false)
                    MotionEvent.ACTION_CANCEL -> finish(rv, cancelled = true)
                }
            }

            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
        }
    }

    private fun canPullToSearch(): Boolean {
        val settled = isExpanded && !isPulling && !isClosing && progressAnimator == null
        return pullToSearch && settled && !searchOver && !searchingExternally
    }

    // Each page has its own list and anchors. Observe without intercepting
    // so the list can scroll and a tab or page swipe can still take over.
    private fun newPullToSearchListener(): RecyclerView.OnItemTouchListener {
        val threshold = binding.root.resources.displayMetrics.density * PULL_TO_SEARCH_DP
        val pull = DrawerSearchPull(threshold)
        return object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                val action = e.actionMasked
                when (action) {
                    MotionEvent.ACTION_DOWN -> {
                        pull.start(canPullToSearch())
                        // The sheet can also grab a finger that leaves the
                        // list's bounds. Pages wait for direction first.
                        if (pull.active && rv === binding.drawerRecycler) {
                            rv.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                    }
                    MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> pull.cancel()
                }
                if (!pull.active) return false
                val atTop = !rv.canScrollVertically(-1)
                if (atTop && action == MotionEvent.ACTION_MOVE) {
                    // Before the sheet's nested pre-scroll can move it or
                    // dismiss the keyboard. Only this touch is detached.
                    rv.stopNestedScroll(androidx.core.view.ViewCompat.TYPE_TOUCH)
                }
                pull.update(e.rawX, e.rawY, atTop, atBottom = !rv.canScrollVertically(1))
                if (action == MotionEvent.ACTION_UP && pull.release() && canPullToSearch()) onPullSearch()
                return false
            }
        }
    }

    // The list enters DRAGGING even when the sheet consumes the whole
    // gesture. Only dismiss the keyboard independently if rows actually move.
    private fun newScrollKeyboardHider(): RecyclerView.OnScrollListener =
        object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0 && rv.scrollState == RecyclerView.SCROLL_STATE_DRAGGING &&
                    binding.drawerSearch.hasFocus()
                ) {
                    hideKeyboard()
                }
            }
        }

    // Edge-to-edge: the sheet's background runs under the system bars while
    // everything inside it pads clear of them. Re-applied from applyStyle too,
    // because which edge the search row and tab bar sit on decides who carries
    // the bottom inset.
    private var barInsets: androidx.core.graphics.Insets = androidx.core.graphics.Insets.NONE

    // The activity pushes the window insets it resolves here directly. The
    // sheet's own listener below is left in place, but a listener installed
    // on the CoordinatorLayout root replaces that ViewGroup's dispatch to its
    // children, so the sheet cannot rely on being told: in landscape that
    // left the last column of icons running under a side navigation bar.
    fun setSystemInsets(insets: androidx.core.graphics.Insets, corners: ScreenCorners) {
        drawerRadii = corners.drawerRadii(context.dp(FALLBACK_CORNER_DP))
        if (progress < 1f) drawerBackground.cornerRadii = drawerRadii
        if (insets == barInsets) return
        barInsets = insets
        applyInsetPadding()
        // The column count is derived from the width the sheet is left with.
        appliedStyle = null
        applyStyle(viewModel.state.value.prefs)
    }

    // Swaps the drawer's list (grid or pager, and the tab bar) for the search
    // results and back.
    private fun showSearchResults(show: Boolean) {
        if (show == searchingExternally) return
        searchingExternally = show
        binding.drawerSearchResults.visibility = if (show) View.VISIBLE else View.GONE
        applyListVisibility()
        if (show) {
            if (binding.drawerTabs.visibility == View.VISIBLE) {
                tabsHiddenForSearch = true
                binding.drawerTabs.visibility = View.GONE
            }
        } else if (tabsHiddenForSearch) {
            tabsHiddenForSearch = false
            binding.drawerTabs.visibility = View.VISIBLE
        }
        updatePrivateBar()
        updateWorkViews()
        // Hiding the recents header before hiding the grid shifts all its
        // rows up for a frame and changes the scroll position on return.
        updateFrequentRow()
        updateFastScrollerVisibility()
    }

    // Exactly one of the three lists shows: the results while searching,
    // else the pager for the paged style, else the grid.
    private fun applyListVisibility() {
        val paged = currentStyle == DrawerStyle.PAGED_GRID
        // A paged drawer with nothing to page (an empty tab, no matches)
        // shows the flat list, where the empty state and the search rows live.
        val pagedEmpty = paged && adapter.items().isEmpty()
        binding.drawerRecycler.visibility =
            if (searchingExternally || (paged && !pagedEmpty)) View.GONE else View.VISIBLE
        binding.drawerPager.visibility =
            if (!searchingExternally && paged && !pagedEmpty) View.VISIBLE else View.GONE
    }

    private fun liftSearchRow() {
        val lifted = searchAtBottom && binding.drawerSearch.hasFocus() &&
            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R
        if (lifted == searchRowLifted) return
        searchRowLifted = lifted
        applyInsetPadding()
    }

    private fun positionSearchRow() {
        val row = binding.drawerSearchRow
        val lift = if (searchRowLifted) (barInsets.top - row.top).toFloat() else 0f
        val home = morphSource
        // A bottom field stays near the foot of the screen as the sheet
        // rises behind it. Recompute when the keyboard lays the row out.
        row.translationY = if (home != null && searchAtBottom) {
            val closed = home.top - sheetHeight() - row.top - binding.drawerSearchField.top
            closed + (lift - closed) * progress
        } else lift
        clipAboveSearchRow(home != null && searchAtBottom && !searchRowLifted)
    }

    private var clippingForBar = false
    private val barClip = Rect()

    // The list is still laid out to the row's final position. Keep the
    // moving bar clear of icons and tabs until the sheet catches up.
    private fun clipAboveSearchRow(floating: Boolean) {
        if (!floating && !clippingForBar) return
        clippingForBar = floating
        val sheet = binding.drawerSheet
        val row = binding.drawerSearchRow
        for (i in 0 until sheet.childCount) {
            val child = sheet.getChildAt(i)
            if (child === row) continue
            val bottom = (row.y - child.top).roundToInt()
            barClip.set(0, 0, child.width, bottom.coerceAtLeast(0))
            child.clipBounds = if (floating && bottom < child.height) barClip else null
        }
    }

    // Whether the list is the sheet's top child, nothing shown above it.
    private fun listOnTop(): Boolean {
        val sheet = binding.drawerSheet
        for (i in 0 until sheet.indexOfChild(binding.drawerListContainer)) {
            if (sheet.getChildAt(i).visibility == View.VISIBLE) return false
        }
        return !searchRowLifted
    }

    private var appliedListOnTop = false

    private fun applyInsetPadding() {
        val rowBelowList = searchAtBottom && !searchRowLifted
        val keyboardInset = if (rowBelowList) keyboardHeight else 0
        // A row resting at the bottom takes the navigation bar's inset itself,
        // unless the keyboard, which covers that bar, is under it.
        val rowOnNavBar = rowBelowList && keyboardInset == 0
        val listInset = if (rowBelowList) 0 else barInsets.bottom
        val liftedRow = if (searchRowLifted) context.dp(SEARCH_ROW_HEIGHT_DP) else 0
        // The drawer's own padding settings: the sides pull the columns in,
        // top and bottom the rows (the share-out in refreshGridRows and the
        // page cut in pageRows both measure inside it).
        val prefs = viewModel.state.value.prefs
        val sidePad = context.dp(prefs.drawerPaddingH)
        val (topPad, bottomPad) = placeTabsInPadding(context.dp(prefs.drawerPaddingV))
        val sheet = binding.drawerSheet
        // With nothing above it, the list runs up under the status bar and
        // comes to rest below it, as at the bottom (#513). Anything above the
        // list keeps the sheet's own room for the bar.
        val listOnTop = listOnTop()
        appliedListOnTop = listOnTop
        val listTopInset = if (listOnTop) barInsets.top else 0
        binding.drawerSheet.setPadding(
            barInsets.left,
            if (listOnTop) 0 else barInsets.top + liftedRow,
            barInsets.right,
            keyboardInset
        )
        // The results pad past a keyboard that covers them (the field at the
        // top), so their last rows scroll up above it: a list that nearly
        // fit couldn't be dragged otherwise (#284, #594). A field at the
        // bottom already sits the sheet above it.
        val resultsInset = if (rowBelowList) listInset else maxOf(listInset, keyboardHeight)
        val listTop = topPad + listTopInset
        binding.drawerSearchResults.setPadding(0, listTop, 0, context.dp(18) + resultsInset)
        // clipToPadding is false, so the list scrolls under the navigation bar
        // and comes to rest above it.
        binding.drawerRecycler.setPadding(
            sidePad,
            listTop,
            sidePad,
            context.dp(18) + listInset + bottomPad
        )
        // A page doesn't scroll, so the paged style keeps its pages where the
        // list comes to rest, and cuts them to fit there (syncPages). The
        // sides pad each page instead (PageHolder), so a page effect still
        // runs edge to edge.
        binding.drawerPager.setPadding(0, listTop, 0, context.dp(18) + listInset + bottomPad)
        // Rows fade out towards both ends of the list. The bottom fade takes
        // in the navigation bar the list scrolls under, so a row is all but
        // gone by the time it is behind the buttons.
        for (list in listOf(binding.drawerRecycler, binding.drawerSearchResults)) {
            list.fadeTop = context.dp(LIST_FADE_DP) + listTopInset
            list.fadeBottom = context.dp(LIST_FADE_DP) + listInset
        }
        binding.drawerFastScroller.setPadding(
            0,
            context.dp(12) + topPad + listTopInset,
            0,
            context.dp(12) + listInset + bottomPad
        )
        // The 56dp field: 16dp over it, 12dp under it.
        binding.drawerSearchRow.setPadding(
            context.dp(16),
            context.dp(16),
            context.dp(16),
            context.dp(12) + if (rowOnNavBar) barInsets.bottom else 0
        )
        val tabsAtBottom = sheet.indexOfChild(binding.drawerTabs) == sheet.childCount - 1
        binding.drawerTabs.setPadding(0, 0, 0, if (tabsAtBottom) barInsets.bottom else 0)
    }

    // A tab bar at either end moves in with the apps (#353): the vertical
    // padding sits outside the bar, between it and the search row or the
    // screen edge, and the list drops its own padding on that side. Returns
    // the list's top and bottom padding.
    private fun placeTabsInPadding(endPad: Int): Pair<Int, Int> {
        val tabs = binding.drawerTabs
        val sheet = binding.drawerSheet
        val shown = tabs.visibility == View.VISIBLE
        val below = sheet.indexOfChild(tabs) > sheet.indexOfChild(binding.drawerListContainer)
        (tabs.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            val top = if (below) 0 else endPad
            val bottom = if (below) endPad else 0
            if (lp.topMargin != top || lp.bottomMargin != bottom) {
                lp.topMargin = top
                lp.bottomMargin = bottom
                tabs.layoutParams = lp
            }
        }
        spaceTopRow(underTabs = shown && !below)
        return Pair(if (shown && !below) 0 else endPad, if (shown && below) 0 else endPad)
    }

    // Under a tab bar the top row keeps as much room above its icons as it
    // has between its labels and the rule under it; its own padding alone
    // left them close to the tabs. The search field brings its own room.
    private fun spaceTopRow(underTabs: Boolean) {
        val row = binding.drawerFrequentRow
        val lp = row.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val top = if (underTabs) context.resources.getDimensionPixelSize(R.dimen.space_ms) else 0
        if (lp.topMargin == top) return
        lp.topMargin = top
        row.layoutParams = lp
    }

    // The recents row scrolls away with the app list rather than sitting
    // fixed above it, so the row and its hairline ride as the list's first,
    // full-width item. The paged style has no scrolling list; there they
    // stay put above the pages. Built with the controller, before init: taken
    // out of the sheet on first use instead, as it once was, that could land
    // inside the sheet's view-state restore and crash it.
    // The sort picker rides in the same header, with the hairline, over the
    // list.
    private val sortBars = DrawerSortBars(context, binding.drawerFrequentDivider, viewModel)

    private val listHeader: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        binding.drawerSheet.removeView(binding.drawerFrequentRow)
        addView(binding.drawerFrequentRow)
        addView(sortBars.listBar)
    }

    // The private space's header at the end of the list while the tab bar
    // is off (privateSectionActive); the list holds it, as it does the
    // header above.
    // Inflated without a parent: the recycler has no layout manager yet to
    // make its layout params.
    private val privateSection =
        com.supernova.launcher.databinding.ViewDrawerPrivateSectionBinding.inflate(
            android.view.LayoutInflater.from(context)
        ).apply {
            root.layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

    // Unlocked from the section: the list goes down to the space's apps
    // once they arrive.
    private var revealPrivateSection = false

    init {
        drawerBackground.cornerRadii = drawerRadii
        binding.drawerSearchField.background = searchPill
        binding.drawerRecycler.clipToPadding = false
        // Park once laid out: the first layout measures the sheet (column
        // counts read its width), then it waits expanded-and-GONE for the
        // first open or pull.
        binding.drawerSheet.doOnLayout {
            if (!isVisible && !isPulling && binding.drawerSheet.visibility == View.VISIBLE) parkSheet()
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.drawerSheet) { _, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout()
            )
            if (bars != barInsets) {
                barInsets = bars
                applyInsetPadding()
            }
            insets
        }
        binding.drawerRecycler.adapter = adapter
        // Full-list rebinds shouldn't cross-fade every tile. The view cache
        // stays at its default: a cached tile serves only its own position
        // again, so a deep one (24) held the tiles a fling scrolled away
        // back from the pool, and the rows coming in inflated new ones.
        binding.drawerRecycler.itemAnimator = null
        binding.drawerRecycler.addOnScrollListener(newScrollKeyboardHider())
        watchGridHeight()
        // Pages are cut to the pager's height (syncPages), which can change
        // after the cut; posted, so the re-cut isn't made inside a layout.
        // Their rows share out the height inside its padding, so any change
        // to that (a padding setting, an inset) re-cuts them too.
        binding.drawerPager.addOnLayoutChangeListener { pager, _, _, _, _, _, _, _, _ ->
            val inner = pager.height - pager.paddingTop - pager.paddingBottom
            if (currentStyle != DrawerStyle.PAGED_GRID || inner <= 0 || inner == cutHeight) {
                return@addOnLayoutChangeListener
            }
            pager.post {
                val now = pager.height - pager.paddingTop - pager.paddingBottom
                if (currentStyle == DrawerStyle.PAGED_GRID && now != cutHeight) syncPages()
            }
        }
        // The top row takes one app per grid column, counted from the sheet's
        // width. A rotation reaches the row before the sheet's new layout, so
        // it kept the old count (five portrait columns stretched over a
        // landscape row); a change of width counts again.
        binding.drawerSheet.addOnLayoutChangeListener { sheet, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left == oldRight - oldLeft) return@addOnLayoutChangeListener
            sheet.post { updateFrequentRow() }
        }
        // A page effect leaves the pages out of view see-through, kept so in
        // the pager's cache; with the effect gone nothing put them back, and a
        // page swiped to came up blank (as on the home screen, #374).
        (binding.drawerPager.getChildAt(0) as? RecyclerView)?.addOnChildAttachStateChangeListener(
            object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    if (appliedPageEffect == ScrollEffect.NONE) PageTransformers.resetTransforms(view)
                }

                override fun onChildViewDetachedFromWindow(view: View) = Unit
            }
        )
        // Paging is the paged style's scrolling, so it does the same.
        binding.drawerPager.registerOnPageChangeCallback(
            object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
                // Open, a screen reader says the new page (#613).
                override fun onPageSelected(position: Int) {
                    val sheet = binding.drawerSheet
                    if (sheet.accessibilityPaneTitle != null) {
                        updatePageTitle(entering = false)
                    }
                }

                override fun onPageScrollStateChanged(state: Int) {
                    if (state == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_DRAGGING &&
                        binding.drawerSearch.hasFocus()
                    ) {
                        hideKeyboard()
                    }
                    // A swipe can take a spare page; the next is built now.
                    if (state == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE && spareTiles > 0) {
                        stockSparePages(spareTiles)
                    }
                }
            }
        )
        PageTransformers.attachImmediateJumpSync(binding.drawerPager)
        attachTabSwipe()
        attachPullToSearch()
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.drawerSearchRow) { row, insets ->
            val raw = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom
            if (raw == 0) searchLeaving = false
            // The search window's keyboard, not one for the drawer's field.
            val windowKeyboard = (searchOver || searchLeaving) && !binding.drawerSearch.hasFocus()
            val ime = if (windowKeyboard) 0 else raw
            imeVisible = ime > 0
            // A quick Back can hide the keyboard before the first verification.
            // Once it appeared, a later dismissal must stick.
            if (imeVisible && keyboardChecksLeft > 0) {
                keyboardChecksLeft = 0
                binding.drawerSearch.removeCallbacks(keyboardCheck)
            }
            if (ime != keyboardHeight) {
                keyboardHeight = ime
                applyInsetPadding()
            }
            insets
        }
        // ime() insets only report from API 30 on, so a focused field stands
        // in for them below that (the lift is a no-op from 30 on).
        binding.drawerSearch.setOnFocusChangeListener { _, _ -> liftSearchRow() }
        binding.drawerSheet.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> positionSearchRow() }
        // A bar shown or hidden above the list (the tab bar while searching,
        // the private space or work bar, the top row) moves who sits under
        // the status bar: the list, or that bar.
        binding.drawerSheet.addOnLayoutChangeListener { sheet, _, _, _, _, _, _, _, _ ->
            if (listOnTop() != appliedListOnTop) sheet.post(::applyInsetPadding)
        }
        // The lifted row is drawn in the padding that makes room for it.
        binding.drawerSheet.clipToPadding = false
        // The search results keep the keyboard up under a drag, as the
        // reference launcher's search does: they pad past it, so the rows
        // behind it (the Search with engines last) scroll up into reach while
        // typing (#594). The app list still sends it away.
        binding.drawerSearch.doAfterTextChanged { text ->
            if (suppressFilterEvents) return@doAfterTextChanged
            val query = text?.toString().orEmpty()
            val external = externalSearch
            if (external != null) {
                // Keep the grid or the last complete list in place until
                // this query can replace it in one layout pass.
                if (query.isBlank()) showSearchResults(false)
                external.query(query) { showSearchResults(true) }
            } else {
                adapter.filter(query)
                syncPages()
                updateFastScrollerVisibility()
                updateFrequentRow()
            }
        }
        // Global-on-tap mode makes the field non-focusable, so the tap never
        // reaches the IME; the click routes to the global overlay instead.
        binding.drawerSearch.setOnClickListener {
            if (searchGlobalOnTap) onGlobalSearch() else showKeyboard()
        }
        // The field is one text line tall inside the 56dp pill, so a tap on
        // the pill around it, or on the magnifier, landed on nothing and
        // brought no keyboard (#169). The whole pill answers like the field.
        // The pill's buttons take their own taps.
        binding.drawerSearchField.setOnClickListener {
            if (searchGlobalOnTap) onGlobalSearch() else showKeyboard()
        }
        // A long press on the pill, or on the field while it is empty, opens
        // the bar's menu (#217). With text in the field the press stays the
        // system's: word selection, copy, cut.
        binding.drawerSearchField.setOnLongClickListener { onSearchBarLongPress(it); true }
        binding.drawerSearch.setOnLongClickListener {
            if (!binding.drawerSearch.text.isNullOrEmpty()) return@setOnLongClickListener false
            onSearchBarLongPress(binding.drawerSearchField)
            true
        }
        // A keyboard asked for while the window had no focus (#165) goes up
        // once focus arrives. So does one the window got focus back on
        // shortly after the ask: the window is adjustNothing, and a window
        // that regains focus without resizing has the system take its
        // keyboard down (#225). Kept on the tree only while the field is in
        // a window, like every tree listener here.
        val focusWatch = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && keyboardFocusDeadline > 0L) {
                val inTime = SystemClock.uptimeMillis() <= keyboardFocusDeadline
                keyboardFocusDeadline = 0L
                if (inTime) {
                    cancelKeyboardRequest()
                    keyboardTriesLeft = KEYBOARD_TRIES
                    binding.drawerSearch.post(keyboardRetry)
                }
            }
        }
        binding.drawerSearch.watchTreeWhileInWindow(
            add = { addOnWindowFocusChangeListener(focusWatch) },
            remove = { removeOnWindowFocusChangeListener(focusWatch) },
        )
        // The behavior hangs its own keyboard animation on the sheet at its
        // first layout, and that sets the sheet's translation on every frame
        // the keyboard moves: to nothing here, as the sheet keeps clear of
        // the keyboard by padding (its insets listener). It wiped the
        // translation that holds Zoom and Fade in place, so the drawer shook
        // under a swipe down that dropped the keyboard. A layout pass mid
        // drag gets the hold re-applied too, before the frame draws.
        binding.drawerSheet.addOnLayoutChangeListener { sheet, _, _, _, _, _, _, _, _ ->
            if (!sheetImeCallbackCleared) {
                sheetImeCallbackCleared = true
                androidx.core.view.ViewCompat.setWindowInsetsAnimationCallback(sheet, null)
            }
            if (transition != DrawerTransition.SLIDE_UP && isInPlaceDragging()) holdInPlace(sheet)
        }
        behavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                when (newState) {
                    // A swipe-down dismissal never routes through hide(), so
                    // the keyboard has to follow the finger from here or it
                    // outlives the sheet and sits over the workspace.
                    BottomSheetBehavior.STATE_DRAGGING -> beginKeyboardDismissal()
                    BottomSheetBehavior.STATE_EXPANDED -> {
                        if (!expansion.onExpanded(bottomSheet.visibility == View.VISIBLE)) return
                        // The drag settled back open instead of dismissing.
                        setProgress(1f, translate = false)
                        finishSwipeKeyboard(open = true)
                        if (imeSuspended) {
                            imeSuspended = false
                            if (viewModel.state.value.prefs.drawerAutoKeyboard) showKeyboard()
                        }
                        if (transition != DrawerTransition.SLIDE_UP) dragInPlace(bottomSheet, 1f)
                        openStateChanged(true)
                    }
                    BottomSheetBehavior.STATE_HIDDEN -> {
                        imeSuspended = false
                        // Also the drag-dismiss reset. Deferred to the settled
                        // state because the filter rebinds the whole list, and
                        // that used to land mid exit-animation.
                        resetSearch()
                        // A drag-dismiss is the only way the sheet reaches
                        // HIDDEN; park it again so the next open (or pull)
                        // has nothing to settle.
                        parkSheet()
                        openStateChanged(false)
                    }
                }
            }

            // The behavior's own drag-dismiss moves the sheet by layout
            // offset, so only the content, desktop and scrim follow from
            // here; everything else that moves the sheet drives progress
            // itself.
            override fun onSlide(bottomSheet: View, slideOffset: Float) {
                if (!isVisible || isPulling || progressAnimator != null) return
                val state = behavior.state
                if (state != BottomSheetBehavior.STATE_DRAGGING &&
                    state != BottomSheetBehavior.STATE_SETTLING
                ) return
                // Material's slideOffset reaches zero at its collapsed
                // position, which can be above the bottom navigation inset.
                // Use the sheet's actual travel, as the opening pull does.
                val open = if (transition == DrawerTransition.SLIDE_UP) {
                    val travel = slideTravel(dockSearchBar())
                    (1f - bottomSheet.top / travel).coerceIn(0f, 1f)
                } else {
                    slideOffset.coerceIn(0f, 1f)
                }
                // Let go and on its way down. One that comes back up says
                // so as it settles open (STATE_EXPANDED).
                if (state == BottomSheetBehavior.STATE_SETTLING && open < progress) openStateChanged(false)
                if (transition == DrawerTransition.SLIDE_UP) {
                    setProgress(open, translate = false)
                } else {
                    dragInPlace(bottomSheet, open)
                }
            }
        })
        binding.drawerSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                externalSearch?.submit() ?: adapter.firstVisibleApp()?.let { onAppClick(null, it) }
                true
            } else {
                false
            }
        }
        binding.drawerTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                val direction = swipeDirection.takeIf { it != 0 }
                    ?: Integer.signum(tab.position - shownTabIndex)
                val slide = !rebuildingTabs && shownTabIndex >= 0 && direction != 0
                swipeDirection = 0
                shownTabIndex = tab.position
                if (selectedTab == null) snapshotAllHeader()
                // A rebuilt bar (a group or the work tab coming or going, a
                // tab's icon) selects the tab already showing again: its
                // list stays where it was (#432).
                val sameTab = rebuildingTabs && sameTab(tab.tag, selectedTab)
                if (!sameTab) rememberTabPosition()
                selectedTab = tab.tag
                submit(replace = !sameTab)
                if (!sameTab) restoreTabPosition(if (swipeLanding) direction else 0)
                // submit() has cut the pages; only a query filters again.
                val query = binding.drawerSearch.text?.toString().orEmpty()
                if (query.isNotEmpty()) {
                    adapter.filter(query)
                    syncPages()
                }
                if (slide) slideInTab(direction)
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit

            // A tap on the tab already showing opens its menu, as holding
            // it does.
            override fun onTabReselected(tab: TabLayout.Tab) {
                openTabMenu(tab)
            }
        })
        binding.drawerPrivateLock.setOnClickListener {
            viewModel.privateSpace()?.let { viewModel.setPrivateSpaceLocked(!it.locked) }
        }
        binding.drawerPrivateSettings.setOnClickListener {
            startSender(viewModel.appCatalog().privateSpaceSettings())
        }
        binding.drawerPrivateInstall.setOnClickListener {
            startSender(viewModel.appCatalog().privateSpaceInstall())
        }
        privateSection.privateSectionLock.setOnClickListener {
            viewModel.privateSpace()?.let { space ->
                revealPrivateSection = space.locked
                viewModel.setPrivateSpaceLocked(!space.locked)
            }
        }
        privateSection.privateSectionSettings.setOnClickListener {
            startSender(viewModel.appCatalog().privateSpaceSettings())
        }
        privateSection.privateSectionInstall.setOnClickListener {
            startSender(viewModel.appCatalog().privateSpaceInstall())
        }
        binding.drawerWorkTurnOff.setOnClickListener { viewModel.setWorkPaused(true) }
        binding.drawerWorkTurnOn.setOnClickListener { viewModel.setWorkPaused(false) }
        binding.drawerFastScroller.attach(binding.drawerRecycler, binding.drawerFastScrollBubble)
        binding.drawerFastScroller.sections = { adapter.fastScrollSections() }
        binding.drawerFastScroller.animationMs = { Animations.duration(viewModel.state.value.prefs, it) }
        // The thumb drags the list as a finger would, and drops the keyboard too.
        binding.drawerFastScroller.onDragStart = { if (binding.drawerSearch.hasFocus()) hideKeyboard() }
    }

    // The in-place transitions leave the sheet at STATE_EXPANDED while it is
    // closed, so both accessors gate on the view being on screen as well.
    val isExpanded: Boolean
        get() = binding.drawerSheet.visibility == View.VISIBLE &&
            behavior.state == BottomSheetBehavior.STATE_EXPANDED

    // True while the sheet is on screen AT ALL, including drag/settle
    // transitions. Home gestures must gate on this, not isExpanded: during a
    // closing swipe the state leaves EXPANDED while the finger is still down,
    // and the swipe-down binding would fire the notification shade over a
    // half-closed drawer.
    val isVisible: Boolean
        get() = binding.drawerSheet.visibility == View.VISIBLE &&
            behavior.state != BottomSheetBehavior.STATE_HIDDEN

    // forSearch: opened to type in (the home bar), keyboard setting or not.
    fun open(forSearch: Boolean = false) {
        val prefs = viewModel.state.value.prefs
        prepareContent(prefs)
        if (isPulling) return
        // A slide closing is turned round where it is (slideIn starts from
        // the current progress).
        val turnRound = isClosing && transition == DrawerTransition.SLIDE_UP
        isClosing = false
        if (!isVisible || turnRound) {
            when (transition) {
                DrawerTransition.SLIDE_UP -> slideIn(prefs, forSearch)
                DrawerTransition.ZOOM, DrawerTransition.FADE -> {
                    revealInPlace(prefs)
                    if (wantsKeyboard(prefs, forSearch)) showKeyboard()
                }
            }
        }
    }

    // Everything an open needs ready before the sheet shows: list current,
    // scroll parked. Shared by open() and the finger pull.
    private fun prepareContent(prefs: LauncherPrefs) {
        dateButton?.text = SearchBarButtons.dateText(context)
        // Neighbour and spare pages for the paged style (stockSparePages).
        if (spareTiles > 0) stockSparePages(spareTiles)
        // Usage orders shift with every launch; those changes no longer
        // re-emit state, so refresh the ordering as the drawer opens.
        val byUsage = prefs.drawerSort == DrawerSort.MOST_USED || prefs.drawerSort == DrawerSort.RECENTLY_USED
        if (!populated || needsRefresh || byUsage) {
            populated = true
            needsRefresh = false
            submit()
        } else {
            // Launch counts move between opens without a state emission.
            updateFrequentRow()
        }
        // submit() diffs by app, and an app whose badge or icon moved is the
        // same app: its row would keep the old one until recycled.
        if (badgesStale || iconsStale) {
            badgesStale = false
            iconsStale = false
            notifyContentChanged()
        }
        // By default the drawer reopens at the top; the remember pref keeps the
        // previous scroll (the sheet is only hidden, never torn down).
        // The tab too: without remember the drawer opens on the default tab.
        if (!prefs.drawerRememberPosition) {
            showDefaultTab(prefs)
            scrollToStart()
        }
    }

    // Remember position off: the default tab and the top again, in place, for
    // a drawer left open behind an app when the screen turns off (#275).
    // Nobody sees it, and the tab change takes no slide.
    fun resetPosition() {
        val prefs = viewModel.state.value.prefs
        if (prefs.drawerRememberPosition) return
        showDefaultTab(prefs)
        scrollToStart()
    }

    // The list's top, and the paged style's first page: its pages are a
    // pager of their own, which kept the page it was left on (#395).
    private fun scrollToStart() {
        binding.drawerRecycler.scrollToPosition(0)
        if (currentStyle != DrawerStyle.PAGED_GRID) return
        val first = pagerAdapter.firstPosition()
        if (binding.drawerPager.currentItem != first) binding.drawerPager.setCurrentItem(first, false)
    }

    // Selects the default tab (else the first) with no slide; a no-op when
    // the bar is hidden or that tab already shows.
    private fun showDefaultTab(prefs: LauncherPrefs) {
        val tabs = binding.drawerTabs
        if (tabs.visibility != View.VISIBLE || tabs.tabCount == 0) return
        val defaultId = prefs.drawerDefaultTab.takeIf { it.isNotEmpty() }
        val target = defaultId?.let { id ->
            (0 until tabs.tabCount).firstOrNull { (tabs.getTabAt(it)?.tag as? DrawerGroup)?.id == id }
        } ?: 0
        if (target == tabs.selectedTabPosition) return
        rebuildingTabs = true
        try {
            tabs.getTabAt(target)?.select()
        } finally {
            rebuildingTabs = false
        }
    }

    // The field takes focus only along with the keyboard: focused without it,
    // a cursor blinks in a field nobody is typing in. A hidden or global-on-tap
    // field never takes focus.
    //
    // A phone in landscape overrides even that explicit ask: the keyboard
    // would cover the whole app list (DrawerKeyboardRoom). A tablet in
    // landscape is tall enough and keeps it (#472). The field stays
    // focusable - one tap still brings the keyboard up.
    private fun wantsKeyboard(prefs: LauncherPrefs, forSearch: Boolean = false): Boolean =
        searchTypable && (prefs.drawerAutoKeyboard || forSearch) &&
            DrawerKeyboardRoom.hasRoom(isLandscape(), context.resources.configuration.screenHeightDp)

    // instant: close with no animation at all, whatever the transition and the
    // animation prefs say. For a close nobody is watching - the screen has
    // just turned off - where the next thing the user sees is the unlock.
    fun hide(instant: Boolean = false) {
        imeSuspended = false
        isPulling = false
        if (!instant && isVisible && transition == DrawerTransition.SLIDE_UP) {
            beginKeyboardDismissal()
        } else {
            hideKeyboard()
        }
        val sheet = binding.drawerSheet
        if (sheet.visibility == View.VISIBLE && behavior.state != BottomSheetBehavior.STATE_HIDDEN) {
            when (transition) {
                DrawerTransition.SLIDE_UP -> slideOut(viewModel.state.value.prefs, instant)
                DrawerTransition.ZOOM, DrawerTransition.FADE ->
                    dismissInPlace(viewModel.state.value.prefs, instant)
            }
        } else {
            // Already off screen (onNewIntent, onStop, or mid drag-dismiss,
            // whose STATE_HIDDEN callback parks and resets on its own).
            resetSearch()
        }
    }

    // ---- Finger pull (swipe-up on the workspace) --------------------------
    //
    // The sheet is parked expanded and GONE while closed, in every transition
    // mode, so a pull can put it on screen instantly at any offset: the
    // activity's swipe tracker calls beginPull once the gesture reads as a
    // swipe-up, pullTo per move, endPull on the lift.
    //
    // ZOOM and FADE have no position for a finger to hold: the swipe opens
    // the drawer outright, and pullTo/endPull stay no-ops while the
    // activity's pull swallows the rest of the stream.

    var isPulling = false
        private set

    // The sheet is sliding shut (a close, or a let-go pull settling closed).
    // A swipe up or an open in that time catches it where it is and brings it
    // back: they were dropped until it had gone, and the Home press after a
    // cancelled pull did nothing.
    var isClosing = false
        private set

    // Where the pull started: 0, or the progress of a sheet caught closing.
    private var pullBase = 0f

    fun beginPull() {
        if (isPulling) return
        if (transition != DrawerTransition.SLIDE_UP) {
            open()
            return
        }
        val prefs = viewModel.state.value.prefs
        isPulling = true
        pullBase = if (isClosing) progress else 0f
        isClosing = false
        prepareContent(prefs)
        val sheet = binding.drawerSheet
        sheet.animate().cancel()
        progressAnimator?.cancel()
        ensureParkedExpanded()
        sheet.alpha = 1f
        sheet.scaleX = 1f
        sheet.scaleY = 1f
        setProgress(pullBase)
        sheet.visibility = View.VISIBLE
        if (wantsKeyboard(prefs) && Animations.enabled(prefs)) startSwipeKeyboard(opening = true)
    }

    private fun startSwipeKeyboard(opening: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || swipeKeyboard != null) return
        val field = binding.drawerSearch
        if (opening && (imeVisible || !field.requestFocus())) return
        cancelKeyboardRequest()
        val animation = DrawerImeAnimation(field)
        swipeKeyboard = animation
        animation.move(progress)
        animation.start(opening)
    }

    private fun beginKeyboardDismissal() {
        if (swipeKeyboard != null || !binding.drawerSearch.hasFocus()) return
        if (imeVisible && transition == DrawerTransition.SLIDE_UP) startSwipeKeyboard(opening = false)
        if (swipeKeyboard == null) {
            imeSuspended = imeVisible || Build.VERSION.SDK_INT < Build.VERSION_CODES.R
            hideKeyboard()
        }
    }

    // distance = how far the finger has travelled upward since the pull began.
    fun pullTo(distance: Float) {
        if (!isPulling) return
        setProgress((pullBase + distance / slideTravel(dockSearchBar())).coerceIn(0f, 1f))
    }

    // A swipe down on the open sheet, as a pull run backwards: the sheet
    // rides the finger from fully open, and endPull settles it either way.
    // The paged style's (newPageSwipeClose); the other styles' lists close
    // through the sheet behavior. Zoom and Fade have no position to hold, so
    // the swipe closes them outright, as Back does.
    fun beginClosePull(): Boolean {
        val open = isVisible && !isPulling && !isClosing
        val slides = open && transition == DrawerTransition.SLIDE_UP
        if (open && !slides) hide()
        if (slides) {
            beginKeyboardDismissal()
            isPulling = true
            pullBase = 1f
            binding.drawerSheet.animate().cancel()
            progressAnimator?.cancel()
        }
        return slides
    }

    // velocityY in px/s, negative = upward. A fling decides; otherwise the
    // half-way point does. A cancelled stream always settles closed.
    fun endPull(velocityY: Float, cancelled: Boolean = false) {
        if (!isPulling) return
        isPulling = false
        val prefs = viewModel.state.value.prefs
        val sheet = binding.drawerSheet
        val height = slideTravel(dockSearchBar())
        val minFling = android.view.ViewConfiguration.get(context).scaledMinimumFlingVelocity * 4f
        val open = when {
            cancelled -> false
            velocityY < -minFling -> true
            velocityY > minFling -> false
            else -> sheet.translationY < height / 2f
        }
        // The sheet carries on from the finger's own speed rather than
        // leaping into a fixed slide (SwipeSettle).
        val nominal = Animations.duration(prefs, SwipeSettle.NOMINAL_MS)
        if (open) {
            val settle = SwipeSettle.of(sheet.translationY, -velocityY, nominal)
            // A cancelled close should leave a manually dismissed keyboard down.
            val requestKeyboard = if (pullBase == 1f) imeSuspended else wantsKeyboard(prefs)
            if (swipeKeyboard == null && requestKeyboard) showKeyboard()
            imeSuspended = false
            animateProgress(1f, settle.durationMs, settle) {
                finishSwipeKeyboard(open = true)
            }
            openStateChanged(true)
        } else {
            imeSuspended = false
            slideOut(prefs, settle = SwipeSettle.of(height - sheet.translationY, velocityY, nominal))
        }
    }

    // The laid-out height, or the parent's before the sheet's first layout
    // (it starts GONE, and a GONE child is never measured).
    private fun sheetHeight(): Float {
        val height = binding.drawerSheet.height
        return (if (height > 0) height else binding.root.height).coerceAtLeast(1).toFloat()
    }

    private fun ensureParkedExpanded() {
        if (behavior.state != BottomSheetBehavior.STATE_EXPANDED) {
            expansion.parking()
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    // ---- Open choreography ------------------------------------------------
    //
    // One progress value (0 = closed, 1 = open) drives everything an open
    // touches, on the measured open curve (DrawerOpenCurve): the sheet's
    // translation and its content's alpha for the slide and the pull, and the
    // desktop's fade-and-drift plus the wallpaper scrim in every mode. The
    // pull sets it per move, the slides animate it, and the sheet behavior's
    // own drag-dismiss feeds it from onSlide.

    private val homeViews: List<View> by lazy {
        listOf(
            binding.workspacePager, binding.dockBar, binding.pageIndicator,
            binding.dockSwipeIndicator, binding.desktopSearchBar, binding.desktopSearchWidget
        )
    }

    private var morphSource: View? = null

    private fun dockSearchBar(): View? {
        if (transition != DrawerTransition.SLIDE_UP || !searchFieldVisible || binding.dockBar.vertical) return null
        val dock = binding.dockBar
        val bar = if (binding.desktopSearchBar.visibility == View.VISIBLE) {
            binding.desktopSearchBar
        } else binding.desktopSearchWidget
        return bar.takeIf {
            dock.visibility == View.VISIBLE && bar.visibility == View.VISIBLE && bar.width > 0 && bar.height > 0 &&
                DrawerOpenCurve.isDockBar(homePlacement, bar.top, bar.bottom, dock.top, dock.bottom)
        }
    }

    // With the field at the top, the sheet starts just behind the home bar.
    // Its background fades in there, while the bar itself stays opaque.
    private fun slideTravel(home: View?): Float =
        if (home == null || searchAtBottom) sheetHeight()
        else (home.top - barInsets.top - binding.drawerSearchRow.paddingTop).coerceAtLeast(1).toFloat()

    private fun morphSearchBar(home: View?, p: Float) {
        if (home == null && morphSource == null) return
        morphSource = home
        binding.drawerSearchField.morphFrom(home, p)
        drawerBackground.alpha = if (home != null && !searchAtBottom) {
            (OPAQUE * DrawerOpenCurve.sheetAlpha(p)).roundToInt()
        } else OPAQUE
        binding.drawerSearchRow.alpha = if (home != null && p == 0f) 0f else 1f
        positionSearchRow()
    }

    // translate: the sheet rides on progress (the slide and the pull); off
    // when the sheet moves on its own. content: the children below the
    // search row fade in late; off for the in-place modes, which fade the
    // whole sheet instead.
    private fun setProgress(p: Float, translate: Boolean = true, content: Boolean = true) {
        progress = p
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) swipeKeyboard?.move(p)
        val home = dockSearchBar()
        if (translate) binding.drawerSheet.translationY = (1f - p) * slideTravel(home)
        morphSearchBar(if (p < 1f) home else null, p)
        if (content) applyContentAlpha(DrawerOpenCurve.contentAlpha(p))
        applyHome(p)
    }

    private fun animateProgress(
        to: Float,
        duration: Long,
        interpolator: android.view.animation.Interpolator,
        translate: Boolean = true,
        content: Boolean = true,
        end: (() -> Unit)? = null
    ) {
        progressAnimator?.cancel()
        val sheet = binding.drawerSheet
        if (translate) sheet.animate().cancel()
        if (duration == 0L) {
            setProgress(to, translate, content)
            end?.invoke()
            return
        }
        // A bottom row counteracts the sheet translation each frame. Keep
        // both on the same clock so they cannot move a frame apart.
        val followBottom = translate && searchAtBottom && dockSearchBar() != null
        if (translate && !followBottom) {
            // The sheet itself rides a RenderThread animator, as it always
            // did: the keyboard coming up with the drawer stalls the main
            // thread for a few frames, and a main-thread animator held the
            // sheet short of the top and then dropped it there in one jump.
            // The desktop, scrim and content are cheap to catch up.
            sheet.animate().translationY((1f - to) * slideTravel(dockSearchBar()))
                .setDuration(duration)
                .setInterpolator(interpolator)
                .start()
        }
        progressAnimator = android.animation.ValueAnimator.ofFloat(progress, to).apply {
            this.duration = duration
            this.interpolator = interpolator
            addUpdateListener { setProgress(it.animatedValue as Float, translate = followBottom, content) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (progressAnimator === animation) progressAnimator = null
                    if (!cancelled) {
                        // Finish even when the last animated frame was skipped.
                        if (to == 1f && morphSource != null) setProgress(1f, translate = followBottom, content)
                        end?.invoke()
                    }
                }
            })
            start()
        }
    }

    // The desktop fades out and drifts up under the rising sheet.
    private fun applyHome(p: Float) {
        drawerHomeProgress = p
        drawHome()
    }

    // Keep the desktop faded and the wallpaper dimmed while the search
    // window is up, even when pull to search closes the drawer under it.
    fun holdHomeForSearch(hold: Boolean) {
        val target = if (hold) 1f else 0f
        searchHoldAnimator?.cancel()
        searchHoldAnimator = null
        val prefs = viewModel.state.value.prefs
        if (searchHold == target || !Animations.enabled(prefs)) {
            searchHold = target
            drawHome()
            return
        }
        searchHoldAnimator = android.animation.ValueAnimator.ofFloat(searchHold, target).apply {
            duration = Animations.duration(prefs, SEARCH_HOLD_MS)
            interpolator = Motion.OUT
            addUpdateListener { animator ->
                searchHold = animator.animatedValue as Float
                drawHome()
            }
            start()
        }
    }

    private fun drawHome() {
        val p = maxOf(drawerHomeProgress, searchHold)
        // The search window can fade in or out over a fully open drawer
        // without moving the desktop at all.
        val scrim = binding.drawerScrim
        scrim.alpha = DrawerOpenCurve.scrimAlpha(drawerHomeProgress, searchHold)
        if (p == homeProgress) return
        homeProgress = p
        val alpha = DrawerOpenCurve.homeAlpha(p)
        val shift = -DrawerOpenCurve.homeShift(p) * sheetHeight()
        for (view in homeViews) {
            view.alpha = if (view === morphSource && drawerHomeProgress > 0f) 0f else alpha
            view.translationY = shift
        }
        // Keep intercepting taps through the sheet even at zero opacity.
        scrim.forceHasOverlappingRendering(false)
        scrim.visibility = if (p > 0f) View.VISIBLE else View.GONE
        wallpaperBlur.setProgress(p)
    }

    // Everything on the sheet but the search row: the row rides the sheet's
    // top edge from the first pixel, the rest arrives once it is well up.
    private fun applyContentAlpha(alpha: Float) {
        val sheet = binding.drawerSheet
        for (i in 0 until sheet.childCount) {
            val child = sheet.getChildAt(i)
            if (child !== binding.drawerSearchRow) child.alpha = alpha
        }
    }

    // SLIDE_UP open: the parked sheet slides in along the same choreography
    // as the finger pull, under the animation speed pref.
    private fun slideIn(prefs: LauncherPrefs, forSearch: Boolean) {
        val sheet = binding.drawerSheet
        sheet.animate().cancel()
        ensureParkedExpanded()
        sheet.alpha = 1f
        sheet.scaleX = 1f
        sheet.scaleY = 1f
        if (sheet.visibility != View.VISIBLE) setProgress(0f)
        sheet.visibility = View.VISIBLE
        val duration = Animations.duration(prefs, SLIDE_MS)
        if (wantsKeyboard(prefs, forSearch)) {
            if (duration > 0L) startSwipeKeyboard(opening = true)
            if (swipeKeyboard == null) showKeyboard()
        }
        animateProgress(1f, duration, Motion.OUT) { finishSwipeKeyboard(open = true) }
        // The sheet never changes state here, so the callback that normally
        // announces an open never fires.
        openStateChanged(true)
    }

    // settle: the close is a let-go pull's, which comes to rest its own way.
    private fun slideOut(prefs: LauncherPrefs, instant: Boolean = false, settle: SwipeSettle? = null) {
        binding.drawerSheet.animate().cancel()
        isClosing = !instant
        openStateChanged(false)
        animateProgress(
            0f,
            when {
                instant -> 0L
                settle != null -> settle.durationMs
                else -> Animations.duration(prefs, DrawerOpenCurve.SLIDE_CLOSE_MS)
            },
            settle ?: Motion.OUT
        ) {
            isClosing = false
            // Release the drawer's input connection before GONE clears
            // focus, even if Android declined control of the IME.
            resetSearch()
            parkSheet()
        }
    }

    // Back with a query in the field: the query goes, and its watcher
    // brings the full list back. True when there was one.
    fun clearQuery(): Boolean {
        if (binding.drawerSearch.text.isNullOrEmpty()) return false
        binding.drawerSearch.text?.clear()
        // From the top, as the drawer opened: the results' scroll carried over.
        binding.drawerRecycler.scrollToPosition(0)
        return true
    }

    // Clears the query once the sheet is off screen, so the next open starts
    // on the full list.
    private fun resetSearch() {
        // The All tab's hidden-apps peek ends with the drawer, as a query does.
        showHiddenApps(false)
        // Only the drawer's own keyboard. The window has one IME, and when
        // the drawer closed for global search (its Search button, pull to
        // search) the overlay's field has taken it by now; hiding it for the
        // window here closed the keyboard search had just opened.
        if (binding.drawerSearch.hasFocus()) hideKeyboard()
        if (binding.drawerSearch.text.isNullOrEmpty()) return
        suppressFilterEvents = true
        binding.drawerSearch.text?.clear()
        suppressFilterEvents = false
        externalSearch?.query("")
        showSearchResults(false)
        adapter.filter("")
        syncPages()
        updateFastScrollerVisibility()
        updateFrequentRow()
    }

    // Closed-state parking, every mode: the sheet stays expanded (nothing to
    // settle on the next open, and a pull can place it anywhere instantly)
    // and leaves the screen by going GONE.
    private fun parkSheet() {
        finishSwipeKeyboard(open = false)
        val sheet = binding.drawerSheet
        sheet.animate().cancel()
        progressAnimator?.cancel()
        sheet.alpha = 1f
        sheet.scaleX = 1f
        sheet.scaleY = 1f
        sheet.translationY = 0f
        ensureParkedExpanded()
        sheet.visibility = View.GONE
        // Whatever path closed it: the desktop is back, the scrim is gone,
        // and the content is opaque again for a mode that shows it at once.
        progress = 0f
        morphSearchBar(null, 0f)
        applyContentAlpha(1f)
        applyHome(0f)
    }

    // Zoom and Fade close under a swipe down the way they close on Back: in
    // place, fading (and shrinking, for Zoom) with the finger, not sliding
    // down (#294). The behavior still moves the sheet by layout offset;
    // the translation holds it where it was opened.
    private fun dragInPlace(sheet: View, open: Float) {
        holdInPlace(sheet)
        sheet.alpha = open
        val scale = if (transition == DrawerTransition.ZOOM) ZOOM_FROM + (1f - ZOOM_FROM) * open else 1f
        sheet.scaleX = scale
        sheet.scaleY = scale
        setProgress(open, translate = false, content = false)
    }

    // Cancels the behavior's layout offset, so the sheet stays where it was
    // opened while the finger drags it.
    private fun holdInPlace(sheet: View) {
        val parentHeight = (sheet.parent as? View)?.height ?: return
        val expandedTop = (parentHeight - sheet.height).coerceAtLeast(0)
        sheet.translationY = -(sheet.top - expandedTop).toFloat()
    }

    private var sheetImeCallbackCleared = false

    private fun isInPlaceDragging(): Boolean {
        val state = behavior.state
        return isVisible && !isPulling && progressAnimator == null &&
            (state == BottomSheetBehavior.STATE_DRAGGING || state == BottomSheetBehavior.STATE_SETTLING)
    }

    private fun revealInPlace(prefs: LauncherPrefs) {
        val sheet = binding.drawerSheet
        sheet.animate().cancel()
        ensureParkedExpanded()
        sheet.translationY = 0f
        val zoom = transition == DrawerTransition.ZOOM
        // Default pivot is the view centre, which is what ZOOM wants.
        sheet.alpha = 0f
        sheet.scaleX = if (zoom) ZOOM_FROM else 1f
        sheet.scaleY = if (zoom) ZOOM_FROM else 1f
        sheet.visibility = View.VISIBLE
        val duration = Animations.duration(prefs, TRANSITION_MS)
        if (duration == 0L) {
            sheet.alpha = 1f
            sheet.scaleX = 1f
            sheet.scaleY = 1f
        } else {
            sheet.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(duration)
                .setInterpolator(Motion.OUT)
                .start()
        }
        // The sheet fades in whole, so only the desktop and scrim follow.
        animateProgress(
            1f, duration, Motion.OUT,
            translate = false, content = false
        )
        // The sheet never changes state here, so the callback that normally
        // announces an open never fires.
        openStateChanged(true)
    }

    private fun dismissInPlace(prefs: LauncherPrefs, instant: Boolean = false) {
        val sheet = binding.drawerSheet
        sheet.animate().cancel()
        val finish = Runnable {
            parkSheet()
            resetSearch()
        }
        openStateChanged(false)
        val duration = if (instant) 0L else Animations.duration(prefs, TRANSITION_MS)
        animateProgress(
            0f, duration, Motion.OUT,
            translate = false, content = false
        )
        if (duration == 0L) {
            finish.run()
        } else {
            val zoom = transition == DrawerTransition.ZOOM
            sheet.animate().alpha(0f)
                .scaleX(if (zoom) ZOOM_FROM else 1f)
                .scaleY(if (zoom) ZOOM_FROM else 1f)
                .setDuration(duration)
                .setInterpolator(Motion.OUT)
                .withEndAction(finish)
                .start()
        }
    }

    // Moves the closed sheet between the two parking schemes when the pref
    // changes; a drawer that is open keeps what it has until it closes.
    private fun applyTransition(prefs: LauncherPrefs) {
        val next = prefs.drawerTransition
        if (next == transition) return
        val wasOpen = isVisible
        transition = next
        // Every mode parks the same way; only the open/close pictures differ.
        if (!wasOpen) parkSheet()
    }

    // The request is not made once and trusted. The keyboard only listens for
    // the field once the window has focus and the field's input connection
    // has started, and both land a moment after the focus is asked for; how
    // long a moment is the phone's business. One post was enough on the
    // test phones, while on others the request went in too early, was
    // dropped, and the drawer opened focused with no keyboard until a tap on
    // the field (#165). So it waits for window focus if there is none, and
    // retries a few frames apart until the field is the one being served.
    private fun showKeyboard() {
        if (!searchFieldVisible || searchGlobalOnTap) return
        if (!binding.drawerSearch.hasFocus()) binding.drawerSearch.requestFocus()
        cancelKeyboardRequest()
        keyboardTriesLeft = KEYBOARD_TRIES
        keyboardFocusDeadline = SystemClock.uptimeMillis() + KEYBOARD_FOCUS_WAIT_MS
        binding.drawerSearch.post(keyboardRetry)
    }

    private fun tryShowKeyboard() {
        val field = binding.drawerSearch
        // The drawer closed, or a drag or tap took the focus, meanwhile.
        if (!isVisible || !field.hasFocus() || keyboardTriesLeft <= 0) return
        val imm = field.context.getSystemService(InputMethodManager::class.java)
        if (!field.hasWindowFocus() || imm == null) {
            keyboardFocusDeadline = SystemClock.uptimeMillis() + KEYBOARD_FOCUS_WAIT_MS
            return
        }
        keyboardTriesLeft--
        val lastTry = keyboardTriesLeft == 0
        // An explicit request (flags 0), as a tap on the field makes. The
        // implicit kind is one a keyboard may turn down - the platform's do
        // whenever the phone reports a hardware keyboard of any sort - and
        // then the drawer opened focused with no keyboard, a second tap on
        // the field away from typing (#87). The last try asks whatever
        // isActive says, in case a phone never reports the field as served.
        val shown = (imm.isActive(field) || lastTry) && imm.showSoftInput(field, 0)
        if (!shown && !lastTry) {
            field.postDelayed(keyboardRetry, KEYBOARD_RETRY_MS)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !imeVisible) {
            keyboardChecksLeft = KEYBOARD_CHECKS
            field.postDelayed(keyboardCheck, KEYBOARD_CHECK_MS)
        }
    }

    // Some keyboards take the request, say yes, and stay down: on an
    // Infinix (Android 14) the drawer still opened focused with no keyboard
    // after the retries above, until a tap on the field (#184). So a moment
    // later the window's own insets are asked whether a keyboard is
    // actually up, and if not it is asked for again through the window's
    // insets controller - the path the system bars use, which such keyboards
    // follow - and through the input method once more. ime() insets report
    // only from API 30 on, so older phones keep the plain request.
    //
    // A window that already asked for the keyboard treats another ask as a
    // no-op, even when the keyboard never came (#225). So the last ask first
    // withdraws the window's request and makes it fresh a frame later.
    private fun verifyKeyboard() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return
        val field = binding.drawerSearch
        val ime = android.view.WindowInsets.Type.ime()
        val up = field.rootWindowInsets?.isVisible(ime) != false
        if (up || !keyboardStillWanted(field)) return
        keyboardChecksLeft--
        val controller = field.windowInsetsController
        val ask = {
            if (keyboardStillWanted(field, asking = true)) {
                controller?.show(ime)
                field.context.getSystemService(InputMethodManager::class.java)?.showSoftInput(field, 0)
            }
        }
        if (keyboardChecksLeft > 0) {
            ask()
            field.postDelayed(keyboardCheck, KEYBOARD_CHECK_MS)
        } else {
            controller?.hide(ime)
            field.post(ask)
        }
    }

    // The drawer is still open with the field focused in a focused window,
    // and the check has asks left (or is making its last one).
    private fun keyboardStillWanted(field: View, asking: Boolean = false): Boolean =
        isVisible && field.hasFocus() && field.hasWindowFocus() && (asking || keyboardChecksLeft > 0)

    private fun finishSwipeKeyboard(open: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val animation = swipeKeyboard ?: return
        swipeKeyboard = null
        val show = open && binding.drawerSearch.hasFocus()
        if (!animation.finish(show) && show) showKeyboard()
    }

    private fun cancelKeyboardRequest() {
        finishSwipeKeyboard(open = false)
        keyboardTriesLeft = 0
        keyboardFocusDeadline = 0L
        binding.drawerSearch.removeCallbacks(keyboardRetry)
        keyboardChecksLeft = 0
        binding.drawerSearch.removeCallbacks(keyboardCheck)
    }

    // The field takes typing (not hidden, not handing taps to the global
    // search): the bar menu offers Paste only then.
    val searchTypable: Boolean get() = searchFieldVisible && !searchGlobalOnTap

    // The bar menu's Paste: the text into the field as one line, the
    // keyboard up to go on typing.
    fun pasteIntoSearch(text: CharSequence) {
        val field = binding.drawerSearch
        field.setText(text.toString().replace(Regex("\\s+"), " ").trim())
        field.setSelection(field.length())
        showKeyboard()
    }

    // Takes the keyboard down from outside - the item menu opens over it
    // otherwise. A no-op when it isn't up, so callers don't have to ask first.
    fun hideKeyboardIfShowing() {
        if (imeVisible || binding.drawerSearch.hasFocus()) hideKeyboard()
    }

    private fun hideKeyboard() {
        cancelKeyboardRequest()
        binding.drawerSearch.clearFocus()
        binding.root.context.getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(binding.drawerSearch.windowToken, 0)
        imeVisible = false
        keyboardHeight = 0
        applyInsetPadding()
        liftSearchRow()
    }

    fun focusSearch() {
        if (searchFieldVisible && !searchGlobalOnTap) binding.drawerSearch.requestFocus()
    }

    // The private keyboard setting covers the drawer's own field too, not
    // just the search overlay's. Set on every state change, well before the
    // field can take focus, so the flag is in place when the input
    // connection starts. Never the keyboard's full-screen text box (a
    // phone in landscape): it would cover the results that filter live.
    private fun applyImeOptions(prefs: LauncherPrefs) {
        val target = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            (if (prefs.searchPrivateKeyboard) EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else 0)
        if (binding.drawerSearch.imeOptions != target) binding.drawerSearch.imeOptions = target
    }

    // Called on every state emission from the activity's collector.
    fun onState(state: LauncherUiState) {
        if (!state.prefs.drawerRememberPosition || currentStyle != state.prefs.drawerStyle) {
            tabLists.clear()
            tabPages.clear()
        }
        applyStyle(state.prefs)
        applyImeOptions(state.prefs)
        pullToSearch = state.prefs.drawerPullToSearch
        val drawerScale = drawnIconScale(state.prefs)
        lastDisplay = Triple(drawerScale, state.prefs.drawerLabels, state.prefs)
        // A tile's content height follows the icon size and the labels.
        if (adapter.setDisplay(drawerScale, state.prefs.drawerLabels, state.prefs)) refreshGridRows(state.prefs)
        rebuildTabs(state.prefs)
        // Apps pausing or turning back on greys or restores their icons
        // in the list and the recents row alike.
        val pausedChanged = state.pausedApps != lastPaused
        lastPaused = state.pausedApps
        if (pausedChanged) frequentRowKey = null
        val iconsChanged = state.iconGeneration != lastIconGeneration || pausedChanged
        lastIconGeneration = state.iconGeneration
        if (populated && !isVisible && !isPulling) {
            // Closed: nothing shows, so the rebuild waits for an idle moment
            // (or the next open, if that comes first). Every settings and
            // layout write used to rebuild the whole list right here.
            needsRefresh = true
            if (iconsChanged) iconsStale = true
            refreshWhenIdle()
        } else if (populated) {
            submit()
            // The app list is unchanged when only an override moved, so DiffUtil
            // won't rebind; force it so the re-rendered icons show immediately.
            if (iconsChanged) adapter.notifyDataSetChanged()
            syncPages()
        } else {
            needsRefresh = true
            if (state.apps.isNotEmpty()) populateWhenIdle()
        }
    }

    private var populateQueued = false

    // The list's first build (sort, folders, diff) waited for the first open,
    // on the tap; once the apps are known it is done in the main thread's
    // first idle moment instead (#277). The sheet is GONE, so nothing lays
    // out until it opens; later changes still wait for an open.
    private fun populateWhenIdle() {
        if (populateQueued) return
        populateQueued = true
        android.os.Looper.myQueue().addIdleHandler {
            populateQueued = false
            if (!populated && !isVisible && !isPulling) {
                populated = true
                needsRefresh = false
                submit()
            }
            false
        }
    }

    private var refreshQueued = false
    private var frequentRowLate = false
    private var lateIconsQueued = false

    // A rebuild for late icons: whatever is still missing then is drawn at
    // once, so it can't ask again. When the cache couldn't hold every
    // folder's icons (more members with Prioritize first icon), each round
    // missed again and the folders redrew without end (#289).
    private var lateRebuild = false

    // A drawer folder's member icons came in after its icon was built: the
    // list is built again, now from the cache, once for a burst of them.
    private fun onLateIcons() {
        if (lateIconsQueued) return
        lateIconsQueued = true
        binding.root.post {
            lateIconsQueued = false
            if (!populated) return@post
            if (isVisible || isPulling) {
                lateRebuild = true
                try {
                    submit()
                } finally {
                    lateRebuild = false
                }
            } else {
                // Closed: the next open builds it, from a warmer cache.
                needsRefresh = true
            }
        }
    }

    // A closed drawer's rebuild after a state change, in the main thread's
    // next idle moment, so an open finds it done. New icons rebind every row,
    // as onState's own refresh does.
    @android.annotation.SuppressLint("NotifyDataSetChanged")
    private fun refreshWhenIdle() {
        if (refreshQueued) return
        refreshQueued = true
        android.os.Looper.myQueue().addIdleHandler {
            refreshQueued = false
            val closed = !isVisible && !isPulling
            if (populated && needsRefresh && closed) {
                needsRefresh = false
                submit()
                if (iconsStale) {
                    iconsStale = false
                    adapter.notifyDataSetChanged()
                }
                syncPages()
            }
            false
        }
    }

    fun notifyContentChanged() {
        adapter.notifyDataSetChanged()
        syncPages()
        // The recents row's icons carry badges too, and its key can't see a
        // count move.
        frequentRowKey = null
        updateFrequentRow()
    }

    // A badge count moved. Drawer rows carry badges (the activity's
    // decorateIcon applies them), but a closed sheet has nothing to show: mark
    // it instead, and prepareContent rebuilds on the next open. That is the
    // case that mattered - the counts flow replays on every return to the home
    // screen, and this used to rebuild the whole list each time, while hidden.
    fun onBadgeChanged() {
        if (isVisible) {
            notifyContentChanged()
        } else {
            // Only the rows' badges: the list itself is unchanged.
            badgesStale = true
        }
    }

    private fun workTabActive(): Boolean = viewModel.workTabActive()

    // Shown unless the system hides the locked space's entry point.
    private fun privateTabActive(): Boolean {
        val space = viewModel.privateSpace() ?: return false
        return !(space.locked && space.hiddenWhenLocked)
    }

    // With no other tabs to show (the bar off, or no group or work tabs),
    // the private space is a section at the end of the list rather than a
    // tab of its own. The paged style cuts its pages from a flat list with
    // no room for a header, so it keeps the tab.
    private fun privateSectionActive(prefs: LauncherPrefs): Boolean {
        val noOtherTabs = prefs.drawerTabBar == DrawerTabBar.NONE ||
            (viewModel.drawerTabGroups().isEmpty() && !workTabActive())
        return noOtherTabs && currentStyle != DrawerStyle.PAGED_GRID && privateTabActive()
    }

    private fun updatePrivateSection() {
        val space = viewModel.privateSpace() ?: return
        privateSection.privateSectionInstall.visibility = if (space.locked) View.GONE else View.VISIBLE
        privateSection.privateSectionSettings.visibility =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.BAKLAVA) View.VISIBLE else View.GONE
        privateSection.privateSectionLock.setText(
            if (space.locked) R.string.private_space_unlock else R.string.private_space_lock
        )
    }

    // After an unlock from the section: its header to the top of the list,
    // with the apps under it, once they are in the list.
    private fun revealPrivateSectionIfDue() {
        if (!revealPrivateSection) return
        val space = viewModel.privateSpace()
        val shown = space != null && privateSectionActive(viewModel.state.value.prefs)
        // Still locked, or the apps not listed yet: wait for the next submit.
        val waiting = shown && (space?.locked != false || viewModel.privateApps().isEmpty())
        if (waiting) return
        revealPrivateSection = false
        val position = adapter.privateSectionPosition()
        if (shown && position >= 0) {
            binding.drawerRecycler.post {
                (binding.drawerRecycler.layoutManager as? GridLayoutManager)?.scrollToPositionWithOffset(position, 0)
            }
        }
    }

    private fun updatePrivateBar() {
        val bar = binding.drawerPrivateBar
        val space = viewModel.privateSpace()
        if (selectedTab !== PrivateTab || space == null || searchingExternally) {
            bar.visibility = View.GONE
            return
        }
        bar.visibility = View.VISIBLE
        binding.drawerPrivateStatus.setText(
            if (space.locked) R.string.private_space_locked else R.string.private_space_unlocked
        )
        binding.drawerPrivateInstall.visibility = if (space.locked) View.GONE else View.VISIBLE
        binding.drawerPrivateSettings.visibility =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.BAKLAVA) View.VISIBLE else View.GONE
        binding.drawerPrivateLock.setText(
            if (space.locked) R.string.private_space_unlock else R.string.private_space_lock
        )
    }

    // The Work tab's controls: a button that pauses work apps above them,
    // or, while they are paused, the card that turns them back on in their
    // place.
    private fun updateWorkViews() {
        val shown = WorkTabView.of(
            onWorkTab = selectedTab === WorkTab,
            searching = searchingExternally,
            paused = viewModel.workPaused()
        )
        binding.drawerWorkBar.visibility = if (shown == WorkTabView.PAUSE_BUTTON) View.VISIBLE else View.GONE
        val card = if (shown == WorkTabView.PAUSED_CARD) View.VISIBLE else View.GONE
        if (binding.drawerWorkPaused.visibility != card) {
            binding.drawerWorkPaused.visibility = card
            updateFastScrollerVisibility()
        }
    }

    private fun startSender(sender: android.content.IntentSender?) {
        sender ?: return
        val activity = binding.root.context as? android.app.Activity ?: return
        runLogged("start intent sender") { PendingStarts.start(activity, sender) }
    }

    private fun appsForTab(tab: Any?): List<LaunchableApp> = when (tab) {
        null -> {
            // Show hidden apps: every app but the private space's, hidden
            // ones too.
            val pool = if (hiddenAppsShown) viewModel.appsForPicking() else viewModel.visibleApps()
            val all = if (workTabActive()) pool.filterNot { it.work } else pool
            val isolated = viewModel.isolatedTabKeys() - peekedHiddenKeys()
            if (isolated.isEmpty()) all else all.filterNot { viewModel.hiddenKey(it) in isolated }
        }
        // Paused work apps give way to the card that turns them back on.
        WorkTab -> if (viewModel.workPaused()) emptyList() else viewModel.workApps()
        PrivateTab -> viewModel.privateApps()
        is DrawerGroup -> viewModel.appsInGroup(storedTab(tab))
        else -> viewModel.visibleApps()
    }

    // Tab groups are rebuilt when their membership changes. Keep just
    // the id and the list anchor, or the logical page for a looping grid.
    private val tabLists = mutableMapOf<Any?, android.os.Parcelable>()
    private val tabPages = mutableMapOf<Any?, Int>()
    private fun tabKey(tab: Any?) = if (tab is DrawerGroup) tab.id else tab

    private fun rememberTabPosition() {
        if (!viewModel.state.value.prefs.drawerRememberPosition || !binding.drawerSearch.text.isNullOrEmpty()) return
        val key = tabKey(selectedTab)
        if (currentStyle == DrawerStyle.PAGED_GRID) {
            val pages = pagerAdapter.pages.size
            if (pages > 0) tabPages[key] = binding.drawerPager.currentItem % pages
        } else {
            binding.drawerRecycler.layoutManager?.onSaveInstanceState()?.let { tabLists[key] = it }
        }
    }

    private fun restoreTabList(list: RecyclerView, tab: Any?) {
        val anchor = tabLists[tabKey(tab)]
        if (anchor == null) list.scrollToPosition(0) else list.layoutManager?.onRestoreInstanceState(anchor)
    }

    private fun restoreTabPosition(delta: Int) {
        if (currentStyle != DrawerStyle.PAGED_GRID) {
            restoreTabList(binding.drawerRecycler, selectedTab)
            return
        }
        val pager = binding.drawerPager
        val key = tabKey(selectedTab)
        fun land() {
            val pages = pagerAdapter.pages.size
            if (pages == 0) return
            val page = DrawerTabPaging.landingPage(pages, delta, tabPages[key] ?: 0)
            pager.setCurrentItem(pagerAdapter.firstPosition() + page, false)
        }
        land()
        // Entering All can add the frequent row and change the last page.
        // Wait for the height listener's re-cut, including from an empty tab.
        if (delta < 0 && pager.visibility == View.VISIBLE) {
            pager.doOnLayout {
                pager.post {
                    if (key == tabKey(selectedTab) && currentStyle == DrawerStyle.PAGED_GRID) land()
                }
            }
        }
    }

    // The same tab by what it shows: a rebuilt bar holds new group objects.
    private fun sameTab(a: Any?, b: Any?): Boolean =
        if (a is DrawerGroup && b is DrawerGroup) a.id == b.id else a === b

    // The tab holds the group as it was when the bar was built, and picking
    // its apps doesn't rebuild the bar: read the members from what is stored,
    // or an app just added leaves All without showing up here.
    private fun storedTab(tab: DrawerGroup): DrawerGroup =
        viewModel.drawerTabGroups().firstOrNull { it.id == tab.id } ?: tab

    private fun submit(replace: Boolean = false) {
        val prefs = viewModel.state.value.prefs
        val tab = selectedTab
        val content = tabContent(tab, prefs)
        adapter.emptyState = content.emptyState
        val section = tab == null && privateSectionActive(prefs)
        if (section) updatePrivateSection()
        adapter.setPrivateSection(
            if (section) privateSection.root else null,
            if (section) viewModel.privateApps() else emptyList()
        )
        adapter.submit(content.apps, content.folders, prefs.drawerFoldersFirst, listOrder(prefs), replace)
        revealPrivateSectionIfDue()
        // The first apps make a tile measurable.
        if (adapter.tileHeightPx == 0) refreshGridRows(prefs)
        updatePrivateBar()
        updateWorkViews()
        syncPages()
        updateFrequentRow()
    }

    private class TabContent(
        val apps: List<LaunchableApp>,
        val folders: List<AppDrawerAdapter.FolderEntry>,
        val emptyState: AppDrawerAdapter.EmptyState?
    )

    // What a tab lists: the drawer's list for the tab showing, and the
    // neighbour beside it while a swipe moves the list (bindTabPeek).
    private fun tabContent(tab: Any?, prefs: LauncherPrefs): TabContent {
        // FOLDER-type groups render on the All (or Personal) list and in the
        // tabs that hold them (TabFolders); a tab that takes its apps out of
        // the main list takes its folders too.
        val shownFolders = when (tab) {
            null -> viewModel.drawerFoldersFor(null)
            is DrawerGroup -> viewModel.drawerFoldersFor(storedTab(tab))
            else -> emptyList()
        }
        val folders = shownFolders.mapNotNull { group ->
            val members = viewModel.drawerFolderApps(group)
            // Shown while it has an app, or a folder inside it that has one.
            if (!viewModel.drawerFolderHasContent(group)) {
                null
            } else {
                AppDrawerAdapter.FolderEntry(
                    group, buildFolderIcon(group, members, ::onLateIcons.takeUnless { lateRebuild }), members
                )
            }
        }
        // On the main list a folder's apps leave the flat list and live inside
        // it, unless it keeps its apps in the main list too - also while a tab
        // holds the folder. A tab lists exactly the apps it holds.
        val excluded = if (tab == null) {
            viewModel.drawerFolderGroups()
                .filter { viewModel.leavesMainList(it) }
                .flatMapTo(mutableSetOf()) { it.members } - peekedHiddenKeys()
        } else {
            emptySet()
        }
        val apps = if (excluded.isEmpty()) {
            appsForTab(tab)
        } else {
            appsForTab(tab).filterNot {
                "${it.userSerial}/${it.packageName}/${it.className}" in excluded
            }
        }
        val emptyState = (tab as? DrawerGroup)?.let { group ->
            AppDrawerAdapter.EmptyState(
                binding.root.context.getString(R.string.drawer_tab_empty),
                binding.root.context.getString(R.string.select_apps),
                // On the drawer's colours, as its labels and tabs are.
                withAlpha(Styles.resolve(binding.root.context, prefs).of(SurfaceId.DRAWER).text, TAB_TEXT_ALPHA)
            ) { onSelectTabApps(storedTab(group)) }
        }
        return TabContent(apps, folders, emptyState)
    }

    private fun listOrder(prefs: LauncherPrefs): AppDrawerAdapter.Order =
        when (prefs.drawerSort) {
            DrawerSort.ALPHA -> AppDrawerAdapter.Order.A_Z
            DrawerSort.ALPHA_REVERSE -> AppDrawerAdapter.Order.Z_A
            // Already in order, and no letters to scroll by.
            DrawerSort.INSTALL_DATE, DrawerSort.MOST_USED,
            DrawerSort.RECENTLY_USED -> AppDrawerAdapter.Order.UNSORTED
        }

    // The top row above the list: All tab only, hidden while a query
    // filters, rebound only when its membership or the icons change.
    private var frequentRowKey: String? = null
    // Last icon generation the list was bound at; a change means per-app
    // icons moved even though the app list is identical (DiffUtil would skip).
    private var lastIconGeneration = -1
    private var lastPaused = PausedApps()

    private fun updateFrequentRow() {
        val prefs = viewModel.state.value.prefs
        val searching = if (externalSearch != null) searchingExternally else !binding.drawerSearch.text.isNullOrBlank()
        if (!prefs.drawerFrequentRow || selectedTab != null || searching) {
            setFrequentRowVisible(prefs, false, list = !searching)
            return
        }
        // The top row: the recently opened apps, labelled, one per grid
        // column.
        val columns = columnCount(prefs)
        val apps = viewModel.recentApps(columns)
        if (apps.isEmpty()) {
            setFrequentRowVisible(prefs, false, list = true)
            return
        }
        setFrequentRowVisible(prefs, true, list = true)
        val textColor = Styles.resolve(context, prefs).of(SurfaceId.DRAWER).text
        // The icon box the list under it draws (AppDrawerAdapter.sizeIcon):
        // the style's base icon at the drawer's icon scale, kept inside one
        // column, so the row's icons match the list's at any size.
        val (iconSizePx, labelScale) = frequentRowSizes(prefs, columns)
        val key = apps.joinToString { "${it.userSerial}/${it.packageName}/${it.className}" } +
            "|$columns|$textColor|$lastIconGeneration|$iconSizePx|$labelScale|${styleKey(prefs)}"
        if (key == frequentRowKey) return
        frequentRowKey = key
        // Long-pressed, each is a drawer icon like any other: its menu, and a
        // drag to the home screen.
        // Icons not rendered yet come in off the main thread, and the row
        // is built again once they are.
        val catalog = viewModel.appCatalog()
        val lateRound = frequentRowLate
        frequentRowLate = false
        if (!lateRound) {
            val missing = apps.filter { catalog.cachedIcon(it) == null }
            IconThread.renderAll(catalog, missing.map { it to null }) {
                frequentRowKey = null
                frequentRowLate = true
                updateFrequentRow()
            }
        }
        val entries = apps.map { app ->
            FrequentAppsRowView.Entry(
                app.label,
                // The round after late icons draws any still missing now,
                // so it can't ask again (#289).
                decorateIcon(catalog.cachedIcon(app) ?: catalog.iconFor(app).takeIf { lateRound }, app),
                onLongPress = { view -> onAppLongPress(view, app) },
                actions = { appActions(app) }
            ) { view ->
                onAppClick(view, app)
            }
        }
        val look = FrequentAppsRowView.CellLook(iconSizePx) { label ->
            LabelStyler.apply(label, prefs, onWallpaper = false, context = LabelContext.DRAWER)
            if (labelScale != 1f) label.setTextSize(TypedValue.COMPLEX_UNIT_PX, label.textSize * labelScale)
            label.visibility = if (prefs.drawerLabels) View.VISIBLE else View.GONE
        }
        binding.drawerFrequentRow.bindLabeled(entries, textColor, columns, sidePaddingDp = 0, look = look)
    }

    // The label prefs LabelStyler reads for the drawer (its style too) and the
    // badge prefs decorateIcon reads, so a change to any of them rebinds the
    // recents row.
    private fun styleKey(prefs: LauncherPrefs): String =
        listOf(
            prefs.styleConfig, prefs.labelSize, prefs.labelColor, prefs.labelShadow, prefs.labelFont,
            prefs.labelSingleLine, LabelStyler.evenRows(LabelContext.DRAWER, prefs),
            prefs.labelConfig, prefs.drawerLabels,
            prefs.badges, prefs.badgeStyle, prefs.badgeCounts, prefs.badgeApps,
            prefs.badgeColor, prefs.badgePosition, prefs.badgeScale, prefs.badgeTextColor,
            prefs.badgeCornerRadius, prefs.badgeOutline, prefs.badgeOnCorner
        ).joinToString("/")

    // A launch was recorded while open - most often from the drawer itself,
    // kept open behind the app. The row's key skips a rebind if its apps
    // didn't move.
    fun refreshFrequentRow() = updateFrequentRow()

    // The strip and its rule are one unit: a bare divider above the list
    // reads as a stray line. The list's sort button shows with or without
    // them (list: no query is filtering the list).
    // The top row's icon box and label scale. With Rows set, a short row
    // shrinks the grid's icons and labels (DrawerTileFit); the row takes the
    // same fit, or it stood over the list with bigger icons than the apps
    // under it (#268).
    private fun frequentRowSizes(prefs: LauncherPrefs, columns: Int): Pair<Int, Float> {
        val tileLook = if (currentStyle == DrawerStyle.VERTICAL_GRID) adapter.tileLook(context) else null
        if (tileLook != null) {
            return tileLook.drawnIconPx to tileLook.fit.labelScale
        }
        val baseDp = if (currentStyle == DrawerStyle.VERTICAL_LIST) ROW_ICON_DP else TILE_ICON_DP
        val iconSizePx = (context.dp(baseDp) * drawnIconScale(prefs)).toInt()
            .coerceAtMost((gridWidthPx() / columns - context.dp(TILE_SIDE_PADDING_DP)).coerceAtLeast(1))
        return iconSizePx to 1f
    }

    private fun setFrequentRowVisible(prefs: LauncherPrefs, visible: Boolean, list: Boolean) {
        binding.drawerFrequentRow.visibility = if (visible) View.VISIBLE else View.GONE
        sortBars.show(prefs, topRow = visible, list = list)
        headerVisible = visible || sortBars.listBar.visibility == View.VISIBLE
        placeListHeader()
    }

    private var headerVisible = false

    private fun placeListHeader() {
        val header = listHeader
        val sheet = binding.drawerSheet
        // In the list it takes the list's side padding; over the pages it
        // takes the same itself, so the row lines up with the columns.
        val side = if (currentStyle == DrawerStyle.PAGED_GRID) sidePaddingPx() else 0
        header.setPadding(side, 0, side, 0)
        if (currentStyle == DrawerStyle.PAGED_GRID) {
            adapter.setHeader(null)
            if (header.parent !== sheet) {
                (header.parent as? ViewGroup)?.removeView(header)
                sheet.addView(header, sheet.indexOfChild(binding.drawerListContainer))
            }
        } else {
            if (header.parent === sheet) sheet.removeView(header)
            adapter.setHeader(if (headerVisible) header else null)
            if (!headerVisible) recordHeaderHeight(0)
        }
    }

    // The All tab and the group tabs have a menu; the work and private tabs
    // have nothing in it to edit. A tab held while another shows becomes the
    // one showing first, so the list under the menu is the one it edits.
    private fun openTabMenu(tab: TabLayout.Tab): Boolean {
        val tag = tab.tag
        if (tag != null && tag !is DrawerGroup) return false
        if (!tab.isSelected) tab.select()
        // The tab holds its group as it was when the bar was built.
        val group = (tag as? DrawerGroup)?.let { held ->
            viewModel.drawerTabGroups().firstOrNull { it.id == held.id } ?: held
        }
        val menu = onTabMenu(tab.view, group)
        // Moved while still held, a group tab leaves its menu to be dragged.
        if (menu != null && group != null) tabReorder.arm(tab.view) { menu.dismiss() }
        return true
    }

    // The All tab's Show hidden apps: its list takes in the hidden apps too
    // until it is picked again or the drawer closes, and its name carries a
    // star meanwhile.
    var hiddenAppsShown = false
        private set

    fun toggleHiddenApps() = showHiddenApps(!hiddenAppsShown)

    // While shown, a hidden app stays on the All list even when a folder or
    // an isolated tab holds it: those list visible apps only, so it would
    // show nowhere and could never be unhidden from the drawer (#137).
    private fun peekedHiddenKeys(): Set<String> =
        if (hiddenAppsShown) viewModel.state.value.prefs.hiddenApps else emptySet()

    private fun showHiddenApps(show: Boolean) {
        if (show == hiddenAppsShown) return
        hiddenAppsShown = show
        val tabs = binding.drawerTabs
        (0 until tabs.tabCount).mapNotNull { tabs.getTabAt(it) }.firstOrNull { it.tag == null }
            ?.let { labelTab(it, allTabLabel(), viewModel.state.value.prefs.drawerTabContent) }
        if (populated) submit() else needsRefresh = true
    }

    // Icon only: the name stays as the tab's description, for TalkBack and
    // the tooltip.
    private fun labelTab(tab: TabLayout.Tab, label: String, content: DrawerTabContent) {
        tab.text = if (content.showsLabel) label else null
        tab.contentDescription = label
    }

    // What a group tab's picked icon is, so picking another rebuilds the bar.
    private fun iconKey(group: DrawerGroup): String =
        if (group.hasCustomIcon) "${group.iconPack}/${group.iconName}/${group.iconBase64?.hashCode()}" else ""

    private fun allTabLabel(): String =
        binding.root.context.getString(R.string.drawer_all) + if (hiddenAppsShown) "*" else ""

    // The bar's tabs in order (DrawerTabSlot): All, the group tabs (none
    // while the bar is off), Work, Private. Added unselected; see rebuildTabs.
    // The tab the user is on is kept by its tag, not its place, so a tab
    // moving along the bar stays the one shown.
    private fun addTabs(
        groups: List<DrawerGroup>,
        content: DrawerTabContent,
        all: Boolean,
        work: Boolean,
        private: Boolean
    ) {
        val tabs = binding.drawerTabs
        val context = binding.root.context
        fun add(tag: Any?, label: String, icon: () -> Drawable) {
            val tab = tabs.newTab().also { it.tag = tag }
            labelTab(tab, label, content)
            if (content.showsIcon) tab.icon = icon()
            tabs.addTab(tab, false)
        }
        DrawerTabSlot.order(all, groups, work, private).forEach { slot ->
            when (slot) {
                DrawerTabSlot.All -> add(null, allTabLabel()) { TabIcons.glyph(context, TabIcons.ALL) }
                is DrawerTabSlot.Group -> add(slot.group, slot.group.name) {
                    customTabIcon(slot.group)?.let { TabIcons.Untinted(it) }
                        ?: TabIcons.groupGlyph(context, slot.group.name)
                }
                DrawerTabSlot.Work ->
                    add(WorkTab, context.getString(R.string.drawer_work)) { TabIcons.glyph(context, TabIcons.WORK) }
                DrawerTabSlot.Private ->
                    add(PrivateTab, context.getString(R.string.drawer_private)) {
                        TabIcons.glyph(context, TabIcons.PRIVATE)
                    }
            }
        }
    }

    private fun rebuildTabs(prefs: LauncherPrefs) {
        val tabBarMode = prefs.drawerTabBar
        val groups = viewModel.drawerTabGroups()
        val workTab = workTabActive()
        // Private space apps need their own container: with no other tabs
        // they get a section at the end of the list, except in the paged
        // style, where their tab keeps the bar up with All beside it.
        val privateTab = privateTabActive() && !privateSectionActive(prefs)
        val tabsOff = tabBarMode == DrawerTabBar.NONE
        val hideAll = prefs.drawerHideAllTab && groups.isNotEmpty() && !tabsOff
        val key = "${tabBarMode.name}|${groups.joinToString { "${it.id}:${it.name}:${it.order}:${iconKey(it)}" }}|" +
            "$workTab|$privateTab|$hideAll|${prefs.drawerDefaultTab}|${prefs.drawerTabContent.name}"
        if (key == renderedTabsKey) return
        renderedTabsKey = key
        // A dragged tab and the ones it moved stay offset until here, where
        // the bar comes back in the order they show.
        tabReorder.reset()
        // Read before the tabs go: selecting one below overwrites it.
        val previous = selectedTab
        // A newly picked default tab shows straight away; any other rebuild
        // (a group added, renamed or moved, the work tab coming or going)
        // keeps the tab the user is on.
        val defaultChanged = prefs.drawerDefaultTab != renderedDefaultTab
        renderedDefaultTab = prefs.drawerDefaultTab

        val tabs = binding.drawerTabs
        tabs.removeAllTabs()
        // NONE hides the bar outright; with tabs unreachable the drawer must
        // show the All list, so the selection resets too.
        val nothingToTab = tabsOff || (groups.isEmpty() && !workTab)
        if (nothingToTab && !privateTab) {
            tabs.visibility = View.GONE
            applyInsetPadding()
            shownTabIndex = -1
            if (selectedTab != null) {
                selectedTab = null
                if (populated) submit()
            }
            return
        }

        tabs.visibility = View.VISIBLE
        applyInsetPadding()
        // Added unselected: the one-argument addTab selects the first tab
        // it adds, and the listener then overwrote selectedTab mid-rebuild,
        // so every rebuild landed on the default tab.
        addTabs(
            if (tabsOff) emptyList() else groups, prefs.drawerTabContent,
            all = !hideAll, work = workTab && !tabsOff, private = privateTab
        )
        wireTabViews()

        // The tab the user was on, else the default tab pref, else the first.
        fun indexOf(match: (Any?) -> Boolean): Int? =
            (0 until tabs.tabCount).firstOrNull { match(tabs.getTabAt(it)?.tag) }
        val kept = if (defaultChanged) null else when (previous) {
            is DrawerGroup -> indexOf { it is DrawerGroup && it.id == previous.id }
            WorkTab -> indexOf { it === WorkTab }
            PrivateTab -> indexOf { it === PrivateTab }
            else -> indexOf { it == null }
        }
        // The default tab is stored by the group's id (its name, for one
        // from before ids).
        val defaultId = prefs.drawerDefaultTab.takeIf { it.isNotEmpty() }
        val target = kept
            ?: defaultId?.let { id -> indexOf { it is DrawerGroup && it.id == id } }
            ?: 0
        rebuildingTabs = true
        try {
            tabs.getTabAt(target)?.select()
        } finally {
            rebuildingTabs = false
        }
        shownTabIndex = target
        selectedTab = tabs.getTabAt(target)?.tag
        if (tabSwipeable()) peekList ?: newTabPeek()
    }

    // Held, a tab opens its menu. Every view, reused ones too: TabLayout
    // pools them, and a reused one keeps the listener of the tab it had.
    private fun wireTabViews() {
        val tabs = binding.drawerTabs
        for (i in 0 until tabs.tabCount) {
            val tab = tabs.getTabAt(i) ?: continue
            tab.view.setOnLongClickListener { openTabMenu(tab) }
            tabReorder.watch(tab.view)
            tab.view.foreground = tabFocus()
        }
    }

    // A tab's keyboard focus and pointer hover highlight, in the bar's label
    // colour so it shows on a light drawer as on a dark one. A tab has no
    // press ripple (tabRippleColor): the indicator already marks it (#588).
    private fun tabFocus(): android.graphics.drawable.Drawable? =
        androidx.appcompat.content.res.AppCompatResources.getDrawable(context, R.drawable.focus_icon)
            ?.mutate()?.apply { setTint(tabFocusColor) }

    // Reconfigures layout manager, cell sizing, background, and scrubber when
    // the drawer-affecting prefs change; guarded so emissions are cheap.
    private fun applyStyle(prefs: LauncherPrefs) {
        val key = DrawerStyleKey.of(prefs, iconScale(prefs))
        if (key == appliedStyle) return
        appliedStyle = key

        applyTransition(prefs)

        val sheet = binding.drawerSheet
        val tabs = binding.drawerTabs
        val wantBottom = prefs.drawerTabBar == DrawerTabBar.BOTTOM

        val bars = SearchBarConfig.decode(prefs.searchBarConfig)
        homePlacement = SearchBarPlacement.fromName(bars.desktop.placement)
        val searchConfig = bars.drawer
        val barPlacement = DrawerBarPlacement.fromConfig(searchConfig)
        searchFieldVisible = barPlacement != DrawerBarPlacement.HIDDEN
        searchAtBottom = barPlacement == DrawerBarPlacement.BOTTOM
        if (!searchAtBottom) searchRowLifted = false
        searchGlobalOnTap = searchConfig.globalOnTap
        // Hidden, the bar takes its whole row with it: the row's own padding
        // stayed behind as a strip the list couldn't use (#513).
        binding.drawerSearchRow.visibility = if (searchFieldVisible) View.VISIBLE else View.GONE

        // Placement: physically move the whole search row like the tab bar
        // below; BOTTOM sits after everything else in the sheet.
        val searchRow = binding.drawerSearchRow
        val rowIndex = sheet.indexOfChild(searchRow)
        val rowTarget = if (searchAtBottom) sheet.childCount - 1 else 0
        if (rowIndex != rowTarget) {
            sheet.removeView(searchRow)
            sheet.addView(searchRow, if (searchAtBottom) sheet.childCount else 0)
        }

        // Tab bar placement, next to the search row: TOP right under a top
        // row (or first, with the row at the bottom), BOTTOM right above a
        // bottom row (or last). Placed by its neighbour, not by a fixed
        // index, which put the private space bar above the tabs on a second
        // pass. Visibility (incl. NONE) is rebuildTabs' job.
        val tabsIndex = sheet.indexOfChild(tabs)
        val rowAt = sheet.indexOfChild(searchRow)
        val placed = when {
            wantBottom && searchAtBottom -> tabsIndex == rowAt - 1
            wantBottom -> tabsIndex == sheet.childCount - 1
            searchAtBottom -> tabsIndex == 0
            else -> tabsIndex == rowAt + 1
        }
        if (!placed) {
            sheet.removeView(tabs)
            val target = when {
                wantBottom && searchAtBottom -> sheet.indexOfChild(searchRow)
                wantBottom -> sheet.childCount
                searchAtBottom -> 0
                else -> sheet.indexOfChild(searchRow) + 1
            }
            sheet.addView(tabs, target)
        }

        // Field styling (C7): filled pill vs outline, radius, start icon.
        val resolvedForBar = Styles.resolve(context, prefs).of(SurfaceId.DRAWER)
        val resolvedField = Styles.resolve(context, prefs).of(SurfaceId.DRAWER_SEARCH_BAR)
        val density = context.resources.displayMetrics.density
        searchPill.cornerRadius =
            (searchConfig.radius ?: DrawerSearchBarConfig.MAX_RADIUS).coerceIn(0, DrawerSearchBarConfig.MAX_RADIUS) * density
        val glass = searchConfig.pane
        binding.drawerSearchField.background = if (glass == null) {
            searchPill
        } else {
            GlassPillDrawable(glass, searchPill.cornerRadius)
        }
        if (searchConfig.filled) {
            searchPill.setColor(resolvedField.surface)
            searchPill.setStroke(0, android.graphics.Color.TRANSPARENT)
        } else {
            searchPill.setColor(android.graphics.Color.TRANSPARENT)
            searchPill.setStroke(
                (2 * density).toInt(),
                (0x5A shl 24) or (resolvedField.text and 0xFFFFFF)
            )
        }
        // The magnifier on the left is fixed, in the drawer's text colour.
        binding.drawerSearchIcon.visibility = View.VISIBLE
        binding.drawerSearchIcon.setImageResource(R.drawable.ic_search)
        binding.drawerSearchIcon.imageTintList =
            android.content.res.ColorStateList.valueOf(SearchBarButtons.iconTint(resolvedField.text))
        // The field isn't on a Material card, so its text follows its own style.
        binding.drawerSearch.setTextColor(resolvedField.text)
        binding.drawerSearchGhost.setTextColor((0x80 shl 24) or (resolvedField.text and 0xFFFFFF))
        binding.drawerSearchGhost.typeface = binding.drawerSearch.typeface
        // The empty field's text can be turned off, as the home bar's; the
        // field keeps its name for TalkBack either way.
        binding.drawerSearch.hint = if (searchConfig.hint) context.getString(R.string.drawer_search_hint) else null
        binding.drawerSearch.contentDescription =
            if (searchConfig.hint) null else context.getString(R.string.drawer_search_hint)
        binding.drawerSearch.setHintTextColor((0x8A shl 24) or (resolvedField.text and 0xFFFFFF))
        binding.drawerSearch.highlightColor =
            (0x40 shl 24) or (resolvedField.accent and 0xFFFFFF)

        // The group tabs follow the drawer palette too. The Tab type: a
        // short bar under the label (Classic) or a pill behind it (Bubble).
        tabs.setTabTextColors(withAlpha(resolvedForBar.text, TAB_TEXT_ALPHA), resolvedForBar.text)
        // The default tab glyphs follow the labels' colours; the icon sits
        // before the label (Label and icon), keeping the bar one line tall.
        tabs.tabIconTint = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
            intArrayOf(resolvedForBar.text, withAlpha(resolvedForBar.text, TAB_TEXT_ALPHA))
        )
        tabs.isInlineLabel = true
        tabFocusColor = resolvedForBar.text
        for (i in 0 until tabs.tabCount) tabs.getTabAt(i)?.view?.foreground = tabFocus()
        tabs.tabGravity = when (prefs.drawerTabAlign) {
            DrawerTabAlign.START -> TabLayout.GRAVITY_START
            DrawerTabAlign.CENTER -> TabLayout.GRAVITY_CENTER
        }
        // The paused Work tab's card and the pause button, on the drawer's colours.
        binding.drawerWorkPausedTitle.setTextColor(resolvedForBar.text)
        binding.drawerWorkPausedBody.setTextColor(withAlpha(resolvedForBar.text, TAB_TEXT_ALPHA))
        binding.drawerWorkTurnOff.setTextColor(resolvedForBar.text)
        privateSection.privateSectionTitle.setTextColor(resolvedForBar.text)
        privateSection.privateSectionInstall.setTextColor(resolvedForBar.text)
        privateSection.privateSectionSettings.setTextColor(resolvedForBar.text)
        privateSection.privateSectionLock.setTextColor(resolvedForBar.text)
        // The Private tab's own bar, as the tab-less section above.
        binding.drawerPrivateStatus.setTextColor(withAlpha(resolvedForBar.text, TAB_TEXT_ALPHA))
        binding.drawerPrivateInstall.setTextColor(resolvedForBar.text)
        binding.drawerPrivateSettings.setTextColor(resolvedForBar.text)
        binding.drawerPrivateLock.setTextColor(resolvedForBar.text)
        if (prefs.drawerTabStyle == DrawerTabStyle.BUBBLE) {
            val pill = GradientDrawable().apply {
                cornerRadius = TAB_BUBBLE_RADIUS_DP * density
                setColor(android.graphics.Color.WHITE)
            }
            val inset = (TAB_BUBBLE_INSET_DP * density).toInt()
            tabs.setSelectedTabIndicator(android.graphics.drawable.InsetDrawable(pill, 0, inset, 0, inset))
            tabs.setSelectedTabIndicatorGravity(TabLayout.INDICATOR_GRAVITY_STRETCH)
            tabs.isTabIndicatorFullWidth = true
            tabIndicatorColor = withAlpha(resolvedForBar.accent, TAB_BUBBLE_ALPHA)
            tabs.setSelectedTabIndicatorColor(tabIndicatorColor)
        } else {
            tabs.setSelectedTabIndicator(R.drawable.tab_indicator_drawer)
            tabs.setSelectedTabIndicatorGravity(TabLayout.INDICATOR_GRAVITY_BOTTOM)
            tabs.isTabIndicatorFullWidth = false
            tabIndicatorColor = resolvedForBar.accent
            tabs.setSelectedTabIndicatorColor(tabIndicatorColor)
        }

        // Header action buttons (C10): inside the field, at its right end,
        // rebuilt on every style pass; previous ones are tagged for removal.
        val field = binding.drawerSearchField
        val actionTag = "drawer-action-button"
        for (index in field.childCount - 1 downTo 0) {
            if (field.getChildAt(index).tag == actionTag) field.removeViewAt(index)
        }
        val actionButtons = SearchBarButtons.decode(prefs.drawerActionButtons)
        // Buttons carry their own touch padding, so the field's end inset shrinks.
        field.setPaddingRelative(
            field.paddingStart, field.paddingTop,
            ((if (actionButtons.isEmpty()) FIELD_END_DP else FIELD_END_WITH_BUTTONS_DP) * density).toInt(),
            field.paddingBottom
        )
        dateButton = null
        actionButtons.forEach { button ->
            lateinit var view: View
            view = SearchBarButtons.view(context, button, resolvedField.text) {
                SearchBarButtons.run(view, button, viewModel.state.value.prefs)
            }
            view.tag = actionTag
            val size = (SearchBarButtons.BUTTON_DP * density).toInt()
            val width = if (button == SearchBarChip.DATE) ViewGroup.LayoutParams.WRAP_CONTENT else size
            field.addView(view, LinearLayout.LayoutParams(width, size))
            if (button == SearchBarChip.DATE) dateButton = view as android.widget.TextView
        }
        alignSearchBarDate(field, binding.drawerSearchIcon.layoutParams.width)
        // Focusability is the pre-IME interception point: a non-focusable
        // EditText delivers a plain click and never starts an input connection.
        binding.drawerSearch.isFocusable = !searchGlobalOnTap
        binding.drawerSearch.isFocusableInTouchMode = !searchGlobalOnTap
        binding.drawerSearch.isCursorVisible = !searchGlobalOnTap

        applyInsetPadding()

        currentStyle = prefs.drawerStyle
        val recycler = binding.drawerRecycler

        when (currentStyle) {
            DrawerStyle.VERTICAL_GRID -> {
                adapter.displayMode = AppDrawerAdapter.DisplayMode.TILE
                val columns = columnCount(prefs)
                adapter.tileWidthPx = gridWidthPx() / columns
                adapter.sizePool(recycler.recycledViewPool, columns)
                adapter.prefillPool(recycler, columns)
                refreshGridRows(prefs)
                // Before the first layout there is no height to share out.
                if (setRows(prefs) > 0 && recycler.height == 0) {
                    recycler.doOnLayout { refreshGridRows(viewModel.state.value.prefs) }
                }
                setListLayout(
                    recycler,
                    DrawerLayoutManager(context, columns).apply {
                        spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                            override fun getSpanSize(position: Int): Int =
                                adapter.spanSizeAt(position, columns)
                        }
                    }
                )
            }
            DrawerStyle.VERTICAL_LIST -> {
                adapter.tileHeightPx = 0
                adapter.displayMode = AppDrawerAdapter.DisplayMode.ROW
                // One column: a list, with the grid's scrollbar arithmetic.
                setListLayout(recycler, DrawerLayoutManager(context, 1))
            }
            DrawerStyle.PAGED_GRID -> {
                adapter.tileHeightPx = 0
                adapter.displayMode = AppDrawerAdapter.DisplayMode.TILE
                // The flat list only shows here when there is nothing to
                // page: the empty state or the search rows, all full-width.
                setListLayout(recycler, DrawerLayoutManager(context, 1))
            }
        }
        val paged = currentStyle == DrawerStyle.PAGED_GRID
        applyListVisibility()
        placeListHeader()
        applyPageEffect(if (paged) prefs.drawerPageEffect else ScrollEffect.NONE)
        syncPages()
        adapter.notifyDataSetChanged()

        // Keep the drawer's current corners. The resolved DRAWER surface
        // reproduces the legacy drawerBgColor/drawerBgOpacity pair when no
        // style override exists.
        val resolvedDrawer = Styles.resolve(context, prefs).of(SurfaceId.DRAWER)
        // Fast scrollbar: the thumb and its letter bubble follow the accent
        // (or a fixed color from the pref, "Scroll accent color"), the
        // track the drawer text at Launcher3's 30/255.
        (binding.drawerFrequentDivider.background?.mutate() as? GradientDrawable)
            ?.setColor((0x33 shl 24) or (resolvedDrawer.text and 0xFFFFFF))
        sortBars.applyColors(resolvedDrawer.text)
        binding.drawerFastScroller.setColors(
            thumb = LabelStyler.parseColor(prefs.drawerScrubberColor, resolvedDrawer.accent),
            track = (FAST_SCROLL_TRACK_ALPHA shl 24) or (resolvedDrawer.text and 0xFFFFFF),
            bubbleText = context.getColor(R.color.onAccent)
        )
        drawerBackground.setColor(resolvedDrawer.surface)
        // Elevation shadow under a translucent sheet reads as muddy.
        binding.drawerSheet.elevation =
            if (resolvedDrawer.surface ushr 24 < 250) 0f else 12f * context.resources.displayMetrics.density
        wallpaperBlur.setStrength(prefs.drawerBgBlur, opaque = resolvedDrawer.surface ushr 24 == 0xFF)

        updateFastScrollerVisibility()
    }

    // A new layout manager starts at the list's top. A style pass comes with
    // no change of style too: the system bars' insets or the window size
    // moving, the wallpaper's colours. With the drawer kept behind an app,
    // the kept scroll jumped to the top on the way back (#432), so the old
    // manager's place goes to the new one.
    private fun setListLayout(recycler: RecyclerView, manager: RecyclerView.LayoutManager) {
        val kept = recycler.layoutManager?.onSaveInstanceState()
        recycler.layoutManager = manager
        if (kept != null) manager.onRestoreInstanceState(kept)
    }

    // Re-applies colors after an out-of-band style invalidation (wallpaper
    // palette change) that no prefs emission announces.
    fun invalidateStyle() {
        appliedStyle = null
        applyStyle(viewModel.state.value.prefs)
        // Folder entries hold the composed drawable, including its background.
        if (viewModel.drawerFolderGroups().isNotEmpty()) {
            if (populated && (isVisible || isPulling)) submit() else needsRefresh = true
        }
    }

    // The fast scrollbar rides the list: none over search results, or over
    // the paged style's pages. A list not sorted by name keeps it, moving
    // item by item without a letter.
    private fun updateFastScrollerVisibility() {
        val prefs = viewModel.state.value.prefs
        val searchEmpty = binding.drawerSearch.text.isNullOrBlank()
        val show = prefs.drawerFastScroller && searchEmpty &&
            prefs.drawerStyle != DrawerStyle.PAGED_GRID &&
            binding.drawerWorkPaused.visibility != View.VISIBLE
        binding.drawerFastScroller.visibility = if (show) View.VISIBLE else View.GONE
        if (show) binding.drawerFastScroller.updateThumb()
    }

    // Width the grid actually gets: the sheet once it has been laid out,
    // else the window. In landscape the two differ by the side insets, and
    // sizing off the raw display width there hands out a column that lives
    // under the navigation bar. The drawer's side padding comes off both
    // edges, unless `padded` is false: the column count is taken without
    // it, so padding pulls the columns in rather than dropping one.
    private fun gridWidthPx(padded: Boolean = true): Int {
        val sides = if (padded) 2 * sidePaddingPx() else 0
        val laidOut = binding.drawerSheet.width - binding.drawerSheet.paddingLeft -
            binding.drawerSheet.paddingRight
        if (laidOut > 0) return (laidOut - sides).coerceAtLeast(1)
        val metrics = context.resources.displayMetrics
        return (metrics.widthPixels - barInsets.left - barInsets.right - sides).coerceAtLeast(1)
    }

    private fun sidePaddingPx(): Int = context.dp(viewModel.state.value.prefs.drawerPaddingH)

    // Columns for the current window. Landscape has a grid of its own, as
    // the reference does (#472): a landscape count set there is used as it
    // is. Left at Auto, the portrait count stands in for it, scaled: taken
    // literally in landscape it stretches four columns over a window twice
    // as wide, so it keeps the cell the size it has in portrait. With no
    // count set at all, both orientations derive from the available width.
    private fun columnCount(prefs: LauncherPrefs): Int {
        if (isLandscape() && prefs.drawerColumnsLand > 0) return prefs.drawerColumnsLand
        val metrics = context.resources.displayMetrics
        // The automatic cell grows with the icon it has to hold, and starts
        // wider on a tablet: ten 48dp icons across a 10" screen is a contact
        // sheet, not a drawer.
        val baseCellDp = if (com.supernova.launcher.data.DeviceProfile.isWide(context)) WIDE_CELL_DP else MIN_CELL_DP
        val minCellPx = (metrics.density * baseCellDp * iconScale(prefs).coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        val width = gridWidthPx(padded = false)
        if (prefs.drawerColumns <= 0) return (width / minCellPx).coerceAtLeast(3)
        if (!isLandscape()) return prefs.drawerColumns
        // The portrait window is the short edge of this display, minus the
        // side insets the sheet is already clear of.
        val portraitWidth = minOf(metrics.widthPixels, metrics.heightPixels)
            .minus(barInsets.left + barInsets.right)
            .coerceAtLeast(1)
        val cell = (portraitWidth.toFloat() / prefs.drawerColumns).coerceAtLeast(1f)
        // Never below the columns asked for, even past MAX_COLUMNS.
        return (width / cell).roundToInt().coerceIn(prefs.drawerColumns, maxOf(prefs.drawerColumns, MAX_COLUMNS))
    }

    // For search's app tiles, which line up with the drawer's grid.
    fun columns(): Int = columnCount(viewModel.state.value.prefs)

    fun tileLook(): AppDrawerAdapter.TileLook = when (currentStyle) {
        DrawerStyle.VERTICAL_GRID -> adapter.tileLook(context)
        DrawerStyle.PAGED_GRID -> adapter.tileLook(context, pageTileHeightPx, pageTileContentPx, pageTileCompactPx)
        DrawerStyle.VERTICAL_LIST -> adapter.tileLook(context, row = 0, baseDp = ROW_ICON_DP)
    }

    // The drawer's own icon size, or the desktop's when it follows that.
    // This is the size asked for: the grid is laid out against it, so a
    // home cell shrinking an icon never moves the drawer's columns or rows.
    private fun iconScale(prefs: LauncherPrefs): Float =
        if (prefs.drawerMatchDesktop) prefs.iconScale else prefs.drawerIconScale

    // The size the drawer DRAWS an icon at: while it follows the desktop,
    // the desktop's drawn icon, which a cell too small for the size has
    // shrunk (IconFitRoom). One Icon size value is then one icon size on
    // the home screen, in the dock and here, labels or no labels (#383).
    private fun drawnIconScale(prefs: LauncherPrefs): Float {
        val scale = iconScale(prefs)
        if (!prefs.drawerMatchDesktop) return scale
        val box = (context.dp(IconFitRoom.BASE_DP) * scale).toInt()
        val fit = IconFitRoom.desktopFit(
            prefs.gridCols, prefs.gridRows, box, context.dp(IconFitRoom.PADDING_DP)
        )
        return scale * fit
    }

    // The desktop's cell changed size while the prefs did not, so the icon
    // the drawer draws changed with it (#383).
    fun onDesktopRoomChanged() {
        val prefs = viewModel.state.value.prefs
        if (!prefs.drawerMatchDesktop) return
        if (adapter.setDisplay(drawnIconScale(prefs), prefs.drawerLabels, prefs)) refreshGridRows(prefs)
    }

    private fun isLandscape(): Boolean =
        context.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE

    // A landscape row count the user set (#472), used as it is, unlike the
    // portrait count standing in for it.
    private fun landRowsSet(prefs: LauncherPrefs): Boolean = isLandscape() && prefs.drawerRowsLand > 0

    // The row count set for the current window; 0 for Auto.
    private fun setRows(prefs: LauncherPrefs): Int =
        if (landRowsSet(prefs)) prefs.drawerRowsLand else prefs.drawerRows

    // The window rotated or was resized under a live drawer. Column counts,
    // page cuts and inset padding are all measured against it, and none of
    // them are announced by a prefs emission.
    fun onWindowResized() {
        appliedStyle = null
        applyStyle(viewModel.state.value.prefs)
        applyInsetPadding()
        binding.drawerSheet.doOnLayout {
            appliedStyle = null
            applyStyle(viewModel.state.value.prefs)
        }
    }

    // Paged style: the flat list, cut into fixed rows x columns pages. Real
    // page views are what let the page effect and the wrap-around work; the
    // flat adapter still holds the filtered list and pages mirror it.
    private inner class DrawerPagerAdapter : RecyclerView.Adapter<PageHolder>() {
        var pages: List<List<Any>> = emptyList()
        var infinite = false
        var columns = 4

        override fun getItemCount(): Int = when {
            pages.isEmpty() -> 0
            infinite && pages.size > 1 -> pages.size * INFINITE_LOOPS
            else -> pages.size
        }

        // Where the first page is. Wrapping works by starting deep inside a
        // repeated list, so the first page has somewhere to scroll back to.
        fun firstPosition(): Int = if (infinite && pages.size > 1) pages.size * (INFINITE_LOOPS / 2) else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val recycler = RecyclerView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                layoutManager = GridLayoutManager(parent.context, columns)
                itemAnimator = null
                isNestedScrollingEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                clipToPadding = false
                addOnItemTouchListener(newPullToSearchListener())
                addOnItemTouchListener(newPageSwipeClose())
                addOnScrollListener(newScrollKeyboardHider())
            }
            return PageHolder(recycler)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            // A recycled page can carry the page effect's transform from
            // another position; see WorkspacePagerAdapter.onBindViewHolder.
            PageTransformers.resetTransforms(holder.itemView)
            holder.bind(pages[position % pages.size], columns)
        }

        // A page put away in the pool hands its tiles to its own tile pool
        // now. Left on it, the next page bound into it inflated a fresh set:
        // the old ones only reached the pool after that layout (#340).
        override fun onViewRecycled(holder: PageHolder) = holder.releaseTiles()
    }

    private inner class PageHolder(private val recycler: RecyclerView) :
        RecyclerView.ViewHolder(recycler) {

        private val pageAdapter = newCellAdapter().also { recycler.adapter = it }

        init {
            // A page's worth of spare tiles: a page bound to another slice
            // kept five and inflated the rest.
            pageAdapter.sizePool(recycler.recycledViewPool, columnCount(viewModel.state.value.prefs))
        }

        fun bind(items: List<Any>, columns: Int) {
            (recycler.layoutManager as GridLayoutManager).spanCount = columns
            val side = sidePaddingPx()
            if (recycler.paddingLeft != side || recycler.paddingRight != side) recycler.setPadding(side, 0, side, 0)
            configurePage(pageAdapter, columns)
            pageAdapter.submitPage(items)
        }

        fun releaseTiles() {
            if (recycler.childCount > 0) recycler.swapAdapter(pageAdapter, true)
        }

        // See stockSparePages.
        fun stockTile(target: Int): Boolean = pageAdapter.stockTile(recycler, target)
    }

    private fun configurePage(pageAdapter: AppDrawerAdapter, columns: Int) {
        pageAdapter.displayMode = AppDrawerAdapter.DisplayMode.TILE
        pageAdapter.tileWidthPx = gridWidthPx() / columns
        pageAdapter.tileHeightPx = pageTileHeightPx
        pageAdapter.tileContentPx = pageTileContentPx
        pageAdapter.tileCompactPx = pageTileCompactPx
        lastDisplay?.let { pageAdapter.setDisplay(it.first, it.second, it.third) }
    }

    private val pagerAdapter by lazy { DrawerPagerAdapter() }

    private var appliedPageEffect: ScrollEffect? = null

    // The paged drawer's page effect. The old one's leftovers (alpha,
    // rotation) come off the pages laid out now; the rest on attach.
    private fun applyPageEffect(effect: ScrollEffect) {
        if (effect == appliedPageEffect) return
        appliedPageEffect = effect
        (binding.drawerPager.getChildAt(0) as? RecyclerView)?.let { pages ->
            for (index in 0 until pages.childCount) PageTransformers.resetTransforms(pages.getChildAt(index))
        }
        binding.drawerPager.setPageTransformer(PageTransformers.forEffect(effect))
    }

    // The pages beside the one in view are built and bound while it sits
    // still, as the home pager's are. Built on demand, the next page
    // inflated a whole page of tiles on the swipe's first frame, and with
    // more icons than the icon cache holds, each one rendered after the page
    // had already slid in: a page of blank icons until the swipe ended
    // (#340). Spare pages, their tiles inflated, wait in the pager's pool for
    // the pages a swipe brings in. Both are built while the main thread is
    // idle, a tile at a time, as the list's spare tiles are
    // (AppDrawerAdapter.prefillPool), and the neighbours only once the
    // drawer has settled open: the pager has no pages before the first open,
    // and binding two then slowed it.
    private var sparePage: PageHolder? = null
    private var stockingSpares = false
    private var spareTiles = 0

    private fun stockSparePages(tiles: Int) {
        spareTiles = tiles
        val outer = binding.drawerPager.getChildAt(0) as? RecyclerView ?: return
        if (stockingSpares) return
        stockingSpares = true
        android.os.Looper.myQueue().addIdleHandler {
            val more = currentStyle == DrawerStyle.PAGED_GRID && outer.isAttachedToWindow &&
                outer.adapter === pagerAdapter && (stockSpareStep(outer) || !bindNeighbours())
            if (!more) {
                stockingSpares = false
                sparePage = null
            }
            more
        }
    }

    // One tile into the spare page being built, or that page into the pool
    // once full. False when the pool holds enough spares.
    private fun stockSpareStep(outer: RecyclerView): Boolean {
        val pool = outer.recycledViewPool
        val page = sparePage
            ?: if (pool.getRecycledViewCount(PAGE_TYPE) < SPARE_PAGES) {
                pagerAdapter.createViewHolder(outer, PAGE_TYPE).also { sparePage = it }
            } else {
                return false
            }
        if (!page.stockTile(spareTiles)) {
            pool.putRecycledView(page)
            sparePage = null
        }
        return sparePage != null || pool.getRecycledViewCount(PAGE_TYPE) < SPARE_PAGES
    }

    // False to wait: the drawer is still opening. A closed drawer gives up;
    // the next open asks again (prepareContent).
    private fun bindNeighbours(): Boolean {
        val pager = binding.drawerPager
        val settled = isExpanded && !isPulling && progressAnimator == null && progress >= 1f
        if (settled && pager.offscreenPageLimit != 1) pager.offscreenPageLimit = 1
        return settled || !isVisible
    }

    // The rows per page of the last cut: the pager's height can change after
    // it (the header above it fills in on the first open, the tab bar comes
    // and goes), and a pager that now fits a different count is cut again.
    private var cutRows = 0
    // A page's rows share out its height, as the vertical grid's rows share
    // out the list's (refreshGridRows): the row height and the tile it fits
    // (DrawerTileFit), 0 before the pager has a height. The rows sat at the
    // tiles' own height before, bunched at the top of the page (#505).
    private var pageTileHeightPx = 0
    private var pageTileContentPx = 0
    private var pageTileCompactPx = 0
    // The pager height and what else the tile was measured for last.
    private var cutHeight = 0
    private var pageTileKey: List<Any?>? = null
    // The setDisplay arguments the flat adapter last got, replayed onto every
    // page adapter as it binds.
    private var lastDisplay: Triple<Float, Boolean, LauncherPrefs>? = null

    // Re-cuts the pages from the flat list. Cheap enough to call after every
    // change to that list; a no-op unless the paged style is showing.
    private fun syncPages() {
        if (currentStyle != DrawerStyle.PAGED_GRID) return
        val pager = binding.drawerPager
        // No matches means no pages: the flat list shows instead, so the
        // empty state has somewhere to render (applyListVisibility). Set
        // first: a pager hidden since the start has no height to wait for.
        applyListVisibility()
        if (pager.height == 0 && adapter.items().isNotEmpty()) {
            pager.doOnLayout { syncPages() }
            return
        }
        val prefs = viewModel.state.value.prefs
        val columns = columnCount(prefs)
        val rows = pageRows(prefs)
        cutRows = rows
        fitPageRows(rows, columns)
        val perPage = (rows * columns).coerceAtLeast(1)
        val pages = adapter.items().chunked(perPage)
        val infinite = tabPaging().infinitePages(prefs.drawerInfiniteScroll)
        val modeChanged = infinite != pagerAdapter.infinite
        val oldCount = pagerAdapter.pages.size
        val oldPage = pager.currentItem % oldCount.coerceAtLeast(1)
        pagerAdapter.columns = columns
        pagerAdapter.infinite = infinite
        pagerAdapter.pages = pages
        if (pager.adapter !== pagerAdapter) {
            pager.adapter = pagerAdapter
        } else {
            pagerAdapter.notifyDataSetChanged()
        }
        val center = infinite && (oldCount == 0 || pager.currentItem == 0)
        if (pages.isNotEmpty() && (modeChanged || center)) {
            pager.setCurrentItem(pagerAdapter.firstPosition() + oldPage.coerceAtMost(pages.lastIndex), false)
        }
        if (pages.size > 1) stockSparePages(perPage)
    }

    // Rows a page holds. 0 keeps the original derive-from-height behavior. A
    // portrait row count standing in for landscape (its own left at Auto),
    // and a landscape count too many for the window, are held to the rows
    // that fit: pages taller than the pager silently lose their last row.
    // A row is a tile's height: at least the minimum item_drawer_app
    // declares, never less. A tile's icon box grows with the icon size
    // (AppDrawerAdapter), and the row with it; a smaller icon leaves the
    // tile at its minimum.
    private fun minTileHeightPx(prefs: LauncherPrefs): Int {
        val iconGrowth = (context.dp(TILE_ICON_DP) * (iconScale(prefs) - 1f)).roundToInt().coerceAtLeast(0)
        return context.dp(TILE_MIN_HEIGHT_DP) + iconGrowth
    }

    // The vertical grid with Rows set: the list's height shared out between
    // them (DrawerTileFit.rowHeight), as the paged style cuts its pages, so
    // more rows sit closer together. A row too short for its tile fits the
    // tile into it: the padding goes, then the label's second line, then
    // icon and label shrink. Auto (and anything not yet measurable) keeps
    // tiles at their own height.
    private fun refreshGridRows(prefs: LauncherPrefs) {
        if (currentStyle != DrawerStyle.VERTICAL_GRID) return
        val recycler = binding.drawerRecycler
        val rows = setRows(prefs)
        val height = gridRowsHeight()
        if (height > 0) IconFitRoom.drawerHeightPx = height
        val measured = if (rows > 0 && height > 0) adapter.measureTile(recycler) else null
        val content = measured?.get(0) ?: 0
        val compact = measured?.get(1) ?: 0
        // A portrait count standing in for landscape keeps the floor.
        val floored = isLandscape() && !landRowsSet(prefs)
        val rowHeight = if (measured == null) 0 else DrawerTileFit.rowHeight(height, rows, compact, floored)
        if (rowHeight == adapter.tileHeightPx && content == adapter.tileContentPx &&
            compact == adapter.tileCompactPx
        ) {
            return
        }
        adapter.tileHeightPx = rowHeight
        adapter.tileContentPx = content
        adapter.tileCompactPx = compact
        adapter.notifyItemRangeChanged(0, adapter.itemCount)
        // The top row takes the tiles' fit (updateFrequentRow).
        frequentRowKey = null
        updateFrequentRow()
    }

    // The height the rows share out. A keyboard pushing the list up (a
    // search field at the bottom, or the lifted row before API 30) shrank
    // every row while it showed, and they stayed shrunk once it went
    // (#268): the rows take the height the list has without it.
    private fun gridRowsHeight(): Int {
        val recycler = binding.drawerRecycler
        val laidOut = recycler.height - recycler.paddingTop - recycler.paddingBottom
        gridInnerHeightPx = laidOut
        val keyboardUp = imeVisible || keyboardHeight > 0 || searchRowLifted
        if (!keyboardUp && laidOut > 0) keyboardFreeHeightPx = laidOut
        return if (keyboardUp && keyboardFreeHeightPx > 0) keyboardFreeHeightPx else laidOut
    }

    // The list's height inside its padding when refreshGridRows last ran,
    // and the last one taken with no keyboard up.
    private var gridInnerHeightPx = 0
    private var keyboardFreeHeightPx = 0

    // The rows share out the list's height, so they follow it: insets,
    // tab and private bars, the window. A refresh only ran on a setting
    // change before, so a height taken mid-change stayed until the next
    // one, a sort change for instance (#268).
    private fun watchGridHeight() {
        val recycler = binding.drawerRecycler
        recycler.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val inner = recycler.height - recycler.paddingTop - recycler.paddingBottom
            if (inner > 0 && inner != gridInnerHeightPx && currentStyle == DrawerStyle.VERTICAL_GRID) {
                gridInnerHeightPx = inner
                recycler.post { refreshGridRows(viewModel.state.value.prefs) }
            }
        }
    }

    private fun pageRows(prefs: LauncherPrefs): Int {
        val pager = binding.drawerPager
        // Or the count runs a row past the page.
        val rowHeight = minTileHeightPx(prefs)
        // The pager's bottom padding keeps the navigation bar's strip.
        val fits = ((pager.height - pager.paddingTop - pager.paddingBottom) / rowHeight).coerceAtLeast(2)
        if (landRowsSet(prefs)) return minOf(prefs.drawerRowsLand, fits)
        return prefs.drawerRows.takeIf { it > 0 }
            ?.let { if (isLandscape()) minOf(it, fits) else it }
            ?: fits.coerceAtLeast(3)
    }

    // The row height a page of `rows` shares out of the pager's height, and
    // the tile measured into it, as refreshGridRows does for the vertical
    // grid. A row too short for its tile fits the tile into it.
    private fun fitPageRows(rows: Int, columns: Int) {
        val pager = binding.drawerPager
        val inner = pager.height - pager.paddingTop - pager.paddingBottom
        cutHeight = inner
        val width = gridWidthPx() / columns
        val key = listOf(inner, rows, width, lastDisplay)
        if (key == pageTileKey && pageTileContentPx > 0) return
        // The flat list's tiles take the page's column width to be measured;
        // in this style it only shows full-width rows.
        adapter.tileWidthPx = width
        val measured = if (inner > 0 && rows > 0) adapter.measureTile(binding.drawerRecycler) else null
        pageTileKey = key.takeIf { measured != null }
        pageTileContentPx = measured?.get(0) ?: 0
        pageTileCompactPx = measured?.get(1) ?: 0
        // pageRows holds a landscape cut to the rows that fit already.
        pageTileHeightPx = if (measured == null) 0 else DrawerTileFit.rowHeight(inner, rows, pageTileCompactPx, false)
    }


    private val context: Context get() = binding.root.context

    private companion object {
        const val OPAQUE = 255
        // showKeyboard's retries: up to ten, 50ms apart (half a second in
        // all), and how long after the ask a window that gets focus (back)
        // asks again.
        const val KEYBOARD_TRIES = 10
        const val KEYBOARD_RETRY_MS = 50L
        const val KEYBOARD_FOCUS_WAIT_MS = 1500L
        // verifyKeyboard: how long after an accepted request the insets are
        // read (past the keyboard's first animation frame), and how many
        // more asks a keyboard that stayed down gets.
        const val KEYBOARD_CHECK_MS = 400L
        const val KEYBOARD_CHECKS = 2
        // Launcher3's MAX_TRACK_ALPHA.
        const val FAST_SCROLL_TRACK_ALPHA = 30
        // Narrowest a drawer cell is allowed to get when the column count is
        // derived from the width rather than set, and the ceiling on the
        // count landscape scaling may reach.
        const val MIN_CELL_DP = 72f
        const val WIDE_CELL_DP = 96f
        // The icon box and the minimum height item_drawer_app declares.
        const val TILE_ICON_DP = 48
        const val TILE_MIN_HEIGHT_DP = 98
        // The icon box item_drawer_app_row declares.
        const val ROW_ICON_DP = 40
        // The search field's end inset alone, and beside its action buttons
        // (36dp, padded), which sit inside it.
        const val FIELD_END_DP = 16
        // The row at rest away from the navigation bar: 16 + the 56dp field + 12.
        const val SEARCH_ROW_HEIGHT_DP = 84
        // How far in from the list's top and bottom edges its rows fade.
        const val LIST_FADE_DP = 32
        const val FIELD_END_WITH_BUTTONS_DP = 4
        // item_drawer_app's 4dp side padding, both sides.
        const val TILE_SIDE_PADDING_DP = 8
        const val MAX_COLUMNS = 12
        // A switched-to tab's list starts a quarter of its width aside and
        // settles in this long (before the animation speed pref).
        const val TAB_SLIDE_FRACTION = 0.25f
        const val TAB_SLIDE_MS = 160L
        // A swiped-to tab's list fades up from here as it settles.
        const val FAST_SCROLLER_FADE_MS = 150L
        // The Bubble tab type's pill: fully round, 6dp inside the bar's
        // height at top and bottom.
        const val TAB_BUBBLE_RADIUS_DP = 100f
        const val TAB_BUBBLE_INSET_DP = 6f
        // An unselected tab's label, and the Bubble pill's fill.
        const val TAB_TEXT_ALPHA = 0xB3
        const val TAB_BUBBLE_ALPHA = 0x3D

        fun withAlpha(color: Int, alpha: Int): Int = androidx.core.graphics.ColorUtils.setAlphaComponent(color, alpha)
        // Repeats of the real page list that stand in for a wrap-around.
        const val INFINITE_LOOPS = 200
        // The pager's one view type, and how many built pages wait in its
        // pool: the pages it holds at rest and in a swipe (the one in view,
        // its neighbours, the next one in) come out of these.
        const val PAGE_TYPE = 0
        const val SPARE_PAGES = 3
        const val TRANSITION_MS = DrawerOpenCurve.IN_PLACE_MS
        const val SLIDE_MS = DrawerOpenCurve.SLIDE_MS
        const val FALLBACK_CORNER_DP = 32f
        // The search window's plate opens in 160 ms; the desktop goes with it.
        const val SEARCH_HOLD_MS = 160L
        const val ZOOM_FROM = DrawerOpenCurve.ZOOM_FROM
        const val PULL_TO_SEARCH_DP = 56f
        const val VELOCITY_UNITS_MS = 1000
    }
}

// The closed drawer is parked expanded and GONE. Its settle can finish
// after the sheet has been shown again, and a later EXPANDED while still
// parked must never fade the desktop behind an absent drawer (#665).
internal class DrawerExpansion {
    private var parkingPending = false

    fun parking() {
        parkingPending = true
    }

    fun onExpanded(visible: Boolean): Boolean {
        val opened = visible && !parkingPending
        parkingPending = false
        return opened
    }
}
