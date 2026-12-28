package com.supernova.launcher

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.children
import androidx.core.view.isGone
import androidx.core.view.updateLayoutParams
import androidx.activity.addCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.viewModels
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.supernova.launcher.ui.ShortcutItem
import com.supernova.launcher.ui.dp
import com.supernova.launcher.ui.showTracked
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.view.drawToBitmap
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import com.supernova.launcher.ui.DragPayload
import com.supernova.launcher.ui.LiveDragController
import com.supernova.launcher.ui.WidgetController
import com.supernova.launcher.ui.clampAnchor
import com.supernova.launcher.ui.currentWorkspaceCanvas
import com.supernova.launcher.ui.dismissForAction
import com.supernova.launcher.ui.describeIcon
import com.supernova.launcher.ui.redescribeIcon
import com.supernova.launcher.ui.screenRect
import com.supernova.launcher.ui.shownFolderName
import com.supernova.launcher.ui.toLaunchableApp
import com.supernova.launcher.ui.WorkspaceCanvas
import com.supernova.launcher.data.AppOverride
import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.DockWidgets
import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.DrawerTarget
import com.supernova.launcher.data.FolderToDrawer
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LARGE_ICON_SPAN
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.isLargeIcon
import com.supernova.launcher.data.launchFollowing
import com.supernova.launcher.data.LauncherRepository
import com.supernova.launcher.data.SystemApps
import com.supernova.launcher.data.WorkspaceGeometry
import com.supernova.launcher.databinding.ActivityLauncherBinding
import com.supernova.launcher.databinding.DialogMoveToDrawerBinding
import com.supernova.launcher.databinding.ItemIconBinding
import com.supernova.launcher.gesture.Gesture
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureDefaults
import com.supernova.launcher.gesture.HomeButtonAction
import com.supernova.launcher.gesture.HomeGestureDetector
import com.google.android.material.snackbar.Snackbar
import com.supernova.launcher.ui.snackbar
import com.supernova.launcher.notification.NotificationPreview
import com.supernova.launcher.notification.SupernovaNotificationListener
import com.supernova.launcher.ui.Animations
import com.supernova.launcher.ui.AppEditSheet
import com.supernova.launcher.ui.AppReturn
import com.supernova.launcher.ui.DesktopPreviewsOverlay
import com.supernova.launcher.ui.LaunchAnimation
import com.supernova.launcher.ui.PopupExtraRow
import com.supernova.launcher.ui.IconAction
import com.supernova.launcher.ui.IconActionPlan.Kind as ActionKind
import com.supernova.launcher.ui.PopupRows
import com.supernova.launcher.ui.PopupShortcuts
import com.supernova.launcher.ui.PopupShortcutMode
import com.supernova.launcher.ui.HomeOrientation
import com.supernova.launcher.ui.WallpaperScrollMode
import com.supernova.launcher.ui.MenuPlace
import com.supernova.launcher.ui.SupernovaPopupMenu
import com.supernova.launcher.ui.snapToHalfCell
import com.supernova.launcher.ui.BadgeDiff
import com.supernova.launcher.ui.BadgeStyle
import com.supernova.launcher.ui.FolderEditSheet
import com.supernova.launcher.ui.LabelStyler
import com.supernova.launcher.ui.SwipeArrowDrawable
import com.supernova.launcher.ui.FolderIconDrawable
import com.supernova.launcher.ui.FolderMemberAdapter
import com.supernova.launcher.ui.FolderTileSwipeHold
import com.supernova.launcher.ui.FolderPopup
import com.supernova.launcher.ui.FolderReorderDrag
import com.supernova.launcher.ui.PausedIcon
import com.supernova.launcher.ui.PendingStarts
import com.supernova.launcher.ui.LauncherUiState
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.BottomChrome
import com.supernova.launcher.ui.BottomChrome.BarSlot
import com.supernova.launcher.ui.PageSwipeGuard
import com.supernova.launcher.ui.PageAnnouncements
import com.supernova.launcher.ui.PageTransformers
import com.supernova.launcher.ui.pagePaddingVPx
import com.supernova.launcher.ui.CustomCardEditorSheet
import com.supernova.launcher.ui.DockBgStyle
import com.supernova.launcher.ui.DrawerController
import com.supernova.launcher.ui.FeedController
import com.supernova.launcher.ui.FeedRightSwipe
import com.supernova.launcher.ui.IconFitRoom
import com.supernova.launcher.ui.IndicatorStyle
import com.supernova.launcher.ui.SearchBarConfig
import com.supernova.launcher.ui.SearchController
import com.supernova.launcher.ui.ScrollEffect
import com.supernova.launcher.ui.WorkspacePagerAdapter
import com.supernova.launcher.ui.reason
import com.supernova.launcher.ui.theme.ThemeEngine
import com.supernova.launcher.widget.WidgetResizeFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class LauncherActivity :
    AppCompatActivity(),
    WorkspacePagerAdapter.Host,
    LiveDragController.Host,
    WidgetController.Host,
    com.supernova.launcher.ui.VoiceSearch.Host {

    private lateinit var binding: ActivityLauncherBinding
    private val viewModel: LauncherViewModel by viewModels { LauncherViewModel.Factory(appGraph) }

    override lateinit var workspaceAdapter: WorkspacePagerAdapter
    private lateinit var drawer: DrawerController
    private lateinit var drag: LiveDragController
    internal lateinit var widgets: WidgetController
        private set
    private lateinit var search: SearchController
    private lateinit var feed: FeedController
    // Swipe-up drawer pull (a finger-tracking open): armed on a down
    // that may become a swipe-up, active once it does. See trackDrawerPull.
    private var drawerPullArmed = false
    private var drawerPullActive = false
    private var drawerPullDownX = 0f
    private var drawerPullDownY = 0f
    private var drawerPullVelocity: android.view.VelocityTracker? = null
    // A drawer left open behind a launched app because drawerAutoClose is off.
    // Screen-off resets the home screen, but honours that pref: locking the
    // phone while inside the launched app must not close the drawer the user
    // is coming back to. Cleared once the launcher is resumed.
    private var drawerKeptBehindLaunch = false
    // Circle's and Adaptive icon's launcher-side part (launchWithAnimation).
    private val launchPrelude by lazy { com.supernova.launcher.ui.LaunchPrelude(binding.root) }
    private var appReturn: AppReturn? = null
    // The wallpaper's blur behind the drawer and the feed: one per window,
    // each page holding a source of its own.
    private val windowBlur by lazy { com.supernova.launcher.ui.WindowBlur(window) }
    // The wallpaper blurred behind the dock's background (dockBgBlur).
    private val dockBlur by lazy { com.supernova.launcher.ui.SamsungBlur.Follow(binding.dockBar) }
    // A dialog over the blur leaves it be (DialogDims).
    private val dialogDims by lazy { com.supernova.launcher.ui.DialogDims(window) { windowBlur.isBlurring } }
    // Custom cards on every surface that shows them: one look, one way to
    // launch, edit and pin.
    private val cards by lazy {
        com.supernova.launcher.ui.FeedCardRoutes(
            this, viewModel, { actions }, { widgets },
            requestCalendar = { requestFeedCalendarPermission.launch(android.Manifest.permission.READ_CALENDAR) },
            requestContacts = { requestFeedContactsPermission.launch(android.Manifest.permission.READ_CONTACTS) }
        )
    }
    // A home swipe turns the page or swipes up or down, never both (#82).
    private val pageSwipeGuard by lazy {
        PageSwipeGuard(binding.workspacePager) {
            ::drawer.isInitialized && !drawer.isVisible && !search.isOpen && !feed.isOpen &&
                !editMode.isOpen && !desktopPreviews.isShowing && !moveMode.isActive && !drag.isActive
        }
    }
    // A tap on a page indicator dot goes to its page (#453).
    private val indicatorTaps by lazy {
        com.supernova.launcher.ui.IndicatorTaps(
            binding.pageIndicator,
            replay = { dispatchTouchEvent(it) },
            goTo = ::showPageFromIndicator
        )
    }

    private val gestureDetector by lazy {
        HomeGestureDetector(
            this,
            { actions.runGesture(it) },
            ::workspaceCanScroll,
            ::pressOnItem,
            pageTookSwipe = { pageSwipeGuard.pageTookStream }
        )
    }

    // What a gesture, the home button, an action shortcut or a feed card is
    // bound to, carried out on this screen's surfaces.
    private val actions by lazy {
        com.supernova.launcher.ui.ActionRunner(
            this, viewModel,
            object : com.supernova.launcher.ui.ActionRunner.Host {
                override val root: View get() = binding.root
                override fun openDrawer() = this@LauncherActivity.openDrawer()
                override fun expandNotificationShade() = this@LauncherActivity.expandNotificationShade()
                override fun showPage(page: Int) = binding.workspacePager.setCurrentItem(
                    workspaceAdapter.centerPosition(page), Animations.scrollPages(viewModel.state.value.prefs)
                )
                override fun openSearch(query: String?) = if (query == null) search.open() else search.open(query)
                override fun launchApp(app: LaunchableApp) = this@LauncherActivity.launchApp(app)
                override fun launchShortcut(packageName: String, shortcutId: String, userSerial: Long) =
                    this@LauncherActivity.launchShortcut(packageName, shortcutId, userSerial)
                override fun launchIntentUri(uri: String) = this@LauncherActivity.launchIntentUri(uri, null)
                override fun toggleDock() = this@LauncherActivity.toggleDock()
                override fun showMainDockPage() =
                    this@LauncherActivity.showMainDockPage(Animations.scrollPages(viewModel.state.value.prefs))
                override fun showDesktopPreviews() = desktopPreviews.show()
                override fun openFeed() = feed.open()
                override fun openPrivateSpace(anchor: View?) = privateSpaceCard.open(anchor)
            }
        )
    }

    // The Private space action's card (#75), a folder card of the space's
    // apps over the home screen.
    private val privateSpaceCard by lazy {
        com.supernova.launcher.ui.PrivateSpaceCard(
            this, viewModel, folderPopup,
            object : com.supernova.launcher.ui.PrivateSpaceCard.Host {
                override val homeAnchor: View get() = binding.workspacePager

                override fun dockTopOnScreen(): Int? = this@LauncherActivity.dockTopOnScreen()

                override fun homeIsClear(): Boolean =
                    !drawer.isVisible && !search.isOpen && !feed.isOpen && !desktopPreviews.isShowing &&
                        activeFolderPopup == null && drag.activeItemPopup == null && homeMenuDialog == null &&
                        !(::editMode.isInitialized && editMode.isOpen)

                override fun closeOtherCards() {
                    activeFolderPopup?.dismissForAction()
                    activeFolderPopup = null
                }

                override fun launchApp(app: LaunchableApp) = this@LauncherActivity.launchApp(app)

                override fun holdApp(view: View, app: LaunchableApp, card: android.widget.PopupWindow?) {
                    drag.arm(view, DragPayload.DrawerApp(app), window = card, draggable = false) {
                        showDrawerItemMenu(view, app, source = card)
                    }
                }

                override fun appActions(app: LaunchableApp, card: android.widget.PopupWindow?) =
                    drawerAppActions(app, source = card)

                override fun decorate(icon: android.graphics.drawable.Drawable?, item: LauncherItem) =
                    itemIcons.withBadge(icon, item)

                override fun showMenu(anchor: View, rows: (SupernovaPopupMenu) -> Unit) {
                    drag.activeItemPopup?.dismiss()
                    val menu = newItemPopup()
                    rows(menu)
                    drag.activeItemPopup = menu
                    menu.show(anchor)
                    menu.makeModal()
                }

                // The interceptor routes the item gesture; taps still reach
                // the card's own click listeners.
                @android.annotation.SuppressLint("ClickableViewAccessibility")
                override fun onShown(card: android.widget.PopupWindow, adapter: FolderMemberAdapter) {
                    animateWallpaperZoom(1f)
                    // As in a folder: a held app and its menu go through the
                    // item gesture, the card being a window of its own.
                    cardSwipeClose.onCardShown()
                    card.setTouchInterceptor { _, ev ->
                        cardSwipeClose.onTouch(ev.actionMasked)
                        drag.routeGesture(ev, card)
                    }
                    activeFolderPopup = card
                    activeFolderAdapter = adapter
                }

                override fun onClosed(card: android.widget.PopupWindow?) {
                    cardSwipeClose.onCardClosed(
                        SystemClock.uptimeMillis(), carried = card != null && drag.ownsGestureIn(card)
                    )
                    // A menu open over the card closes with it.
                    drag.activeItemPopup?.dismiss()
                    drag.activeItemPopup = null
                    drag.onWindowDismissed(card)
                    if (activeFolderPopup === card) {
                        activeFolderPopup = null
                        activeFolderAdapter = null
                    }
                    animateWallpaperZoom(0f)
                }
            }
        )
    }

    private val launchStartMs = SystemClock.elapsedRealtime()

    private lateinit var editMode: com.supernova.launcher.ui.HomeEditController

    // A screen reader's way to move a dock or desktop icon, in place of the
    // drag it can't perform.
    private val itemMoves = com.supernova.launcher.ui.ItemMoveActions(
        object : com.supernova.launcher.ui.ItemMoveActions.Host {
            override fun state(): LauncherUiState = viewModel.state.value

            override fun placeWidget(
                itemId: String,
                rect: com.supernova.launcher.data.WorkspaceGeometry.CellRect,
                done: (Boolean) -> Unit
            ) = viewModel.resizeWidget(itemId, rect, onRefused = { done(false) }, onSaved = { done(true) })

            override fun announce(text: CharSequence) = binding.root.announceForAccessibility(text)

            override fun quickActions(itemId: String): List<IconAction> =
                viewModel.state.value.model.items.firstOrNull { it.id == itemId }?.let(::homeItemActions).orEmpty()
        }
    )
    // Move item's spots over the home screen and the dock (#607).
    private val moveMode by lazy {
        com.supernova.launcher.ui.MoveItemMode(
            binding.root,
            object : com.supernova.launcher.ui.MoveItemMode.Host {
                override fun state(): LauncherUiState = viewModel.state.value

                override val shownPage: Int get() = workspaceAdapter.realPage(binding.workspacePager.currentItem)

                override val pageCount: Int get() = workspaceAdapter.realPageCount

                override fun pageCanvas(): ViewGroup? = binding.workspacePager.currentWorkspaceCanvas()

                override fun turnPage(forward: Boolean, shown: (Int) -> Unit): Boolean =
                    movePages.turn(forward, shown)

                override fun dockSlots(): List<Pair<Int, View>> =
                    (0 until binding.dockBar.slots.childCount).mapNotNull { i ->
                        val slot = binding.dockBar.slots.getChildAt(i)
                        (slot.getTag(R.id.tag_dock_rank) as? Int)?.let { it to slot }
                    }

                override fun canMergeIntoDock(itemId: String, rank: Int): Boolean =
                    this@LauncherActivity.canMergeIntoDock(DragPayload.ExistingItem(itemId), rank)

                override fun dropOnPage(
                    itemId: String,
                    drop: com.supernova.launcher.ui.MoveItemMode.PageDrop
                ): Boolean {
                    val prefs = viewModel.state.value.prefs
                    return workspaceDrops.onDropToWorkspace(
                        DragPayload.ExistingItem(itemId), drop.page, drop.cellX, drop.cellY,
                        drop.rawCellX / prefs.gridCols, drop.rawCellY / prefs.gridRows, drop.rawCellX, drop.rawCellY
                    )
                }

                override fun dropOnDock(itemId: String, rank: Int, merge: Boolean): Boolean =
                    handleDropToDock(DragPayload.ExistingItem(itemId), rank, merge)

                override fun labelOf(item: LauncherItem): String = shownLabel(item)

                override fun announce(text: CharSequence) = binding.root.announceForAccessibility(text)

                // As a drag's end (onDragFinished): a page it emptied goes,
                // and a page it added for nothing.
                override fun moveEnded(dropped: Boolean, fromPage: Int?) {
                    movePages.ended(dropped)
                    if (dropped) binding.root.post { removeEmptyPages(emptied = fromPage) }
                }
            }
        )
    }
    // Move item's page turns, a new page past the last among them (#616).
    private val movePages = com.supernova.launcher.ui.MovePages(
        object : com.supernova.launcher.ui.MovePages.Host {
            override val shownPage: Int get() = workspaceAdapter.realPage(binding.workspacePager.currentItem)

            override val pageCount: Int get() = workspaceAdapter.realPageCount

            override fun model(): com.supernova.launcher.data.LauncherModel = viewModel.state.value.model

            override fun showPage(page: Int) =
                binding.workspacePager.setCurrentItem(workspaceAdapter.centerPosition(page), false)

            override fun addPage() = viewModel.addPage()

            // The pager steps back off it, as off a page edit mode removes.
            override fun removePage(page: Int) {
                val count = workspaceAdapter.realPageCount
                val inView = shownPage
                viewModel.removePage(page) {
                    if (inView >= page) followRemovedPages(count - 1, (inView - 1).coerceAtLeast(0))
                }
            }
        }
    )
    private lateinit var pageDrag: com.supernova.launcher.ui.PageDragController
    // What a drag over a page previews and what its drop does there.
    private val workspaceDrops by lazy {
        com.supernova.launcher.ui.WorkspaceDrops(
            this, viewModel,
            object : com.supernova.launcher.ui.WorkspaceDrops.Host {
                override fun forEachWorkspaceIcon(action: (Int, View) -> Unit) = drag.forEachWorkspaceIcon(action)
                override fun shortcutItem(shortcut: DragPayload.DrawerShortcut) =
                    this@LauncherActivity.shortcutItem(shortcut)
                override fun bindWidget(
                    info: android.appwidget.AppWidgetProviderInfo,
                    target: WidgetController.Target
                ) = widgets.bind(info, target)
                override fun placeShortcut(
                    target: com.supernova.launcher.ui.ShortcutTarget,
                    cell: com.supernova.launcher.ui.ShortcutPlacer.DropCell
                ) = shortcutPlacer.pick(target, cell)
            }
        )
    }
    private var homeMenuDialog: com.google.android.material.bottomsheet.BottomSheetDialog? = null
    private val folderPopup by lazy { FolderPopup(this) }
    // The open folder card, if any. A PopupWindow outlives a home press on its
    // own, so onNewIntent has to close it like every other overlay.
    private var activeFolderPopup: android.widget.PopupWindow? = null
    // The open folder's members, so a badge moving redraws them too.
    private var activeFolderAdapter: FolderMemberAdapter? = null
    // A home folder's card, or the private space's, closed by the press the
    // system's home swipe began with: that swipe's home press counts it.
    private val cardSwipeClose = com.supernova.launcher.ui.CardSwipeClose()
    // True from onStart until the activity is resumed. Pressing home in
    // another app restarts the launcher, so onStart runs before the home
    // intent is delivered; pressing home on the launcher itself only pauses
    // and resumes it, with no onStart in between. That difference is the only
    // reliable read of "was the user already looking at the home screen" by
    // the time onNewIntent runs - the Lifecycle state is STARTED either way,
    // because the temporary pause has already been dispatched.
    private var startedSinceResume = false

    // An action another app asked for (#591), waiting for the layout to load
    // when that request is what started the launcher.
    private var pendingExternalAction: com.supernova.launcher.gesture.GestureBinding? = null

    // When the launcher's window last gained focus (uptime ms): a home press
    // only counts as made on the home screen once it has held focus a moment.
    private var focusGainedAt = 0L
    private var appliedScrollEffect: ScrollEffect? = null

    // X of the last touch-down, in window coordinates - dispatchTouchEvent
    // sees every event, and the activity's own view IS the window, so ev.x
    // needs no conversion. Read by the item menus when they open. A drawer
    // folder's card, its own full-screen window, sets it too (routeItemGesture).
    private var menuTouchX = 0f
    // Edit mode's "+" page asked for a real page, maybe with a pick from the
    // sheet to land on it. Once the model carries the page, edit mode closes
    // there; the pick waits one emission more, for the current page to be
    // the new one (observeState).
    private class PendingEditAddPage(val page: Int, val then: (() -> Unit)?) {
        var landed = false
    }
    private var pendingEditAddPage: PendingEditAddPage? = null
    // Pages just removed from under the pager: once the adapter has the new
    // count, the pager goes to `page`, where what was in view now is.
    private class PageAfterRemoval(val pageCount: Int, val page: Int)
    private var pendingPageAfterRemoval: PageAfterRemoval? = null
    // A removal's Undo is waiting while it is up: empty pages stay until it
    // goes, so the item it would put back still has its page to go back to.
    private val undoBar = com.supernova.launcher.ui.UndoBar()
    // Transient dock hide from the TOGGLE_DOCK action; mirrors dockAutoClosed
    // (visibility only, reserved margins stay), never persisted.
    private var dockToggledOff = false

    // Guard so system-chrome window calls run only when the prefs change.
    private var appliedSystemChrome: List<Any>? = null
    // The bars' icon tints as last set (applyBarIcons), and whether the
    // drawer covers the bars now: Automatic reads its surface then.
    private var appliedBarIcons: Pair<Boolean, Boolean>? = null
    private var drawerOverBars = false

    // Save-APK flow: the SAF launcher is registered up front; the popup row
    // parks the source path here until the document is picked.
    private data class PendingApk(val sourceDir: String, val split: Boolean)
    private var pendingApk: PendingApk? = null

    private var appliedAccent = 0
    private var lastRenderedState: LauncherUiState? = null
    // Where the pager first lands, once the layout can be bound; see
    // startPageRule. Null once it has.
    private var startPageFor: ((LauncherUiState) -> Int)? = null
    // What the dock currently shows; see dockSignature. Null forces a rebuild.
    private var renderedDock: List<Any?>? = null
    // The icon box the dock last drew at (#383).
    private var drawnDockIconBox = 0
    // The badge state the icons were last drawn from, so a replay of the same
    // state - which arrives on every return to the home screen - does nothing.
    private var renderedBadges: com.supernova.launcher.notification.BadgeState? = null
    // Every icon the home screen and the drawer draw beyond an app's own:
    // folder previews, shortcut pictures, and the badges on all of them.
    private val itemIcons by lazy { com.supernova.launcher.ui.ItemIcons(this, viewModel) }
    private var reportedFullyDrawn = false

    // Which dock page is showing (transient) and the applied dock chrome guard.
    // Page 0 is the main one, drawn in the middle (DockPages).
    private var dockPage = 0
    private val dockSlide by lazy { com.supernova.launcher.ui.DockSlide(binding.dockBar) }
    private val dockPageDrag by lazy { com.supernova.launcher.ui.DockPageDrag(dockSlide, dockPageDragHost) }
    private var appliedDockChrome: List<Any>? = null

    // The window shape the chrome was last laid out against. The activity
    // handles orientation and size changes itself (see the manifest's
    // configChanges), and onConfigurationChanged fires for changes that move
    // none of these - so the relayout is gated on one of them actually moving.
    private var lastConfigOrientation = 0
    private var lastConfigWidthDp = 0
    private var lastConfigHeightDp = 0
    // The dock's laid-out height. It grows with the icon scale and the label
    // line(s) rather than sitting at a constant, so everything stacked above
    // it measures off this; the layout listener in setupDock keeps it current
    // and the chrome guard carries it. 0 until the first layout, which reads
    // as the old design height so the first pass is spaced sensibly - and
    // re-spaced from the real height before it draws.
    private var dockHeightPx = 0
    // Width an icon column gets in the dock: the slot the LinearLayout hands
    // each item, which is the dock's width split dockCount ways. A dock full
    // of icons can make that narrower than the icon box, so viewForItem sizes
    // dock icons against it instead of letting them overflow the slot.
    private var dockSlotWidthPx = 0
    // System bar + cutout insets. A launcher draws its wallpaper edge to edge
    // and pads its own chrome out of the bars; this is the single source those
    // paddings read, so a bar appearing or hiding re-lays everything out.
    private var systemInsets: Insets = Insets.NONE
    // The drawer follows the top corners and the dock the bottom ones.
    private var screenCorners = com.supernova.launcher.ui.ScreenCorners.NONE
    // Overlay auto-close: hidden after a launch until home is re-entered.
    private var dockAutoClosed = false

    // Wallpaper zoom-out while the drawer or a folder is open (API 30+).
    private var wallpaperZoomAnimator: android.animation.ValueAnimator? = null
    private var wallpaperZoomTarget = 0f
    private var wallpaperZoomValue = 0f
    // Some OEM wallpaper services throw; stop calling after the first failure.
    private var wallpaperZoomBroken = false

    // Shortcuts picked from the add sheet, placed on the page in view.
    private val shortcutPlacer = com.supernova.launcher.ui.ShortcutPlacer(this) { viewModel }

    // An icon swipe waiting on an app's shortcut screen (the action picker's
    // Shortcuts tab), and where its answer goes.
    private class PendingSwipeShortcut(val itemId: String, val down: Boolean, val onPicked: (String?) -> Unit)
    private var pendingSwipeShortcut: PendingSwipeShortcut? = null

    private val createSwipeShortcutLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val pending = pendingSwipeShortcut ?: return@registerForActivityResult
            pendingSwipeShortcut = null
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val created = result.data?.let { com.supernova.launcher.ui.CreatedShortcuts.read(this, it) }
            if (created == null) {
                Toast.makeText(this, R.string.shortcut_unusable, Toast.LENGTH_SHORT).show()
                return@registerForActivityResult
            }
            val target = when (created) {
                is com.supernova.launcher.ui.CreatedShortcut.Pinned -> created.target
                is com.supernova.launcher.ui.CreatedShortcut.Legacy -> created.intentUri
            }
            viewModel.setSwipeAction(pending.itemId, target, created.label, pending.down)
            pending.onPicked(created.label)
        }

    // A search bar's mic: what was said goes into the search window, over
    // whichever page the bar was on.
    private val voiceSearchLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val said = com.supernova.launcher.ui.VoiceSearch.heard(it.data)
        if (it.resultCode != RESULT_OK || said == null) return@registerForActivityResult
        if (::drawer.isInitialized && drawer.isVisible) hideDrawer()
        if (feed.isOpen) feed.setBehindSearch(true)
        search.open(said)
    }

    override fun startVoiceSearch() {
        // No recognizer to answer: the phone's own voice search instead.
        if (runCatching { voiceSearchLauncher.launch(com.supernova.launcher.ui.VoiceSearch.listenIntent()) }.isFailure) {
            com.supernova.launcher.ui.VoiceSearch.webSearch(this)
        }
    }

    private val requestHomeRoleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Result is informational; the user may decline and we never re-prompt automatically.
    }

    // Labs' Export PNG: the image is drawn when the row is tapped and waits
    // in the view model while the picker asks where it goes, so a recreate
    // behind the picker (a theme flip at sunset) keeps it. The picker has
    // made the file by the time it answers: when the process died meanwhile
    // and the image with it, that empty file goes again.
    private val exportPngLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val bitmap = viewModel.pendingExportPng
        viewModel.pendingExportPng = null
        if (uri == null) return@registerForActivityResult
        if (bitmap == null) {
            runLogged("delete the unwritten PNG") {
                android.provider.DocumentsContract.deleteDocument(contentResolver, uri)
            }
            Toast.makeText(this, R.string.export_png_lost, Toast.LENGTH_LONG).show()
            return@registerForActivityResult
        }
        lifecycleScope.launch {
            runLogged("export icon as PNG") {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use {
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    } ?: error("no output stream")
                }
            }.onSuccess {
                Toast.makeText(this@LauncherActivity, R.string.export_png_saved, Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(
                    this@LauncherActivity,
                    getString(R.string.export_png_failed, it.reason(this@LauncherActivity)),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // The item as it sits on the home screen, on a transparent background.
    private fun addExportPngRow(menu: SupernovaPopupMenu, view: View, name: String) {
        if (!viewModel.state.value.prefs.labsExportPng) return
        menu.addRow(getString(R.string.export_png), R.drawable.ic_menu_export) {
            viewModel.pendingExportPng = runLogged("draw icon for PNG export") {
                view.drawToBitmap()
            }.getOrNull() ?: return@addRow
            val file = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "super-launcher" }
            exportPngLauncher.launch("$file.png")
        }
    }

    // Gallery picker for per-app custom icons. The launcher must be registered
    // up front; the sheet that wants the result parks its callback here.
    private var photoPickCallback: ((android.net.Uri?) -> Unit)? = null
    private val pickPhotoLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            photoPickCallback?.invoke(uri)
            photoPickCallback = null
        }

    // The system file picker reaches every storage provider and file manager,
    // where the photo picker shows only the media library.
    private val pickPhotoFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            photoPickCallback?.invoke(uri)
            photoPickCallback = null
        }

    private fun pickPhoto(fromFiles: Boolean, onPicked: (android.net.Uri?) -> Unit) {
        photoPickCallback = onPicked
        runLogged("open photo picker") {
            if (fromFiles) {
                pickPhotoFileLauncher.launch(arrayOf("image/*"))
            } else {
                pickPhotoLauncher.launch(
                    androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        }.onFailure { Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show() }
    }

    // Without a system photo picker AndroidX falls back to Files. Give an
    // installed gallery a chance first so both choices don't open Recents.
    private object WallpaperPhotoPicker : PickVisualMedia() {
        override fun createIntent(context: Context, input: PickVisualMediaRequest): Intent {
            val picker = super.createIntent(context, input)
            if (picker.action != Intent.ACTION_OPEN_DOCUMENT) return picker
            val gallery = Intent(Intent.ACTION_PICK).setType("image/*")
            return if (gallery.resolveActivity(context.packageManager) != null) gallery else picker
        }
    }

    private val pickWallpaperPhotoLauncher =
        registerForActivityResult(WallpaperPhotoPicker) { uri ->
            if (uri != null) openWallpaperCrop(uri)
        }

    private val pickWallpaperFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) openWallpaperCrop(uri)
        }

    private val saveApkLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { uri ->
        val pending = pendingApk
        pendingApk = null
        if (uri == null || pending == null) return@registerForActivityResult
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runLogged("save APK") {
                    contentResolver.openOutputStream(uri)?.use { output ->
                        java.io.File(pending.sourceDir).inputStream().use { it.copyTo(output) }
                    }
                }
            }
            val message = when {
                result.isFailure -> R.string.apk_save_failed
                // Split apps: base.apk alone is partial - say so honestly.
                pending.split -> R.string.apk_saved_base
                else -> R.string.apk_saved
            }
            Toast.makeText(this@LauncherActivity, message, Toast.LENGTH_SHORT).show()
        }
    }

    // Desktop previews overlay (DESKTOP_PREVIEWS action). Lazy: costs nothing
    // until the action first runs; views exist only while shown.
    private val desktopPreviews by lazy {
        val animationMs = { baseMs: Long -> Animations.duration(viewModel.state.value.prefs, baseMs) }
        DesktopPreviewsOverlay(this, binding.root, animationMs, object : DesktopPreviewsOverlay.Host {
            override fun pageCount(): Int = workspaceAdapter.realPageCount
            override fun currentPage(): Int = viewModel.state.value.currentPage
            override fun defaultPage(): Int = viewModel.state.value.model.defaultPage
            override fun pageViewFor(page: Int): View? = attachedPageView(page)
            override fun accentColor(): Int =
                ThemeEngine.accentColor(this@LauncherActivity, viewModel.state.value.prefs)
            override fun jumpToPage(page: Int) {
                binding.workspacePager.setCurrentItem(
                    workspaceAdapter.centerPosition(page), Animations.scrollPages(viewModel.state.value.prefs)
                )
            }
            // Lock layout refuses here as it does in edit mode.
            override fun addPage() {
                if (com.supernova.launcher.ui.DesktopLock.refused(this@LauncherActivity, viewModel)) return
                viewModel.addPage()
                refreshPreviewsSoon()
            }
            override fun removePage(page: Int): Boolean {
                if (com.supernova.launcher.ui.DesktopLock.refused(this@LauncherActivity, viewModel)) return false
                val deletion = if (viewModel.workspaceItems(page).isEmpty()) {
                    viewModel.removePage(page)
                } else {
                    removePageWithUndo(page, onUndo = ::refreshPreviewsSoon)
                }
                // Rebuild only after the write finishes, including a refused removal.
                lifecycleScope.launch {
                    deletion.join()
                    refreshPreviewsSoon()
                }
                return true
            }
            override fun movePage(from: Int, to: Int) {
                if (com.supernova.launcher.ui.DesktopLock.refused(this@LauncherActivity, viewModel)) return
                viewModel.movePage(from, to)
                refreshPreviewsSoon()
            }
            override fun setDefaultPage(page: Int) {
                if (com.supernova.launcher.ui.DesktopLock.refused(this@LauncherActivity, viewModel)) return
                viewModel.setDefaultPage(page)
                refreshPreviewsSoon()
            }
        })
    }

    // Page ops round-trip through DataStore; rebuild once the model lands.
    private fun refreshPreviewsSoon() {
        lifecycleScope.launch {
            delay(200)
            if (desktopPreviews.isShowing) desktopPreviews.rebuild()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.supernova.launcher.ui.DialogDims.drawDims(theme)
        liveLaunchers.removeAll { it.get() == null }
        liveLaunchers += java.lang.ref.WeakReference(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        viewModel.onDisplayDensity(resources.displayMetrics.densityDpi)
        viewModel.onLanguage(resources.configuration.locales.toLanguageTags())
        appliedAccent = ThemeEngine.applyAccent(this, viewModel.state.value.prefs)
        startPageFor = startPageRule(savedInstanceState)
        binding = ActivityLauncherBinding.inflate(layoutInflater)
        setContentView(binding.root)
        rememberConfiguration(resources.configuration)
        setUpEdgeToEdge()
        // A theme flip, or new system colors, recreates this activity with no
        // pref changing; by now its colors are the new ones.
        viewModel.refreshThemedIcons()

        widgets = WidgetController(this, binding, viewModel, host = this)

        // Without this, back falls through to the system's task-root handling,
        // which re-delivers a home intent - a full onNewIntent reset just to
        // close the drawer. A launcher always consumes back itself.
        onBackPressedDispatcher.addCallback(this) {
            when {
                // A long-press menu first: it is not focusable, so back
                // reaches here, and closing the drawer under it left the
                // menu floating over the home screen.
                // Move item's spots next: Back puts the icon down where it was.
                closeMenuOrMove() -> Unit
                // A widget's resize frame next: it sits on the page, under
                // whatever else is open.
                widgets.activeResizeFrame != null -> widgets.dismissResizeFrame()
                ::editMode.isInitialized && editMode.isOpen -> editMode.exit()
                desktopPreviews.isShowing -> desktopPreviews.dismiss()
                ::search.isInitialized && search.isOpen -> search.hide()
                // Feed before drawer: the pane overlays the workspace, so back
                // must close it before it can ever reach the (hidden) drawer.
                ::feed.isInitialized && feed.isOpen -> feed.close()
                // A query typed in the drawer goes first: the full list
                // comes back, and the next Back closes the drawer.
                ::drawer.isInitialized && drawer.isExpanded -> if (!drawer.clearQuery()) drawer.hide()
                else -> Unit
            }
        }

        setupWorkspace()
        setupDrawer()
        setupSearch()
        setupFeed()
        setupDock()
        drag = LiveDragController(binding, viewModel, host = this, drops = workspaceDrops)
        setupEditMode()
        observeState()
        maybeShowOnboarding()
        widgets.adoptRestoredIdsAndSweep()
        observeBadges()
        restoreDockPage()

        // Wallpaper-derived palettes go stale without any prefs emission, so
        // re-resolve and re-apply the styled chrome when the wallpaper changes.
        WallpaperManager.getInstance(this).addOnColorsChangedListener(
            wallpaperColorsListener, android.os.Handler(mainLooper)
        )

        // Registered for the activity's whole lifetime rather than between
        // onStart and onStop: the broadcast races onStop when the screen turns
        // off on the launcher itself, and a lock made from inside a launched
        // app has to reach this too.
        androidx.core.content.ContextCompat.registerReceiver(
            this, screenOffReceiver,
            android.content.IntentFilter(Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        // Only the start the request made: a re-create keeps the intent.
        pendingExternalAction =
            com.supernova.launcher.ui.ExternalActions.read(intent.takeIf { savedInstanceState == null })
    }

    // Short-and-wide window. Read from the live configuration rather than
    // cached, so a rotation handled in place is reflected immediately.
    private val isLandscape: Boolean
        get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    override fun landscape(): Boolean = isLandscape

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // AppCompat re-applied the app language as the process default (#485).
        AppLanguage.keepPhoneDefault(this)
        val moved = newConfig.orientation != lastConfigOrientation ||
            newConfig.screenWidthDp != lastConfigWidthDp ||
            newConfig.screenHeightDp != lastConfigHeightDp
        rememberConfiguration(newConfig)
        if (!moved) return
        folderPopup.onScreenChanged()
        relayoutForConfiguration()
    }

    private fun rememberConfiguration(config: Configuration) {
        lastConfigOrientation = config.orientation
        lastConfigWidthDp = config.screenWidthDp
        lastConfigHeightDp = config.screenHeightDp
    }

    // A rotation (or a multi-window resize) with the activity kept alive.
    // Everything below is either measured in pixels against the old window or
    // anchored to a view that has just moved, so it is torn down and rebuilt
    // rather than left pointing at the previous geometry.
    private fun relayoutForConfiguration() {
        // Overlays positioned against the old window. A PopupWindow does not
        // reposition itself, and a resize frame's span limits were worked out
        // in the old cells.
        homeMenuDialog?.dismiss()
        homeMenuDialog = null
        drag.activeItemPopup?.dismiss()
        drag.activeItemPopup = null
        activeFolderPopup?.dismissForAction(animate = false)
        activeFolderPopup = null
        widgets.dismissResizeFrame()
        if (desktopPreviews.isShowing) desktopPreviews.dismiss(instant = true)
        // Edit mode's page zoom, sheet height and chip row were all worked
        // out for the old window; left open, the page sat off-centre under
        // a sheet covering half a landscape screen.
        if (::editMode.isInitialized && editMode.isOpen) editMode.exit()
        // A drag in flight holds cell arithmetic from the old grid; the
        // preview offsets it applied are cleared with it.
        workspaceDrops.cancelReorderPreview(animate = false)

        // Cached pixel geometry, and every guard that would otherwise skip
        // the re-apply because the prefs themselves did not change.
        dockHeightPx = 0
        dockSlotWidthPx = 0
        appliedDockChrome = null
        renderedDock = null
        appliedSystemChrome = null
        appliedBarIcons = null
        widgets.clearReportedSizes()

        val state = viewModel.state.value
        applySystemChrome(state.prefs)
        applyWindowInsets()
        renderDock(state)
        // Icons are placed from normalized coordinates read off the live
        // canvas, and widgets from cell sizes; both change with the window.
        workspaceAdapter.invalidateAll()
        if (::drawer.isInitialized) drawer.onWindowResized()
        if (::search.isInitialized) search.onWindowResized()
        binding.workspacePager.post { syncWallpaperToPage() }
    }

    private fun observeBadges() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SupernovaNotificationListener.badgeState.collect { badges ->
                    val previous = renderedBadges
                    // Recorded even with badges off, so switching them on
                    // diffs against what is really on screen rather than
                    // against nothing.
                    renderedBadges = badges
                    // A StateFlow replays its value to every new collector,
                    // and this one is re-collected on every onStart: without
                    // this, every return to the home screen tore the whole
                    // workspace down and re-inflated it, during the
                    // return-home animation.
                    if (previous == badges) return@collect
                    val prefs = viewModel.state.value.prefs
                    if (!prefs.badges) return@collect
                    val changed = BadgeDiff.changedKeys(previous?.counts.orEmpty(), badges.counts).toMutableSet()
                    // One chat read as another gets a message: the app's
                    // count is the same, its shortcuts' aren't (#388).
                    BadgeDiff.changedKeys(previous?.shortcutCounts.orEmpty(), badges.shortcutCounts)
                        .mapTo(changed) { it.appKey }
                    // A new notification can change a Dynamic badge's
                    // picture without changing its count.
                    if (BadgeStyle.effective(prefs) == BadgeStyle.DYNAMIC) {
                        changed += BadgeDiff.changedValues(previous?.faces.orEmpty(), badges.faces)
                        BadgeDiff.changedValues(previous?.shortcutFaces.orEmpty(), badges.shortcutFaces)
                            .mapTo(changed) { it.appKey }
                    }
                    if (changed.isEmpty()) return@collect
                    applyBadgeChanges(changed)
                }
            }
        }
    }

    // Redraw only what these apps' badges are actually on. "changed" holds the
    // listener's "$userHash/$packageName" keys, which is also how withBadge
    // looks a count up.
    private fun applyBadgeChanges(changed: Set<String>) {
        val prefs = viewModel.state.value.prefs

        fun carries(item: LauncherItem): Boolean {
            val pkg = item.packageName ?: return false
            // Per-app badge filter: an item excluded there never shows one,
            // so its count moving changes nothing on screen.
            if (prefs.badgeApps.isNotEmpty() &&
                "${item.userSerial}/$pkg/${item.className.orEmpty()}" !in prefs.badgeApps
            ) {
                return false
            }
            val user = viewModel.appCatalog().userForSerial(item.userSerial) ?: Process.myUserHandle()
            return "${user.hashCode()}/$pkg" in changed
        }

        // A folder sums its members' counts, so a member changing is the
        // folder changing - but only while folder badges are on.
        fun affected(item: LauncherItem): Boolean =
            if (item.itemType == ItemType.FOLDER) {
                prefs.folderBadges && viewModel.folderLeaves(item.id).any(::carries)
            } else {
                carries(item)
            }

        // Redrawn in place: the icon's view stays, with a press on it.
        val pages = binding.workspacePager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView
        if (pages != null) {
            workspaceAdapter.redrawItemsWith(pages, ::affected, ::redrawItemView)
        } else {
            workspaceAdapter.invalidatePagesWith(::affected)
        }
        val dockHits = viewModel.dockItems().filter(::affected)
        if (dockHits.isNotEmpty() && !redrawDockItems(dockHits)) {
            renderDock(viewModel.state.value, force = true)
        }
        drawer.onBadgeChanged()
        activeFolderAdapter?.refreshIcons()
    }

    // Phase 8 first-run gate. GRANDFATHERING: existing users must never see
    // the wizard - an install that already has layout items or has been
    // through the old home prompt predates onboarding, so onboarding_done is
    // written silently and control falls through to the normal home-role
    // prompt. Items the wizard planted itself as it opened don't count. Until
    // the wizard finishes or is skipped (both write the flag), this re-checks
    // on every launcher create, so pressing Home mid-wizard isn't a trap: it
    // simply re-opens next launch.
    private fun maybeShowOnboarding() {
        if (startedAsHome()) {
            // The first run that just made this the home app finishes from
            // here, rather than this opening a second; the launcher it was
            // opened over goes once its writes are in.
            val handover = com.supernova.launcher.onboarding.OnboardingHomeHandover
            if (handover.finishForHome(this, ::closeOtherLaunchers)) return
            closeOtherLaunchers()
        }
        lifecycleScope.launch {
            if (!viewModel.onboardingDone()) {
                val hasItems = viewModel.hasModelItems()
                val predates = hasItems && !viewModel.defaultLayoutSeeded()
                if (predates || viewModel.homePromptShown()) {
                    viewModel.markOnboardingDone()
                } else {
                    // A run left unfinished opening again: for a report that
                    // the Welcome page came back (#583).
                    if (hasItems) Diagnostics.note("first run", "Opened again over a home screen in use")
                    startActivity(
                        Intent(this@LauncherActivity, com.supernova.launcher.onboarding.OnboardingActivity::class.java)
                    )
                    return@launch
                }
            }
            maybePromptDefaultHome()
        }
    }

    private fun startedAsHome(): Boolean = intent?.hasCategory(Intent.CATEGORY_HOME) == true

    // Opened from another launcher's icon, this runs in an ordinary task;
    // once it becomes the home app, the system starts the home screen in a
    // task of its own, and the first copy stayed alive behind it, with its
    // own view model, for as long as the process lived. The home copy closes
    // it as it starts.
    private fun closeOtherLaunchers() {
        liveLaunchers.mapNotNull { it.get() }
            .filter { it !== this && !it.isFinishing && !it.startedAsHome() }
            .forEach { it.finishAndRemoveTask() }
    }

    private fun maybePromptDefaultHome() {
        if (!HomeRole.isNeeded(this)) return
        val request = HomeRole.requestIntent(this) ?: return
        lifecycleScope.launch {
            // The onboarding wizard owns the ROLE_HOME ask until it completes;
            // finishing or skipping it writes homePromptShown too, so this
            // prompt can never double-ask afterwards.
            if (!viewModel.onboardingDone()) return@launch
            if (viewModel.homePromptShown()) return@launch
            viewModel.markHomePromptShown()
            requestHomeRoleLauncher.launch(request)
        }
    }

    // The colors last acted on. A live wallpaper can report its colors over
    // and over unchanged, and each report rebound every page, in the
    // background too (#500); all that follows reads only these colors.
    private var handledWallpaperColors: android.app.WallpaperColors? = null

    private val wallpaperColorsListener =
        WallpaperManager.OnColorsChangedListener { colors, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) {
                if (colors != null && colors == handledWallpaperColors) return@OnColorsChangedListener
                handledWallpaperColors = colors
                // A wallpaper without colours must not inherit the previous one's dark-text hint.
                com.supernova.launcher.ui.WallpaperStatusIcons.announced = colors
                itemIcons.onWallpaperChanged(colors?.primaryColor?.toArgb())
                com.supernova.launcher.ui.theme.Styles.onWallpaperChanged()
                // A Wallpaper palette's themed icons: nothing recreates the
                // activity for that one.
                viewModel.refreshThemedIcons()
                // Based-on-wallpaper status icons; the guard skips it when
                // their colour stays.
                applySystemChrome(viewModel.state.value.prefs)
                appliedDockChrome = null
                // Palette-derived colors moved under everything the dock
                // draws, and none of that is in its signature.
                renderedDock = null
                val state = viewModel.state.value
                applyDockChrome(state.prefs)
                if (state.iconsReady && viewModel.dockItems().any { it.itemType == ItemType.FOLDER }) {
                    renderDock(state)
                }
                if (::drawer.isInitialized) drawer.invalidateStyle()
                if (::search.isInitialized) search.invalidateStyle()
                if (::feed.isInitialized) feed.invalidateStyle()
                workspaceAdapter.invalidateAll()
            }
        }

    override fun onDestroy() {
        liveLaunchers.removeAll { it.get() == null || it.get() === this }
        // A recreate (a theme flip, an accent change) can come with the feed
        // showing; its media and calendar listeners are registered with the
        // system and would keep this activity alive for good.
        if (::feed.isInitialized) feed.release()
        WallpaperManager.getInstance(this).removeOnColorsChangedListener(wallpaperColorsListener)
        runCatching { unregisterReceiver(screenOffReceiver) }
        // It takes itself off once the dock has settled; a destroy can come
        // first, and the window it is on may be handed to the next instance.
        if (::binding.isInitialized) binding.root.viewTreeObserver.removeOnPreDrawListener(dockChromeWatch)
        super.onDestroy()
    }

    // Refreshes dynamic calendar icons when the day rolls over while the
    // launcher is visible; a no-op for packs without calendar icons.
    private val dateChangeReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) = redrawForNewDay()
    }

    // The day the calendar icons were drawn for. The receiver only listens
    // while the launcher is started, and midnight usually passes with the
    // screen off, so onStart catches up when this has fallen behind.
    private var iconsDrawnFor: java.time.LocalDate = java.time.LocalDate.now()

    private fun redrawForNewDay() {
        iconsDrawnFor = java.time.LocalDate.now()
        // Only date icons change with the day. Without any, there is
        // nothing to redraw: this rebound every page on the morning's first
        // return home.
        if (!viewModel.appCatalog().onDayChanged()) return
        workspaceAdapter.invalidateAll()
        // onDayChanged evicts the calendar icons without touching the
        // prefs, the model or the icon generation, so the dock's
        // signature is unmoved and it has to be told.
        renderDock(viewModel.state.value, force = true)
        drawer.notifyContentChanged()
    }

    // Screen off: close everything over the home screen, so unlocking lands on
    // the home screen rather than on whatever was open when the screen went
    // dark, as Launcher3 does. The page stays where it was (#317), unless
    // Return to default page is on.
    private val screenOffReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            appReturn = null
            privateSpaceCard.cancelPending()
            com.supernova.launcher.ui.DesktopLock.relockIfPending(viewModel)
            val keepPage = !viewModel.state.value.prefs.homeReturnToDefaultPage
            resetToHome(animate = false, keepDrawer = drawerKeptBehindLaunch, keepPage = keepPage)
            if (drawerKeptBehindLaunch && ::drawer.isInitialized) drawer.resetPosition()
        }
    }

    // Where the pager first lands. It starts on its first position, and its
    // pages only come once the layout is bound, so a fresh start (after a
    // reboot, or with the process gone) opened on the leftmost page rather
    // than the default one (#541). A fresh start opens on the default page,
    // as Launcher3's does. Only recreated, its view model kept (a theme or
    // accent change): the page it was on. Restored after the process was
    // gone: as a home press from an app, the default page unless Return to
    // default page is off.
    private fun startPageRule(savedInstanceState: Bundle?): (LauncherUiState) -> Int {
        val savedPage = savedInstanceState?.getInt(STATE_PAGE, -1) ?: -1
        return when {
            lastNonConfigurationInstance != null -> { state -> state.currentPage }
            savedPage >= 0 -> { state ->
                if (state.prefs.homeReturnToDefaultPage) state.model.defaultPage else savedPage
            }
            else -> { state -> state.model.defaultPage }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PAGE, viewModel.state.value.currentPage)
    }

    override fun onStart() {
        super.onStart()
        // Before the widgets start: AppCompat's onStart made the app
        // language the process default (#485; Android 9 has no post-start).
        AppLanguage.keepPhoneDefault(this)
        MainStallWatch.start()
        startedSinceResume = true
        widgets.startListening()
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this, dateChangeReceiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        if (java.time.LocalDate.now() != iconsDrawnFor) redrawForNewDay()
        // A listener with access but no connection a while after start is
        // one the system dropped: no badge would ever come (#344).
        if (viewModel.state.value.prefs.badges) {
            binding.root.postDelayed({
                SupernovaNotificationListener.rebindIfDropped(applicationContext)
            }, LISTENER_REBIND_CHECK_MS)
        }
    }

    override fun onStop() {
        moveMode.cancel(silently = true)
        // The launched app covers the launcher now: its circle can go, and
        // the lifted icon comes back.
        launchPrelude.clear()
        if (::drag.isInitialized) drag.cancel()
        if (!viewModel.state.value.prefs.dockRememberPosition) showMainDockPage(animate = false)
        widgets.stopListening()
        runCatching { unregisterReceiver(dateChangeReceiver) }
        MainStallWatch.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // An instant page change while stopped can leave the new page
        // transformed as an invisible neighbour. Wait for the new layout.
        if (::binding.isInitialized && ::workspaceAdapter.isInitialized) {
            val pager = binding.workspacePager
            pager.doOnPreDraw {
                workspaceAdapter.reclaimWidgetsOnResume()
                if (appliedScrollEffect != ScrollEffect.NONE) pager.requestTransform()
            }
        }
        // Cleared after onNewIntent, which runs first on the way back in.
        val returning = appReturn.takeIf { startedSinceResume }
        // A quick Back can resume us before onStop clears the lift.
        if (appReturn != null && !startedSinceResume) launchPrelude.clear()
        appReturn = null
        startedSinceResume = false
        // The launcher is what the user is looking at again, so a drawer still
        // open is one they came back to, not one parked behind an app.
        drawerKeptBehindLaunch = false
        reopenDockIfAutoClosed()
        refreshHomePaneTitle()
        // The bars' tints again, set or not: the wallpaper may have changed
        // with nothing announced while an app was in front, and the window
        // may not have kept what was set before it was shown (#502).
        if (::binding.isInitialized) applyBarIcons(viewModel.state.value.prefs, force = true)
        // The dock's blur again if the phone's Reduce transparency changed
        // while the launcher was away; its key skips it otherwise. Only once
        // the dock has been set up from the saved settings.
        if (appliedDockChrome != null) applyDockChrome(viewModel.state.value.prefs)
        if (returning != null) animateAppReturn(returning)
    }

    private fun animateAppReturn(returning: AppReturn) {
        val prefs = viewModel.state.value.prefs
        if (!Animations.enabled(prefs) || prefs.launchAnimation != LaunchAnimation.ADAPTIVE_ICON) return
        if (drawer.isVisible || search.isOpen || feed.isOpen) return
        launchPrelude.settleIcon(Animations.factor(prefs)) {
            returning.landingIcon(binding, viewModel.state.value.model.items)
        }
    }

    override fun onPause() {
        // Home pressed while a circle was still filling, say: that launch is
        // off. One already asked for carries on.
        launchPrelude.cancelPending()
        super.onPause()
    }

    override fun onPostResume() {
        super.onPostResume()
        Log.i("Super Launcher", "startup_ms=${SystemClock.elapsedRealtime() - launchStartMs}")
    }

    // Every press, before it finds its view.
    private fun onPress() {
        if (::binding.isInitialized) launchPrelude.finishReturn()
        // A press on the home screen: a home press after it is the user's
        // own, not the close of an unlock prompt that just went (#135).
        privateSpaceCard.prompt.onHomeTouched()
        // A drawer tab swipe still settling has the list most of a width
        // over, off from under the finger (#542).
        if (::drawer.isInitialized) drawer.onPress()
    }

    private fun observePageTouch(ev: MotionEvent) {
        // Ahead of every route below: it has to see each stream's lift.
        if (::binding.isInitialized) {
            pageSwipeGuard.onTouch(ev, openingDrawer = drawerPullArmed)
            if (::drawer.isInitialized) drawer.onPageTouch(ev)
        }
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) onPress()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        observePageTouch(ev)
        // Move item's layer owns the swipe, including at a page edge
        // where a home gesture or the feed could otherwise take it.
        if (::binding.isInitialized && moveMode.isActive) return super.dispatchTouchEvent(ev)
        if (::pageDrag.isInitialized && pageDrag.isActive) {
            pageDrag.onTouch(ev)
            return true
        }
        if (::drag.isInitialized && drag.routeGesture(ev, window = null)) return true
        // An active drawer pull owns the stream until the finger lifts; it
        // runs before the visibility gate below, which the pull itself trips.
        if (drawerPullActive) return continueDrawerPull(ev)
        if (dockPageDrag.owns) return dockPageDrag.onOwned(ev)
        // Two fingers that took the stream from a widget keep it to the lift.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) twoFingersOwnStream = false
        if (twoFingersOwnStream) return continueTwoFingerStream(ev)
        // Edit mode offers Resize too: a drag on that frame's edge is the frame's,
        // unless the press is on what edit mode puts over the page.
        val framedInEditMode = ::editMode.isInitialized && editMode.isOpen && !editMode.pressOnChrome(ev)
        if (framedInEditMode && widgets.trackResizeDrag(ev, keepOnPress = true)) return true
        // isVisible, not isExpanded: the sheet leaves EXPANDED the moment a
        // closing swipe starts, and the still-observing gesture detector
        // would read that swipe as the home swipe-down binding.
        if ((::drawer.isInitialized && drawer.isVisible && !drawer.isClosing) ||
            (::search.isInitialized && search.isOpen) ||
            // Edit mode: sheet drags and chip taps must not read as gestures.
            (::editMode.isInitialized && editMode.isOpen) ||
            // Desktop previews: its thumbnails take their own taps and
            // drags; a swipe there pulled the shade or opened the drawer
            // behind them, and a double tap ran the double-tap action.
            desktopPreviews.isShowing
        ) {
            return super.dispatchTouchEvent(ev)
        }
        // A drag on a widget resize frame's edge is the frame's alone, as a
        // live drag is the drag layer's: nothing below may read it. On the
        // first page the feed would take a rightward one for its pull, and
        // the drawer pull an upward one, each cancelling the frame a few
        // pixels in; a downward one would fire the swipe-down on the lift.
        if (widgets.trackResizeDrag(ev)) return true
        if (::feed.isInitialized) {
            when (val result = feed.onTouch(ev)) {
                // The feed owns the rest of this stream (edge-swipe drag).
                FeedController.TouchResult.CONSUMED -> return true
                FeedController.TouchResult.TAKE_OVER, FeedController.TouchResult.SWIPE_RIGHT ->
                    return takeFeedTouch(ev, result)
                FeedController.TouchResult.PASS -> Unit
            }
            // An open feed pane handles its own touches; home gestures and
            // dock swipes stay out of it like they do for drawer/search.
            if (feed.isOpen) return super.dispatchTouchEvent(ev)
        }
        if (heldBySwipe(ev)) return true
        if (indicatorTaps.onTouch(ev)) return true
        // A second finger on a widget handling the stream: the two-finger
        // home gestures take it (#523). One finger still scrolls the widget.
        if (ev.pointerCount >= 2) widgets.releaseWidgetScroll()?.let { return takeStreamFromWidget(ev, it) }
        // A widget scrolling its own content owns the vertical stream. The
        // detector observes without consuming, so otherwise a drag inside a
        // list widget also read as the home swipe-up/down binding and fired
        // the drawer or the shade the moment the finger lifted.
        if (widgets.trackWidgetScroll(ev)) {
            drawerPullArmed = false
            return super.dispatchTouchEvent(ev)
        }
        // Swipe-up bound to the drawer: once the drag reads as a swipe-up the
        // sheet comes in under the finger instead of on the lift.
        if (trackDrawerPull(ev)) {
            val cancel = MotionEvent.obtain(ev)
            cancel.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
            gestureDetector.onTouchEvent(cancel)
            cancel.recycle()
            return true
        }
        // Gestures observe every event without consuming it, so drags, page
        // swipes and icon taps keep working underneath - until a swipe up or
        // down runs mid-stream: the views are cancelled and it takes the rest.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            gestureDetector.moveSwipesAllowed = !inGestureStrip(ev)
            gestureDetector.moveSwipeDownAllowed = !inOneHandedZone(ev)
        }
        gestureDetector.onTouchEvent(ev)
        if (gestureDetector.takeSwipedMidStream()) return takeStreamForSwipe(ev)
        return trackDockSwipe(ev) || super.dispatchTouchEvent(ev)
    }

    // Cancel the press underneath before driving the pane or running
    // the action, so a card cannot also take the lift.
    private fun takeFeedTouch(ev: MotionEvent, result: FeedController.TouchResult): Boolean {
        val swipe = if (result == FeedController.TouchResult.SWIPE_RIGHT) {
            FeedRightSwipe.binding(viewModel.state.value.prefs)
                ?: return super.dispatchTouchEvent(ev)
        } else null
        val cancel = MotionEvent.obtain(ev)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        if (swipe != null) {
            // Reveal home for actions that work on the desktop.
            when (swipe.action) {
                GestureAction.DEFAULT_PAGE, GestureAction.JUMP_TO_PAGE, GestureAction.TOGGLE_DOCK,
                GestureAction.DESKTOP_PREVIEWS, GestureAction.PRIVATE_SPACE, GestureAction.OPEN_DRAWER ->
                    feed.close()
                GestureAction.OPEN_SEARCH, GestureAction.SEARCH_QUERY -> feed.setBehindSearch(true)
                else -> Unit
            }
            actions.run(swipe)
        }
        return true
    }

    // The drawer pull's stream, from the move that started it to the lift.
    private fun continueDrawerPull(ev: MotionEvent): Boolean {
        drawerPullVelocity?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> drawer.pullTo(drawerPullDownY - ev.y)
            MotionEvent.ACTION_UP -> finishDrawerPull(cancelled = false)
            MotionEvent.ACTION_CANCEL -> finishDrawerPull(cancelled = true)
            else -> Unit
        }
        return true
    }

    // A home swipe ran mid-stream: the views under the finger are cancelled
    // and the rest of the stream is held from them (heldBySwipe).
    private fun takeStreamForSwipe(ev: MotionEvent): Boolean {
        swipeOwnsStream = true
        val cancel = MotionEvent.obtain(ev)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        gestureDetector.onTouchEvent(cancel)
        cancel.recycle()
        return true
    }

    // A second finger landed on a widget handling the stream: the widget is
    // cancelled and the rest of the stream goes to the gesture detector
    // alone. A detector the widget kept the stream from (since the press, or
    // since it claimed it) starts afresh at the second finger: reset by a
    // one-finger cancel, which no two-finger state left from an earlier
    // stream can read as a swipe's lift.
    private fun takeStreamFromWidget(ev: MotionEvent, detectorMissedStream: Boolean): Boolean {
        twoFingersOwnStream = true
        drawerPullArmed = false
        val cancel = MotionEvent.obtain(ev)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        if (detectorMissedStream) {
            val reset = MotionEvent.obtain(ev.downTime, ev.eventTime, MotionEvent.ACTION_CANCEL, ev.x, ev.y, 0)
            gestureDetector.onTouchEvent(reset)
            reset.recycle()
        }
        gestureDetector.onTouchEvent(ev)
        return true
    }

    private fun continueTwoFingerStream(ev: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            twoFingersOwnStream = false
        }
        return true
    }

    // Set while two fingers that took the stream from a widget own it.
    private var twoFingersOwnStream = false

    // Set while a home swipe that ran mid-stream owns the rest of it.
    private var swipeOwnsStream = false

    // The rest of a stream a home swipe ran in is the swipe's: true to drop
    // the event. A new press also finishes a nearly settled page first.
    private fun heldBySwipe(ev: MotionEvent): Boolean {
        val held = swipeOwnsStream && ev.actionMasked != MotionEvent.ACTION_DOWN
        if (!held || ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            swipeOwnsStream = false
        }
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) finishPageSettleForPress()
        return held
    }

    // A press while a page swipe is still settling: the pager would take it
    // as a new drag, so a tap on an icon as the page came to rest did
    // nothing. Close to rest, the page is put there and the press is a
    // press, as Launcher3 does.
    private fun finishPageSettleForPress() {
        val pager = binding.workspacePager
        val pages = pager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView
        val nearRest = pages != null &&
            pager.scrollState == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_SETTLING &&
            abs(pages.computeHorizontalScrollOffset() - pager.currentItem * pages.width) <= dp(SETTLE_TAP_THROUGH_DP)
        if (!nearRest) return
        pages?.stopScroll()
        pager.setCurrentItem(pager.currentItem, false)
    }

    // A quick horizontal flick across the dock switches dock pages. Observed,
    // never consumed: slower or shorter motion stays a tap/long-press.
    private fun armDrawerPull(ev: MotionEvent) {
        drawerPullArmed = drawerPullAllowed(ev)
        if (drawerPullArmed) {
            drawerPullDownX = ev.x
            drawerPullDownY = ev.y
            drawerPullVelocity?.recycle()
            drawerPullVelocity = android.view.VelocityTracker.obtain().also { it.addMovement(ev) }
        }
    }

    // Arms on a down that could become a swipe-up while the drawer is the
    // swipe-up binding; returns true at the moment the drag qualifies, when
    // the caller cancels the views underneath and the pull takes the stream.
    private fun trackDrawerPull(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> armDrawerPull(ev)
            MotionEvent.ACTION_POINTER_DOWN -> drawerPullArmed = false
            MotionEvent.ACTION_MOVE -> if (drawerPullArmed) {
                drawerPullVelocity?.addMovement(ev)
                val dx = ev.x - drawerPullDownX
                val dy = ev.y - drawerPullDownY
                val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
                val bias = if (pageSwipeGuard.exploring) {
                    PageSwipeGuard.EXPLORATION_PULL_BIAS
                } else DRAWER_PULL_BIAS
                if (-dy > slop && -dy > kotlin.math.abs(dx) * bias) {
                    // The second press of a double tap. A bound double-tap
                    // swipe up owns it outright: the pull took it at the
                    // slop, long before the swipe's own distance, so that
                    // gesture could never fire. A bound double tap keeps it
                    // until the finger has gone a swipe's distance, past a
                    // tap's drift.
                    if (gestureDetector.inDoubleTap) {
                        val bindings = GestureDefaults.decode(viewModel.state.value.prefs.gestureBindings)
                        if (bindings[Gesture.DOUBLE_TAP_SWIPE_UP]?.action != GestureAction.NONE) {
                            drawerPullArmed = false
                            return false
                        }
                        if (bindings[Gesture.DOUBLE_TAP]?.action != GestureAction.NONE &&
                            -dy < gestureDetector.minSwipeDistance
                        ) {
                            return false
                        }
                    }
                    drawerPullArmed = false
                    // A long-press may have armed an item drag since the down.
                    if (drag.isArmed || drag.activeItemPopup != null) return false
                    drawerPullActive = true
                    drawer.beginPull()
                    drawer.pullTo(-dy)
                    // The Open App Drawer haptic: one tick as the swipe
                    // takes the drawer.
                    if (viewModel.state.value.prefs.drawerSwipeHaptic) {
                        binding.root.performHapticFeedback(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                android.view.HapticFeedbackConstants.GESTURE_START
                            } else {
                                android.view.HapticFeedbackConstants.VIRTUAL_KEY
                            }
                        )
                    }
                    return true
                }
                val sideways = kotlin.math.abs(dx) * minOf(bias, 1f) > -dy
                if (dy > slop || (kotlin.math.abs(dx) > slop && sideways)) {
                    drawerPullArmed = false
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                drawerPullArmed = false
                drawerPullVelocity?.recycle()
                drawerPullVelocity = null
            }
            else -> Unit
        }
        return false
    }

    // An icon, folder or widget on the page in view, or a docked item, under
    // a press. Everything else - empty cells, the dock's background, the
    // strip between - is home screen, where a double tap counts.
    private fun pressOnItem(rawX: Float, rawY: Float): Boolean {
        val x = rawX.toInt()
        val y = rawY.toInt()
        binding.workspacePager.currentWorkspaceCanvas()?.let { canvas ->
            for (c in 0 until canvas.childCount) {
                val child = canvas.getChildAt(c)
                if (child is WidgetResizeFrame || !child.isShown || child.getTag(R.id.tag_item_id) == null) continue
                if (child.screenRect().contains(x, y)) return true
            }
        }
        if (binding.dockBar.isShown) {
            binding.dockBar.forEachItem { child ->
                if (child.getTag(R.id.tag_item_id) != null && child.screenRect().contains(x, y)) return true
            }
        }
        return false
    }

    // A press in the bottom strip where the system always takes a swipe
    // (gesture navigation's home bar); never with button navigation.
    private fun inGestureStrip(ev: MotionEvent): Boolean {
        val inset = ViewCompat.getRootWindowInsets(binding.root)
            ?.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())?.bottom ?: 0
        return inset > 0 && ev.y >= binding.root.height - inset
    }

    // A press low enough to start Android's one-handed mode, a swipe down
    // to the bottom edge with gesture navigation. The system takes that swipe
    // only once it has gone some way, from a band taller than the home bar's
    // strip (AOSP's larger gesture height, 80dp), so a swipe down run
    // mid-move from there beat it and both ran (#476).
    private fun inOneHandedZone(ev: MotionEvent): Boolean {
        val strip = ViewCompat.getRootWindowInsets(binding.root)
            ?.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())?.bottom ?: 0
        if (strip <= 0) return false
        val zone = maxOf(strip, (ONE_HANDED_ZONE_DP * resources.displayMetrics.density).toInt())
        return ev.y >= binding.root.height - zone
    }

    private fun drawerPullAllowed(ev: MotionEvent): Boolean {
        if (!::drawer.isInitialized || (drawer.isVisible && !drawer.isClosing)) return false
        // A press in the system's own gesture strip (gesture navigation's
        // home swipe) is the system's: the pull it started was cancelled a
        // moment later, and the sheet closing again swallowed the Home press
        // that followed.
        if (inGestureStrip(ev)) return false
        if (::feed.isInitialized && feed.isOpen) return false
        if (::search.isInitialized && search.isOpen) return false
        if (::editMode.isInitialized && editMode.isOpen) return false
        if (desktopPreviews.isShowing) return false
        if (drag.isArmed || drag.activeItemPopup != null) return false
        return GestureDefaults.swipeUpOpensDrawer(viewModel.state.value.prefs.gestureBindings)
    }

    private fun finishDrawerPull(cancelled: Boolean) {
        drawerPullActive = false
        val tracker = drawerPullVelocity
        var velocity = 0f
        if (tracker != null) {
            tracker.computeCurrentVelocity(1000)
            velocity = tracker.yVelocity
            tracker.recycle()
        }
        drawerPullVelocity = null
        drawer.endPull(velocity, cancelled)
    }

    // Whether a swipe from (x, y) may pull the feed in like a pager page:
    // first page, no wrap-around, above the dock, nothing else armed.
    private fun feedPullAllowed(x: Float, y: Float): Boolean {
        val prefs = viewModel.state.value.prefs
        if (!prefs.feedEnabled) return false
        if (prefs.infiniteScroll && workspaceAdapter.realPageCount > 1) return false
        if (workspaceAdapter.realPage(binding.workspacePager.currentItem) != 0) return false
        if (drag.isArmed || drag.activeItemPopup != null) return false
        if (desktopPreviews.isShowing) return false
        if (::editMode.isInitialized && editMode.isOpen) return false
        val dockTop = if (binding.dockBar.visibility == View.VISIBLE) binding.dockBar.top else binding.root.height
        return y >= binding.workspacePager.top && y < dockTop && x >= 0f
    }

    private fun onDockTouchDown(ev: MotionEvent) {
        val prefs = viewModel.state.value.prefs
        val paged = prefs.dockEnabled && prefs.dockPages > 1 && binding.dockBar.isShown
        val inDock = paged && ev.y >= binding.dockBar.top && ev.y <= binding.dockBar.bottom
        // A drag across a paged dock turns its page; the home swipe
        // left/right bindings fired on the same lift and opened their apps
        // instead. The detector saw this down first and cleared its claims,
        // so this one stands for the gesture.
        if (inDock) gestureDetector.suppressSwipe(up = false, down = false, sideways = true)
        val free = !drag.isArmed && !drag.isActive && drag.activeItemPopup == null
        dockPageDrag.onDown(ev, canStart = inDock && free)
    }

    // A sideways drag on a paged dock carries its page with the finger
    // (DockPageDrag). True from the move it takes the stream on: the views
    // under the finger and the gesture detector are cancelled, and the rest
    // of the stream goes to the drag (dispatchTouchEvent).
    private fun trackDockSwipe(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> onDockTouchDown(ev)
            MotionEvent.ACTION_MOVE -> {
                val free = !drag.isArmed && drag.activeItemPopup == null
                if (free && dockPageDrag.onMoveBeforeOwned(ev)) {
                    val cancel = MotionEvent.obtain(ev)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    gestureDetector.onTouchEvent(cancel)
                    cancel.recycle()
                    return true
                }
            }
            else -> Unit
        }
        return false
    }

    private val dockPageDragHost = object : com.supernova.launcher.ui.DockPageDrag.Host {
        override val dockPage: Int get() = this@LauncherActivity.dockPage
        override val dockPages: Int get() = viewModel.state.value.prefs.dockPages
        override val dockWraps: Boolean get() = viewModel.state.value.prefs.dockInfiniteScroll
        override val settleMs: Long get() = Animations.duration(viewModel.state.value.prefs, DOCK_SLIDE_MS)
        override val touchSlop: Int get() = android.view.ViewConfiguration.get(this@LauncherActivity).scaledTouchSlop
        override val flingVelocity: Float
            get() = com.supernova.launcher.ui.DockPageDrag.flingVelocity(
                android.view.ViewConfiguration.get(this@LauncherActivity), resources.displayMetrics.density
            )
        // A page is the background's width apart from the next (DockSlide).
        override val travel: Float
            get() = binding.dockBar.width.toFloat()

        override fun showDockPage(page: Int) {
            this@LauncherActivity.dockPage = page
            renderDock(viewModel.state.value, force = true)
        }

        override fun landed(page: Int) {
            if (viewModel.state.value.prefs.dockRememberPosition) viewModel.persistDockPage(page)
        }
    }

    private fun setupWorkspace() {
        workspaceAdapter = WorkspacePagerAdapter(this)
        binding.workspacePager.adapter = workspaceAdapter
        binding.pageIndicator.onPageClick = ::showPageFromIndicator
        ViewCompat.addAccessibilityAction(
            binding.workspacePager, getString(R.string.a11y_edit_home)
        ) { _, _ ->
            editMode.enter()
            true
        }
        // Build the neighbour page before the fling starts instead of during
        // it, and stop the default cross-fade on page rebinds.
        binding.workspacePager.offscreenPageLimit = 1
        (binding.workspacePager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView)?.apply {
            itemAnimator = null
            // The pager's list takes focus when the drawer's search field
            // lets it go (a drag out of search results, say), and with keys
            // typed it drew the system's focus highlight: a grey wash over
            // the whole home screen until the drawer next opened. The
            // settings root's reason (8dc7642).
            defaultFocusHighlightEnabled = false
            com.supernova.launcher.ui.PageFlingSettle.attach(this)
            // A scroll effect leaves every page out of view see-through, and
            // a page that has slid out of the list keeps that look in its
            // cache. Turned off (None, or Disable animations), the effect
            // resets only the pages laid out then, and with no transformer
            // left nothing reset the rest: a page came back invisible, its
            // widgets and icons still taking taps (#374).
            addOnChildAttachStateChangeListener(object :
                androidx.recyclerview.widget.RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    if (appliedScrollEffect == ScrollEffect.NONE) PageTransformers.resetTransforms(view)
                }

                override fun onChildViewDetachedFromWindow(view: View) = Unit
            })
        }
        binding.workspacePager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (::editMode.isInitialized && editMode.isOpen) editMode.onPageChanged()
                val pages = workspaceAdapter.realPageCount
                val addPage = workspaceAdapter.isAddPage(position)
                // Edit mode's add-page slot reports as the page past the
                // last: the model's current page stays a real one, and the
                // clock rule sees the slot as away from home.
                val page = workspaceAdapter.realPage(position).coerceAtMost(pages - 1)
                viewModel.setCurrentPage(page)
                // Leaving the page takes an open resize frame down with it.
                widgets.activeResizeFrame?.let { frame ->
                    val framePage = viewModel.state.value.model.items.firstOrNull { it.id == frame.itemId }?.page
                    if (addPage || framePage != page) widgets.dismissResizeFrame()
                }
                // A pane title, not an announcement: a screen reader says
                // it as the page changes, where an announcement was cut off
                // by its focus landing on the new page's first icon (#605).
                refreshHomePaneTitle(entering = false)
            }

            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                dispatchWorkspacePageScrolled(position, positionOffset)
            }

            override fun onPageScrollStateChanged(state: Int) {
                binding.pageIndicator.onScrollStateChanged(state)
                val idle = state == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE
                // The page effects scale, fade and rotate whole pages; a
                // hardware layer per page while they move draws each page
                // once and transforms the texture, instead of re-rasterising
                // every icon and widget on every frame. Dropped again at rest
                // so widgets and badges keep repainting normally.
                setPageHardwareLayers(!idle && appliedScrollEffect != ScrollEffect.NONE)
                if (idle) {
                    workspaceAdapter.onPagerIdle(binding.workspacePager)
                    removeEmptyPages()
                }
            }
        })
        PageTransformers.attachImmediateJumpSync(binding.workspacePager) { position ->
            dispatchWorkspacePageScrolled(position, 0f)
        }
    }

    private fun dispatchWorkspacePageScrolled(position: Int, positionOffset: Float) {
        val realPage = workspaceAdapter.realPage(position)
        updateWallpaperOffset(
            WallpaperScrollMode.scrollPosition(
                realPage,
                positionOffset,
                workspaceAdapter.realPageCount,
                workspaceAdapter.wrapsAfter(position),
            )
        )
        binding.pageIndicator.onPageScrolled(realPage, positionOffset)
        workspaceAdapter.claimWidgetsInView()
    }

    private var pageHardwareLayers = false

    private fun setPageHardwareLayers(on: Boolean) {
        if (on == pageHardwareLayers) return
        pageHardwareLayers = on
        val recycler = binding.workspacePager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView ?: return
        val type = if (on) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
        for (index in 0 until recycler.childCount) {
            recycler.getChildAt(index).setLayerType(type, null)
        }
    }

    // Parallax for live and static wallpapers: report our scroll position as a
    // 0..1 offset so the wallpaper pans with the pages.
    private fun updateWallpaperOffset(scrollPosition: Float, sync: Boolean = false) {
        val mode = WallpaperScrollMode.fromPrefs(viewModel.state.value.prefs)
        // Reset a previous page's offset on sync, without sending it on every swipe frame.
        if (!sync && mode == WallpaperScrollMode.OFF) return
        val token = binding.root.windowToken ?: return
        val pages = workspaceAdapter.realPageCount
        val offset = mode.offset(scrollPosition, pages)
        val step = mode.step(pages)
        com.supernova.launcher.ui.WallpaperOffsets.send(this, token, offset, step)
    }

    // An instant page jump behind another app can finish before our
    // wallpaper is visible again. No further scroll callback follows (#679).
    private fun syncWallpaperToPage() {
        if (!::workspaceAdapter.isInitialized) return
        val pager = binding.workspacePager
        if (pager.scrollState == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE ||
            WallpaperScrollMode.fromPrefs(viewModel.state.value.prefs) == WallpaperScrollMode.OFF
        ) {
            updateWallpaperOffset(workspaceAdapter.realPage(pager.currentItem).toFloat(), sync = true)
        }
    }

    private fun setupDrawer() {
        drawer = DrawerController(
            binding = binding,
            viewModel = viewModel,
            wallpaperBlur = windowBlur.source(),
            decorateIcon = { icon, app -> itemIcons.withBadge(icon, app.packageName, app.className, app.userSerial) },
            onAppClick = { view, app -> launchApp(app, view) },
            onAppLongPress = ::longPressNewApp,
            onWebSearch = { query ->
                val engine = com.supernova.launcher.search.WebEngine.of(viewModel.state.value.prefs)
                if (openUri(engine.searchUrl(query))) hideDrawer()
            },
            onChipSearch = { chip, query ->
                if (openUri(chip.url(query), chip.fallbackUrl(query))) hideDrawer()
            },
            // Deferred: `search` is initialized right after the drawer, and
            // this only runs on a user tap.
            onGlobalSearch = {
                hideDrawer()
                search.open()
            },
            // Pull to search leaves the drawer open under the window: Back
            // or a tap beside it comes back to the same tab and place (#619).
            onPullSearch = { search.open() },
            buildFolderIcon = { group, members, onLate ->
                itemIcons.drawerFolderIcon(group, members, onLate = onLate)
            },
            decorateFolderIcon = itemIcons::withFolderBadge,
            onFolderClick = { view, group, members -> showDrawerFolderPopup(view, group, members) },
            onFolderLongPress = ::longPressDrawerFolder,
            onTabMenu = ::showDrawerTabMenu,
            onSelectTabApps = ::showDrawerGroupChecklist,
            customTabIcon = { group ->
                itemIcons.customFolderIcon(group.iconBase64, group.iconPack, group.iconName, group.iconRaw)
            },
            onSearchBarLongPress = ::showDrawerSearchBarMenu
        )
        drawer.appActions = { drawerAppActions(it) }
        // Covers every close path (back, close button, drag-dismiss); opening
        // is also triggered directly from openDrawer for immediacy.
        drawer.onFolderTouched = folderPopup::onFolderTouched
        drawer.onOpenStateChanged = { open ->
            refreshWindowTitle()
            animateWallpaperZoom(if (open) 1f else 0f)
            drawerOverBars = open
            applyBarIcons(viewModel.state.value.prefs)
        }
    }

    // Search's private space row (PrivateSpaceSearchProvider): offered
    // while the phone has a private space, with the action's own tile.
    private fun privateSpaceSearchLabel(): String? =
        viewModel.privateSpace()?.let { getString(R.string.action_private_space) }

    private fun privateSpaceSearchIcon(): android.graphics.drawable.Drawable? =
        androidx.appcompat.content.res.AppCompatResources.getDrawable(this, R.drawable.ic_action_private_space)
            ?.let { viewModel.appCatalog().renderActionTile(it) }

    private fun setupSearch() {
        search = SearchController(
            binding = binding,
            viewModel = viewModel,
            scope = lifecycleScope,
            onLaunchApp = { view, app -> launchApp(app, view) },
            onLaunchShortcut = { view, shortcut ->
                launchShortcut(shortcut.packageName, shortcut.shortcutId, shortcut.userSerial, view)
            },
            onOpenUri = ::openUri,
            onAppInfo = { app ->
                val user = viewModel.appCatalog().userForSerial(app.userSerial)
                    ?: android.os.Process.myUserHandle()
                runLogged("open app info") {
                    getSystemService(android.content.pm.LauncherApps::class.java).startAppDetailsActivity(
                        android.content.ComponentName(app.packageName, app.className), user, null, null
                    )
                }
            },
            folderHits = {
                val items = viewModel.state.value.model.items
                    .filter { it.itemType == ItemType.FOLDER }
                    .map {
                        com.supernova.launcher.search.FolderSearchProvider.Hit(
                            it.id, null, shownFolderName(it.label)
                        )
                    }
                val groups = viewModel.drawerFolderGroups()
                    .map { com.supernova.launcher.search.FolderSearchProvider.Hit(null, it.id, it.name) }
                items + groups
            },
            folderIcon = { hit ->
                hit.itemId?.let { id ->
                    viewModel.state.value.model.items.firstOrNull { it.id == id }
                        ?.let(itemIcons::folderPreviewDrawable)
                } ?: hit.groupId?.let { id ->
                    viewModel.drawerFolderGroups().firstOrNull { it.id == id }?.let { group ->
                        itemIcons.drawerFolderIcon(group, viewModel.drawerFolderApps(group))
                    }
                }
            },
            onOpenFolder = { folder ->
                if (folder.privateSpace) {
                    privateSpaceCard.open(null)
                } else if (folder.itemId != null) {
                    viewModel.state.value.model.items.firstOrNull { it.id == folder.itemId }
                        ?.let { showFolderPopup(binding.workspacePager, it) }
                } else {
                    viewModel.drawerFolderGroups().firstOrNull { it.id == folder.groupId }
                        ?.let { showDrawerFolderPopup(binding.workspacePager, it, viewModel.drawerFolderApps(it)) }
                }
            },
            // A card launch from search hides the overlay, as every result does.
            cardBinder = cards.binder(afterLaunch = { search.hide() }),
            drawerColumns = { drawer.columns() },
            drawerTiles = { drawer.tileLook() },
            onShown = { fullScreen ->
                holdHomeUnderSearch(fullScreen)
                drawer.coverWithSearch(true)
            },
            // A widget card it showed took the feed card's widget view.
            onHidden = {
                drawer.holdHomeForSearch(false)
                drawer.coverWithSearch(false)
                if (::feed.isInitialized) {
                    feed.setBehindSearch(false)
                    if (feed.isOpen) feed.rebindCards()
                }
            },
            // Search's apps, shortcuts and drawer folders are drawer icons
            // too, in the drawer's field or the search window alike.
            onAppLongPress = ::longPressNewApp,
            onShortcutLongPress = { view, shortcut ->
                longPressNewShortcut(
                    view,
                    DragPayload.DrawerShortcut(
                        shortcut.packageName, shortcut.shortcutId, shortcut.userSerial, shortcut.label
                    )
                )
            },
            onFolderLongPress = { view, folder ->
                viewModel.drawerFolderGroups().firstOrNull { it.id == folder.groupId }?.let { group ->
                    longPressDrawerFolder(view, group, viewModel.drawerFolderApps(group))
                }
            },
            privateSpaceLabel = ::privateSpaceSearchLabel,
            privateSpaceIcon = ::privateSpaceSearchIcon
        )
        search.appActions = { drawerAppActions(it) }
        search.onContactLongPress = ::longPressContact
        search.onContactAction = { launchIntent(it, null) }
        // The drawer search is the search window: the drawer's field feeds
        // the same results (top hit, bold tiles, "Search with") and completes
        // inline. An app or shortcut launched from there behaves like any
        // drawer tap; everything else closes the drawer on its way out.
        drawer.externalSearch = search.attachDrawer(
            input = binding.drawerSearch,
            ghost = binding.drawerSearchGhost,
            results = binding.drawerSearchResults,
            cards = cards.binder(afterLaunch = { hideDrawer() }),
            afterLaunch = {},
            dismiss = { hideDrawer() }
        )
        // Immersive search (the default): the home bar opens the drawer, which
        // arrives with its own field focused and the keyboard up, whatever
        // the drawer's keyboard setting. Window search: the bar opens the
        // search window over the home screen instead (#488). The bar's
        // search chip and the gestures reach the search window either way.
        // A drawer field that is hidden, or hands its taps to the search
        // window, would leave a plain drawer with nothing to type in: the
        // bar opens the search window then too (#520).
        binding.desktopSearchBar.onTap = {
            if (homeBarOpensSearchWindow(viewModel.state.value.prefs)) search.open() else openDrawer(forSearch = true)
        }
        binding.desktopSearchBar.prefs = { viewModel.state.value.prefs }
        binding.desktopSearchBar.onLongPress = { anchor -> showSearchBarMenu(anchor) }
    }

    // The Direct dial intent waiting on the phone permission. Refused, it
    // opens the dialer with the number in instead.
    private var pendingCall: Intent? = null

    private val requestCallPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val call = pendingCall ?: return@registerForActivityResult
            pendingCall = null
            val intent = if (granted) call else Intent(call).setAction(Intent.ACTION_DIAL).setComponent(null)
            runLogged("launch direct dial") { startActivity(intent) }
                .onFailure { Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show() }
        }

    // In-card grant buttons on the feed's calendar/contacts cards; a grant
    // refreshes the still-open feed so the card upgrades in place.
    private val requestFeedCalendarPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && ::feed.isInitialized) feed.refreshSources()
        }

    private val requestFeedContactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && ::feed.isInitialized) feed.refreshSources()
        }

    private fun setupFeed() {
        feed = FeedController(
            binding = binding,
            viewModel = viewModel,
            scope = lifecycleScope,
            // In the feed a long-press picks a card up; its menu opens when
            // it is let go unmoved.
            cardBinder = cards.binder(
                afterLaunch = null,
                inFeed = true,
                onResize = { card, row -> feed.startResize(card, row) }
            ),
            canPullFromWorkspace = ::feedPullAllowed,
            itemDragArmed = { drag.isArmed || drag.isActive },
            host = object : FeedController.Host {
                override fun onOpenSearch() {
                    feed.setBehindSearch(true)
                    search.open()
                }

                override fun requestCalendarPermission() {
                    val permission = android.Manifest.permission.READ_CALENDAR
                    com.supernova.launcher.ui.PermissionPrompts.askRuntime(this@LauncherActivity, permission) {
                        requestFeedCalendarPermission.launch(permission)
                    }
                }

                override fun requestContactsPermission() {
                    val permission = android.Manifest.permission.READ_CONTACTS
                    com.supernova.launcher.ui.PermissionPrompts.askRuntime(this@LauncherActivity, permission) {
                        requestFeedContactsPermission.launch(permission)
                    }
                }

                override fun requestMediaAccess() {
                    com.supernova.launcher.ui.PermissionPrompts.explainNotificationAccess(
                        this@LauncherActivity, R.string.notification_access_media
                    )
                }

                override fun openCalendarEvent(eventId: Long) {
                    runLogged("open calendar event") {
                        startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                android.content.ContentUris.withAppendedId(
                                    android.provider.CalendarContract.Events.CONTENT_URI, eventId
                                )
                            )
                        )
                    }
                }

                override fun openContact(
                    contact: com.supernova.launcher.feed.ContactsCardSource.Starred,
                    anchor: View
                ) {
                    val uri = android.provider.ContactsContract.Contacts.getLookupUri(
                        contact.contactId, contact.lookupKey
                    )
                    runCatching {
                        android.provider.ContactsContract.QuickContact.showQuickContact(
                            this@LauncherActivity, anchor, uri,
                            android.provider.ContactsContract.QuickContact.MODE_LARGE, null
                        )
                    }.onFailure {
                        runLogged("open contact") { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    }
                }

                override fun addWidgetCard() = cards.addWidget()

                override fun addShortcutsCard() = cards.edit(null)

                override fun openFeedSettings() {
                    startActivity(
                        Intent(this@LauncherActivity, SettingsActivity::class.java)
                            .putExtra(SettingsActivity.EXTRA_SECTION_TITLE_RES, R.string.settings_section_feed)
                    )
                }

            }
        )
        feed.wallpaperBlur = windowBlur.source()
        feed.onOpenStateChanged = { open ->
            if (open) {
                binding.workspacePager.accessibilityPaneTitle = null
                refreshWindowTitle()
            } else refreshHomePaneTitle()
        }
        feed.setStatusBarHidden = { hidden ->
            if (feedHidesStatusBar != hidden) {
                feedHidesStatusBar = hidden
                applyStatusBarVisibility(hidden || viewModel.state.value.prefs.hideStatusBar)
            }
        }
        // Edge swipes flip pages rather than run system Back, while nothing
        // is over the home screen.
        com.supernova.launcher.ui.HomeEdgeSwipes(
            binding.workspacePager,
            homeInFront = {
                !((::drawer.isInitialized && drawer.isVisible) ||
                    (::search.isInitialized && search.isOpen) ||
                    (::editMode.isInitialized && editMode.isOpen) ||
                    feed.isOpen || desktopPreviews.isShowing)
            }
        )
        // A launch from the drawer leaves it open behind the app (unless Close
        // drawer after launching is on), so its frequent row catches up here
        // rather than on the next open. The feed pane watches for itself.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.launchGeneration.collect {
                    if (drawer.isVisible) drawer.refreshFrequentRow()
                }
            }
        }

        // Page 0's left edge draws no overscroll glow: a clearly horizontal
        // drag there is the feed pull (FeedController.onTouch takes the
        // stream before the pager can), and anything less horizontal is a
        // vertical gesture that merely drifted - which must NOT open the
        // feed. The old snap-open on overscroll fired on exactly that drift.
        (binding.workspacePager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView)
            ?.edgeEffectFactory = object : androidx.recyclerview.widget.RecyclerView.EdgeEffectFactory() {
            override fun createEdgeEffect(
                view: androidx.recyclerview.widget.RecyclerView,
                direction: Int
            ): android.widget.EdgeEffect {
                if (direction != DIRECTION_LEFT) return super.createEdgeEffect(view, direction)
                return object : android.widget.EdgeEffect(view.context) {
                    override fun onPull(deltaDistance: Float) = Unit

                    override fun onPull(deltaDistance: Float, displacement: Float) = Unit
                }
            }
        }
    }

    // Search targets (web engines, chips) launch without probing for a
    // handler (no <queries> entry): a refusal tries the fallback page, and
    // with nothing to open either the user is told. False then, so the search
    // that asked stays open on its query.
    private fun openUri(uri: String, fallback: String? = null): Boolean {
        fun open(target: String) =
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(target))) }.isSuccess
        val opened = open(uri) || (fallback != null && open(fallback))
        if (!opened) Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show()
        return opened
    }

    private fun setupDock() {
        // The dock sizes itself to its icon columns, so its height is only
        // known once it has been laid out - and the workspace, indicator and
        // an above-dock search bar are all spaced off that height. Reading it
        // back here keeps them in step with a label that wrapped, an icon
        // scale change or a font-size change, whatever caused it. The margins
        // can't be rewritten from inside a layout pass, so dockChromeWatch
        // applies them after it, before the pass draws.
        binding.dockBar.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val height = bottom - top
            if (height > 0 && height != dockHeightPx) {
                dockHeightPx = height
                dockChromePending = true
                val observer = binding.root.viewTreeObserver
                observer.removeOnPreDrawListener(dockChromeWatch)
                observer.addOnPreDrawListener(dockChromeWatch)
            }
        }
    }

    // A dock height that moved in a layout pass leaves everything spaced off
    // it - the workspace, the page indicator, an above-dock search bar - laid
    // out against the old height, and a posted re-space came too late: the
    // frame drew first. On a cold start the dock fills in the same pass page
    // 0 first binds, and the post only ran after the next frame as well, so
    // the page and its indicator drew twice sized for the empty dock before
    // jumping up. Instead the chrome is re-spaced between layout and draw and
    // the frame dropped, so the pass re-runs against the new margins before
    // anything reaches the screen.
    //
    // Only a height that really moved holds a frame, and at most
    // MAX_DOCK_CHROME_HOLDS in a row: a cold start can move it in back-to-back
    // passes (the empty dock, then its icons), but a height still moving
    // after that is not settling, and holding every frame would freeze the
    // screen.
    private var dockChromePending = false
    private var dockChromeHolds = 0
    private val dockChromeWatch = object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            if (dockChromePending) {
                dockChromePending = false
                applyDockChrome(viewModel.state.value.prefs)
                if (dockChromeHolds < MAX_DOCK_CHROME_HOLDS) {
                    dockChromeHolds++
                    return false
                }
            }
            // Laid out against the chrome as it stands (or out of holds).
            binding.root.viewTreeObserver.removeOnPreDrawListener(this)
            dockChromeHolds = 0
            return true
        }
    }

    // dockRememberPosition: pull the persisted page back in (0 when the pref
    // is off); renderDock clamps it against the current page count.
    // Back to the dock's main page (page 0, the middle one): a Home press on
    // the home screen and the Default page action slide it there; leaving home
    // with Remember position off puts it there unseen.
    private fun showMainDockPage(animate: Boolean) {
        if (dockPage == 0) return
        val state = viewModel.state.value
        val direction = com.supernova.launcher.ui.DockPages.direction(dockPage, 0, state.prefs.dockPages)
        dockPage = 0
        if (state.prefs.dockRememberPosition) viewModel.persistDockPage(0)
        // Not yet bindable: the emission that flips iconsReady renders page 0.
        if (state.iconsReady) renderDock(state, slide = if (animate) direction else 0)
    }

    private fun restoreDockPage() {
        lifecycleScope.launch {
            val saved = viewModel.restoredDockPage()
            if (saved > 0 && saved != dockPage) {
                dockPage = saved
                val state = viewModel.state.value
                // Not yet bindable: the state emission that flips iconsReady
                // renders the dock on this page anyway.
                if (state.iconsReady) renderDock(state)
            }
        }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    // The stateIn placeholder would paint an empty workspace
                    // for one frame before the real layout decodes.
                    if (!state.loaded) return@collect
                    widgets.rebindRestoredWidgets(state.model)
                    ThemeEngine.applyMode(this@LauncherActivity, state.prefs)
                    val accent = ThemeEngine.accentColor(this@LauncherActivity, state.prefs)
                    if (accent != appliedAccent) {
                        appliedAccent = accent
                        recreate()
                        return@collect
                    }
                    pendingEditAddPage?.let { pending ->
                        if (pending.landed && state.currentPage == pending.page) {
                            pendingEditAddPage = null
                            pending.then?.invoke()
                        }
                    }
                    // A page swipe emits a state differing only in currentPage;
                    // everything below is page-agnostic, so skip it and leave
                    // the settle animation's frames alone.
                    val last = lastRenderedState
                    lastRenderedState = state
                    if (last != null && state.onlyPageMovedFrom(last)) return@collect
                    if (last == null || WallpaperScrollMode.fromPrefs(last.prefs) != WallpaperScrollMode.fromPrefs(state.prefs)) {
                        syncWallpaperToPage()
                    }
                    // Disable-animations forces the NONE transformer path.
                    applyScrollEffect(
                        if (Animations.pageEffects(state.prefs)) {
                            state.prefs.scrollEffect
                        } else {
                            ScrollEffect.NONE
                        }
                    )
                    applySystemChrome(state.prefs)
                    feed.onPrefs(state.prefs)
                    // Unlocked from the "locked" message, or relocked, with
                    // edit mode open: its sheet follows (#539).
                    if (::editMode.isInitialized) editMode.lockedPanel.onLockChanged(state.prefs.desktopLocked)
                    // Everything above needs no icons, so it runs as soon as
                    // the persisted state decodes. Everything below binds
                    // icons: doing that before the catalog is configured and
                    // the first frame's icons are warmed renders them on this
                    // thread, and with an icon pack draws stock icons that
                    // are evicted moments later. The generation going 0 -> 1
                    // brings us straight back here.
                    if (!state.iconsReady) return@collect
                    if (!reportedFullyDrawn) {
                        reportedFullyDrawn = true
                        runCatching { reportFullyDrawn() }
                    }
                    drawer.onState(state)
                    // Search lists what the apps, the hidden set, app edits
                    // and the drawer's groups made; a change to any of them
                    // (Hide, Edit or Rename from one of its own menus, an
                    // install) runs a showing query again.
                    if (last != null) {
                        val searchOptionsChanged = last.prefs.searchShortcuts != state.prefs.searchShortcuts ||
                            last.prefs.hiddenApps != state.prefs.hiddenApps ||
                            last.prefs.drawerGroups != state.prefs.drawerGroups
                        val searchAppsChanged = last.apps !== state.apps || last.pausedApps != state.pausedApps ||
                            last.model.appOverrides != state.model.appOverrides
                        if (searchOptionsChanged || searchAppsChanged) search.refresh()
                    }
                    // And in an open folder, which draws its icons only once.
                    if (last != null && last.pausedApps != state.pausedApps) activeFolderAdapter?.refreshIcons()
                    workspaceAdapter.refresh()
                    workspaceAdapter.recenterIfNeeded(binding.workspacePager)
                    drag.carryOverToNewPage()
                    movePages.pagesChanged()
                    pendingPageAfterRemoval?.let { pending ->
                        pendingPageAfterRemoval = null
                        if (workspaceAdapter.realPageCount == pending.pageCount) landOnPage(pending.page)
                    }
                    // Edit mode's Remove page follows the page emptying or filling.
                    if (::editMode.isInitialized) editMode.onPageChanged()
                    // Snapshot once the real layout has arrived, so a bad edit
                    // later in the session is recoverable.
                    if (state.model.items.isNotEmpty()) {
                        viewModel.writeAutoBackupOnce()
                        viewModel.repinShortcutsOnce()
                    }
                    // Its own color, or the labels' as the swipe arrow has.
                    binding.pageIndicator.configure(
                        state.prefs.pageIndicatorStyle,
                        workspaceAdapter.realPageCount,
                        state.prefs.pageIndicatorAutoHide,
                        LabelStyler.parseColor(
                            state.prefs.pageIndicatorColor.ifEmpty { state.prefs.labelColor },
                            getColor(R.color.onWallpaper)
                        ),
                        Animations.factor(state.prefs)
                    )
                    startPageFor?.let { rule ->
                        startPageFor = null
                        landOnPage(rule(state).coerceIn(0, workspaceAdapter.realPageCount - 1))
                    }
                    // Edit mode's "+" page asked for a page; it exists now, so
                    // leave edit mode on it. When not looping the pager already
                    // sits at its position - the slot became the page - so no
                    // scroll event tells the indicator and the wallpaper.
                    pendingEditAddPage?.let { pending ->
                        if (!pending.landed && pending.page < workspaceAdapter.realPageCount) {
                            pending.landed = true
                            if (pending.then == null) pendingEditAddPage = null
                            editMode.exit()
                            binding.workspacePager.setCurrentItem(
                                workspaceAdapter.centerPosition(pending.page), false
                            )
                            viewModel.setCurrentPage(pending.page)
                            binding.pageIndicator.onPageScrolled(pending.page, 0f)
                            updateWallpaperOffset(pending.page.toFloat())
                        }
                    }
                    renderDock(state)
                    runExternalAction()
                }
            }
        }
    }

    // Another app's action (#591) runs as a home icon's would, on the home
    // screen: whatever was left open closes first, and the page stays put.
    private fun runExternalAction() {
        val bound = pendingExternalAction ?: return
        val state = viewModel.state.value
        if (!state.loaded || !state.iconsReady) return
        pendingExternalAction = null
        com.supernova.launcher.ui.OpenDialogs.dismissAll(this)
        resetToHome(animate = false, keepDrawer = false, keepPage = true)
        actions.run(bound)
    }

    private fun applyScrollEffect(effect: ScrollEffect) {
        if (effect == appliedScrollEffect) return
        appliedScrollEffect = effect
        // Transformers only reset the properties they mutate, so the previous
        // effect's leftovers (rotation, alpha, ...) must be cleared by hand.
        (binding.workspacePager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView)?.let { recycler ->
            for (index in 0 until recycler.childCount) {
                PageTransformers.resetTransforms(recycler.getChildAt(index))
            }
        }
        binding.workspacePager.setPageTransformer(PageTransformers.forEffect(effect))
    }

    // Status bar visibility/icon tint, nav bar transparency and rotation
    // (Part E). Guarded so repeat emissions don't touch the window.
    private fun applySystemChrome(prefs: LauncherPrefs) {
        applyBarIcons(prefs)
        val key = listOf(
            prefs.hideStatusBar, prefs.transparentNav,
            prefs.transparentStatus, prefs.homeRotation,
            prefs.homeOrientation
        )
        if (appliedSystemChrome == key) return
        appliedSystemChrome = key

        applyStatusBarVisibility(prefs.hideStatusBar || feedHidesStatusBar)

        window.statusBarColor =
            if (prefs.transparentStatus) android.graphics.Color.TRANSPARENT else android.graphics.Color.BLACK
        // Same contrast scrim story as the nav bar below, on the other edge.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = !prefs.transparentStatus
        }
        window.navigationBarColor =
            if (prefs.transparentNav) android.graphics.Color.TRANSPARENT else android.graphics.Color.BLACK
        // Without this the system paints its own translucent scrim over a
        // transparent nav bar (API 29+ contrast enforcement), leaving a dim
        // strip instead of true wallpaper.
        // Contrast scrim control is Android 10+; Android 9 keeps its default.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = !prefs.transparentNav
        }
        // From targetSdk 35 the window colours above are ignored (the bars
        // are always transparent), so the opaque choice is drawn by hand.
        binding.statusBarBand.isVisible = !prefs.transparentStatus && !prefs.hideStatusBar
        binding.navBarBand.isVisible = !prefs.transparentNav

        requestedOrientation = homeOrientationRequest(prefs)
    }

    // The status and navigation bar icon tints, from what is under the bars:
    // the open drawer, or the home screen. Guarded, as every wallpaper read
    // and prefs emission asks; force sets them again whatever was set.
    private fun applyBarIcons(prefs: LauncherPrefs, force: Boolean = false) {
        val surface = if (drawerOverBars) {
            com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.DRAWER).surface
        } else {
            null
        }
        val icons = com.supernova.launcher.ui.SystemBarIcons.lightStatusBar(this, prefs, surface) to
            com.supernova.launcher.ui.SystemBarIcons.lightNavBar(this, prefs, surface)
        if (!force && icons == appliedBarIcons) return
        appliedBarIcons = icons
        WindowInsetsControllerCompat(window, binding.root).apply {
            isAppearanceLightStatusBars = icons.first
            // Edit mode's sheet owns the navigation buttons until it closes.
            if (!::editMode.isInitialized || !editMode.isOpen) isAppearanceLightNavigationBars = icons.second
        }
    }

    // Landscape keeps the portrait grid: every icon stays in its cell,
    // and the cells reshape to the wider window. The manifest doesn't pin
    // orientation; this is the one pin. DEFAULT is portrait on a phone
    // and follows the system's auto-rotate on a tablet, which sits in a
    // stand or a keyboard case as often as in a hand (Android 16 ignores
    // a portrait pin on large screens anyway). The forced axes use the
    // sensor variants so the 180-degree flip still works.
    private fun homeOrientationRequest(prefs: LauncherPrefs): Int = when (HomeOrientation.fromPrefs(prefs)) {
        HomeOrientation.DEFAULT ->
            if (com.supernova.launcher.data.DeviceProfile.isWide(this)) {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        HomeOrientation.AUTO_ROTATE -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        HomeOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        HomeOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    // The feed page asks for the status bar while a full-page card has the
    // screen; it is ORed with the user's own "Hide status bar".
    private var feedHidesStatusBar = false

    private fun applyStatusBarVisibility(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = window.insetsController ?: return
            if (hide) {
                controller.systemBarsBehavior =
                    android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(android.view.WindowInsets.Type.statusBars())
            } else {
                controller.show(android.view.WindowInsets.Type.statusBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (hide) {
                window.decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_FULLSCREEN
            } else {
                window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN.inv()
            }
        }
    }

    private val homePages = PageAnnouncements()
    private var homeWindowTitle: String? = null

    private fun refreshHomePaneTitle(entering: Boolean = true) {
        if (!::binding.isInitialized || !::workspaceAdapter.isInitialized) return
        val pager = binding.workspacePager
        val position = pager.currentItem
        val pages = workspaceAdapter.realPageCount.coerceAtLeast(1)
        val page = if (workspaceAdapter.isAddPage(position)) null else {
            workspaceAdapter.realPage(position).coerceIn(0, pages - 1)
        }
        val change = homePages.select(page, pages, entering)
        if (change != PageAnnouncements.Change.SAME) {
            homeWindowTitle = if (page == null) getString(R.string.add_page) else {
                getString(R.string.home_page_pane_title, page + 1, pages)
            }
            pager.accessibilityPaneTitle = when {
                ::feed.isInitialized && feed.isOpen -> null
                page != null && change == PageAnnouncements.Change.TURN ->
                    getString(R.string.page_desc, page + 1, pages)
                else -> homeWindowTitle
            }
        }
        // Changing the activity title during a turn speaks the full name
        // over the short pane title. Publish it on entry and focus return.
        if (change == PageAnnouncements.Change.ENTRY) refreshWindowTitle()
    }

    // TalkBack names a window by its title as the window comes to the front,
    // a popup over it closing included: the app's name, said as the user came
    // home from an app. The title is the place instead, "Home screen, page 1
    // of 3" or the drawer, as the reference launcher's window says where it
    // is (it fills in the window's event text, which TalkBack no longer
    // reads); a pane title alone is said only as it changes (#613).
    private fun refreshWindowTitle() {
        if (!::binding.isInitialized || !::workspaceAdapter.isInitialized) return
        val drawerTitle = if (::drawer.isInitialized) drawer.windowTitle else null
        val feedTitle = if (::feed.isInitialized && feed.isOpen) getString(R.string.settings_section_feed) else null
        title = drawerTitle ?: feedTitle ?: homeWindowTitle ?: return
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) focusGainedAt = SystemClock.uptimeMillis()
        // Pages added or removed away from home, or a single page, which no
        // page change has titled.
        if (hasFocus) {
            if (::search.isInitialized) search.onWindowFocused()
            refreshHomePaneTitle()
            syncWallpaperToPage()
        }
        if (!hasFocus) dialogDims.onFocusLost()
        // A launched app can restore the status bar; re-hide on return.
        if (hasFocus && (viewModel.state.value.prefs.hideStatusBar || feedHidesStatusBar)) {
            applyStatusBarVisibility(true)
        }
    }

    // Whether the workspace pager can still move in a direction (+1 = next
    // page). Horizontal edge-swipe gestures fire only when it can't.
    private fun workspaceCanScroll(direction: Int): Boolean {
        val pages = workspaceAdapter.realPageCount
        if (viewModel.state.value.prefs.infiniteScroll && pages > 1) return true
        val page = workspaceAdapter.realPage(binding.workspacePager.currentItem)
        return if (direction > 0) page < pages - 1 else page > 0
    }

    // force: the dock's content changed without anything in its signature
    // moving. Two callers need it - a badge count, and the day rolling over
    // under a calendar icon - because neither lives in the prefs or the model.
    // slide: a page turn to animate, 1 when the new page comes in from the
    // right and -1 from the left; 0 rebuilds in place.
    // A page turn slides when animations are on and the dock is on screen,
    // never under a drag (its drop lookup reads the slots' places).
    private fun dockSlides(slide: Int, prefs: LauncherPrefs): Boolean {
        val wanted = slide != 0 && Animations.enabled(prefs)
        return wanted && binding.dockBar.isShown && !drag.isActive
    }

    private fun renderDock(state: LauncherUiState, force: Boolean = false, slide: Int = 0) {
        val key = dockSignature(state)
        if (!force && renderedDock == key) return
        renderedDock = key
        val prefs = state.prefs
        dockSlide.beforeRebuild(slide, prefs.dockEnabled)
        val leaving = if (dockSlides(slide, prefs)) dockSlide.capture() else null
        val canvas = binding.dockBar.widgets
        binding.dockBar.slots.removeAllViews()
        canvas.removeAllViews()
        if (!prefs.dockEnabled) {
            widgets.onPageBound(canvas)
            applyDockChrome(prefs)
            return
        }

        // Fewer pages than the one showing: back to the main page.
        if (dockPage >= prefs.dockPages) dockPage = 0
        val dockByRank = viewModel.dockItems().associateBy { it.rank }
        val rankBase = dockPage * prefs.dockCount
        // Divide the usable width evenly, rounding down to fit the narrowest slot.
        dockSlotWidthPx = dockContentWidth(prefs) / prefs.dockCount.coerceAtLeast(1)
        drawnDockIconBox = dockIconBoxPx(prefs)
        // Every slot is as tall as an icon column with its label at full
        // length, whether it holds an icon or not, so every dock page is the
        // same height (#553). An empty page used to be only a bare icon's
        // height, with neither the label nor the dock's own padding, and a
        // swipe across it fell outside it (#547).
        val slotMinHeight = dockColumnHeightPx(prefs) + dp(DOCK_SLOT_PADDING_V_DP * 2)

        canvas.layoutParams = canvas.layoutParams.apply { height = slotMinHeight }
        repeat(prefs.dockCount) { slotIndex ->
            val rank = rankBase + slotIndex
            val slot = FrameLayout(this).apply {
                // No horizontal inset: the LinearLayout already spaces the
                // slots evenly, so padding here only narrowed the label - the
                // reason "Chrome" used to render as "Chro".
                setPadding(0, dp(DOCK_SLOT_PADDING_V_DP), 0, dp(DOCK_SLOT_PADDING_V_DP))
                minimumHeight = slotMinHeight
                // A corner badge (#250) reaches past its tile.
                clipChildren = false
                clipToPadding = false
                // An empty slot takes its own taps, so they don't fall
                // through to whatever lies behind the dock.
                isClickable = true
                // The drag layer turns "the slot under the finger" into a rank.
                setTag(R.id.tag_dock_rank, rank)
            }

            dockByRank[rank]?.let { item ->
                val itemView = viewForItem(item)
                if (itemView.parent != null) {
                    (itemView.parent as? ViewGroup)?.removeView(itemView)
                }
                // Same as the workspace rebind: never inherit the
                // drag-source hiding on a reused view - but an item whose
                // drop is still settling stays hidden until it lands.
                itemView.alpha = if (drag.isSettling(item.id)) 0f else 1f
                if (item.itemType == ItemType.WIDGET) {
                    bindDockWidget(item, itemView, slotIndex, prefs)
                } else {
                    slot.addView(
                        itemView,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            }

            binding.dockBar.slots.addView(
                slot,
                android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            )
        }
        widgets.onPageBound(canvas)
        // The slots go in at MATCH_PARENT under a wrap_content dock, so they
        // come out uniform at the tallest column's height and every icon lines
        // up whether or not its neighbour's label wrapped. The chrome goes on
        // after the slots: the height it spaces from is theirs.
        applyDockChrome(prefs)
        dockSlide.afterRebuild(leaving, slide, Animations.duration(prefs, DOCK_SLIDE_MS))
    }

    private fun bindDockWidget(item: LauncherItem, itemView: View, slotIndex: Int, prefs: LauncherPrefs) {
        val canvas = binding.dockBar.widgets
        val span = minOf(item.spanX, prefs.dockCount - slotIndex)
        val x = if (canvas.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            prefs.dockCount - slotIndex - span
        } else slotIndex
        itemView.setTag(R.id.tag_item_id, item.id)
        itemView.translationX = 0f
        itemView.translationY = 0f
        itemView.rotation = 0f
        itemView.scaleX = 1f
        itemView.scaleY = 1f
        canvas.addView(itemView, WorkspaceCanvas.WidgetParams(
            x, 0, span, 1, prefs.dockCount, 1, dp(viewModel.widgetPaddingDp(item))
        ))
        itemView.doOnLayout { widgets.reportWidgetSize(item, it) }
    }

    // How tall a dock icon column is with every label line its labels may
    // take filled: an icon dressed as viewForItem dresses a dock icon,
    // measured at the slot's width. Without dock labels, the bare icon.
    private fun dockColumnHeightPx(prefs: LauncherPrefs): Int {
        val probe = ItemIconBinding.inflate(LayoutInflater.from(this))
        val box = dockIconBoxPx(prefs)
        probe.icon.updateLayoutParams { width = box; height = box }
        probe.root.setPadding(0, dp(DOCK_ITEM_PADDING_V_DP), 0, dp(DOCK_ITEM_PADDING_V_DP))
        if (prefs.dockLabels) {
            LabelStyler.apply(
                probe.label, prefs, onWallpaper = true,
                context = com.supernova.launcher.ui.LabelContext.DOCK
            )
            // Never shown: any text gives the line its height.
            probe.label.setText(R.string.app_name)
            probe.label.minLines = probe.label.maxLines
        } else {
            probe.label.visibility = View.GONE
        }
        val width = if (dockSlotWidthPx > 0) {
            View.MeasureSpec.makeMeasureSpec(dockSlotWidthPx, View.MeasureSpec.EXACTLY)
        } else {
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        }
        probe.root.measure(width, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        return probe.root.measuredHeight
    }

    // Everything the dock draws from. renderDock tears the row down with
    // removeAllViews and rebuilds every slot, and it runs on every state
    // emission that gets past observeState's guard - so dragging an icon
    // around page 3 re-inflated the dock on every model write.
    //
    // The whole prefs object goes in rather than a list of the dock-relevant
    // fields: a pref change is rare and user-driven, so rebuilding on all of
    // them costs nothing, while missing one would leave the dock stale. The
    // window width and insets also affect how much of each slot an icon can fill.
    private fun dockSignature(state: LauncherUiState): List<Any?> {
        val items = viewModel.dockItems().joinToString(";") { item ->
            if (item.itemType == ItemType.WIDGET) return@joinToString item.toString()
            "${item.id}:${item.rank}:${item.label}:${item.hideLabel}:${item.packageName}/${item.className}" +
                // The swipes decide the icon's touch handling and its mark.
                ":${item.swipeAction}:${item.swipeActionDown}:${item.swipeToOpen}" +
                PausedIcon.mark(state, item) +
                FolderIconDrawable.customIconKey(item) +
                // A folder's icon is drawn from its members, which are not
                // dock items themselves, or from its own custom icon.
                if (item.itemType == ItemType.FOLDER) {
                    com.supernova.launcher.ui.FolderPreviewKey.of(state, item.id)
                } else {
                    ""
                }
        }
        return listOf(
            state.prefs,
            state.iconGeneration,
            dockPage,
            drag.settlingItemId,
            isLandscape,
            resources.displayMetrics.widthPixels,
            systemInsets,
            // A matched dock draws the desktop's drawn icon, which the home
            // screen's cell decides (#383): the box changes while the prefs
            // do not, and a page resize ticks this signature.
            dockIconBoxPx(state.prefs),
            items
        )
    }

    // How wide the bottom chrome is allowed to grow in landscape: the
    // display's short edge (the width this same chrome has in portrait) with
    // some slack, so it uses the extra room without spreading across it. 0 in
    // portrait, and whenever the window is already narrower than the cap.
    private fun landscapeChromeWidthPx(): Int {
        if (!isLandscape) return 0
        val metrics = resources.displayMetrics
        val available = metrics.widthPixels - systemInsets.left - systemInsets.right
        val cap = (minOf(metrics.widthPixels, metrics.heightPixels) * LANDSCAPE_CHROME_WIDTH).toInt()
        return if (cap in 1 until available) cap else 0
    }

    // A phone (not a tablet) on its side with a dock: the dock and a search
    // bar share one row, when the dock's icons fit beside a usable bar.
    private fun phoneSideBySide(prefs: LauncherPrefs): Boolean =
        isLandscape && !com.supernova.launcher.data.DeviceProfile.isWide(this) && prefs.dockEnabled

    // The dock's icon box before any slot squeezes it.
    private fun dockBoxPx(prefs: LauncherPrefs): Int =
        (dp(ICON_BASE_DP) * if (prefs.dockMatchDesktop) prefs.iconScale else prefs.dockIconScale).toInt()

    // A dock slot's width: roomy, about a portrait dock's spacing, or as
    // tight as an icon (and its label) still reads at.
    private fun dockSlotPx(prefs: LauncherPrefs, tight: Boolean): Int {
        val box = dockBoxPx(prefs)
        return if (tight) {
            maxOf(dp(DOCK_SLOT_TIGHT_DP), box + dp(DOCK_SLOT_TIGHT_EXTRA_DP))
        } else {
            maxOf(dp(DOCK_SLOT_ROOMY_DP), box + dp(DOCK_SLOT_ROOMY_EXTRA_DP))
        }
    }

    private class SharedRow(val bar: Int, val dock: Int)

    // The shared row's split: the dock as wide as its icons need at a roomy
    // spacing (tighter only to leave the bar its minimum), the bar the rest.
    // Splitting the row in half crammed a seven-icon dock and spread three
    // icons far apart. Null when even tight slots leave the bar too short:
    // the two stack instead.
    private fun sharedRowPx(prefs: LauncherPrefs): SharedRow? {
        val available = resources.displayMetrics.widthPixels - systemInsets.left - systemInsets.right -
            dp(SIDE_BY_SIDE_GAP_DP) * SIDE_BY_SIDE_GAPS
        val padding = 2 * dp(prefs.dockPaddingH)
        val count = prefs.dockCount.coerceAtLeast(1)
        val slot = ((available - dp(SHARED_BAR_MIN_DP) - padding) / count)
            .coerceAtMost(dockSlotPx(prefs, tight = false))
        if (slot < dockSlotPx(prefs, tight = true)) return null
        val dock = slot * count + padding
        return SharedRow(available - dock, dock)
    }

    // A landscape dock on a row of its own: no wider than roomy slots need
    // and no wider than the cap near its portrait width, so three icons
    // don't spread across the screen; but never so narrow its icons lose
    // their tight slots, up to the window.
    // A tablet keeps the cap itself: its dock has room, and its bar matches.
    private fun stackedDockWidthPx(prefs: LauncherPrefs, cap: Int): Int {
        if (com.supernova.launcher.data.DeviceProfile.isWide(this)) return cap
        val available = resources.displayMetrics.widthPixels - systemInsets.left - systemInsets.right
        val padding = 2 * dp(prefs.dockPaddingH)
        val roomy = prefs.dockCount * dockSlotPx(prefs, tight = false) + padding
        val tight = prefs.dockCount * dockSlotPx(prefs, tight = true) + padding
        return maxOf(minOf(cap, roomy), tight).coerceAtMost(available)
    }

    // The dock's margin at each side. A dock without a background spans the
    // width, so its slots stand on the grid's columns; a
    // background floats 10dp in from the edges unless it runs edge to edge.
    private fun dockSideMarginPx(prefs: LauncherPrefs, edgeToEdge: Boolean): Int =
        if (edgeToEdge || prefs.dockBgStyle == DockBgStyle.NONE) 0 else dp(10)

    // Use the current margins and padding even on the first frame after
    // a settings change. The laid-out dock still has the old width then.
    private fun dockContentWidth(prefs: LauncherPrefs): Int {
        val bar = SearchBarConfig.decode(prefs.searchBarConfig).desktop
        val slot = BottomChrome.barSlot(bar, prefs.dockEnabled)
        val share = slot != null && slot != BarSlot.TOP && phoneSideBySide(prefs)
        val shared = if (share) sharedRowPx(prefs) else null
        val edge = BottomChrome.edgeToEdge(prefs, slot, shared != null)
        val cap = landscapeChromeWidthPx()
        val window = resources.displayMetrics.widthPixels
        val available = window - systemInsets.left - systemInsets.right - 2 * dockSideMarginPx(prefs, edge)
        val width = when {
            shared != null -> shared.dock
            cap > 0 && !edge -> minOf(stackedDockWidthPx(prefs, cap), available)
            else -> available
        }
        return (width - 2 * dp(prefs.dockPaddingH)).coerceAtLeast(1)
    }

    // The icon box a dock item draws in. The scale rides in the box size
    // rather than in scaleX/scaleY so the row measures what it draws, and the
    // box never outgrows its slot - a seven-icon dock hands out slots narrower
    // than the 48dp base, and an oversized icon used to be clipped to them.
    override fun dockIconBoxPx(prefs: LauncherPrefs): Int {
        val box = if (prefs.dockMatchDesktop) {
            desktopDrawnIconBoxPx(prefs)
        } else {
            (dp(ICON_BASE_DP) * prefs.dockIconScale).toInt()
        }
        return IconFitRoom.dockBoxPx(box, dockSlotWidthPx)
    }

    // The desktop icon as the home screen actually draws it: a cell too small
    // for the icon size shrinks it into the cell (WorkspaceCanvas.IconFit),
    // and "Match desktop size" means the drawn size, not the size the bar
    // asks for - a matched dock kept the full size beside shrunken home icons
    // and looked a size larger (#383). The same arithmetic as the canvas, so
    // the two land on the same pixel. Before the home screen has been laid
    // out there is no cell to fit into; renderDock runs again once there is
    // (onCanvasRoomChanged).
    fun desktopDrawnIconBoxPx(prefs: LauncherPrefs): Int = IconFitRoom.desktopDrawnBoxPx(
        prefs.gridCols, prefs.gridRows, desktopIconBoxPx(prefs), dp(ICON_ITEM_PADDING_DP)
    )

    // The icon box a desktop item draws in, sized for the same reason. It has
    // no slot to stay inside: the canvas places an item by its centre, and a
    // big icon's item may be larger than its cell.
    override fun desktopIconBoxPx(prefs: LauncherPrefs): Int = (dp(ICON_BASE_DP) * prefs.iconScale).toInt()

    // How many cells a side a desktop icon takes, and how many times the
    // desktop size its icon is drawn: 2 for a large icon.
    private fun iconSpan(item: LauncherItem): Int = if (item.isLargeIcon) LARGE_ICON_SPAN else 1

    // Dock visibility, background, scrims, the desktop search bar, and the
    // workspace/indicator insets that depend on them; guarded so repeat
    // emissions don't rebuild drawables.
    // Edge-to-edge: the window draws behind the status and navigation bars so
    // the wallpaper is unbroken. Nothing is consumed here - the drawer sheet,
    // the search overlay, the feed pane and the edit-mode overlay all run their
    // own listeners downstream of this one.
    private fun setUpEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Without SHORT_EDGES the window stops at the cutout in landscape,
        // leaving a bare strip down the camera edge. The listener below already
        // unions displayCutout() in, so content still clears the notch.
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val corners = com.supernova.launcher.ui.ScreenCorners.of(insets.toWindowInsets())
            if (bars != systemInsets || corners != screenCorners) {
                systemInsets = bars
                screenCorners = corners
                applyWindowInsets()
            }
            insets
        }
    }

    // Fans the current insets out to the chrome that is always present. The
    // dock, workspace, indicator and desktop bar take theirs inside
    // applyDockChrome, which already owns every margin on those views.
    private fun applyWindowInsets() {
        binding.scrimTop.updateLayoutParams { height = dp(96) + systemInsets.top }
        binding.scrimBottom.updateLayoutParams { height = dp(96) + systemInsets.bottom }
        binding.statusBarBand.updateLayoutParams { height = systemInsets.top }
        binding.navBarBand.updateLayoutParams { height = systemInsets.bottom }
        if (::drawer.isInitialized) drawer.setSystemInsets(systemInsets, screenCorners)
        binding.dropTargetBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = systemInsets.top + dp(16)
        }
        // applyDockChrome's guard key carries systemInsets, so this re-applies.
        applyDockChrome(viewModel.state.value.prefs)
    }

    private fun applyDockChrome(prefs: LauncherPrefs) {
        val key = listOf(
            prefs.dockEnabled, prefs.dockBgStyle, prefs.dockBgOpacity, prefs.dockBgRadius, prefs.dockBgBlur,
            // Whether the phone blurs now: Reduce transparency turns it off.
            prefs.dockBgBlur > 0 && com.supernova.launcher.ui.SamsungBlur.isSupported(this),
            prefs.dockOverlay, prefs.showScrims,
            prefs.styleConfig, prefs.paletteSource, prefs.paletteSeed, prefs.themedIcons,
            prefs.searchBarConfig, prefs.searchBarWidgetId,
            prefs.dockPaddingH, prefs.dockPaddingV,
            prefs.dockBgBehindNav, prefs.dockBgPadding,
            // What a landscape dock's width is worked out from.
            prefs.dockCount, prefs.iconScale, prefs.dockIconScale, prefs.dockMatchDesktop,
            swipeArrowWanted(prefs), prefs.labelColor,
            prefs.pageIndicatorStyle != IndicatorStyle.NONE, prefs.desktopPaddingV,
            systemInsets, dockHeightPx, isLandscape,
            // The corners a behind-nav dock takes, and the icons it keeps clear of them.
            screenCorners, dockIconBoxPx(prefs)
        )
        if (appliedDockChrome == key) return
        appliedDockChrome = key

        binding.dockBar.visibility =
            if (prefs.dockEnabled && !dockAutoClosed && !dockToggledOff) View.VISIBLE else View.GONE
        syncSwipeArrow(prefs)
        binding.scrimTop.visibility = if (prefs.showScrims) View.VISIBLE else View.GONE
        binding.scrimBottom.visibility = if (prefs.showScrims) View.VISIBLE else View.GONE
        // Desktop search bar placement. DOCK_ABOVE/DOCK_BELOW only exist
        // relative to a visible dock; PERSISTENT degrades to the bare bottom
        // when the dock is off. TOP is pinned under the status bar whatever
        // the dock does. WIDGET is a later phase and renders nothing.
        val barConfig = SearchBarConfig.decode(prefs.searchBarConfig).desktop
        val slot = BottomChrome.barSlot(barConfig, prefs.dockEnabled)
        val topBar = if (slot == BarSlot.TOP) {
            BottomChrome.topBar(resources.displayMetrics.density, systemInsets.top)
        } else {
            null
        }
        // A Replace widget takes the bar's slot; the built-in bar steps aside
        // but keeps driving the slot's geometry below.
        val barWidget = if (slot == null) null else widgets.bindSearchBarWidget(prefs)
        binding.desktopSearchWidget.visibility =
            if (barWidget == null) View.GONE else View.VISIBLE
        binding.desktopSearchBar.visibility =
            if (slot == null || barWidget != null) View.GONE else View.VISIBLE
        if (slot != null) {
            binding.desktopSearchBar.apply(
                barConfig,
                com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
                    .of(com.supernova.launcher.ui.theme.SurfaceId.SEARCH_BAR)
            )
        }
        // A phone on its side shares one row between the bar (left) and the
        // dock (right): stacked, the two took a third of the short window
        // and the grid's icons shrank to half size to fit what was left.
        val shared = if (slot != null && topBar == null && phoneSideBySide(prefs)) sharedRowPx(prefs) else null
        val sideBySide = shared != null
        // Behind-nav mode drops the side and bottom margins so the background
        // slab runs flush to the window's bottom edge. Neither edge-to-edge
        // style fits a dock that has only part of a row.
        val edge = BottomChrome.edgeToEdge(prefs, slot, sideBySide)
        val dockBehindNav = edge && prefs.dockBgBehindNav
        val dockFullBleed = edge && !dockBehindNav
        // A background gets room above and below the icons, so they don't
        // touch its edges.
        val bgPadV = if (prefs.dockBgStyle == DockBgStyle.NONE) 0 else dp(DOCK_BG_PADDING_V_DP)
        val dockPadLeft = dp(prefs.dockPaddingH) + if (dockBehindNav) systemInsets.left else 0
        val dockPadRight = dp(prefs.dockPaddingH) + if (dockBehindNav) systemInsets.right else 0
        val dockRadius = if (prefs.dockBgStyle == DockBgStyle.ROUNDED) dp(prefs.dockBgRadius).toFloat() else 0f
        val padTop = dp(prefs.dockPaddingV) + bgPadV
        val cornerRoom = if (dockBehindNav && dockRadius > 0f) {
            dockCornerRoomPx(prefs, dockRadius, padTop, dockPadLeft, dockPadRight)
        } else 0
        binding.dockBar.setPadding(
            dockPadLeft,
            padTop + cornerRoom,
            dockPadRight,
            dp(prefs.dockPaddingV) + bgPadV + if (dockBehindNav) systemInsets.bottom else 0
        )
        val density = resources.displayMetrics.density
        val arrowWanted = swipeArrowWanted(prefs)
        val arrow = if (arrowWanted) {
            SwipeArrowDrawable(density, LabelStyler.parseColor(prefs.labelColor, getColor(R.color.onWallpaper)))
        } else {
            null
        }
        // Heights above the window bottom for the dock, the bar, the arrow,
        // the page indicator and the workspace's floor (BottomChrome). Before
        // the dock's first layout the old fixed bar height stands in;
        // behind-nav folds the navigation bar into the dock's own padding, so
        // the laid-out height counts it already.
        val chrome = BottomChrome.layout(
            BottomChrome.Spec(
                density = density,
                landscape = isLandscape,
                navInset = systemInsets.bottom,
                dockEnabled = prefs.dockEnabled,
                dockOverlay = prefs.dockOverlay,
                dockBehindNav = dockBehindNav,
                dockFullBleed = dockFullBleed,
                dockHeight = dockHeightPx.takeIf { it > 0 } ?: dp(72),
                dockIconInset = binding.dockBar.paddingTop + dp(DOCK_SLOT_PADDING_V_DP + DOCK_ITEM_PADDING_V_DP),
                dockBare = prefs.dockBgStyle == DockBgStyle.NONE,
                slot = slot,
                arrowWanted = arrowWanted,
                arrowHeight = arrow?.intrinsicHeight ?: 0,
                indicatorOn = prefs.pageIndicatorStyle != IndicatorStyle.NONE,
                pagePadding = pagePaddingVPx(prefs.desktopPaddingV, density, isLandscape),
                sideBySide = sideBySide
            )
        )
        val dockParams = binding.dockBar.layoutParams as ViewGroup.MarginLayoutParams
        dockParams.bottomMargin = chrome.dockBottom
        val dockSideMargin = dockSideMarginPx(prefs, edge)
        dockParams.leftMargin = if (dockBehindNav) 0 else dockSideMargin + systemInsets.left
        dockParams.rightMargin = if (dockBehindNav) 0 else dockSideMargin + systemInsets.right
        // Landscape: the slots share the bar's width by weight, so a bar that
        // spans a window twice as wide leaves the same icons stranded a
        // half-screen apart. Cap the bar near its portrait width and centre
        // it, so the dock reads as one row rather than a scattered line. The
        // edge-to-edge background styles are the exception - a slab that
        // stops short of the edges is not the thing they are asking for.
        val dockCap = landscapeChromeWidthPx()
        if (shared != null) {
            dockParams.width = shared.dock
            // The bar's 16dp, mirrored at the other edge.
            dockParams.rightMargin = dp(SIDE_BY_SIDE_GAP_DP) + systemInsets.right
            (dockParams as? androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams)
                ?.gravity = Gravity.BOTTOM or Gravity.END
        } else if (dockCap > 0 && !edge) {
            dockParams.width = stackedDockWidthPx(prefs, dockCap)
            (dockParams as? androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams)
                ?.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        } else {
            dockParams.width = ViewGroup.LayoutParams.MATCH_PARENT
            (dockParams as? androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams)
                ?.gravity = Gravity.BOTTOM
        }
        binding.dockBar.layoutParams = dockParams

        val barParams = binding.desktopSearchBar.layoutParams as ViewGroup.MarginLayoutParams
        barParams.bottomMargin = if (topBar != null) 0 else chrome.barBottom
        barParams.topMargin = topBar?.barTop ?: 0
        barParams.leftMargin = dp(16) + systemInsets.left
        barParams.rightMargin = dp(16) + systemInsets.right
        // Same landscape cap the dock takes: a search field running the full
        // width of a landscape window is a very long, very empty box.
        // Side by side it takes what the dock leaves of the row, at the start.
        val barWidth = when {
            shared != null -> shared.bar
            dockCap > 0 -> dockCap
            else -> ViewGroup.LayoutParams.MATCH_PARENT
        }
        val barEdge = if (topBar != null) Gravity.TOP else Gravity.BOTTOM
        val barGravity = when {
            shared != null -> barEdge or Gravity.START
            dockCap > 0 -> barEdge or Gravity.CENTER_HORIZONTAL
            else -> barEdge
        }
        barParams.width = barWidth
        (barParams as? androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams)
            ?.gravity = barGravity
        binding.desktopSearchBar.layoutParams = barParams
        binding.desktopSearchWidget.layoutParams =
            (binding.desktopSearchWidget.layoutParams as ViewGroup.MarginLayoutParams).apply {
                bottomMargin = barParams.bottomMargin
                topMargin = barParams.topMargin
                leftMargin = barParams.leftMargin
                rightMargin = barParams.rightMargin
                width = barWidth
                (this as? androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams)
                    ?.gravity = barGravity
            }

        if (arrow != null) {
            binding.dockSwipeIndicator.setImageDrawable(arrow)
            binding.dockSwipeIndicator.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = chrome.arrowBottom
            }
        }
        val pagerParams = binding.workspacePager.layoutParams as ViewGroup.MarginLayoutParams
        pagerParams.bottomMargin = chrome.pagerBottom
        pagerParams.topMargin = topBar?.pagerTop ?: systemInsets.top
        pagerParams.leftMargin = systemInsets.left
        pagerParams.rightMargin = systemInsets.right
        binding.workspacePager.layoutParams = pagerParams
        val indicatorParams = binding.pageIndicator.layoutParams as ViewGroup.MarginLayoutParams
        indicatorParams.bottomMargin = chrome.indicatorBottom
        indicatorParams.leftMargin = systemInsets.left
        indicatorParams.rightMargin = systemInsets.right
        binding.pageIndicator.layoutParams = indicatorParams

        // The Home surface: a color over the wallpaper, under everything on the
        // home screen. Transparent until one is picked, so the wallpaper shows.
        binding.root.setBackgroundColor(
            com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.HOME).surface
        )
        val resolvedDock = com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
            .of(com.supernova.launcher.ui.theme.SurfaceId.DOCK)
        val dockRadii = screenCorners.dockRadii(dockRadius, dockBehindNav)
        // Off before the background goes back: taking it off takes the
        // background with it.
        val blurPx = dockBlurPx(prefs)
        if (blurPx == 0) dockBlur.stop()
        binding.dockBar.background = when (prefs.dockBgStyle) {
            DockBgStyle.NONE -> null
            DockBgStyle.ROUNDED, DockBgStyle.SQUARE ->
                com.supernova.launcher.ui.theme.SurfaceShapes.background(resolvedDock.surface, dockRadii, dockRadius)
        }
        // On, it takes the background's place, in its colour and corners.
        if (blurPx > 0) dockBlur.set(blurPx, resolvedDock.surface, dockRadii)
        // A moving page is held inside the background, corners and all.
        binding.dockBar.corners = if (prefs.dockBgStyle == DockBgStyle.NONE) FloatArray(dockRadii.size) else dockRadii
    }

    // The dock's blur radius in px: none without a background, behind an
    // opaque one, or on a phone without One UI's blur.
    private fun dockBlurPx(prefs: LauncherPrefs): Int {
        val opaque = com.supernova.launcher.ui.settings.SurfaceOpacity.isOpaque(
            prefs, com.supernova.launcher.ui.theme.SurfaceId.DOCK
        )
        val none = prefs.dockBgStyle == DockBgStyle.NONE || prefs.dockBgBlur <= 0 || opaque ||
            !com.supernova.launcher.ui.SamsungBlur.isSupported(this)
        if (none) return 0
        val share = prefs.dockBgBlur.coerceAtMost(com.supernova.launcher.data.Pref.BG_BLUR_MAX) /
            com.supernova.launcher.data.Pref.BG_BLUR_MAX.toFloat()
        return (com.supernova.launcher.ui.WindowBlur.MAX_RADIUS_DP * resources.displayMetrics.density * share)
            .roundToInt()
    }

    // Keep each end icon as far from the dock's top arc as it is from
    // the nearer of the dock's straight top and side edges. Icon shapes
    // vary (the system's, a custom one, a per-app one), so each icon is taken
    // as a square rounded at DOCK_ICON_CORNER of its size, which squircles and
    // circles both fit inside.
    private fun dockCornerRoomPx(prefs: LauncherPrefs, radius: Float, padTop: Int, padLeft: Int, padRight: Int): Int {
        val width = binding.root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val slot = (width - padLeft - padRight) / prefs.dockCount.coerceAtLeast(1).toFloat()
        val box = dockIconBoxPx(prefs).toFloat()
        val iconCorner = box * DOCK_ICON_CORNER
        val iconTop = (padTop + dp(DOCK_SLOT_PADDING_V_DP + DOCK_ITEM_PADDING_V_DP)).toFloat()
        fun side(pad: Int): Float {
            val iconSide = pad + (slot - box) / 2f
            return com.supernova.launcher.ui.ScreenCorners.extraTop(
                radius, iconSide + iconCorner, iconCorner, iconTop,
                gap = minOf(iconTop, iconSide).coerceAtLeast(0f)
            )
        }
        val extra = maxOf(side(padLeft), side(padRight))
        return kotlin.math.ceil(extra).toInt()
    }

    private fun openDrawer(forSearch: Boolean = false) {
        animateWallpaperZoom(1f)
        drawer.open(forSearch)
    }

    // Ramp the wallpaper zoom toward target (0 = normal, 1 = zoomed out).
    // Zooming in requires the pref; restoring to 0 is always allowed so a
    // mid-open pref flip can't strand a zoomed wallpaper.
    override fun animateWallpaperZoom(target: Float) {
        if (wallpaperZoomBroken) return
        val method = com.supernova.launcher.ui.WallpaperZoom.method ?: return
        val prefs = viewModel.state.value.prefs
        if (target > 0f && (!prefs.wallpaperZoom || !Animations.enabled(prefs))) return
        val token = binding.root.windowToken ?: return
        if (target == wallpaperZoomTarget) return
        wallpaperZoomTarget = target
        wallpaperZoomAnimator?.cancel()
        // Sent from a background thread (WallpaperOffsets): each is a binder
        // call, per frame of the ramp. A service that throws stops the zoom.
        val onFail: () -> Unit = {
            wallpaperZoomBroken = true
            wallpaperZoomAnimator?.cancel()
        }
        if (!Animations.enabled(prefs)) {
            // Restore-to-0 still applies (a mid-open pref flip can't strand a
            // zoomed wallpaper), just without the ramp.
            wallpaperZoomValue = target
            com.supernova.launcher.ui.WallpaperOffsets.zoom(this, token, method, target, onFail)
            return
        }
        wallpaperZoomAnimator = android.animation.ValueAnimator.ofFloat(wallpaperZoomValue, target).apply {
            duration = Animations.duration(prefs, WALLPAPER_ZOOM_MS)
            addUpdateListener { animator ->
                wallpaperZoomValue = animator.animatedValue as Float
                com.supernova.launcher.ui.WallpaperOffsets.zoom(
                    this@LauncherActivity, token, method, wallpaperZoomValue, onFail
                )
            }
            start()
        }
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expandNotificationShade() {
        val statusBarService = getSystemService("statusbar") ?: return
        val statusBarManagerClass = runCatching {
            Class.forName("android.app.StatusBarManager")
        }.getOrElse { error ->
            Log.w("Super Launcher", "Unable to resolve StatusBarManager", error)
            return
        }

        val candidateMethods = listOf("expandNotificationsPanel", "expand")
        var lastError: Throwable? = null

        for (methodName in candidateMethods) {
            val method = runCatching {
                statusBarManagerClass.getMethod(methodName)
            }.getOrNull() ?: runCatching {
                statusBarManagerClass.getDeclaredMethod(methodName).apply { isAccessible = true }
            }.getOrNull()

            if (method != null) {
                val result = runCatching { method.invoke(statusBarService) }
                if (result.isSuccess) {
                    return
                }
                lastError = result.exceptionOrNull()
            }
        }

        Log.w("Super Launcher", "Unable to expand notification shade from launcher", lastError)
    }

    private fun hideDrawer(instant: Boolean = false) {
        drawer.hide(instant)
    }

    // Everything the home screen can have standing over its default page:
    // menus, popups, edit mode, the page previews, a widget resize frame, the
    // feed, the drawer, search and move mode - then the page itself. Two
    // callers: the home press, and the screen turning off (which keeps the
    // page, as does a press made in another app).
    //
    // Returns whether any of it was actually open, which the home press needs
    // to tell a press with a job to do from a second press with none.
    // keepDrawer spares the drawer alone (the drawerAutoClose pref), keepPage
    // the page (a press that only closed the private space's unlock prompt),
    // and animate = false makes the whole reset instant, for a screen nobody
    // is looking at. animateFolder is the folder card's own say: an open one
    // takes the launcher's focus, so a home press over it doesn't count as
    // made on the home screen, though that is on show.
    private fun resetToHome(
        animate: Boolean,
        keepDrawer: Boolean,
        keepPage: Boolean = false,
        animateFolder: Boolean = animate
    ): Boolean {
        var closed = false
        homeMenuDialog?.let {
            it.dismiss()
            closed = true
        }
        homeMenuDialog = null
        drag.activeItemPopup?.let {
            it.dismiss()
            closed = true
        }
        drag.activeItemPopup = null
        activeFolderPopup?.let {
            if (animateFolder) it.dismiss() else it.dismissForAction(animate = false)
            closed = true
        }
        activeFolderPopup = null
        if (::editMode.isInitialized && editMode.isOpen) {
            editMode.exit(animate)
            closed = true
        }
        if (desktopPreviews.isShowing) {
            desktopPreviews.dismiss(instant = !animate)
            closed = true
        }
        if (widgets.dismissResizeFrame()) closed = true
        reopenDockIfAutoClosed()
        if (::feed.isInitialized && feed.isOpen) {
            feed.close()
            closed = true
        }
        // A drawer already sliding shut isn't closed by this press: its Home
        // action (open the drawer, by default) runs and turns it round.
        if (::drawer.isInitialized && drawer.isExpanded && !drawer.isClosing) {
            closed = true
            if (!keepDrawer) hideDrawer(instant = !animate)
        }
        if (::search.isInitialized && search.isOpen) {
            search.hide()
            closed = true
        }
        if (!keepPage) binding.workspacePager.setCurrentItem(defaultPagePosition(), animate)
        return closed
    }

    // Where the model's default page sits in the pager (centred when looping).
    private fun defaultPagePosition(): Int {
        val model = viewModel.state.value.model
        return workspaceAdapter.centerPosition(model.defaultPage.coerceIn(0, model.pageCount - 1))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Another app's "Super Launcher action" (#591) is not a home press. One that
        // isn't an action offered to other apps only brings the launcher up.
        if (intent.action == com.supernova.launcher.ui.ExternalActions.ACTION_RUN) {
            pendingExternalAction = com.supernova.launcher.ui.ExternalActions.read(intent)
            runExternalAction()
        } else {
            onHomeIntent(intent)
            if (startedSinceResume) appReturn?.readGesture(intent)
        }
    }

    private fun onHomeIntent(intent: Intent) {
        // Home puts an icon being moved (Move item) down where it was.
        moveMode.cancel()
        // Settings' Add card chose a widget: the feed opens and the picker
        // comes up over it (only the launcher can bind one).
        if (intent.getBooleanExtra(EXTRA_ADD_FEED_WIDGET, false)) {
            intent.removeExtra(EXTRA_ADD_FEED_WIDGET)
            com.supernova.launcher.ui.OpenDialogs.dismissAll(this)
            if (viewModel.state.value.prefs.feedEnabled) feed.open()
            cards.addWidget()
            return
        }
        // Home press re-delivers MAIN/HOME to the singleTask instance: drawer
        // and menus close. cameFromBackground separates the two presses that
        // land here: one made on the home screen itself, and one made in another
        // app to get back to it. Only the first is a home press "on" the
        // launcher, and only it goes to the default page; from an app home
        // comes back on the page the user left (#317), unless Return to
        // default page is on.
        val cameFromBackground = startedSinceResume
        val onHome = pressedOnHome(intent)
        // Home always dismisses the drawer. Remember position controls its
        // next opening, and auto-close only affects returning via Back.
        // Read before the reset moves the pager off it.
        // The dock counts too: a press on home with the dock on a side page
        // brings it back to its main page rather than running the action.
        val wasOnDefaultPage = binding.workspacePager.currentItem == defaultPagePosition() && dockPage == 0
        // Whether this press had a job of its own. Anything dismissed by the
        // reset is what the press was for, so the home-button action stays out
        // of it.
        // A sheet or dialog left open is one too: the Edit sheet stayed up
        // and the drawer opened behind it (#91). `or`, so both run.
        // A private space card still waiting on its unlock is called off too,
        // and a swipe home over its unlock prompt is that prompt's close:
        // the home screen stays on its page under it (#135), even when the
        // prompt finished as the swipe began and the launcher is already
        // back in front.
        val promptClosed = privateSpaceCard.cancelPending()
        // With animations off (the launcher's or the system's) home lands
        // at once instead of scrolling past every page in between (#123).
        // From another app the launcher wasn't showing: whatever it closes
        // closes at once (#292), and the page stays put, or with Return to
        // default page on lands on the default page at once, as Launcher3's
        // does: scrolled, a slow return showed the pages in between (#292).
        val keepPage = keepPageForHomePress(onHome, promptClosed)
        val scroll = Animations.scrollPages(viewModel.state.value.prefs) && !cameFromBackground &&
            !movesPageUnseen(onHome, keepPage)
        // A folder card the same swipe closed on its first touch (#110), read
        // after the reset, whose own closes don't count twice.
        val closed = com.supernova.launcher.ui.OpenDialogs.dismissAll(this) or
            resetToHome(scroll, keepDrawer = false, keepPage = keepPage, animateFolder = !cameFromBackground) or
            cardSwipeClose.takeFor(SystemClock.uptimeMillis()) or promptClosed
        // A press on the home screen itself also slides the dock back to its
        // main page. One made in another app leaves it, unless onStop already
        // put it there (Remember position off).
        if (onHome && !promptClosed) showMainDockPage(animate = scroll)
        // The double-home action: pressing home when there was nothing to
        // close and nowhere to scroll runs the configured action instead of
        // no-opping. homeButtonAction supersedes the legacy homeSearch flag
        // ("" derives from it), and dispatch reuses the gesture action path.
        // Three things have to hold for the press to count as that second
        // press: the launcher was already what the user was looking at (a
        // press made in another app is how you GET home, not a press on it),
        // it was already showing the main page, and nothing above needed
        // closing - a drag in flight included.
        val prefs = viewModel.state.value.prefs
        val reachedHome = wasOnDefaultPage || !prefs.homeButtonOnMainPage
        if (onHome && reachedHome && !closed && !drag.isActive) {
            actions.run(HomeButtonAction.effective(prefs.homeButtonAction, prefs.homeSearch))
        }
    }

    // A home press made on the home screen: the launcher was in front, with
    // its window focused for a moment, and no bring to front: a swipe home from the
    // system's recents screen sends more home intents after the launcher has
    // resumed but before it has focus, which went to the default page and ran
    // the home-button action (#317).
    private fun pressedOnHome(intent: Intent): Boolean =
        !startedSinceResume && hasWindowFocus() &&
            SystemClock.uptimeMillis() - focusGainedAt > HOME_FOCUS_SETTLE_MS &&
            intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT == 0

    // Whether a home press leaves the page where it is: one that only closed
    // the private space's unlock prompt does, and so does one made in another
    // app unless Return to default page is on (#317).
    private fun keepPageForHomePress(onHome: Boolean, promptClosed: Boolean): Boolean =
        promptClosed || (!onHome && !viewModel.state.value.prefs.homeReturnToDefaultPage)

    // A page change the user didn't ask for on the home screen itself (Return
    // to default page), made at once rather than scrolled.
    private fun movesPageUnseen(onHome: Boolean, keepPage: Boolean): Boolean = !onHome && !keepPage

    private fun launchApp(app: LaunchableApp, anchor: View? = null) {
        launchWithAnimation(anchor) { bounds, options ->
            runLogged("launch app") {
                viewModel.appCatalog().launchFollowing(app, bounds, options)
            }.onSuccess {
                val prefs = viewModel.state.value.prefs
                appReturn = if (bounds != null && prefs.launchAnimation == LaunchAnimation.ADAPTIVE_ICON &&
                    Animations.enabled(prefs)
                ) {
                    AppReturn.fromHome(app, anchor)
                } else null
                viewModel.noteLaunch(app)
                maybeAutoCloseDock()
                maybeAutoCloseDrawer()
            }.onFailure {
                Toast.makeText(this, getString(R.string.unable_to_launch, app.label), Toast.LENGTH_SHORT).show()
            }.isSuccess
        }
    }

    // drawerAutoClose: the drawer slides away behind the opening app or
    // shortcut; off keeps it open, so returning to the launcher (back/recents)
    // lands back in the drawer - and the screen turning off while that app is
    // in front leaves it alone too. A launch with no drawer open (home, dock,
    // gestures, the feed) leaves this nothing to do.
    private fun maybeAutoCloseDrawer() {
        if (!::drawer.isInitialized || !drawer.isExpanded) return
        if (viewModel.state.value.prefs.drawerAutoClose) {
            hideDrawer()
        } else {
            drawerKeptBehindLaunch = true
        }
    }

    // Overlay-only auto-close: the dock hides after a launch and reappears
    // when home is re-entered (onNewIntent/onResume).
    private fun maybeAutoCloseDock() {
        val prefs = viewModel.state.value.prefs
        if (!prefs.dockEnabled || !prefs.dockOverlay || !prefs.dockAutoClose) return
        dockAutoClosed = true
        binding.dockBar.visibility = View.GONE
        syncSwipeArrow(prefs)
    }

    private fun reopenDockIfAutoClosed() {
        if (!dockAutoClosed) return
        dockAutoClosed = false
        if (viewModel.state.value.prefs.dockEnabled && !dockToggledOff) {
            binding.dockBar.visibility = View.VISIBLE
        }
        syncSwipeArrow(viewModel.state.value.prefs)
    }

    // TOGGLE_DOCK action: transient visibility flip, mirroring the overlay
    // auto-close behavior (reserved margins stay, so no workspace relayout).
    private fun toggleDock() {
        if (!viewModel.state.value.prefs.dockEnabled) return
        dockToggledOff = !dockToggledOff
        binding.dockBar.visibility =
            if (dockToggledOff || dockAutoClosed) View.GONE else View.VISIBLE
        syncSwipeArrow(viewModel.state.value.prefs)
    }

    // The swipe indicator belongs to a swipe up that opens the drawer, and
    // points at the dock: it is only wanted with both.
    private fun swipeArrowWanted(prefs: LauncherPrefs): Boolean =
        prefs.drawerSwipeIndicator && prefs.dockEnabled &&
            GestureDefaults.swipeUpOpensDrawer(prefs.gestureBindings)

    // It hides and comes back with the dock (auto-close, the dock toggle),
    // keeping its strip as the dock keeps its margins.
    private fun syncSwipeArrow(prefs: LauncherPrefs) {
        binding.dockSwipeIndicator.visibility =
            if (swipeArrowWanted(prefs) && binding.dockBar.visibility == View.VISIBLE) View.VISIBLE else View.GONE
    }

    // The app-open transition. Single choke point: every app, shortcut and
    // intent launch routes through here, so the launchAnimation pref and the
    // disable-animations switch apply everywhere. [launch] starts the app
    // with the icon's screen bounds and the transition's options, and says
    // whether it did. Circle fills first. Adaptive icon moves with the launch.
    private fun launchWithAnimation(item: View?, launch: (Rect?, android.os.Bundle?) -> Boolean) {
        launchPrelude.finishReturn()
        // A tap while another launch's prelude plays.
        if (launchPrelude.isBusy) return
        appReturn = null
        // A layout unlocked with Relock automatically on locks again as an
        // app opens (#539).
        com.supernova.launcher.ui.DesktopLock.relockIfPending(viewModel)
        val prefs = viewModel.state.value.prefs
        // With animations off: no transition at all.
        val none = if (Animations.enabled(prefs)) null else
            android.app.ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle()
        // From the icon, as Launcher3's opens, rather than the whole item: a
        // desktop icon spans its cell, label and all.
        val anchor = item?.findViewById<View>(R.id.icon) ?: item?.findViewById<View>(R.id.appIcon) ?: item
        if (anchor == null || anchor.width == 0 || anchor.height == 0) {
            launch(null, none)
            return
        }
        val bounds = anchor.screenRect()
        if (none != null) {
            launch(bounds, none)
            return
        }
        val style = prefs.launchAnimation
        val snapshot = if (style == LaunchAnimation.CIRCLE || style == LaunchAnimation.ADAPTIVE_ICON) {
            runLogged("draw launch icon") { anchor.drawToBitmap() }.getOrNull()
        } else {
            null
        }
        if (snapshot == null) {
            launch(bounds, runLogged("build launch options") { launchOptions(style, anchor) }.getOrNull())
            return
        }
        val root = IntArray(2).also { binding.root.getLocationOnScreen(it) }
        val rect = android.graphics.RectF(bounds).apply { offset(-root[0].toFloat(), -root[1].toFloat()) }
        if (style == LaunchAnimation.CIRCLE) {
            val color = viewModel.appCatalog().dominantColorOf(snapshot) ?: android.graphics.Color.WHITE
            launchPrelude.circle(rect.centerX(), rect.centerY(), color, Animations.duration(prefs, CIRCLE_FILL_MS)) {
                if (!launch(bounds, launchOptions(style, anchor))) launchPrelude.clear()
            }
        } else {
            // A search result's press ripple would stay behind as a gray
            // tile where the lifted icon was.
            item?.let {
                it.isPressed = false
                it.jumpDrawablesToCurrentState()
            }
            // Ask immediately, from the pressed icon. The system gets the same
            // origin even when the next animation frame arrives late.
            val scaleUp = runLogged("build launch options") {
                android.app.ActivityOptions.makeScaleUpAnimation(
                    binding.root, rect.left.toInt(), rect.top.toInt(), bounds.width(), bounds.height()
                ).toBundle()
            }.getOrNull()
            if (launch(bounds, scaleUp)) {
                val cellHeight = (item ?: anchor).height.toFloat()
                launchPrelude.liftIcon(anchor, rect, snapshot, cellHeight, Animations.factor(prefs))
            }
        }
    }

    // Each style's options. Circle's is the fade the
    // app opens with once its circle has filled the screen; Adaptive icon
    // falls back to the plain scale-up when its icon can't be pictured.
    private fun launchOptions(style: LaunchAnimation, anchor: View): android.os.Bundle = when (style) {
        LaunchAnimation.SYSTEM, LaunchAnimation.REVEAL -> android.app.ActivityOptions
            .makeClipRevealAnimation(anchor, 0, 0, anchor.width, anchor.height)
        LaunchAnimation.ADAPTIVE_ICON, LaunchAnimation.ZOOM -> android.app.ActivityOptions
            .makeScaleUpAnimation(anchor, 0, 0, anchor.width, anchor.height)
        LaunchAnimation.CIRCLE -> android.app.ActivityOptions
            .makeCustomAnimation(this, R.anim.launch_fade_enter, R.anim.launch_fade_exit)
        LaunchAnimation.SLIDE_UP -> android.app.ActivityOptions
            .makeCustomAnimation(this, R.anim.launch_slide_up_enter, R.anim.launch_slide_up_exit)
        LaunchAnimation.BLINK -> android.app.ActivityOptions
            .makeCustomAnimation(this, R.anim.launch_blink_enter, R.anim.launch_blink_exit)
        LaunchAnimation.SLIDE_LEFT -> android.app.ActivityOptions
            .makeCustomAnimation(this, R.anim.launch_slide_left_enter, R.anim.launch_slide_left_exit)
    }.toBundle()

    private fun launchItem(item: LauncherItem, anchor: View? = null) {
        when (item.itemType) {
            ItemType.FOLDER -> showFolderPopup(anchor ?: binding.root, item)
            ItemType.WIDGET -> Unit
            ItemType.APP -> item.toLaunchableApp()?.let { launchApp(it, anchor) }
            ItemType.SHORTCUT -> {
                val uri = item.intentUri
                when {
                    uri != null -> {
                        val action = com.supernova.launcher.gesture.ActionShortcut.decode(uri)
                        if (action != null) actions.run(action, anchor) else launchIntentUri(uri, anchor)
                    }
                    item.packageName != null && item.shortcutId != null ->
                        launchShortcut(item.packageName, item.shortcutId, item.userSerial, anchor)
                    else -> item.toLaunchableApp()?.let { launchApp(it, anchor) }
                }
            }
        }
    }

    // Long-press on a recent search. Pinning keeps the query as a home icon
    // that re-runs it - "make shortcuts from my recent searches".
    // The search-bar long press: swap the bar for a search widget, or jump
    // to the bar's own settings.
    private fun showSearchBarMenu(anchor: View) {
        val menu = newItemPopup()
        drag.activeItemPopup = menu
        menu.addRow(getString(R.string.search_bar_replace), R.drawable.ic_menu_resize) {
            widgets.showSearchWidgetPicker()
        }
        if (viewModel.state.value.prefs.searchBarWidgetId != 0) {
            menu.addRow(getString(R.string.search_bar_restore), R.drawable.ic_menu_remove) {
                widgets.restoreBuiltInSearchBar()
            }
        }
        menu.addRow(getString(R.string.search_bar_settings), R.drawable.ic_menu_settings) {
            startActivity(
                Intent(this, SettingsActivity::class.java)
                    .putExtra(SettingsActivity.EXTRA_OPEN_SEARCH_BAR, true)
            )
        }
        menu.show(anchor, menuTouchX)
        menu.makeModal()
    }

    // The drawer search bar held (#217): Paste while the clipboard has text
    // and the field takes typing, and the bar's own settings page.
    private fun showDrawerSearchBarMenu(anchor: View) {
        val clipboard = getSystemService(android.content.ClipboardManager::class.java)
        // Only the clip's type is checked here: reading it shows the system's
        // "pasted" notice, so the text is read on the row's tap.
        val canPaste = drawer.searchTypable && clipboard?.hasPrimaryClip() == true &&
            clipboard.primaryClipDescription?.let {
                it.hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                    it.hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_HTML)
            } == true
        drawer.hideKeyboardIfShowing()
        val menu = newItemPopup()
        drag.activeItemPopup = menu
        if (canPaste) {
            menu.addRow(getString(android.R.string.paste), R.drawable.ic_menu_paste) {
                val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(this)
                if (!text.isNullOrBlank()) drawer.pasteIntoSearch(text)
            }
        }
        menu.addRow(getString(R.string.search_bar_settings), R.drawable.ic_menu_settings) {
            startActivity(
                Intent(this, SettingsActivity::class.java)
                    .putExtra(SettingsActivity.EXTRA_SECTION_TITLE_RES, R.string.drawer_search_bar)
            )
        }
        menu.show(anchor, menuTouchX)
        menu.makeModal()
    }

    private fun launchShortcut(
        packageName: String,
        shortcutId: String,
        userSerial: Long,
        anchor: View? = null
    ) {
        // A paused work app's shortcut can't start (an app itself gets the
        // system's own prompt): offer to turn work apps back on instead.
        if (userSerial in viewModel.state.value.pausedWorkProfiles) {
            offerTurnOnWorkApps()
            return
        }
        val launcherApps = getSystemService(LauncherApps::class.java) ?: return
        val user = viewModel.appCatalog().userForSerial(userSerial) ?: Process.myUserHandle()
        launchWithAnimation(anchor) { bounds, options ->
            runLogged("launch shortcut") {
                launcherApps.startShortcut(packageName, shortcutId, bounds, options, user)
            }.onSuccess {
                maybeAutoCloseDock()
                maybeAutoCloseDrawer()
            }.onFailure {
                // A pin-only shortcut (an app's "add to home screen") doesn't
                // outlive the install that pinned it: a reinstall and restore
                // brings the icon back but not the shortcut, and only its app
                // can make it again.
                if (shortcutInfo(packageName, shortcutId, userSerial) == null) {
                    val app = installedApp(packageName, userSerial)?.label ?: packageName
                    Toast.makeText(this, getString(R.string.shortcut_gone, app), Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, R.string.shortcut_failed, Toast.LENGTH_SHORT).show()
                }
            }.isSuccess
        }
    }

    private fun offerTurnOnWorkApps() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.work_apps_paused_title)
            .setPositiveButton(R.string.work_apps_turn_on) { _, _ -> viewModel.setWorkPaused(false) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // Fires an arbitrary intent stored on an item (an activity chosen from the
    // picker, or a legacy created shortcut). Reuses the app-launch reveal.
    private fun launchIntentUri(uri: String, anchor: View?) {
        val intent = runLogged("read intent item") { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull()
        if (intent == null) {
            Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show()
            return
        }
        launchIntent(intent, anchor)
    }

    private fun launchIntent(intent: Intent, anchor: View?) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Direct dial shortcuts and calls from search share the same
        // permission request and dialer fallback.
        if (intent.action == Intent.ACTION_CALL &&
            checkSelfPermission(android.Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingCall = intent
            requestCallPermission.launch(android.Manifest.permission.CALL_PHONE)
            return
        }
        launchWithAnimation(anchor) { bounds, options ->
            intent.sourceBounds = bounds
            runLogged("launch intent item") { startActivity(intent, options) }
                .onSuccess { maybeAutoCloseDock() }
                .onFailure { Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show() }
                .isSuccess
        }
    }

    // The resolved POPUP surface styles every SupernovaPopupMenu.
    private fun popupSurface(): com.supernova.launcher.ui.theme.ResolvedSurface =
        com.supernova.launcher.ui.theme.Styles.resolve(this, viewModel.state.value.prefs)
            .of(com.supernova.launcher.ui.theme.SurfaceId.POPUP)

    // forItem: an app's, folder's or widget's own menu, whose actions can be
    // a row of icons (popupActionIcons); the smaller menus keep their labels.
    private fun newItemPopup(forItem: Boolean = false): SupernovaPopupMenu {
        val menu = SupernovaPopupMenu(
            this, popupSurface(), Animations.factor(viewModel.state.value.prefs),
            cardBackground = viewModel.state.value.prefs.popupCardBg,
            style = viewModel.state.value.prefs.popupStyle,
            groupShortcuts = viewModel.state.value.prefs.popupGroupShortcuts
        )
        menu.actionIcons = forItem && viewModel.state.value.prefs.popupActionIcons
        // Same dismiss contract PopupMenu had; the armed-drag interplay
        // (activeItemPopup dismissal in routeItemGesture) relies on it.
        menu.setOnDismissListener { if (drag.activeItemPopup === menu) drag.activeItemPopup = null }
        return menu
    }

    // Up to two notification lines on top of the popup, gated by the pref and
    // by notification access (previews are empty without the listener). A
    // swiped line's place goes to the app's next notification, read fresh so
    // one cleared or posted meanwhile is skipped or shown.
    private fun addNotificationRows(menu: SupernovaPopupMenu, packageName: String?, userSerial: Long) {
        packageName ?: return
        if (!viewModel.state.value.prefs.popupNotifications) return
        val user = viewModel.appCatalog().userForSerial(userSerial) ?: Process.myUserHandle()
        val shown = HashSet<String>()
        fun lineOf(preview: NotificationPreview): SupernovaPopupMenu.NotificationLine {
            shown += preview.key
            // A swipe clears it, unless the app made it one the shade won't.
            val clear: (() -> Unit)? = preview.clearKey?.let { key -> { SupernovaNotificationListener.clear(key) } }
            return SupernovaPopupMenu.NotificationLine(preview.title, preview.text, clear) {
                // The app's own tap intent; a stale one just no-ops.
                runLogged("open notification") { preview.contentIntent?.let(PendingStarts::send) }
            }
        }
        SupernovaNotificationListener.previewsFor(packageName, user.hashCode())
            .take(SupernovaNotificationListener.PREVIEWS_SHOWN)
            .map(::lineOf)
            .forEach { menu.addNotification(it.title, it.text, it.onSwipeAway, it.onClick) }
        menu.nextNotification = {
            SupernovaNotificationListener.previewsFor(packageName, user.hashCode())
                .firstOrNull { it.key !in shown }
                ?.let(::lineOf)
        }
    }

    // Opt-in: the Edit sheet's tick list of drawer tabs and folders, one tap
    // from the drawer menu (#533). A private space app has none, and with no
    // groups yet there is nothing to tick.
    private fun addDrawerGroupsRow(menu: SupernovaPopupMenu, extras: Set<PopupExtraRow>, app: LaunchableApp) {
        if (PopupExtraRow.DRAWER_GROUPS !in extras || app.privateSpace || viewModel.drawerGroups().isEmpty()) return
        menu.addRow(getString(R.string.drawer_groups), R.drawable.ic_menu_drawer_groups) {
            com.supernova.launcher.ui.DrawerGroupsPick.pickNow(this, viewModel, app)
        }
    }

    // The configurable extra rows (popupItemsHome/popupItemsDrawer). HIDE is
    // added by the drawer menu itself so it keeps its historical position.
    private fun addExtraRows(menu: SupernovaPopupMenu, extras: Set<PopupExtraRow>, app: LaunchableApp) {
        // Opens the app's page in the store that installed it, or a
        // market:// page any store can take, so the row names no store.
        if (PopupExtraRow.PLAY_STORE in extras) {
            menu.addRow(getString(R.string.popup_row_store), R.drawable.ic_menu_store) {
                openPlayStore(app.packageName)
            }
        }
        if (PopupExtraRow.CLOSE_APP in extras) {
            menu.addRow(getString(R.string.popup_row_close_app), R.drawable.ic_menu_close_app) {
                closeApp(app.packageName, app.label)
            }
        }
        if (PopupExtraRow.RELAUNCH in extras) {
            menu.addRow(getString(R.string.popup_row_relaunch), R.drawable.ic_menu_relaunch) {
                relaunchApp(app)
            }
        }
        if (PopupExtraRow.SAVE_APK in extras) {
            menu.addRow(getString(R.string.popup_row_save_apk), R.drawable.ic_menu_save) {
                saveApk(app.packageName)
            }
        }
    }

    private fun addMenuShortcuts(
        menu: SupernovaPopupMenu,
        packageName: String,
        userSerial: Long,
        add: (ShortcutInfo) -> Unit
    ) {
        val mode = viewModel.state.value.prefs.popupShortcutMode
        if (mode == PopupShortcutMode.HIDE) return
        val shortcuts = PopupShortcuts.select(
            viewModel.appCatalog().appShortcuts(packageName, userSerial),
            manifest = { it.isDeclaredInManifest },
            rank = { it.rank },
            id = { it.id }
        )
        menu.addShortcuts(mode, shortcuts, add)
    }

    // A shortcut's icon in a menu: one published without any shows its
    // app's, the picture a drag of it lifts. `appEdit`: a placed icon's own.
    private fun menuShortcutIcon(
        shortcut: ShortcutInfo,
        appEdit: com.supernova.launcher.data.AppOverride? = null
    ): android.graphics.drawable.Drawable? {
        val serial = getSystemService(android.os.UserManager::class.java)
            ?.getSerialNumberForUser(shortcut.userHandle) ?: 0L
        return viewModel.appCatalog().shortcutIcon(shortcut, appEdit)
            ?: installedApp(shortcut.`package`, serial)?.let { viewModel.appCatalog().iconFor(it, appEdit) }
    }

    // What a new item's menu closes as it sends the item home, and what its
    // drag leaves for the home screen: the drawer, the search window, and the
    // feed that search was opened over - the item lands on a home page.
    private fun placeTapped(page: Int, add: (LauncherViewModel.FreeSpot) -> Unit) =
        com.supernova.launcher.ui.TappedPlacement.place(viewModel, page, add = add)

    override fun closeItemSources() {
        // A folder card is a window of its own: a shortcut dragged out of a
        // member's menu left it standing over the home screen. Not the card
        // a drag is carried by, which closes with the drop.
        activeFolderPopup?.takeUnless { drag.ownsGestureIn(it) }?.dismissForAction()
        hideDrawer()
        if (::search.isInitialized && search.isOpen) search.hide()
        if (::feed.isInitialized && feed.isOpen) feed.close()
    }

    // The installed app a package and user resolve to (a shortcut's owner).
    override fun installedApp(packageName: String, userSerial: Long): LaunchableApp? =
        viewModel.state.value.apps.firstOrNull { it.packageName == packageName && it.userSerial == userSerial }

    // A drawer shortcut's home item, worked out as it is placed: filed under
    // the activity the shortcut belongs to (else its app), with the
    // shortcut's own icon kept inline as a pin request's is
    // (handleCreateShortcutResult) - without it the item drew its app's icon
    // - and pinned to this launcher (pinShortcut).
    private fun shortcutItem(shortcut: DragPayload.DrawerShortcut): ShortcutItem {
        val info = shortcutInfo(shortcut.packageName, shortcut.shortcutId, shortcut.userSerial)
        val className = info?.activity?.className
            ?: installedApp(shortcut.packageName, shortcut.userSerial)?.className.orEmpty()
        // As the app published it: its shape goes on as it is drawn.
        val icon = info?.let(::shortcutOwnIcon)
        pinShortcut(shortcut.packageName, shortcut.shortcutId, shortcut.userSerial)
        return ShortcutItem(
            LaunchableApp(shortcut.packageName, className, shortcut.label, shortcut.userSerial),
            icon?.let { com.supernova.launcher.data.GalleryIconCodec.encode(it) }
        )
    }

    private fun shortcutInfo(packageName: String, shortcutId: String, userSerial: Long): ShortcutInfo? {
        val launcherApps = getSystemService(LauncherApps::class.java) ?: return null
        val user = viewModel.appCatalog().userForSerial(userSerial) ?: Process.myUserHandle()
        val query = LauncherApps.ShortcutQuery()
            .setPackage(packageName)
            .setShortcutIds(listOf(shortcutId))
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
        return runCatching { launcherApps.getShortcuts(query, user)?.firstOrNull() }.getOrNull()
    }

    // A shortcut on the home screen is pinned to this launcher, as a pin
    // request's is and as Launcher3 pins its own: an app can drop a dynamic
    // shortcut at any time, and an unpinned home item then no longer starts.
    // pinShortcuts sets the package's whole pinned list, so it is the list
    // already pinned plus this one. Never unpinned here: an undone removal
    // would find a pin-only shortcut gone.
    private fun pinShortcut(packageName: String, shortcutId: String, userSerial: Long) {
        val launcherApps = getSystemService(LauncherApps::class.java) ?: return
        val user = viewModel.appCatalog().userForSerial(userSerial) ?: Process.myUserHandle()
        runLogged("query app shortcuts") {
            val query = LauncherApps.ShortcutQuery()
                .setPackage(packageName)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            val pinned = launcherApps.getShortcuts(query, user).orEmpty().map { it.id }
            if (shortcutId !in pinned) launcherApps.pinShortcuts(packageName, pinned + shortcutId, user)
        }
    }

    private fun shortcutOwnIcon(shortcut: ShortcutInfo): android.graphics.drawable.Drawable? =
        runCatching {
            getSystemService(LauncherApps::class.java)
                ?.getShortcutIconDrawable(shortcut, resources.displayMetrics.densityDpi)
        }.getOrNull()

    private fun isSystemApp(app: LaunchableApp): Boolean =
        SystemApps.isSystem(this, app.packageName, viewModel.appCatalog().userForSerial(app.userSerial)) == true

    // The drawer menu's Uninstall row: dimmed for an app that came with the
    // phone, which it says it can't remove.
    private fun uninstallApp(app: LaunchableApp, system: Boolean) {
        if (system) {
            Toast.makeText(this, R.string.uninstall_system_app, Toast.LENGTH_SHORT).show()
        } else {
            startActivity(viewModel.appCatalog().uninstallIntent(app.packageName, app.userSerial))
        }
    }

    private fun editDrawerApp(app: LaunchableApp, source: android.widget.PopupWindow?) {
        source?.dismissForAction()
        AppEditSheet.show(this, lifecycleScope, viewModel, app, ::pickPhoto, fromDrawer = true)
    }

    // The drawer menu's Add to Home, Uninstall, App info and Edit as a screen
    // reader's actions on the app (#607, #615), each running its row's code.
    // Add to Home only where the menu has it; Uninstall is left out where
    // the menu has no row for it, and for an app that came with the phone,
    // whose row only says it can't.
    private fun drawerAppActions(app: LaunchableApp, source: android.widget.PopupWindow? = null): List<IconAction> {
        val extras = PopupRows.decode(viewModel.state.value.prefs.popupItemsDrawer, PopupRows.drawerDefaults)
        val kinds = com.supernova.launcher.ui.IconActionPlan.drawer(
            toHome = !desktopLocked && !app.privateSpace,
            uninstallable = PopupExtraRow.UNINSTALL in extras && !isSystemApp(app)
        )
        return kinds.mapNotNull { kind ->
            when (kind) {
                ActionKind.ADD_TO_HOME -> IconAction(R.id.a11y_add_to_home, R.string.add_to_home) {
                    addDrawerAppToHome(app, source)
                }
                ActionKind.UNINSTALL -> IconAction(R.id.a11y_uninstall, R.string.uninstall) {
                    uninstallApp(app, system = false)
                }
                ActionKind.APP_INFO -> IconAction(R.id.a11y_app_info, R.string.app_info) {
                    viewModel.appCatalog().openAppInfo(app.packageName, app.className, app.userSerial)
                }
                ActionKind.EDIT -> IconAction(R.id.a11y_edit, R.string.edit) { editDrawerApp(app, source) }
                ActionKind.MOVE_ITEM, ActionKind.REMOVE -> null
            }
        }
    }

    // The drawer menu's Add to Home: the app goes to the first free cell
    // from the page in view, and the drawer closes onto it.
    private fun addDrawerAppToHome(app: LaunchableApp, source: android.widget.PopupWindow?) {
        placeTapped(viewModel.state.value.currentPage) { spot ->
            viewModel.addAppToWorkspace(app, spot.page, spot.cellX, spot.cellY)
            source?.dismissForAction()
            closeItemSources()
        }
    }

    private fun drawerFolderMemberActions(
        item: LauncherItem,
        held: Map<String, DrawerGroup>,
        popup: android.widget.PopupWindow?
    ): List<IconAction> =
        item.takeUnless { it.id in held }?.toLaunchableApp()?.let { drawerAppActions(it, source = popup) }.orEmpty()

    // A long-press menu, else Move item's spots: closed, and true, if one
    // was up.
    private fun closeMenuOrMove(): Boolean = when {
        drag.activeItemPopup?.isShowing == true -> {
            drag.activeItemPopup?.dismiss()
            true
        }
        moveMode.isActive -> {
            moveMode.cancel()
            true
        }
        else -> false
    }

    // source: the drawer folder's window the app was long-pressed in, if any.
    // It closes with the drawer when the app goes home, before Edit (as a
    // focusable window it would keep the sheet's field from the keyboard),
    // after Hide, which takes the app out of it, and after a shortcut the
    // menu opens if the Close folder when launching setting is on, as after
    // the card's own launches.
    private fun showDrawerItemMenu(
        anchor: View,
        app: LaunchableApp,
        source: android.widget.PopupWindow? = null
    ): SupernovaPopupMenu {
        val menu = newItemPopup(forItem = true)
        addNotificationRows(menu, app.packageName, app.userSerial)
        val extras = PopupRows.decode(
            viewModel.state.value.prefs.popupItemsDrawer, PopupRows.drawerDefaults
        )

        // Drawer menu: Add to home, App info, Uninstall, Edit (+
        // Hide). Placement into the dock, opening, and widgets are all
        // drag/tap gestures, so they leave the menu. Extra rows stay opt-in.
        // Nothing of a private space app goes home (longPressNewApp).
        val homeClosed = desktopLocked || app.privateSpace
        if (!homeClosed) {
            menu.addRow(getString(R.string.add_to_home), R.drawable.ic_menu_add) { addDrawerAppToHome(app, source) }
        }
        menu.addRow(getString(R.string.app_info), R.drawable.ic_menu_info, MenuPlace.APP_INFO) {
            viewModel.appCatalog().openAppInfo(app.packageName, app.className, app.userSerial)
        }
        if (PopupExtraRow.UNINSTALL in extras) {
            val system = isSystemApp(app)
            menu.addRow(
                getString(R.string.uninstall), R.drawable.ic_menu_uninstall, MenuPlace.REMOVE, dimmed = system
            ) { uninstallApp(app, system) }
        }
        menu.addRow(getString(R.string.edit), R.drawable.ic_menu_edit) { editDrawerApp(app, source) }
        addDrawerGroupsRow(menu, extras, app)
        // A hidden app only gets here through search or Show hidden apps,
        // whatever the row setting.
        if (viewModel.isAppHidden(app)) {
            menu.addRow(getString(R.string.unhide_app), R.drawable.ic_menu_hide) {
                viewModel.setAppHidden(app, false)
                source?.dismissForAction()
            }
        } else if (PopupExtraRow.HIDE in extras) {
            menu.addRow(getString(R.string.hide_app), R.drawable.ic_menu_hide) {
                viewModel.setAppHidden(app, true)
                source?.dismissForAction()
                // Where it went, and the way back.
                // Raised over the drawer and the search window it was hidden
                // from: at its own elevation it drew under them, and a tap
                // on Undo opened the app beneath (#137).
                snackbar(binding.root, getString(R.string.app_hidden, app.label))
                    .setAction(R.string.undo) { viewModel.setAppHidden(app, false) }
                    .apply { view.elevation = dp(OVER_OVERLAYS_ELEVATION_DP) }
                    .show()
            }
        }
        addExtraRows(menu, extras, app)

        // A tapped shortcut opens, as from a home icon's menu (#452: it used
        // to be put on the home screen); held, it drags out onto the home
        // screen unless that takes nothing new. The card or search window it
        // came from closes as after any launch from them.
        addMenuShortcuts(menu, app.packageName, app.userSerial) { shortcut ->
            menu.addShortcut(
                shortcut.shortLabel ?: shortcut.longLabel ?: shortcut.id,
                menuShortcutIcon(shortcut),
                onLongPress = shortcutDrag(menu, app.packageName, shortcut, app.userSerial).takeUnless { homeClosed }
            ) {
                launchShortcut(app.packageName, shortcut.id, app.userSerial, anchor)
                if (viewModel.state.value.prefs.folderCloseOnLaunch) source?.dismissForAction()
                if (::search.isInitialized && search.isOpen) search.hide()
            }
        }
        menu.show(anchor, menuTouchX)
        return menu
    }

    // An app shortcut long-pressed in search:
    // Add to Home and its app's App info. A drag pins it where it lands.
    private fun showShortcutItemMenu(anchor: View, shortcut: DragPayload.DrawerShortcut): SupernovaPopupMenu {
        val menu = newItemPopup()
        if (!desktopLocked && !viewModel.isPrivateSerial(shortcut.userSerial)) {
            menu.addRow(getString(R.string.add_to_home), R.drawable.ic_menu_add) {
                placeTapped(viewModel.state.value.currentPage) { spot ->
                    val item = shortcutItem(shortcut)
                    viewModel.addShortcutToWorkspace(
                        item.owner, shortcut.shortcutId, shortcut.label, spot.page, spot.cellX, spot.cellY,
                        iconBase64 = item.iconBase64
                    )
                    closeItemSources()
                }
            }
        }
        installedApp(shortcut.packageName, shortcut.userSerial)?.let { app ->
            menu.addRow(getString(R.string.app_info), R.drawable.ic_menu_info, MenuPlace.APP_INFO) {
                viewModel.appCatalog().openAppInfo(app.packageName, app.className, app.userSerial)
            }
        }
        menu.show(anchor, menuTouchX)
        return menu
    }

    // A drawer folder long-pressed: Add to Home puts a copy of it on the
    // home screen (a drag does too, where it lands); Select apps picks its
    // apps; Edit opens its page in Settings > Drawer groups, and Group
    // settings that list.
    private fun showDrawerFolderMenu(anchor: View, group: DrawerGroup, apps: List<LaunchableApp>): SupernovaPopupMenu {
        val menu = newItemPopup()
        addGroupToHomeRow(menu, group, apps)
        // A drawer folder lists its apps in the drawer's order, so it has no
        // order of its own to Sort.
        menu.addRow(getString(R.string.select_apps), R.drawable.ic_menu_select_apps) { showDrawerGroupChecklist(group) }
        // Its page in Settings > Drawer groups: name, icon, tab or folder,
        // apps, and Delete.
        menu.addRow(getString(R.string.edit), R.drawable.ic_menu_edit) { openDrawerGroupSettings(group.id) }
        // The Drawer groups list, as a tab's menu has it.
        menu.addRow(getString(R.string.group_settings), R.drawable.ic_menu_settings) { openDrawerGroupSettings(null) }
        menu.show(anchor, menuTouchX)
        return menu
    }

    // Add to Home for a drawer folder or a group tab (#412): a home folder
    // with the group's name, icon, apps and folders. A tab also lists its
    // work apps, which drawerFolderHasContent leaves out while the Work tab
    // is on, so the apps given count too.
    private fun addGroupToHomeRow(menu: SupernovaPopupMenu, group: DrawerGroup, apps: List<LaunchableApp>) {
        if (desktopLocked || (apps.isEmpty() && !viewModel.drawerFolderHasContent(group))) return
        menu.addRow(getString(R.string.add_to_home), R.drawable.ic_menu_add) {
            placeTapped(viewModel.state.value.currentPage) { spot ->
                viewModel.addFolderToWorkspace(group, apps, spot.page, spot.cellX, spot.cellY)
                closeItemSources()
            }
        }
    }

    // A shortcut held in an item's menu drags out of it onto the home screen
    // or the dock, as one from search does. The menu's window carries the rest
    // of that gesture, so it hands its touches to the drag engine while the
    // drag is the engine's; the menu stays the active one until the drag
    // starts, and then hides and closes with the drop. Private space
    // shortcuts stay in the menu: on the home screen they would show while
    // the space is locked. The interceptor only hands a drag to the engine;
    // a tap still reaches the row as a click.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun shortcutDrag(
        menu: SupernovaPopupMenu,
        packageName: String,
        shortcut: ShortcutInfo,
        userSerial: Long
    ): ((View) -> Unit)? {
        if (viewModel.isPrivateSerial(userSerial)) return null
        val window = menu.window
        window.setTouchInterceptor { _, ev ->
            drag.ownsGestureIn(window) && drag.routeGesture(ev, window)
        }
        return { row ->
            val label = (shortcut.shortLabel ?: shortcut.longLabel ?: shortcut.id).toString()
            val payload = DragPayload.DrawerShortcut(
                packageName, shortcut.id, userSerial, label
            )
            drag.arm(row, payload, window = window, menu = null)
            drag.activeItemPopup = menu
        }
    }

    // The long-presses of every new-item surface - the drawer's grid, recent
    // row and folders, search's results, a drawer folder's apps - end here:
    // the item's menu while the finger is held, and a drag to the home
    // screen once it moves. The drawer's keyboard goes first: otherwise the
    // menu opens over it and only slides down a moment later, when the
    // finger lifts and the menu takes focus - the menu appearing to jump for
    // no reason the user can see. The drawer is adjustNothing, so nothing
    // under the menu moves when the keyboard goes.
    private fun longPressNewApp(view: View, app: LaunchableApp) {
        drawer.hideKeyboardIfShowing()
        // A private space app stays in the drawer: on the home screen it
        // would show while the space is locked.
        drag.arm(view, DragPayload.DrawerApp(app), draggable = !app.privateSpace) { showDrawerItemMenu(view, app) }
    }

    private fun longPressNewShortcut(view: View, shortcut: DragPayload.DrawerShortcut) {
        drawer.hideKeyboardIfShowing()
        drag.arm(view, shortcut, draggable = !viewModel.isPrivateSerial(shortcut.userSerial)) {
            showShortcutItemMenu(view, shortcut)
        }
    }

    private fun longPressContact(view: View, contact: com.supernova.launcher.search.SearchResult.Contact) {
        if (com.supernova.launcher.ui.DesktopLock.refused(this, viewModel)) return
        drawer.hideKeyboardIfShowing()
        val target = com.supernova.launcher.ui.ShortcutTarget.Contact(contact)
        drag.arm(view, DragPayload.NewShortcut(target)) {
            val menu = newItemPopup()
            menu.addRow(getString(R.string.add_to_home), R.drawable.ic_menu_add) {
                shortcutPlacer.pick(target)
                closeItemSources()
            }
            menu.show(view, menuTouchX)
            menu
        }
    }

    private fun longPressDrawerFolder(view: View, group: DrawerGroup, apps: List<LaunchableApp>) {
        drawer.hideKeyboardIfShowing()
        // Search finds a folder whose apps are all hidden too; lifted, it
        // closed the drawer only to be refused where it was dropped.
        val draggable = viewModel.drawerFolderHasContent(group)
        drag.arm(view, DragPayload.DrawerFolder(group, apps), draggable = draggable) {
            showDrawerFolderMenu(view, group, apps)
        }
    }

    private fun showWorkspaceItemMenu(anchor: View, item: LauncherItem): SupernovaPopupMenu {
        val locked = desktopLocked
        val menu = newItemPopup(forItem = true)
        if (item.itemType == ItemType.APP || item.itemType == ItemType.SHORTCUT) {
            addNotificationRows(menu, item.packageName, item.userSerial)
        }

        when (item.itemType) {
            ItemType.FOLDER -> {
                // Select apps, Sort, Edit, Remove. The icon is changed in
                // Edit, as an app's is.
                if (!locked) {
                    menu.addRow(getString(R.string.remove), R.drawable.ic_menu_remove_item, MenuPlace.REMOVE) {
                        removeItemWithUndo(item)
                    }
                    menu.addRow(getString(R.string.select_apps), R.drawable.ic_menu_select_apps) {
                        showFolderChecklist(item)
                    }
                    menu.addRow(getString(R.string.sort), R.drawable.ic_menu_sort) {
                        sortFolderWithUndo(item.id)
                    }
                    addIconSizeRow(menu, item)
                }
                addMoveToDrawerRow(menu, item)
                // Folder Edit: name, icon, Swipe to open folder and the swipe
                // actions in one sheet, as an app's Edit holds its label, icon
                // and swipes - and like an app's, it keeps the name and icon
                // on a locked desktop.
                menu.addRow(getString(R.string.edit), R.drawable.ic_menu_edit) {
                    editItem(item, allowSwipe = !locked)
                }
                addExportPngRow(menu, anchor, item.label)
            }
            ItemType.WIDGET -> {
                if (!locked) {
                    menu.addRow(getString(R.string.widget_resize), R.drawable.ic_menu_resize) {
                        widgets.showResizeFrame(item, anchor)
                    }
                    menu.addRow(getString(R.string.padding), R.drawable.ic_menu_padding) {
                        widgets.showPaddingDialog(item, anchor)
                    }
                    // The quickmenu pair, for a widget that overlaps other
                    // items: which of them draws on top and takes the touch.
                    // Each row is offered only when it would change something.
                    val stacking = viewModel.stacking(item)
                    if (stacking.above) {
                        menu.addRow(getString(R.string.bring_to_front), R.drawable.ic_menu_to_front) {
                            viewModel.restackItem(item.id, toFront = true)
                        }
                    }
                    if (stacking.below) {
                        menu.addRow(getString(R.string.send_to_back), R.drawable.ic_menu_to_back) {
                            viewModel.restackItem(item.id, toFront = false)
                        }
                    }
                    menu.addRow(getString(R.string.remove), R.drawable.ic_menu_remove_item, MenuPlace.REMOVE) {
                        removeItemWithUndo(item)
                    }
                }
                // The widget menu has the provider's App info, locked or not,
                // as an app's menu does.
                item.widgetProvider?.let(ComponentName::unflattenFromString)?.let { provider ->
                    menu.addRow(getString(R.string.app_info), R.drawable.ic_menu_info, MenuPlace.APP_INFO) {
                        // The provider names the package and, through the
                        // user, the profile its details open in.
                        viewModel.appCatalog().openAppInfo(provider.packageName, provider.className, item.userSerial)
                    }
                }
                // The widget's own settings screen, for widgets that offer it
                // after they are placed.
                if (widgets.isReconfigurable(item.appWidgetId)) {
                    menu.addRow(getString(R.string.widget_settings), R.drawable.ic_menu_edit) {
                        widgets.openWidgetSettings(item.appWidgetId)
                    }
                }
                val widgetLabel = item.appWidgetId?.let(widgets::label)
                addExportPngRow(menu, anchor, widgetLabel ?: item.label)
            }
            ItemType.APP,
            ItemType.SHORTCUT -> {
                // Four rows: Widgets, Edit, App info, Remove. Everything
                // configurable (swipe gestures, label, icon) lives in Edit; the
                // per-context "extra" rows are opt-in through settings.
                if (!locked) {
                    menu.addRow(getString(R.string.remove), R.drawable.ic_menu_remove_item, MenuPlace.REMOVE) {
                        removeItemWithUndo(item)
                    }
                }
                if (item.itemType == ItemType.APP && !locked &&
                    item.packageName?.let { com.supernova.launcher.ui.WidgetPickerGroups.offersAny(this, it) } == true
                ) {
                    menu.addRow(getString(R.string.widgets_row), R.drawable.ic_menu_widgets) {
                        widgets.showPickerFor(item.packageName)
                    }
                }
                if (!locked) addIconSizeRow(menu, item)
                // A launcher action or a picked activity has no package, and
                // the row did nothing for it.
                item.packageName?.let { pkg ->
                    menu.addRow(getString(R.string.app_info), R.drawable.ic_menu_info, MenuPlace.APP_INFO) {
                        viewModel.appCatalog().openAppInfo(pkg, item.className, item.userSerial)
                    }
                }
                menu.addRow(getString(R.string.edit), R.drawable.ic_menu_edit) {
                    showItemEditSheet(item, allowSwipe = !locked)
                }
                item.toLaunchableApp()?.let { app ->
                    addExtraRows(
                        menu,
                        PopupRows.decode(
                            viewModel.state.value.prefs.popupItemsHome, PopupRows.homeDefaults
                        ),
                        app
                    )
                }
                addExportPngRow(menu, anchor, item.label)
                // Workspace semantics: tapping a shortcut launches it.
                item.packageName?.let { pkg ->
                    addMenuShortcuts(menu, pkg, item.userSerial) { shortcut ->
                        menu.addShortcut(
                            shortcut.shortLabel ?: shortcut.longLabel ?: shortcut.id,
                            menuShortcutIcon(shortcut, item.appEdit),
                            onLongPress = shortcutDrag(menu, pkg, shortcut, item.userSerial).takeUnless { locked }
                        ) { launchShortcut(pkg, shortcut.id, item.userSerial) }
                    }
                }
            }
        }

        if (!menu.hasRows) {
            com.supernova.launcher.ui.DesktopLock.tellLocked(this, viewModel)
            return menu
        }

        menu.show(anchor, menuTouchX)
        return menu
    }

    // Large icon / Normal icon, for an icon or folder on the desktop: a large
    // one takes 2x2 cells and draws its icon twice the size. A grid too
    // small for one has no row; a page with no room says so.
    private fun addIconSizeRow(menu: SupernovaPopupMenu, item: LauncherItem) {
        if (item.container != ContainerType.WORKSPACE) return
        val prefs = viewModel.state.value.prefs
        val large = item.isLargeIcon
        if (!large && (prefs.gridCols < LARGE_ICON_SPAN || prefs.gridRows < LARGE_ICON_SPAN)) return
        menu.addRow(getString(if (large) R.string.normal_icon else R.string.large_icon), R.drawable.ic_menu_resize) {
            if (!viewModel.setIconSize(item.id, !large)) {
                Toast.makeText(this, R.string.no_room_on_page, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Edit for a placed workspace item: the app-level fields (label, icon)
    // plus per-item swipe gestures, so the popup menu stays minimal.
    private fun showItemEditSheet(item: LauncherItem, allowSwipe: Boolean) {
        // A launcher action has a name and an icon of its own, as a folder has.
        if (com.supernova.launcher.gesture.ActionShortcut.decode(item.intentUri) != null) {
            com.supernova.launcher.ui.FolderEditSheet.show(
                this, lifecycleScope, viewModel, item, ::pickPhoto,
                onEditSwipe = { down, onPicked -> showSwipeActionPicker(item, down) { onPicked(it) } }
            )
        } else {
            showAppEditSheet(item, allowSwipe)
        }
    }

    private fun showAppEditSheet(item: LauncherItem, allowSwipe: Boolean) {
        val app = item.toLaunchableApp()
        // Anything but an app icon edits its own name, label and icon, not
        // its app's.
        val shortcut = if (item.itemType == ItemType.APP) {
            null
        } else {
            AppEditSheet.ShortcutEdit(
                item.label, item.shortcutEdit ?: AppOverride(), pinnedShortcutLabel(item),
                // Drawn as the item is on home, with the edit in the sheet.
                preview = { edit ->
                    itemIcons.intentItemIcon(item.copy(shortcutEdit = edit))
                        ?: app?.let { viewModel.appCatalog().iconFor(it) }
                }
            ) { label, edit -> viewModel.editShortcut(item.id, label, edit) }
        }
        if (app == null && shortcut == null) return
        // An app icon's Edit is this copy's own, not the drawer's.
        val placed = item.takeIf { shortcut == null }
        if (!allowSwipe) {
            AppEditSheet.show(this, lifecycleScope, viewModel, app, ::pickPhoto, shortcut = shortcut, placed = placed)
            return
        }
        AppEditSheet.show(
            this, lifecycleScope, viewModel, app, ::pickPhoto, shortcut = shortcut, placed = placed,
            // Read live so a re-open (or a just-committed pick) shows the
            // current binding, not the snapshot captured when the menu opened.
            swipeLabels = { down ->
                val live = viewModel.state.value.model.items.firstOrNull { it.id == item.id }
                if (down) live?.swipeLabelDown else live?.swipeLabel
            },
            onEditSwipe = { down, onPicked -> showSwipeActionPicker(item, down) { onPicked(it) } }
        )
    }

    // The name an app gives its pinned shortcut, for Edit's Reset; null when
    // the item isn't one or the app no longer has it.
    private fun pinnedShortcutLabel(item: LauncherItem): String? {
        val id = item.shortcutId
        val info = item.packageName?.takeIf { id != null }
            ?.let { pkg -> shortcutsFor(pkg, item.userSerial).firstOrNull { it.id == id } }
        return (info?.shortLabel ?: info?.longLabel)?.toString()?.takeIf { it.isNotBlank() }
    }

    // A widget's host id is kept while the Undo bar shows, so Undo brings the
    // same widget back; it is deleted once the bar goes without an Undo.
    override fun removeItemWithUndo(item: LauncherItem) = removeItemWithUndo(item, null, null)

    // `window` is a view in the window the bar shows in (null: the
    // activity's), as an open folder covers the activity's; `onUndo` is
    // handed the model from before the Undo, to redraw that folder.
    private fun removeItemWithUndo(
        item: LauncherItem,
        window: View?,
        onUndo: ((com.supernova.launcher.data.LauncherModel) -> Unit)?
    ) {
        val widget = item.itemType == ItemType.WIDGET
        if (widget) widgets.onWidgetItemRemoved(item)
        // Capture before removal: the exact item plus everything in it (the
        // folders inside a folder too, #369), so undo restores the same ids
        // into the same cells (or the nearest free).
        val members = if (item.itemType == ItemType.FOLDER) {
            viewModel.folderContents(item.id)
        } else {
            emptyList()
        }
        // An item out of a two-item folder leaves the other in the folder's
        // place (#345): Undo puts the whole folder back, name and icon too.
        val dissolved = item.folderId?.takeIf { item.container == ContainerType.FOLDER }
            ?.let { folderId ->
                val folderMembers = viewModel.folderMembers(folderId)
                val folder = viewModel.state.value.model.items.firstOrNull { it.id == folderId }
                if (folder != null && folderMembers.size == 2) listOf(folder) + folderMembers + members else null
            }
        viewModel.removeItem(item.id)
        if (!viewModel.state.value.prefs.undoRemove) {
            if (widget) widgets.releaseWidget(item)
            removeEmptyPages(emptied = item.desktopPage())
            return
        }
        val host = window ?: binding.root
        val undo = com.supernova.launcher.ui.UndoBar.Entry(
            onUndo = {
                val before = viewModel.state.value.model
                if (dissolved != null) {
                    viewModel.restoreFolder(dissolved)
                } else {
                    viewModel.restoreItems(listOf(item) + members)
                    onUndo?.invoke(before)
                }
            },
            onEnd = { event, last -> removalEnded(item, event, last) }
        )
        undoBar.show(host, getString(R.string.item_removed), UNDO_DURATION_MS, undo)
    }

    // A removal's bar went, or the next removal took it over: unless Undo
    // put the item back, that removal is final now (a widget's host id goes
    // with it). Empty pages wait for the bar's last removal.
    private fun removalEnded(item: LauncherItem, event: Int, last: Boolean) {
        if (event == Snackbar.Callback.DISMISS_EVENT_ACTION) return
        if (item.itemType == ItemType.WIDGET) widgets.releaseWidget(item)
        if (last) removeEmptyPages(emptied = item.desktopPage())
    }

    // A folder's Sort rewrites its stored order, so the order it had stays an
    // Undo away (#136). `window` is a view in the window the bar shows in
    // (null: the activity's); `refresh` is handed the model from before each
    // change, to redraw an open folder once that change is saved.
    private fun sortFolderWithUndo(
        folderId: String,
        window: View? = null,
        refresh: ((com.supernova.launcher.data.LauncherModel) -> Unit)? = null
    ) {
        val host = window ?: binding.root
        val members = viewModel.folderMembers(folderId)
        val manual = members.map { it.id }
        val model = viewModel.state.value.model
        viewModel.sortFolder(folderId)
        refresh?.invoke(model)
        // Already A-Z: nothing to take back.
        if (com.supernova.launcher.data.LabelOrder.sorted(members) { it.label }.map { it.id } == manual) return
        val bar = snackbar(host, R.string.folder_sorted, UNDO_DURATION_MS)
            .setAction(R.string.undo) {
                val sorted = viewModel.state.value.model
                viewModel.reorderFolder(folderId, manual)
                refresh?.invoke(sorted)
            }
        bar.show()
    }

    // Move to drawer, in a home or dock folder's menus: offered on an
    // unlocked desktop, for a folder holding an app, in a folder inside it
    // too. `first` runs before the dialog opens (the open folder closes).
    private fun addMoveToDrawerRow(menu: SupernovaPopupMenu, folder: LauncherItem, first: () -> Unit = {}) {
        val movable = FolderToDrawer.movable(viewModel.folderLeaves(folder.id))
        if (desktopLocked || movable.isEmpty()) return
        menu.addRow(getString(R.string.move_to_drawer), R.drawable.ic_menu_export) {
            first()
            promptMoveFolderToDrawer(folder)
        }
    }

    // Move to drawer: a home or dock folder becomes a drawer folder, on the
    // main list or in a tab, or a tab of its own. Its apps and the folders
    // inside it go with it; what a drawer group can't hold (shortcuts,
    // contacts) stays on the home screen.
    private fun promptMoveFolderToDrawer(folder: LauncherItem) {
        val members = viewModel.folderLeaves(folder.id)
        val movable = FolderToDrawer.movable(members)
        // An app in two of its folders counts once.
        val apps = movable.distinctBy(FolderToDrawer::memberKey).size
        val stays = members.size - movable.size
        val name = FolderToDrawer.groupName(folder.label, getString(R.string.folder))
        val view = DialogMoveToDrawerBinding.inflate(layoutInflater)
        val iconSize = resources.getDimensionPixelSize(R.dimen.move_folder_icon)
        val icon = itemIcons.folderPreviewDrawable(folder)?.apply { setBounds(0, 0, iconSize, iconSize) }
        view.moveFolderSummary.setCompoundDrawablesRelative(icon, null, null, null)
        view.moveFolderSummary.text = resources.getQuantityString(R.plurals.move_to_drawer_summary, apps, name, apps)
        view.moveTabHint.text = getString(R.string.move_to_drawer_tab_hint, name)
        view.moveLeftBehind.isVisible = stays > 0
        view.moveLeftBehind.text = resources.getQuantityString(R.plurals.move_to_drawer_stays, stays, stays)
        val tabTargets = addMoveTabChips(view.moveTabs)
        view.moveType.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            view.moveTabSection.isVisible = id == R.id.moveAsFolder
            view.moveTabHint.isVisible = id == R.id.moveAsTab
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.move_to_drawer)
            .setView(view.root)
            .show()
        view.moveCancel.setOnClickListener { dialog.dismiss() }
        view.moveConfirm.setOnClickListener {
            dialog.dismiss()
            val target = if (view.moveType.checkedButtonId == R.id.moveAsTab) {
                DrawerTarget.OwnTab
            } else {
                tabTargets[view.moveTabs.checkedChipId] ?: DrawerTarget.MainList
            }
            viewModel.moveFolderToDrawer(folder.id, target, ::showFolderMovedBar)
        }
    }

    // The Put it in chips: All, then each drawer tab, All chosen. Returns
    // each chip's id with the place it stands for.
    private fun addMoveTabChips(group: ChipGroup): Map<Int, DrawerTarget> {
        val targets = listOf(DrawerTarget.MainList) +
            viewModel.drawerTabGroups().map { DrawerTarget.InTab(it.id, it.name) }
        val byId = targets.associateBy { View.generateViewId() }
        byId.forEach { (id, target) ->
            val chip = layoutInflater.inflate(R.layout.chip_move_tab, group, false) as Chip
            chip.id = id
            chip.text = if (target is DrawerTarget.InTab) target.label else getString(R.string.drawer_all)
            group.addView(chip)
        }
        group.check(byId.keys.first())
        return byId
    }

    // A page goes with everything on it (#215). Its widgets keep their host
    // ids while the Undo bar shows, so Undo brings the same widgets back;
    // they go once the bar ends without one. `onRemoved` runs once the page
    // has gone, `onUndo` once Undo is tapped.
    private fun removePageWithUndo(
        page: Int,
        onUndo: () -> Unit = {},
        onRemoved: () -> Unit = {}
    ): kotlinx.coroutines.Job {
        val count = workspaceAdapter.realPageCount
        return viewModel.removePageWithItems(page) { removed ->
            onRemoved()
            removed.widgets.forEach(widgets::onWidgetItemRemoved)
            if (!viewModel.state.value.prefs.undoRemove) {
                removed.widgets.forEach(widgets::releaseWidget)
                return@removePageWithItems
            }
            val undo = com.supernova.launcher.ui.UndoBar.Entry(
                onUndo = {
                    viewModel.restorePage(removed)
                    followRemovedPages(count, removed.page)
                    onUndo()
                },
                onEnd = { event, _ ->
                    if (event != Snackbar.Callback.DISMISS_EVENT_ACTION) {
                        removed.widgets.forEach(widgets::releaseWidget)
                    }
                }
            )
            undoBar.show(binding.root, getString(R.string.page_removed), UNDO_DURATION_MS, undo) { bar ->
                // Over the Desktop previews scrim, so Undo isn't a tap on the scrim.
                if (desktopPreviews.isShowing) bar.view.elevation = dp(OVER_PREVIEWS_ELEVATION_DP)
                // In edit mode, over the peeking Widgets sheet rather than under it.
                if (::editMode.isInitialized && editMode.isOpen) bar.anchorView = binding.editWidgetSheet
            }
        }
    }

    // Says what stayed on the home screen, and offers the move back.
    private fun showFolderMovedBar(move: com.supernova.launcher.data.FolderMove) {
        val text = if (move.leftBehind == 0) {
            getString(R.string.moved_to_drawer)
        } else {
            resources.getQuantityString(R.plurals.moved_to_drawer_left_behind, move.leftBehind, move.leftBehind)
        }
        val page = move.items.firstNotNullOfOrNull { it.desktopPage() }
        val undo = com.supernova.launcher.ui.UndoBar.Entry(
            onUndo = { viewModel.undoFolderMove(move) },
            onEnd = { event, last ->
                if (last && event != Snackbar.Callback.DISMISS_EVENT_ACTION) removeEmptyPages(emptied = page)
            }
        )
        undoBar.show(binding.root, text, UNDO_DURATION_MS, undo)
    }

    // Posted: a drag can end inside the pickup of the next one (its settle cut
    // short), and that drag is under way by the time this runs.
    override fun onDragFinished(sourcePage: Int?) {
        binding.root.post { removeEmptyPages(emptied = sourcePage) }
    }

    private fun LauncherItem.desktopPage(): Int? = page.takeIf { container == ContainerType.WORKSPACE }

    // Remove empty pages: one empty page may stay, the rest go, but never
    // the home page or the one in view - so a page being filled (edit mode's
    // "+", a widget's setup screen) is never taken from under it
    // (LauncherRepository.emptyPagesToRemove). Runs when a drag ends, when
    // the pager comes to rest and when an Undo times out; not while anything
    // is still moving items or pages about.
    //
    // emptied: a page the user just emptied (its last item removed or
    // dragged away). It isn't spared for being in view - it is not a page
    // being filled - so it goes if another page is the empty one, and the
    // pager steps back onto the page before it.
    private fun removeEmptyPages(emptied: Int? = null) {
        if (!emptyPagesRemovable()) return
        val inView = workspaceAdapter.realPage(binding.workspacePager.currentItem)
        val count = workspaceAdapter.realPageCount
        val keep = if (emptied == inView) emptySet() else setOf(inView)
        viewModel.removeEmptyPages(keep) { removed ->
            val remaining = count - removed.size
            val shifted = inView - removed.count { it < inView }
            val page = if (inView in removed) shifted - 1 else shifted
            followRemovedPages(remaining, page.coerceIn(0, remaining - 1))
        }
    }

    private fun emptyPagesRemovable(): Boolean =
        viewModel.state.value.prefs.removeEmptyPages &&
            !drag.isArmed && !drag.isActive && drag.settlingItemId == null &&
            !(::editMode.isInitialized && editMode.isOpen) &&
            !desktopPreviews.isShowing && pendingEditAddPage == null && !undoBar.isUp && !moveMode.isActive &&
            binding.workspacePager.scrollState == androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE &&
            workspaceAdapter.realPageCount > 1 && !workspaceAdapter.isAddPage(binding.workspacePager.currentItem)

    // Pages before the one in view went, so it is further left now. The
    // adapter may have the new count already (then the pager moves at once)
    // or not yet (then the emission bringing it does; see observeState).
    private fun followRemovedPages(pageCount: Int, page: Int) {
        if (workspaceAdapter.realPageCount == pageCount) {
            landOnPage(page)
        } else {
            pendingPageAfterRemoval = PageAfterRemoval(pageCount, page)
        }
    }

    // No scroll event tells the indicator and the wallpaper when the pager
    // jumps to a page showing what it already showed.
    private fun showPageFromIndicator(page: Int) {
        val pager = binding.workspacePager
        if (workspaceAdapter.realPage(pager.currentItem) == page) return
        pager.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        pager.setCurrentItem(workspaceAdapter.centerPosition(page), Animations.scrollPages(viewModel.state.value.prefs))
    }

    // Puts the pager on a page at once, with the indicator and the wallpaper.
    private fun landOnPage(page: Int) {
        binding.workspacePager.setCurrentItem(workspaceAdapter.centerPosition(page), false)
        viewModel.setCurrentPage(page)
        binding.pageIndicator.onPageScrolled(page, 0f)
        updateWallpaperOffset(page.toFloat())
        if (::editMode.isInitialized) editMode.onPageChanged()
    }

    private fun openPlayStore(packageName: String) {
        if (!com.supernova.launcher.ui.AppStores.showApp(this, packageName)) {
            openUri("https://play.google.com/store/apps/details?id=$packageName")
        }
    }

    // Android only lets a launcher end an app's background processes, and
    // from Android 14 on not even those of another app, so the toast says
    // what was asked rather than claiming the app closed (#169).
    private fun closeApp(packageName: String, label: CharSequence, toast: Boolean = true) {
        runLogged("close app") {
            getSystemService(android.app.ActivityManager::class.java)
                ?.killBackgroundProcesses(packageName)
        }
        if (toast) Toast.makeText(this, getString(R.string.app_closed, label), Toast.LENGTH_SHORT).show()
    }

    private fun relaunchApp(app: LaunchableApp) {
        closeApp(app.packageName, app.label, toast = false)
        launchApp(app)
    }

    private fun saveApk(packageName: String) {
        val info = runCatching { packageManager.getApplicationInfo(packageName, 0) }.getOrNull()
        if (info == null) {
            Toast.makeText(this, R.string.apk_save_failed, Toast.LENGTH_SHORT).show()
            return
        }
        pendingApk = PendingApk(info.sourceDir, !info.splitSourceDirs.isNullOrEmpty())
        runLogged("open APK save picker") { saveApkLauncher.launch("$packageName.apk") }
            .onFailure { pendingApk = null }
    }

    // onPicked reports the committed label (null = cleared) so the Edit sheet
    // can refresh its row without reading the async model write back.
    // The action picker for an icon swipe: the launcher's actions (Jump to
    // page included), any app or one of its shortcuts, or an app's shortcut
    // screen. Targets are stored as LaunchTarget strings, action uris
    // (ActionShortcut) or intent URIs (CreatedShortcuts).
    private fun showSwipeActionPicker(item: LauncherItem, down: Boolean, onPicked: (String?) -> Unit = {}) {
        val actions = buildList {
            // A folder's own swipes can open one of its apps by position,
            // listed first, right under Nothing, as the reference does.
            if (item.itemType == ItemType.FOLDER) add(GestureAction.LAUNCH_FOLDER_ITEM)
            addAll(com.supernova.launcher.gesture.ActionShortcut.homeChoices)
        }
        com.supernova.launcher.ui.ActionPickerSheet.show(
            this,
            viewModel,
            getString(if (down) R.string.set_swipe_down_action else R.string.set_swipe_up_action),
            actions
        ) { pick ->
            fun save(target: String?, label: String?) {
                viewModel.setSwipeAction(item.id, target, label, down)
                onPicked(label)
            }
            when (pick) {
                com.supernova.launcher.ui.ActionPick.None -> save(null, null)
                is com.supernova.launcher.ui.ActionPick.Action ->
                    save(com.supernova.launcher.gesture.ActionShortcut.encode(pick.action), pick.label)
                is com.supernova.launcher.ui.ActionPick.FolderItem ->
                    save(
                        com.supernova.launcher.gesture.ActionShortcut.encode(
                            GestureAction.LAUNCH_FOLDER_ITEM, pick.index.toString()
                        ),
                        pick.label
                    )
                is com.supernova.launcher.ui.ActionPick.Page -> {
                    val page = pick.index.toString()
                    val target = com.supernova.launcher.gesture.ActionShortcut.encode(GestureAction.JUMP_TO_PAGE, page)
                    save(target, pick.label)
                }
                // With the app's profile: a swipe can open a work app from a
                // personal icon, and used to open its personal copy.
                is com.supernova.launcher.ui.ActionPick.App -> {
                    val component = ComponentName(pick.app.packageName, pick.app.className).flattenToString()
                    save("$component@${pick.app.userSerial}", pick.app.label)
                }
                is com.supernova.launcher.ui.ActionPick.Shortcut ->
                    save("${pick.app.packageName}|${pick.shortcutId}@${pick.app.userSerial}", pick.label)
                // Launched as a shortcut screen's intent is (launchSwipeAction).
                is com.supernova.launcher.ui.ActionPick.Activity -> save(pick.intentUri, pick.label)
                is com.supernova.launcher.ui.ActionPick.Legacy -> {
                    pendingSwipeShortcut = PendingSwipeShortcut(item.id, down, onPicked)
                    val create = Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(pick.component)
                    runLogged("open shortcut creator") { createSwipeShortcutLauncher.launch(create) }.onFailure {
                        pendingSwipeShortcut = null
                        Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun removeFolderMember(
        folder: LauncherItem,
        member: LauncherItem,
        memberView: View,
        applied: (com.supernova.launcher.data.LauncherModel) -> Unit
    ) {
        val before = viewModel.state.value.model
        // The folder's last app takes the folder with it, and one of
        // two leaves the other in its place (#345).
        val left = viewModel.folderMembers(folder.id).size
        // A member's Undo bar shows in the folder's own window, as
        // Sort's does; when the folder goes, the folder closes and
        // the bar shows on the home screen.
        if (left <= 1) {
            removeItemWithUndo(folder)
        } else if (left == 2) {
            removeItemWithUndo(member)
        } else {
            removeItemWithUndo(member, memberView, applied)
        }
        applied(before)
    }

    // A folder member's Move item, Remove, Uninstall, App info and Edit as a
    // screen reader's actions on its tile (#607, #615): the code
    // folderMemberMenu's rows run, and the drawer's Uninstall. move: its
    // Move item, when it has places to go; remove: its Remove row's code.
    private fun folderMemberActions(
        member: LauncherItem,
        move: IconAction?,
        remove: () -> Unit,
        closeFolder: () -> Unit
    ): List<IconAction> {
        val locked = desktopLocked
        val app = member.toLaunchableApp()
        val kinds = com.supernova.launcher.ui.IconActionPlan.placed(
            member.itemType, locked, moves = move != null, hasAppInfo = member.packageName != null,
            uninstallable = uninstallable(member)
        )
        return kinds.mapNotNull { kind ->
            when (kind) {
                ActionKind.MOVE_ITEM -> move
                ActionKind.REMOVE -> IconAction(R.id.a11y_remove, R.string.remove, remove)
                ActionKind.UNINSTALL -> app?.let(::uninstallAction)
                ActionKind.APP_INFO -> member.packageName?.let { pkg ->
                    IconAction(R.id.a11y_app_info, R.string.app_info) {
                        viewModel.appCatalog().openAppInfo(pkg, member.className, member.userSerial)
                    }
                }
                ActionKind.EDIT -> IconAction(R.id.a11y_edit, R.string.edit) {
                    closeFolder()
                    editItem(member, allowSwipe = !locked)
                }
                ActionKind.ADD_TO_HOME -> null
            }
        }
    }

    // An app on the home screen, in the dock or a folder that can be
    // uninstalled: one that is installed and didn't come with the phone
    // (#615). isSystemApp would count one it can't find as the user's own.
    private fun uninstallable(item: LauncherItem): Boolean =
        item.itemType == ItemType.APP && item.toLaunchableApp()?.let {
            SystemApps.isSystem(this, it.packageName, viewModel.appCatalog().userForSerial(it.userSerial)) == false
        } == true

    private fun uninstallAction(app: LaunchableApp) =
        IconAction(R.id.a11y_uninstall, R.string.uninstall) { uninstallApp(app, system = false) }

    // An icon's name as it shows under it, for what a screen reader says.
    private fun shownLabel(item: LauncherItem): String =
        viewModel.overrideFor(item)?.customLabel ?: item.label.ifEmpty {
            getString(if (item.itemType == ItemType.WIDGET) R.string.widget else R.string.folder)
        }

    // Move item on an app in an open folder (#607): its places to pick
    // from, and the order then kept as a drag inside the card keeps it.
    private fun folderMoveAction(
        folder: LauncherItem,
        member: LauncherItem,
        popup: android.widget.PopupWindow?,
        adapter: FolderMemberAdapter
    ): IconAction? {
        val content = popup?.contentView as? ViewGroup
        val grid = content?.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.folderGrid)
        val members = adapter.members
        if (content == null || grid == null || desktopLocked) return null
        return IconAction(R.id.a11y_move_item, R.string.a11y_move_item) {
            val from = members.indexOfFirst { it.id == member.id }
            com.supernova.launcher.ui.FolderMoveMode.start(content, grid, shownLabel(member), from) { index ->
                val now = adapter.members
                val order = com.supernova.launcher.data.PlacementSpots.reordered(now.map { it.id }, member.id, index)
                val byId = now.associateBy { it.id }
                adapter.submit(order.mapNotNull(byId::get))
                viewModel.reorderFolder(folder.id, order)
            }
        }
    }

    // A home or dock icon's Move item, Remove, Uninstall, App info and Edit,
    // and a widget's Move item, Remove and App info, as screen reader actions
    // (#607, #615): the code showWorkspaceItemMenu's rows run, offered where
    // it offers them, Move item opening MoveItemMode, and the drawer's
    // Uninstall for an app that can be.
    private fun homeItemActions(item: LauncherItem): List<IconAction> {
        val locked = desktopLocked
        // The app App info shows: an icon's, a widget's provider's.
        val infoOf: Pair<String, String?>? = when (item.itemType) {
            ItemType.APP, ItemType.SHORTCUT -> item.packageName?.let { it to item.className }
            ItemType.WIDGET -> item.widgetProvider?.let(ComponentName::unflattenFromString)
                ?.let { it.packageName to it.className }
            ItemType.FOLDER -> null
        }
        val kinds = com.supernova.launcher.ui.IconActionPlan.placed(
            item.itemType, locked,
            moves = item.container == ContainerType.WORKSPACE || item.container == ContainerType.DOCK,
            hasAppInfo = infoOf != null, uninstallable = uninstallable(item)
        )
        return kinds.mapNotNull { kind ->
            when (kind) {
                ActionKind.MOVE_ITEM -> IconAction(R.id.a11y_move_item, R.string.a11y_move_item) {
                    moveMode.start(item.id)
                }
                ActionKind.REMOVE -> IconAction(R.id.a11y_remove, R.string.remove) { removeItemWithUndo(item) }
                ActionKind.UNINSTALL -> item.toLaunchableApp()?.let(::uninstallAction)
                ActionKind.APP_INFO -> infoOf?.let { (pkg, cls) ->
                    IconAction(R.id.a11y_app_info, R.string.app_info) {
                        viewModel.appCatalog().openAppInfo(pkg, cls, item.userSerial)
                    }
                }
                ActionKind.EDIT -> IconAction(R.id.a11y_edit, R.string.edit) { editItem(item, allowSwipe = !locked) }
                ActionKind.ADD_TO_HOME -> null
            }
        } + IconAction(R.id.a11y_edit_home, R.string.a11y_edit_home) { editMode.enter() }
    }

    // An app in a home folder: its home icon's rows, with Move to Home
    // among them. The folder's own order is changed by dragging.
    private fun folderMemberMenu(
        folder: LauncherItem,
        member: LauncherItem,
        memberView: View,
        closeFolder: () -> Unit,
        applied: (com.supernova.launcher.data.LauncherModel) -> Unit
    ): SupernovaPopupMenu {
        val locked = desktopLocked
        val menu = newItemPopup(forItem = true)
        addNotificationRows(menu, member.packageName, member.userSerial)
        if (!locked) {
            menu.addRow(getString(R.string.remove), R.drawable.ic_menu_remove_item, MenuPlace.REMOVE) {
                removeFolderMember(folder, member, memberView, applied)
            }
        }
        member.packageName?.let { pkg ->
            if (member.itemType == ItemType.APP && !locked &&
                com.supernova.launcher.ui.WidgetPickerGroups.offersAny(this, pkg)
            ) {
                menu.addRow(getString(R.string.widgets_row), R.drawable.ic_menu_widgets) {
                    closeFolder()
                    widgets.showPickerFor(pkg)
                }
            }
            menu.addRow(getString(R.string.app_info), R.drawable.ic_menu_info, MenuPlace.APP_INFO) {
                viewModel.appCatalog().openAppInfo(pkg, member.className, member.userSerial)
            }
        }
        menu.addRow(getString(R.string.edit), R.drawable.ic_menu_edit) {
            // The folder closes first: as a focusable window it
            // would keep the keyboard from the sheet's name field.
            closeFolder()
            editItem(member, allowSwipe = !locked)
        }
        if (!locked) addMoveToHomeRow(menu, folder, member, applied)
        member.toLaunchableApp()?.let { app ->
            addExtraRows(
                menu,
                PopupRows.decode(viewModel.state.value.prefs.popupItemsHome, PopupRows.homeDefaults),
                app
            )
        }
        addExportPngRow(menu, memberView, member.label)
        member.packageName?.let { pkg ->
            addMenuShortcuts(menu, pkg, member.userSerial) { shortcut ->
                // Held, a row drags out onto the home screen or the dock, as
                // from a home icon's menu; the card closes as the drag starts.
                menu.addShortcut(
                    shortcut.shortLabel ?: shortcut.longLabel ?: shortcut.id,
                    menuShortcutIcon(shortcut, member.appEdit),
                    onLongPress = shortcutDrag(menu, pkg, shortcut, member.userSerial).takeUnless { locked }
                ) {
                    closeFolder()
                    launchShortcut(pkg, shortcut.id, member.userSerial)
                }
            }
        }
        return menu
    }

    // A home icon's Edit row: a folder's sheet, on home or inside a folder
    // (#369), or an app's or shortcut's.
    private fun editItem(member: LauncherItem, allowSwipe: Boolean) {
        if (member.itemType == ItemType.FOLDER) {
            FolderEditSheet.show(
                this, lifecycleScope, viewModel, member, ::pickPhoto,
                onEditSwipe = { down, onPicked -> showSwipeActionPicker(member, down) { onPicked(it) } }
            )
        } else {
            showItemEditSheet(member, allowSwipe)
        }
    }

    private fun addMoveToHomeRow(
        menu: SupernovaPopupMenu,
        folder: LauncherItem,
        member: LauncherItem,
        applied: (com.supernova.launcher.data.LauncherModel) -> Unit
    ) {
        menu.addRow(getString(R.string.remove_from_folder), R.drawable.ic_menu_add) {
            placeTapped(pageForFolderMembers(folder)) { spot ->
                val before = viewModel.state.value.model
                // The move a drag onto that free cell makes, so a folder
                // left with one app gives way to it here too.
                viewModel.moveItemToWorkspace(member.id, spot.page, spot.cellX, spot.cellY, mergeFolders = false)
                applied(before)
            }
        }
    }

    // A tap in a home folder's card. A folder inside opens in the card's
    // place (#369); Back then closes it, as a drawer folder's does.
    private fun openFolderMember(anchor: View, member: LauncherItem, closeCard: () -> Unit) {
        // A swipe-to-open folder inside works as on home: a tap opens its
        // first app, and only a folder with nothing to launch opens (#438).
        val target = if (member.itemType == ItemType.FOLDER && member.swipeToOpen) {
            viewModel.folderFirstMember(member.id) ?: member
        } else {
            member
        }
        if (target.itemType == ItemType.FOLDER) {
            closeCard()
            showFolderPopup(anchor, target)
        } else {
            if (viewModel.state.value.prefs.folderCloseOnLaunch) closeCard()
            launchItem(target)
        }
    }

    // A home folder card's icons: apps with their badges, shortcuts with
    // their own pictures, and a folder inside (#369) as its preview, as it
    // would show on home, with its apps' summed badge.
    private fun drawFolderTiles(adapter: FolderMemberAdapter) {
        adapter.decorateIcon = { icon, member ->
            if (member.itemType == ItemType.FOLDER) {
                val count = if (icon != null) itemIcons.folderBadgeCount(member) else 0
                if (icon != null && count > 0) itemIcons.badgeDrawable(icon, count) else icon
            } else {
                itemIcons.withBadge(icon, member)
            }
        }
        adapter.shortcutIcon = { member ->
            when (member.itemType) {
                ItemType.SHORTCUT -> itemIcons.intentItemIcon(member)
                ItemType.FOLDER -> itemIcons.folderPreviewDrawable(member)
                else -> null
            }
        }
    }

    // A swipe-to-open folder inside a folder: its tap launches the first
    // app, so a screen reader gets the open as an action of its own, as on
    // home. Tiles are recycled, so another member's tile drops it (no label
    // and no command).
    private fun bindOpenFolderAction(tile: View, member: LauncherItem, open: (LauncherItem) -> Unit) {
        val opensOnSwipe = member.itemType == ItemType.FOLDER && member.swipeToOpen
        ViewCompat.replaceAccessibilityAction(
            tile,
            AccessibilityNodeInfoCompat.AccessibilityActionCompat(R.id.a11y_open_folder, null),
            if (opensOnSwipe) getString(R.string.open_folder) else null,
            if (opensOnSwipe) { _, _ -> open(member); true } else null
        )
    }

    private fun onFolderTouched(folder: LauncherItem, down: Boolean) =
        folderPopup.onFolderTouched(if (down) viewModel.folderMembers(folder.id).size else 0, down)

    private fun showFolderPopup(anchor: View, folder: LauncherItem) {
        var folderAdapter: FolderMemberAdapter? = null
        var popup: android.widget.PopupWindow? = null
        // Moving an app inside the card, before it is taken out past the
        // card's edge (FolderReorderDrag).
        var reorder: FolderReorderDrag? = null
        // A member's long-press menu, closed with the folder: Back, Home,
        // the screen going off and rotation all close the folder, and the
        // menu used to float on over the home screen, its rows still aimed
        // at the closed folder.
        var memberMenu: SupernovaPopupMenu? = null

        // The folder shows its members again once a change is saved - waited
        // for, not guessed at with a delay.
        fun applied(before: com.supernova.launcher.data.LauncherModel) {
            lifecycleScope.launch {
                withTimeoutOrNull(FOLDER_SAVE_WAIT_MS) { viewModel.state.first { it.model !== before } }
                val remaining = viewModel.folderMembers(folder.id)
                if (remaining.isEmpty()) popup?.dismissForAction() else folderAdapter?.submit(remaining)
            }
        }

        val folderPrefs = viewModel.state.value.prefs
        val adapter = FolderMemberAdapter(
            appCatalog = viewModel.appCatalog(),
            showLabels = folderPrefs.folderLabels,
            labelPrefs = folderPrefs,
            iconScale = if (folderPrefs.folderMatchDesktop) folderPrefs.iconScale else folderPrefs.folderIconScale,
            onClick = { openFolderMember(anchor, it) { popup?.dismissForAction() } },
            // An app in a home folder is a home icon like any other: its
            // menu while the finger is held, and a drag once it moves - to
            // another place in the folder, or out past the card's edge onto
            // the home screen or the dock. The card is its own
            // window, so the gesture's touches come in through its
            // interceptor (below), not dispatchTouchEvent.
            onLongPress = { memberView, member ->
                memberMenu?.dismiss()
                drag.arm(memberView, DragPayload.ExistingItem(member.id), window = popup) {
                    folderMemberMenu(folder, member, memberView, { popup?.dismissForAction() }, ::applied).also {
                        it.show(memberView, menuTouchX)
                        memberMenu = it
                    }
                }
                reorder?.let(drag::armWindowDrag)
            }
        )
        drawFolderTiles(adapter)
        adapter.onFolderTouched = ::onFolderTouched
        // Swipes work in the open folder too, as on the home screen: an
        // app's, and a folder inside's from its Edit sheet. A swipe-to-open
        // folder's swipe up opens it in place of this card.
        val openInPlace: (LauncherItem) -> Unit = {
            popup?.dismissForAction()
            showFolderPopup(anchor, it)
        }
        adapter.attachSwipe = { tile, member ->
            attachIconSwipe(tile, member, openFolder = openInPlace) {
                if (viewModel.state.value.prefs.folderCloseOnLaunch) popup?.dismissForAction()
            }
            bindOpenFolderAction(tile, member, openInPlace)
        }
        adapter.actions = { tile, member ->
            val move = folderMoveAction(folder, member, popup, adapter).takeIf { adapter.itemCount > 1 }
            folderMemberActions(
                member, move, { removeFolderMember(folder, member, tile, ::applied) }, { popup?.dismissForAction() }
            )
        }
        folderAdapter = adapter

        animateWallpaperZoom(1f)
        val prefs = viewModel.state.value.prefs
        popup = folderPopup.show(
            anchor = anchor,
            title = folder.label,
            members = viewModel.folderMembers(folder.id),
            adapter = adapter,
            columnsOverride = prefs.folderColumns,
            mode = prefs.folderMode,
            scroll = prefs.folderScroll,
            surfaceColor = com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.FOLDER).surface,
            textColor = com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.FOLDER).text,
            cornerRadiiDp = com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.FOLDER).cornerRadiiDp,
            showTitle = prefs.folderShowName,
            showCount = prefs.folderShowCount,
            shadow = prefs.folderShadow,
            glass = com.supernova.launcher.data.GlassPrefs.folder(prefs),
            blurPercent = com.supernova.launcher.data.GlassPrefs.folderBlur(prefs),
            animate = Animations.enabled(prefs),
            speed = Animations.factor(prefs),
            keepAboveScreenY = dockTopOnScreen(),
            onRename = { viewModel.renameFolder(folder.id, it) },
            // The title row's overflow: Select apps and Sort, as the folder's
            // long-press has them. Opened by a tap, so modal at once, and the
            // card's touch interceptor closes it on a tap outside it.
            onMenu = menu@{ button ->
                memberMenu?.dismiss()
                // Every row changes the layout, as the long-press menu's
                // locked state has none of them.
                if (com.supernova.launcher.ui.DesktopLock.refused(this@LauncherActivity, viewModel)) return@menu
                val menu = newItemPopup()
                menu.addRow(getString(R.string.select_apps), R.drawable.ic_menu_select_apps) {
                    // The folder closes first: as a focusable window it stays
                    // the IME target even under the dialog, so the checklist's
                    // rename field could never summon the keyboard while it
                    // was up.
                    popup?.dismissForAction(animate = false)
                    showFolderChecklist(folder, reopenAt = anchor)
                }
                menu.addRow(getString(R.string.sort), R.drawable.ic_menu_sort) {
                    // The folder's window covers the activity's, so its
                    // Undo bar shows in the folder's own window.
                    sortFolderWithUndo(folder.id, popup?.contentView, ::applied)
                }
                addMoveToDrawerRow(menu, folder) { popup?.dismissForAction(animate = false) }
                drag.activeItemPopup = menu
                menu.show(button)
                menu.makeModal()
                memberMenu = menu
            },
            onDismiss = {
                // A shortcut being dragged out of a member's menu closes the
                // card too, and that close is the drag's as well.
                val menuCarried = memberMenu?.let { drag.ownsGestureIn(it.window) } == true
                cardSwipeClose.onCardClosed(
                    SystemClock.uptimeMillis(), carried = popup?.let(drag::ownsGestureIn) == true || menuCarried
                )
                // That menu carries the rest of the gesture, and closes with
                // its drop.
                if (!menuCarried) memberMenu?.dismiss()
                memberMenu = null
                // Closed under a held app or its drag (a home press, Back, a
                // rotation): the rest of that gesture would only ever have
                // come through this card, so it ends here.
                drag.onWindowDismissed(popup)
                activeFolderPopup = null
                activeFolderAdapter = null
                animateWallpaperZoom(0f)
            }
        )
        // Every touch on the card goes through the item gesture first: an
        // app held there, the drag it becomes, and the press that closes its
        // menu once modal, swallowed so it doesn't also launch the app it
        // lands on. A modal menu leaves outside taps to its host (see
        // makeModal), and the card's window is the host here: the activity
        // never sees taps in a folder.
        cardSwipeClose.onCardShown()
        popup?.let { window ->
            window.setTouchInterceptor { _, ev ->
                cardSwipeClose.onTouch(ev.actionMasked)
                drag.routeGesture(ev, window)
            }
        }
        reorder = (popup?.contentView as? ViewGroup)?.let { content ->
            FolderReorderDrag(content, adapter, { viewModel.state.value.prefs }) { order ->
                viewModel.reorderFolder(folder.id, order)
            }
        }
        activeFolderPopup = popup
        activeFolderAdapter = adapter
    }

    // The folder-popup Edit checklist: every visible app, checked = member.
    // Only a checklist opened inside the folder returns to the card.
    private fun showFolderChecklist(folder: LauncherItem, reopenAt: View? = null) {
        val apps = viewModel.visibleApps()
        if (apps.isEmpty()) return
        fun keyOf(pkg: String?, cls: String?, serial: Long) = "$serial/$pkg/$cls"
        val memberByKey = HashMap<String, LauncherItem>()
        // App icons only. A pinned shortcut carries its app's package and
        // class, and ticked the app as if it were in the folder - unticking
        // it then took the shortcut out.
        viewModel.folderMembers(folder.id).filter { it.itemType == ItemType.APP }.forEach { member ->
            memberByKey.putIfAbsent(keyOf(member.packageName, member.className, member.userSerial), member)
        }
        val checked = apps
            .map { keyOf(it.packageName, it.className, it.userSerial) in memberByKey }
            .toBooleanArray()

        val checklist = com.supernova.launcher.ui.AppChecklist(
            this, apps, checked.copyOf(), viewModel.appCatalog()::iconFor, LaunchableApp::label
        )
        checklist.show(shownFolderName(folder.label)) { ticks ->
            val added = ArrayList<LaunchableApp>()
            val removed = HashSet<String>()
            apps.forEachIndexed { index, app ->
                val member = memberByKey[keyOf(app.packageName, app.className, app.userSerial)]
                when {
                    ticks[index] && member == null -> added += app
                    !ticks[index] && member != null -> removed += member.id
                }
            }
            val changed = added.isNotEmpty() || removed.isNotEmpty()
            val before = viewModel.folderMembers(folder.id)
            if (changed) viewModel.applyFolderChecklist(folder.id, added, removed)
            if (reopenAt != null) reopenAfterChecklist(folder.id, reopenAt, before.takeIf { changed })
        }
    }

    private fun reopenAfterChecklist(folderId: String, anchor: View, before: List<LauncherItem>?) {
        lifecycleScope.launch {
            if (before != null) {
                withTimeoutOrNull(FOLDER_SAVE_WAIT_MS) {
                    viewModel.state.first { viewModel.folderMembers(folderId) != before }
                } ?: return@launch
            }
            // Let the dialog release its window before opening the card.
            binding.root.post {
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@post
                val current = viewModel.state.value.model.items.firstOrNull {
                    it.id == folderId && it.itemType == ItemType.FOLDER
                } ?: return@post
                if (viewModel.folderMembers(folderId).isEmpty()) return@post
                val target = anchor.takeIf { it.isAttachedToWindow } ?: binding.workspacePager
                showFolderPopup(target, current)
            }
        }
    }

    // Where a member taken out of a folder goes: the folder's page. A docked
    // folder's page is left over from before it was docked and may be gone,
    // so its members land on the page in view instead.
    private fun pageForFolderMembers(folder: LauncherItem): Int {
        val lastPage = (viewModel.state.value.model.pageCount - 1).coerceAtLeast(0)
        val page = if (folder.container == ContainerType.DOCK) {
            workspaceAdapter.realPage(binding.workspacePager.currentItem)
        } else {
            folder.page
        }
        return page.coerceIn(0, lastPage)
    }

    // A drawer folder card's tiles: its apps as transient APP items, and the
    // folders inside it as FOLDER items, each put in held by its item id.
    private fun drawerFolderItems(
        group: DrawerGroup,
        members: List<LaunchableApp>,
        held: MutableMap<String, DrawerGroup>
    ): List<LauncherItem> = viewModel.drawerFolderContents(group, members).map { pick ->
        when (pick) {
            is com.supernova.launcher.data.GroupPick.App -> pick.app.let { app ->
                LauncherItem(
                    id = viewModel.memberKey(pick),
                    itemType = ItemType.APP,
                    label = app.label,
                    packageName = app.packageName,
                    className = app.className,
                    userSerial = app.userSerial,
                    // The drawer entry's Hide label, which its tile in the
                    // drawer honours, as the member's own (#493).
                    appEdit = com.supernova.launcher.data.AppOverride(hideLabel = true).takeIf { app.hideLabel }
                )
            }
            is com.supernova.launcher.data.GroupPick.Folder -> {
                val id = viewModel.memberKey(pick)
                held[id] = pick.group
                LauncherItem(
                    id = id, itemType = ItemType.FOLDER, label = pick.group.name, hideLabel = pick.group.hideLabel
                )
            }
        }
    }

    // Drawer folders (FOLDER-type groups): the same popup chrome fed from
    // LaunchableApps via transient items - nothing here touches the model.
    private fun showDrawerFolderPopup(anchor: View, group: DrawerGroup, members: List<LaunchableApp>) {
        val prefs = viewModel.state.value.prefs
        // Its apps, and the drawer folders inside it (#229) as folder tiles.
        val held = HashMap<String, DrawerGroup>()
        val items = drawerFolderItems(group, members, held)
        var reorder: FolderReorderDrag? = null
        var popup: android.widget.PopupWindow? = null
        // An app's menu open over the card, if any: it closes with the card.
        var memberMenu: SupernovaPopupMenu? = null
        // The group's name as of now: a rename typed into the title is saved
        // as the popup closes, which Edit does before opening the checklist.
        var groupName = group.name
        val adapter = FolderMemberAdapter(
            appCatalog = viewModel.appCatalog(),
            showLabels = prefs.folderLabels,
            labelPrefs = prefs,
            iconScale = if (prefs.folderMatchDesktop) prefs.iconScale else prefs.folderIconScale,
            onClick = { item ->
                // A folder inside opens in this card's place; Back then
                // closes it, not back to this one.
                val child = held[item.id]
                if (child != null || viewModel.state.value.prefs.folderCloseOnLaunch) popup?.dismissForAction()
                child?.let { showDrawerFolderPopup(anchor, it, viewModel.drawerFolderApps(it)) }
                item.toLaunchableApp()?.let { launchApp(it) }
            },
            // As in a home folder, a drag reorders inside the card and
            // carries the drawer item to the home screen past its edge. The
            // card is its own window, so the gesture's touches come in
            // through its interceptor (below), not dispatchTouchEvent.
            onLongPress = { memberView, item ->
                // A folder inside: the drawer folder's menu, and a drag of
                // it to the home screen.
                held[item.id]?.let { child ->
                    val apps = viewModel.drawerFolderApps(child)
                    val payload = DragPayload.DrawerFolder(child, apps)
                    val draggable = viewModel.drawerFolderHasContent(child)
                    drag.arm(memberView, payload, window = popup, draggable = draggable) {
                        showDrawerFolderMenu(memberView, child, apps).also { memberMenu = it }
                    }
                }
                item.toLaunchableApp()?.let { app ->
                    drag.arm(memberView, DragPayload.DrawerApp(app), window = popup) {
                        showDrawerItemMenu(memberView, app, source = popup).also { memberMenu = it }
                    }
                }
                reorder?.let(drag::armWindowDrag)
            }
        )
        adapter.onFolderTouched = { item, down ->
            folderPopup.onFolderTouched(held[item.id]?.members?.size ?: 0, down)
        }
        // A folder inside has the drawer folder's own menu, not an app's.
        adapter.actions = { _, item -> drawerFolderMemberActions(item, held, popup) }
        adapter.decorateIcon = { icon, member ->
            itemIcons.withBadge(icon, member)
        }
        val heldIcons = HashMap<String, android.graphics.drawable.Drawable>()
        adapter.shortcutIcon = { member ->
            held[member.id]?.let { child ->
                heldIcons.getOrPut(member.id) {
                    itemIcons.drawerFolderIcon(child, viewModel.drawerFolderApps(child), nested = false)
                }
            }
        }
        popup = folderPopup.show(
            anchor = anchor,
            title = group.name,
            members = items,
            adapter = adapter,
            columnsOverride = prefs.folderColumns,
            mode = prefs.folderMode,
            scroll = prefs.folderScroll,
            surfaceColor = com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.FOLDER).surface,
            textColor = com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.FOLDER).text,
            cornerRadiiDp = com.supernova.launcher.ui.theme.Styles.resolve(this, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.FOLDER).cornerRadiiDp,
            showTitle = prefs.folderShowName,
            showCount = prefs.folderShowCount,
            shadow = prefs.folderShadow,
            glass = com.supernova.launcher.data.GlassPrefs.folder(prefs),
            blurPercent = com.supernova.launcher.data.GlassPrefs.folderBlur(prefs),
            animate = Animations.enabled(prefs),
            speed = Animations.factor(prefs),
            onRename = { newName -> groupName = viewModel.renameGroup(group, newName) },
            onMenu = {
                // The group editor rewrites the members pref; the drawer
                // rebuilds from the emission, so close the stale popup.
                popup?.dismissForAction(animate = false)
                // Titled with the name it has now: a rename in the title may
                // not be stored yet.
                showDrawerGroupChecklist(group, groupName)
            },
            onDismiss = {
                // A menu a shortcut is being dragged out of carries the rest
                // of that gesture, and closes with its drop.
                memberMenu?.takeUnless { drag.ownsGestureIn(it.window) }?.dismiss()
                memberMenu = null
                // Closed under a held app or its drag (a home press, Back, a
                // rotation): the rest of that gesture would only ever have
                // come through this card, so it ends here.
                drag.onWindowDismissed(popup)
                activeFolderPopup = null
                activeFolderAdapter = null
                // The drawer sheet is usually still open underneath; only
                // release the wallpaper zoom when it isn't.
                if (!drawer.isExpanded) animateWallpaperZoom(0f)
            }
        )
        // Every touch on the card goes through the item gesture first: an
        // app held there, the drag it becomes, and the press that closes its
        // menu once modal (without also launching the app it lands on).
        popup?.let { window -> window.setTouchInterceptor { _, ev -> drag.routeGesture(ev, window) } }
        reorder = drawerFolderDrag(popup, adapter, group)
        activeFolderPopup = popup
        activeFolderAdapter = adapter
    }

    private fun drawerFolderDrag(
        popup: android.widget.PopupWindow?,
        adapter: FolderMemberAdapter,
        group: DrawerGroup
    ): FolderReorderDrag? {
        val content = popup?.contentView as? ViewGroup ?: return null
        return FolderReorderDrag(content, adapter, { viewModel.state.value.prefs }) { order ->
            viewModel.reorderDrawerFolder(group.id, order)
        }
    }

    // Full screen over the desktop, the search window keeps it faded as the
    // drawer does; the feed hides it already when search opens there.
    private fun holdHomeUnderSearch(fullScreen: Boolean) {
        if (fullScreen && !(::feed.isInitialized && feed.isOpen)) drawer.holdHomeForSearch(true)
    }

    // A drawer tab held, or tapped while it shows. A group tab: Add to Home (a
    // copy as a home folder), Select apps, Edit (its page in Settings > Drawer
    // groups), and Group settings (the Drawer groups list). The All tab: its
    // hidden apps, shown in its list for a moment (Show hidden apps) or
    // picked (Hide apps), and Group settings. Handed back so a drag of the
    // tab can close it.
    private fun showDrawerTabMenu(anchor: View, group: DrawerGroup?): SupernovaPopupMenu {
        drawer.hideKeyboardIfShowing()
        val menu = newItemPopup()
        if (group == null) {
            // Says what it will do: shown, the hidden apps go back out of sight.
            if (drawer.hiddenAppsShown) {
                menu.addRow(getString(R.string.hide_hidden_apps), R.drawable.ic_menu_hide) { drawer.toggleHiddenApps() }
            } else {
                menu.addRow(getString(R.string.show_hidden_apps), R.drawable.ic_menu_show) { drawer.toggleHiddenApps() }
            }
            menu.addRow(getString(R.string.hide_apps), R.drawable.ic_menu_hide) { showHiddenAppsChecklist() }
        } else {
            // Same rows, same order as a drawer folder's menu (#241).
            addGroupToHomeRow(menu, group, viewModel.appsInGroup(group))
            menu.addRow(getString(R.string.select_apps), R.drawable.ic_menu_select_apps) {
                showDrawerGroupChecklist(group)
            }
            menu.addRow(getString(R.string.edit), R.drawable.ic_menu_edit) { openDrawerGroupSettings(group.id) }
        }
        menu.addRow(getString(R.string.group_settings), R.drawable.ic_menu_settings) { openDrawerGroupSettings(null) }
        // Tracked as the item menus are, so back and home close it.
        drag.activeItemPopup = menu
        menu.show(anchor)
        return menu
    }

    // Settings > Drawer groups, on the group's own page (by its id), or the list.
    private fun openDrawerGroupSettings(group: String?) {
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_DRAWER_GROUP, group.orEmpty())
        )
    }

    // Settings' Hidden apps picker, from the All tab's menu.
    private fun showHiddenAppsChecklist() {
        val apps = viewModel.state.value.apps
        val checked = apps.map { viewModel.isAppHidden(it) }.toBooleanArray()
        val checklist = com.supernova.launcher.ui.AppChecklist(
            this, apps, checked.copyOf(), viewModel.appCatalog()::iconFor, LaunchableApp::label
        )
        checklist.show(getString(R.string.hidden_apps)) { ticks ->
            apps.indices.filter { ticks[it] != checked[it] }.forEach { viewModel.setAppHidden(apps[it], ticks[it]) }
        }
    }

    private fun showDrawerGroupChecklist(group: DrawerGroup, name: String? = null) {
        // A folder on the personal list offers no work apps while they have
        // their own tab.
        val personalOnly = group.type == com.supernova.launcher.data.DrawerGroupType.FOLDER && viewModel.workTabActive()
        val apps = if (personalOnly) viewModel.personalApps() else viewModel.visibleApps()
        com.supernova.launcher.ui.GroupChecklist(this, viewModel, itemIcons).show(group, apps, name)
    }

    private fun shortcutsFor(packageName: String, userSerial: Long): List<ShortcutInfo> {
        val launcherApps = getSystemService(LauncherApps::class.java) ?: return emptyList()
        val user = viewModel.appCatalog().userForSerial(userSerial) ?: Process.myUserHandle()
        val query = LauncherApps.ShortcutQuery()
            .setPackage(packageName)
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )

        return runCatching {
            launcherApps.getShortcuts(query, user) ?: emptyList()
        }.getOrElse { emptyList() }
    }

    private val desktopLocked: Boolean
        get() = viewModel.state.value.prefs.desktopLocked

    // ---- LiveDragController.Host: what the drag engine asks of the activity
    // beyond the functions above that it shares with the rest of the screen.

    override val drawerExpanded: Boolean
        get() = ::drawer.isInitialized && drawer.isExpanded

    // The dock's top on screen, which a folder card opened over the home
    // screen stays above: none with the dock hidden or the drawer over it.
    private fun dockTopOnScreen(): Int? {
        val dock = binding.dockBar
        if (!dock.isShown || dock.height == 0 || drawerExpanded) return null
        return IntArray(2).also(dock::getLocationOnScreen)[1]
    }

    override fun onGestureDown(ev: MotionEvent) {
        menuTouchX = ev.x
    }

    // Release the hierarchy under a drag that has just begun: the anchor
    // drops its press, the pager or list under it never reads the movement
    // as a scroll, and the gesture detector, which saw the same down, lets
    // go too.
    override fun cancelTouchesBelow(cancel: MotionEvent) {
        super.dispatchTouchEvent(cancel)
        gestureDetector.onTouchEvent(cancel)
    }

    override fun exitEditMode() {
        if (::editMode.isInitialized && editMode.isOpen) editMode.exit()
    }

    override fun dockIconTopInsetPx(): Int = dp(DOCK_SLOT_PADDING_V_DP + DOCK_ITEM_PADDING_V_DP)

    override fun desktopIconBasePx(): Int = dp(ICON_BASE_DP)

    override fun isSettling(itemId: String): Boolean = drag.isSettling(itemId)

    // False when the drop can't be taken: the picture then flies back.
    override fun canMergeIntoDock(payload: DragPayload, rank: Int): Boolean =
        dockMergeItem(payload, preview = true)?.let {
            com.supernova.launcher.data.DockFolders.target(viewModel.state.value.model, it, rank)
        } != null

    // The item a dock merge drops: the dragged one, or a new one for an app
    // or shortcut from the drawer. preview: only asking, so a shortcut isn't
    // pinned yet.
    private fun dockMergeItem(payload: DragPayload, preview: Boolean): LauncherItem? = when (payload) {
        is DragPayload.ExistingItem -> viewModel.state.value.model.items.firstOrNull { it.id == payload.itemId }
        is DragPayload.DrawerApp -> LauncherItem(
            id = java.util.UUID.randomUUID().toString(),
            itemType = ItemType.APP,
            container = ContainerType.DOCK,
            label = payload.app.label,
            packageName = payload.app.packageName,
            className = payload.app.className,
            userSerial = payload.app.userSerial
        )
        is DragPayload.DrawerShortcut -> {
            val shortcut = if (preview) null else shortcutItem(payload)
            LauncherItem(
                id = java.util.UUID.randomUUID().toString(),
                itemType = ItemType.SHORTCUT,
                container = ContainerType.DOCK,
                label = payload.label,
                packageName = shortcut?.owner?.packageName ?: payload.packageName,
                className = shortcut?.owner?.className,
                shortcutId = payload.shortcutId,
                userSerial = shortcut?.owner?.userSerial ?: payload.userSerial,
                iconBase64 = shortcut?.iconBase64
            )
        }
        else -> null
    }

    override fun handleDropToDock(payload: DragPayload, rank: Int, merge: Boolean): Boolean {
        if (desktopLocked) return false
        if (merge && canMergeIntoDock(payload, rank)) {
            dockMergeItem(payload, preview = false)?.let { viewModel.mergeIntoDock(it, rank) }
            return true
        }
        when (payload) {
            is DragPayload.ExistingItem -> {
                // A folder's app on a docked folder, its own included, can't
                // trade places with it - a folder goes into no folder - and
                // the move leaves both where they are.
                val model = viewModel.state.value.model
                val count = viewModel.state.value.prefs.dockCount
                if (LauncherRepository.movedToDock(model, payload.itemId, rank, count) === model) return false
                viewModel.moveItemToDock(payload.itemId, rank)
            }
            is DragPayload.DrawerApp, is DragPayload.DrawerShortcut, is DragPayload.DrawerFolder -> {
                // A drawer folder with none of its apps showing, nor any
                // inside its folders, has nothing to put there.
                if (payload is DragPayload.DrawerFolder && !viewModel.drawerFolderHasContent(payload.group)) {
                    return false
                }
                val page = workspaceAdapter.realPage(binding.workspacePager.currentItem)
                // A new item onto an occupied slot sends that icon to the
                // home screen, which needs a free cell somewhere.
                val model = viewModel.state.value.model
                if (DockWidgets.covers(model, rank)) return false
                val occupied = model.items.any { it.container == ContainerType.DOCK && it.rank == rank }
                if (occupied && (0 until model.pageCount).none { viewModel.firstFreeWorkspaceCell(it) != null }) {
                    Toast.makeText(this, R.string.no_room_anywhere, Toast.LENGTH_SHORT).show()
                    return false
                }
                when (payload) {
                    is DragPayload.DrawerApp -> viewModel.addAppToDock(payload.app, rank, page)
                    is DragPayload.DrawerShortcut -> {
                        val item = shortcutItem(payload)
                        viewModel.addShortcutToDock(item.owner, payload.shortcutId, payload.label, item.iconBase64, rank, page)
                    }
                    is DragPayload.DrawerFolder -> viewModel.addFolderToDock(payload.group, payload.apps, rank, page)
                    else -> Unit
                }
            }
            is DragPayload.NewWidget -> {
                val state = viewModel.state.value
                val widget = LauncherItem(
                    id = "", itemType = ItemType.WIDGET, spanX = payload.spanX, spanY = payload.spanY
                )
                if (DockWidgets.place(state.model, widget, rank, state.prefs.dockCount) == null) return false
                widgets.bind(payload.info, WidgetController.Target.Dock(rank, payload.spanX))
            }
            is DragPayload.NewShortcut -> return false
        }
        return true
    }

    override fun state(): LauncherUiState = viewModel.state.value

    // A home or dock item's icon with its badge. An app's icon, or a
    // folder's member, still to be rendered is left out (an app's draws
    // nothing yet), rendered on the icon thread, and `onLate` runs on the
    // main thread once it is in. A bind used to render it right there.
    private fun itemIcon(item: LauncherItem, onLate: () -> Unit): android.graphics.drawable.Drawable? {
        val app = item.toLaunchableApp()
        val shown = lastItemIcons[item.id]
        val fresh = when (item.itemType) {
            ItemType.FOLDER -> itemIcons.folderPreviewDrawable(item, onLate, pendingAsNull = shown != null)
            ItemType.WIDGET -> getDrawable(R.drawable.ic_widget)
            ItemType.APP -> if (app == null) getDrawable(R.drawable.ic_supernova) else appItemIcon(item, app, onLate)
            ItemType.SHORTCUT -> when (val look = itemIcons.shortcutLook(item, onLate)) {
                null -> null
                else -> look.icon ?: app?.let { appItemIcon(item, it, onLate) } ?: getDrawable(R.drawable.ic_supernova)
            }
        }
        // While a late icon renders, the item keeps the picture it last
        // showed: a page built again blanked its icons until they came
        // back, which read as the home screen reloading (#292).
        return badgedItemIcon(item, fresh?.also { lastItemIcons[item.id] = it } ?: shown)
    }

    private fun badgedItemIcon(
        item: LauncherItem,
        icon: android.graphics.drawable.Drawable?
    ): android.graphics.drawable.Drawable? =
        if (item.itemType == ItemType.FOLDER) {
            val count = itemIcons.folderBadgeCount(item)
            if (count > 0 && icon != null) itemIcons.badgeDrawable(icon, count) else icon
        } else {
            itemIcons.withBadge(icon, item)
        }

    // Each home and dock item's last icon (before its badge), by item id.
    private val lastItemIcons = HashMap<String, android.graphics.drawable.Drawable>()

    // An item view's icon drawn again where it is (a badge moved).
    private fun redrawItemView(view: View, item: LauncherItem) {
        if (item.itemType == ItemType.WIDGET) return
        runCatching { ItemIconBinding.bind(view) }.getOrNull()?.let { redrawItemIcon(it, item) }
    }

    // The dock's views for these items redrawn in place; false when one of
    // them isn't found, for the caller to build the dock again.
    private fun redrawDockItems(items: List<LauncherItem>): Boolean {
        val wanted = items.associateBy { it.id }
        val found = HashSet<String>()
        fun walk(view: View) {
            wanted[view.getTag(R.id.tag_item_id)]?.let {
                redrawItemView(view, it)
                found += it.id
                return
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) walk(view.getChildAt(index))
        }
        walk(binding.dockBar)
        return found.size == wanted.size
    }

    // A placed app's icon from the cache (its Large copy for a Large icon),
    // or null with the render queued.
    private fun appItemIcon(
        item: LauncherItem,
        app: LaunchableApp,
        onLate: () -> Unit
    ): android.graphics.drawable.Drawable? {
        val catalog = viewModel.appCatalog()
        val large = item.isLargeIcon
        return catalog.cachedIcon(app, item.appEdit, large) ?: run {
            com.supernova.launcher.data.IconThread.renderAll(
                listOf { catalog.iconFor(app, item.appEdit, large) }, onLate
            )
            null
        }
    }

    // A late icon is in: drawn on the view, if it still shows this item.
    private fun redrawItemIcon(binding: ItemIconBinding, item: LauncherItem) {
        if (binding.root.getTag(R.id.tag_item_id) != item.id) return
        binding.icon.setImageDrawable(itemIcon(item) {})
        // A badge moved: its count is said with the name.
        binding.root.redescribeIcon(binding.icon.drawable)
    }

    override fun viewForItem(item: LauncherItem): View {
        if (item.itemType == ItemType.WIDGET) {
            return widgets.buildWidgetView(item).also { itemMoves.attachWidget(it, item.id) }
        }

        val iconBinding = ItemIconBinding.inflate(LayoutInflater.from(this))
        com.supernova.launcher.ui.PressScale.attachIcon(iconBinding.icon)
        // Icons not rendered yet draw in once they are, off the main thread.
        iconBinding.icon.setImageDrawable(itemIcon(item) { redrawItemIcon(iconBinding, item) })

        val prefs = viewModel.state.value.prefs
        val override = viewModel.overrideFor(item)
        val inDock = item.container == ContainerType.DOCK
        val labelsOn = if (inDock) prefs.dockLabels else prefs.showLabels
        // An item's own Hide label (a folder's, or an app or shortcut's
        // Edit) hides the text, not its place: on the home screen the label
        // is laid out unseen, so the icon stays level with its row (#630).
        // The dock keeps its own: an app's goes, a folder's stays blank.
        val ownHidden = override?.hideLabel == true
        val hiddenHere = ownHidden || item.hideLabel
        if (inDock) {
            // The dock splits a fixed width dockCount ways, so scaleX/scaleY
            // here drew outside the slot and was clipped by it. Sizing the box
            // instead means the column measures what it draws, and the dock
            // grows to fit rather than shaving the icon's top and bottom off.
            val box = dockIconBoxPx(prefs)
            iconBinding.icon.updateLayoutParams { width = box; height = box }
            // Icons align across the row while labels grow downward, so a
            // wrapped label doesn't push its own icon out of line.
            iconBinding.root.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            iconBinding.root.setPadding(0, dp(DOCK_ITEM_PADDING_V_DP), 0, dp(DOCK_ITEM_PADDING_V_DP))
        } else {
            // Sized, not scaled, for the dock's reason: scaleX/scaleY drew a
            // big icon out past its box, where the item's padding cut it
            // square and the label, drawn after it, covered its bottom. The
            // item now measures what it draws, so the label sits below the
            // icon at any size. The label fills the item, which the page's
            // canvas widens to its cell (WorkspaceCanvas), so it runs the
            // cell's width, whatever the icon's size. A large icon's box is
            // twice the size, over its 2x2 cells.
            val box = desktopIconBoxPx(prefs) * iconSpan(item)
            iconBinding.icon.updateLayoutParams { width = box; height = box }
        }
        val displayLabel = override?.customLabel ?: item.label
        iconBinding.label.text = if (inDock) override?.customLabel ?: item.shownLabel else displayLabel
        LabelStyler.apply(
            iconBinding.label, prefs, onWallpaper = true,
            context = if (inDock) com.supernova.launcher.ui.LabelContext.DOCK
            else com.supernova.launcher.ui.LabelContext.DESKTOP
        )
        iconBinding.label.visibility = when {
            !labelsOn -> View.GONE
            inDock -> if (ownHidden) View.GONE else View.VISIBLE
            hiddenHere -> View.INVISIBLE
            else -> View.VISIBLE
        }
        if (!inDock) iconBinding.root.setTag(R.id.tag_icon_fit, desktopIconFit(iconBinding, prefs))
        // Announce what the icon actually is, and its badge's count; the
        // label may be hidden.
        iconBinding.root.describeIcon(displayLabel, item.itemType == ItemType.FOLDER, iconBinding.icon.drawable)
        iconBinding.icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        // The workspace adapter tags its children the same way; the dock has
        // no adapter, and the settle reveal looks items up by this tag.
        iconBinding.root.setTag(R.id.tag_item_id, item.id)
        // A bound icon swipe is invisible otherwise; the mark rides as the
        // icon's foreground so it costs no layout and can't move the label.
        // A swipe-to-open folder has a swipe too.
        iconBinding.icon.foreground =
            if (prefs.iconSwipeIndicator && (item.swipeAction != null || item.swipeActionDown != null || item.swipeToOpen)) {
                com.supernova.launcher.ui.SwipeIndicatorDrawable(
                    resources.displayMetrics.density,
                    LabelStyler.parseColor(prefs.labelColor, getColor(R.color.onWallpaper))
                )
            } else {
                null
            }

        val swipeToOpen = item.itemType == ItemType.FOLDER && item.swipeToOpen
        iconBinding.root.setOnClickListener {
            if (swipeToOpen) launchFolderFirstItem(item, it) else launchItem(item, it)
        }
        iconBinding.root.setOnLongClickListener { v ->
            if (liftPageFromItem(v, item)) return@setOnLongClickListener true
            drag.arm(v, DragPayload.ExistingItem(item.id)) { showWorkspaceItemMenu(v, item) }
            true
        }
        // A swipe-to-open folder's tap opens its first app instead.
        if (item.itemType == ItemType.FOLDER && !swipeToOpen) {
            iconBinding.root.onTouched = { down -> onFolderTouched(item, down) }
        }
        attachIconSwipe(iconBinding.root, item)
        itemMoves.attach(iconBinding.root, item.id)
        if (swipeToOpen) {
            // A tap no longer opens it, so a screen reader gets the swipe as
            // an action of its own.
            ViewCompat.addAccessibilityAction(iconBinding.root, getString(R.string.open_folder)) { view, _ ->
                showFolderPopup(view, item)
                true
            }
        }

        return iconBinding.root
    }

    // How a desktop icon shrinks into a cell smaller than it needs, which the
    // page's canvas decides: icon, label and padding by the same scale, and
    // the label on one line, so icons in a dense grid stay clear of their
    // neighbours. Scale 1 puts it back as bound.
    private fun desktopIconFit(iconBinding: ItemIconBinding, prefs: LauncherPrefs): WorkspaceCanvas.IconFit {
        val textPx = iconBinding.label.textSize
        val linePx = iconBinding.label.lineHeight
        val lines = iconBinding.label.maxLines
        val pad = iconBinding.root.paddingTop
        val gap = resources.getDimensionPixelSize(R.dimen.icon_label_gap)
        val box = desktopIconBoxPx(prefs)
        return WorkspaceCanvas.IconFit(box, pad) { size, cellIcon, room ->
            iconBinding.icon.updateLayoutParams { width = size; height = size }
            val scale = (cellIcon / box.toFloat()).coerceAtMost(1f)
            fitDesktopLabel(iconBinding.label, textPx * scale, linePx, lines, (room - gap).coerceAtLeast(0))
        }
    }

    // The label under a fitted desktop icon. The icon has taken its size
    // from the Icon size bar alone (#383), and the label keeps its own size
    // beside it (`sizePx`), shrunk only by the scale a cell too small for the
    // icon shrank the grid's icons by, as the Settings preview draws it.
    // Squeezed into what the icon left of a short cell, it went down to 60%
    // under big icons (#494). It wraps only where two lines fit.
    private fun fitDesktopLabel(label: android.widget.TextView, sizePx: Float, linePx: Int, lines: Int, roomPx: Int) {
        if (label.isGone || linePx <= 0) return
        if (label.textSize != sizePx) label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx)
        val wanted = if (roomPx >= linePx * 2) lines else 1
        if (label.maxLines != wanted) label.maxLines = wanted
    }

    // Whether the home search bar opens the search window rather than the
    // drawer: in Window style, or where the drawer's field can't be typed
    // in (hidden, or handing its taps to the search window) (#520).
    private fun homeBarOpensSearchWindow(prefs: LauncherPrefs): Boolean {
        val drawerBar = SearchBarConfig.decode(prefs.searchBarConfig).drawer
        val drawerTypable = !drawerBar.globalOnTap &&
            com.supernova.launcher.ui.DrawerBarPlacement.fromConfig(drawerBar) !=
            com.supernova.launcher.ui.DrawerBarPlacement.HIDDEN
        return prefs.searchWindowMode == com.supernova.launcher.data.SearchWindowMode.WINDOW || !drawerTypable
    }

    private fun showWallpaperSources() {
        val sources = listOf(R.string.wallpaper_apps, R.string.photo_from_gallery, R.string.wallpaper_from_files)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.home_action_wallpaper)
            .setItems(sources.map(::getString).toTypedArray()) { _, which ->
                runLogged("open wallpaper picker") {
                    when (sources[which]) {
                        R.string.wallpaper_apps -> startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
                        R.string.photo_from_gallery -> pickWallpaperPhotoLauncher.launch(
                            PickVisualMediaRequest(
                                mediaType = PickVisualMedia.ImageOnly,
                                defaultTab = PickVisualMedia.DefaultTab.AlbumsTab
                            )
                        )
                        R.string.wallpaper_from_files -> pickWallpaperFileLauncher.launch(arrayOf("image/*"))
                    }
                }.onFailure { Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show() }
            }
            .showTracked()
    }

    // The picked image opens in Super Launcher's own crop screen, which asks
    // whether it goes on the home screen, the lock screen or both. With the
    // wallpaper scrolling it is told where the home page sits across it, so
    // the home page shows what is framed.
    private fun openWallpaperCrop(uri: android.net.Uri) {
        val state = viewModel.state.value
        val mode = WallpaperScrollMode.fromPrefs(state.prefs)
        val pages = workspaceAdapter.realPageCount
        val homePage = state.model.defaultPage.coerceIn(0, (pages - 1).coerceAtLeast(0))
        val intent = Intent(this, WallpaperCropActivity::class.java)
            .setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (mode != WallpaperScrollMode.OFF) {
            intent.putExtra(WallpaperCropActivity.EXTRA_HOME_OFFSET, mode.offset(homePage.toFloat(), pages))
        }
        runLogged("open wallpaper crop") { startActivity(intent) }
            .onFailure { Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show() }
    }

    // Per-icon swipe: a short vertical flick on the icon runs its bound app
    // (up and down independently), while taps and long-presses keep working
    // through the normal listeners. `inFolder` is set for an app in an open
    // folder (#224) and runs just before the action (the folder's close on
    // launch).
    // `openFolder` opens a swipe-to-open folder inside an open folder, which
    // replaces that folder's card instead of opening from the tile.
    private fun attachIconSwipe(
        view: View,
        item: LauncherItem,
        openFolder: ((LauncherItem) -> Unit)? = null,
        inFolder: (() -> Unit)? = null
    ) {
        // A swipe-to-open folder's swipe up is its own: it opens the folder,
        // whatever swipe-up action it still holds.
        val opensOnSwipe = item.itemType == ItemType.FOLDER && item.swipeToOpen
        val claimsUp = opensOnSwipe || item.swipeAction != null
        val claimsDown = item.swipeActionDown != null
        if (!claimsUp && !claimsDown) return
        var startY = 0f
        var startX = 0f
        // The swipe ran: the rest of the stream is the icon's, so the lift
        // can't also tap it.
        var swiped = false
        val hold = inFolder?.let { FolderTileSwipeHold(view, claimsUp, claimsDown) }
        view.setOnTouchListener { v, event ->
            // In an open folder the grid is held off until the finger has
            // gone one way.
            hold?.onTouch(v, event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    startX = event.rawX
                    swiped = false
                    // An open folder's window never feeds the home detector
                    // or the drawer pull.
                    if (hold == null) claimHomeSwipe(claimsUp, claimsDown)
                }
                // Decided as the finger crosses the home swipe's distance,
                // not on the lift: waiting for the lift needed twice that
                // distance, and a short flick still inside the icon read
                // as a tap, a slow one as a long-press.
                // The lift too, for a flick whose last move fell just short.
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (!swiped) {
                    val up = iconSwipeAt(event.rawX - startX, startY - event.rawY, claimsUp, claimsDown)
                    if (up != null) {
                        swiped = true
                        if (up && opensOnSwipe && openFolder != null) {
                            cancelIconPress(v, event)
                            nudgeIcon(v, up = true, atRest = true) { openFolder(item) }
                        } else {
                            runIconSwipe(v, event, item, up, inFolder)
                        }
                    }
                }
            }
            swiped
        }
    }

    // The lift's swipe on an icon: true up, false down, null for neither.
    // dy is the finger's rise.
    // The home swipes' own distance (HomeGestureDetector.minSwipeDistance).
    private fun iconSwipeAt(dx: Float, dy: Float, claimsUp: Boolean, claimsDown: Boolean): Boolean? {
        val min = gestureDetector.minSwipeDistance
        return when {
            claimsUp && dy >= min && dy > abs(dx) -> true
            claimsDown && -dy >= min && -dy > abs(dx) -> false
            else -> null
        }
    }

    private fun claimHomeSwipe(claimsUp: Boolean, claimsDown: Boolean) {
        // Both the icon's listener and the home detector decide on the same
        // lift, so the icon claims the directions it binds - otherwise one
        // swipe ran the icon's action AND the home binding. dispatchTouchEvent
        // feeds the detector before the press reaches the icon, so this lands
        // after the detector has cleared the flags for this gesture.
        gestureDetector.suppressSwipe(up = claimsUp, down = claimsDown)
        // The drawer pull arms on the same down, before the press reaches the
        // icon, and takes the stream once the finger rises past the slop:
        // every icon's swipe up went to the drawer while a swipe up opens it.
        // The icon takes it back.
        if (claimsUp) drawerPullArmed = false
    }

    // The rest of the stream never reaches the icon's own handler, so its
    // press state and pending long-press are cancelled by hand; a folder
    // opening in place would keep the press.
    private fun cancelIconPress(v: View, event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        v.onTouchEvent(cancel)
        cancel.recycle()
        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    private fun runIconSwipe(
        v: View,
        event: MotionEvent,
        item: LauncherItem,
        up: Boolean,
        inFolder: (() -> Unit)?
    ) {
        val opensOnSwipe = item.itemType == ItemType.FOLDER && item.swipeToOpen
        cancelIconPress(v, event)
        // A folder's own position action is resolved against the swiped icon,
        // its item opening out of it unless the icon sat in a folder card that
        // has just closed.
        val folderItem = com.supernova.launcher.gesture.ActionShortcut
            .decode(if (up) item.swipeAction else item.swipeActionDown)
            ?.takeIf { it.action == GestureAction.LAUNCH_FOLDER_ITEM && item.itemType == ItemType.FOLDER }
        nudgeIcon(v, up, atRest = up && opensOnSwipe) {
            inFolder?.invoke()
            when {
                up && opensOnSwipe -> showFolderPopup(v, item)
                folderItem != null ->
                    launchFolderItem(item, folderItem.payload?.toIntOrNull() ?: 0, v.takeIf { inFolder == null })
                up -> launchSwipeAction(item, item.swipeAction, item.swipeLabel)
                else -> launchSwipeAction(item, item.swipeActionDown, item.swipeLabelDown)
            }
        }
    }

    // The swiped icon moves the way the finger went and the action runs as
    // it gets there (#455), as the reference launcher plays it.
    private fun nudgeIcon(v: View, up: Boolean, atRest: Boolean = false, action: () -> Unit) {
        com.supernova.launcher.ui.IconSwipeNudge.play(v, up, viewModel.state.value.prefs, atRest) {
            // The launcher may have moved on while the icon nudged.
            if (!isFinishing && !isDestroyed) action()
        }
    }

    // A swipe-to-open folder's tap: the first app its window shows, launched
    // from the folder's icon. A folder with nothing to launch opens instead.
    private fun launchFolderFirstItem(folder: LauncherItem, anchor: View) {
        launchFolderItem(folder, 0, anchor)
    }

    // A folder's own swipe: the app at [index] in the order the folder shows.
    // A position it no longer has opens the folder, as the tap above does.
    private fun launchFolderItem(folder: LauncherItem, index: Int, anchor: View?) {
        val member = viewModel.folderMembers(folder.id).getOrNull(index)
        if (member == null) {
            showFolderPopup(anchor ?: binding.root, folder)
            return
        }
        launchItem(member, anchor)
    }

    private fun launchSwipeAction(item: LauncherItem, action: String?, label: String?) {
        action ?: return
        // A launcher-action uri runs through the shared action dispatcher.
        com.supernova.launcher.gesture.ActionShortcut.decode(action)?.let {
            actions.run(it)
            return
        }
        // An intent an app's shortcut screen made (a direct dial, a route).
        if (com.supernova.launcher.ui.CreatedShortcuts.isIntentUri(action)) {
            launchIntentUri(action, null)
            return
        }
        // Shortcut targets are stored "pkg|shortcutId"; anything else is a
        // flattened component, as written before shortcuts were supported.
        // Either carries its app's profile ("@serial"); older ones don't,
        // and open in the swiped icon's.
        val (target, storedSerial) = com.supernova.launcher.data.LaunchTarget.parse(action)
        val serial = storedSerial ?: item.userSerial
        if (target.contains('|')) {
            launchShortcut(target.substringBefore('|'), target.substringAfter('|'), serial)
            return
        }
        val component = ComponentName.unflattenFromString(target) ?: return
        val app = LaunchableApp(component.packageName, component.className, label.orEmpty(), serial)
        launchApp(app)
    }

    override fun onCanvasTap(page: Int, cellX: Int, cellY: Int, workspaceX: Float, workspaceY: Float) {
        // A tap on empty space with a resize frame up only takes the frame
        // down. Here rather than in a click listener swapped onto the canvas
        // while the frame is up: that left the page with no listener once the
        // frame was gone, and a tap no longer closed edit mode.
        if (widgets.dismissResizeFrame()) return
        if (editMode.isOpen) editMode.exit()
    }

    // Empty-home actions: Widgets, Wallpapers, Settings. Page
    // management (add/remove/reorder/default) is the pinch/overview
    // (DESKTOP_PREVIEWS); backup lives in Settings.
    // Empty-space long-press: edit mode (zoomed page, home marker,
    // Wallpapers/Settings chips, peeking add sheet).
    override fun onCanvasLongPress() {
        if (editMode.isOpen) {
            startPageDrag()
            return
        }
        editMode.enter()
    }

    // A long-press on a page in edit mode: the rest of the stream moves the
    // page, so the pager and the canvas let it go.
    private fun startPageDrag() {
        if (com.supernova.launcher.ui.DesktopLock.refused(this, viewModel) || !pageDrag.start()) return
        val now = android.os.SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    // In edit mode a long-press on an icon, folder or widget lifts its page
    // like one on empty space: a page full of icons (an imported layout, say)
    // has no empty spot to hold. True when edit mode took the press.
    private fun liftPageFromItem(view: View, item: LauncherItem): Boolean {
        val taken = ::editMode.isInitialized && editMode.isOpen && !desktopLocked &&
            item.container == ContainerType.WORKSPACE
        // An item on a neighbouring page peeking at the edge doesn't lift the
        // page in view.
        if (taken && item.page == workspaceAdapter.realPage(binding.workspacePager.currentItem)) {
            // The page's picture is drawn as it lifts: without the press
            // highlight still on the held item.
            view.isPressed = false
            view.jumpDrawablesToCurrentState()
            startPageDrag()
        }
        return taken
    }

    // The live view rendering this page, when the pager still has one: with
    // infinite scroll, the copy nearest the one in view.
    private fun attachedPageView(page: Int): View? {
        val recycler = binding.workspacePager.getChildAt(0)
            as? androidx.recyclerview.widget.RecyclerView ?: return null
        return (0 until recycler.childCount)
            .map(recycler::getChildAt)
            .filter { child ->
                val position = recycler.getChildAdapterPosition(child)
                position != androidx.recyclerview.widget.RecyclerView.NO_POSITION &&
                    workspaceAdapter.realPage(position) == page && !workspaceAdapter.isAddPage(position)
            }
            .minByOrNull { kotlin.math.abs(it.left) }
    }

    // The add-page slot's "+" (and a pick from the sheet made on the slot):
    // one page is asked for; the model emission carrying it closes edit mode
    // on the new page and then runs the pick (observeState).
    private fun requestEditAddPage(then: (() -> Unit)?) {
        val page = workspaceAdapter.realPageCount
        if (pendingEditAddPage != null || page >= LauncherRepository.MAX_PAGES ||
            com.supernova.launcher.ui.DesktopLock.refused(this, viewModel)
        ) {
            return
        }
        pendingEditAddPage = PendingEditAddPage(page, then)
        viewModel.addPage()
    }

    override fun onAddPageTap() = requestEditAddPage(then = null)

    // Beside the "+", the slot taps like any page's empty space.
    override fun onAddPageBackgroundTap() {
        if (editMode.isOpen) editMode.exit()
    }

    private fun setupEditMode() {
        pageDrag = com.supernova.launcher.ui.PageDragController(
            binding.root, binding.workspacePager,
            object : com.supernova.launcher.ui.PageDragController.Host {
                override fun pageCount(): Int = workspaceAdapter.realPageCount
                override fun currentPage(): Int = workspaceAdapter.realPage(binding.workspacePager.currentItem)
                override fun pageView(page: Int): View? = attachedPageView(page)
                override fun animationMs(baseMs: Long): Long =
                    Animations.duration(viewModel.state.value.prefs, baseMs)
                override fun commit(from: Int, to: Int, done: () -> Unit) {
                    val before = viewModel.state.value.model
                    viewModel.movePage(from, to)
                    lifecycleScope.launch {
                        withTimeoutOrNull(FOLDER_SAVE_WAIT_MS) { viewModel.state.first { it.model !== before } }
                        binding.workspacePager.setCurrentItem(workspaceAdapter.centerPosition(to), false)
                        editMode.onPageChanged()
                        // The moved pages rebind on the next layout pass.
                        binding.root.postDelayed(done, PAGE_REBIND_WAIT_MS)
                    }
                }
            }
        )
        editMode = com.supernova.launcher.ui.HomeEditController(
            this, binding, viewModel,
            object : com.supernova.launcher.ui.HomeEditController.Host {
                // Read off the pager: the model's page trails a swipe by an
                // emission, and the add-page slot is never in it.
                override fun currentPage(): Int =
                    workspaceAdapter.realPage(binding.workspacePager.currentItem)
                override fun defaultPage(): Int = viewModel.state.value.model.defaultPage
                override fun setDefaultPage(page: Int) = viewModel.setDefaultPage(page)
                override fun openWallpapers() = showWallpaperSources()
                override fun openSettings() {
                    startActivity(Intent(this@LauncherActivity, SettingsActivity::class.java))
                }
                override fun pickWidget(info: AppWidgetProviderInfo) = widgets.onWidgetPicked(info)
                override fun dragWidget(info: AppWidgetProviderInfo, preview: View): Boolean =
                    drag.armWidget(info, preview)
                override fun dragShortcut(target: com.supernova.launcher.ui.ShortcutTarget, icon: View): Boolean =
                    drag.armShortcut(target, icon)
                override fun pickShortcut(target: com.supernova.launcher.ui.ShortcutTarget) =
                    pickShortcutTarget(target)
                override fun cellSizePx(): Pair<Int, Int> = currentCellSizePx()
                override fun grid(): Pair<Int, Int> =
                    viewModel.state.value.prefs.let { it.gridCols to it.gridRows }
                override fun cancelPageDrag() = pageDrag.cancel()
                override fun setAddPageSlot(show: Boolean) =
                    workspaceAdapter.setAddPageSlot(show, binding.workspacePager)
                override fun onAddPage(): Boolean =
                    workspaceAdapter.isAddPage(binding.workspacePager.currentItem)
                override fun addPageFromSlot(then: (() -> Unit)?) = requestEditAddPage(then)
                override fun canRemoveCurrentPage(): Boolean = workspaceAdapter.realPageCount > 1

                private val removal = com.supernova.launcher.ui.PageRemoval(
                    android.view.ViewConfiguration.getDoubleTapTimeout().toLong()
                )

                override fun removeCurrentPage() {
                    // The write can finish before the pager reflects the new page count.
                    if (pendingPageAfterRemoval != null) return
                    removal.request(SystemClock.uptimeMillis()) {
                        val deletion = deleteCurrentPage()
                        lifecycleScope.launch {
                            deletion.join()
                            removal.finished()
                        }
                        true
                    }
                }

                // Follow the previous page, or the next one when removing the first.
                // Offer Undo for pages with content (#215).
                private fun deleteCurrentPage(): kotlinx.coroutines.Job {
                    val page = currentPage()
                    val count = workspaceAdapter.realPageCount
                    val follow = { followRemovedPages(count - 1, (page - 1).coerceAtLeast(0)) }
                    return if (viewModel.workspaceItems(page).isEmpty()) {
                        viewModel.removePage(page, follow)
                    } else {
                        removePageWithUndo(page) { follow() }
                    }
                }
            }
        )
    }

    override fun pickShortcutTarget(target: com.supernova.launcher.ui.ShortcutTarget) = shortcutPlacer.pick(target)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        widgets.onActivityResult(requestCode, resultCode, data)
    }

    // ---- WidgetController.Host

    override val activeResizeFrame: WidgetResizeFrame?
        get() = widgets.activeResizeFrame

    override val feedOpen: Boolean
        get() = ::feed.isInitialized && feed.isOpen

    override fun cancelGesture(cancel: MotionEvent) {
        gestureDetector.onTouchEvent(cancel)
    }

    override fun refreshDock() = renderDock(viewModel.state.value, force = true)

    override fun onWidgetLongPress(view: View, item: LauncherItem) {
        if (liftPageFromItem(view, item)) return
        drag.arm(view, DragPayload.ExistingItem(item.id)) { showWorkspaceItemMenu(view, item) }
    }

    override fun onSearchBarWidgetLongPress(anchor: View) = showSearchBarMenu(anchor)

    // A page's canvas has a new size, so the cell a desktop icon is fitted
    // into has one too. A dock that matches the desktop size draws that
    // fitted icon (#383), so it is built again at the new size; its
    // signature drops the rebuild when the box is unchanged, which also
    // settles the round trip through the dock's own height.
    private fun onCanvasRoomChanged() {
        if (isFinishing || isDestroyed) return
        val state = viewModel.state.value
        // A shorter dock leaves the page taller, which can make the fitted
        // icon a pixel larger again: rounding could otherwise leave the two
        // swapping that pixel back and forth for as long as the home screen
        // is up. A pixel of growth is dropped, so the swap settles on the
        // smaller icon and the dock is never the row that looks a size up.
        val grew = dockIconBoxPx(state.prefs) - drawnDockIconBox
        if (state.prefs.dockMatchDesktop && (grew < 0 || grew > 1)) renderDock(state)
        if (::drawer.isInitialized) drawer.onDesktopRoomChanged()
    }

    override fun onPageBound(canvas: ViewGroup) {
        // In edit mode icons, folders and widgets neither launch, open nor
        // scroll: a tap anywhere on a page closes edit mode, a long-press
        // lifts the page (#348).
        (canvas as? com.supernova.launcher.ui.WorkspaceCanvas)?.let { page ->
            page.itemsInert = { ::editMode.isInitialized && editMode.isOpen }
            page.onPageTap = { event -> sendWallpaperTap(page, event) }
            page.onRoomChanged = { onCanvasRoomChanged() }
        }
        widgets.onPageBound(canvas)
    }

    // Hands a tap on the home screen to the wallpaper (#379). A live
    // wallpaper that takes touches - a KLWP preset, say - hears nothing
    // unless the launcher sends the standard tap command, and its own
    // workaround for a launcher that doesn't (reading the touch screen
    // itself) then also fires under whatever app is on top. The position is
    // the tap's on screen, where the wallpaper draws; the command is the
    // lifted pointer's, as Launcher3 and the reference launcher send it:
    // COMMAND_TAP for the last finger up, COMMAND_SECONDARY_TAP for one of
    // several.
    private fun sendWallpaperTap(page: View, event: MotionEvent) {
        if (!wallpaperTakesTaps()) return
        val token = binding.root.windowToken ?: return
        val onScreen = IntArray(2)
        page.getLocationOnScreen(onScreen)
        val pointer = event.actionIndex
        val command = if (event.actionMasked == MotionEvent.ACTION_UP) {
            android.app.WallpaperManager.COMMAND_TAP
        } else {
            android.app.WallpaperManager.COMMAND_SECONDARY_TAP
        }
        com.supernova.launcher.ui.WallpaperOffsets.command(
            context = this,
            token = token,
            name = command,
            x = onScreen[0] + event.getX(pointer).toInt(),
            y = onScreen[1] + event.getY(pointer).toInt()
        )
    }

    // Only a tap the home screen itself is showing for. Edit mode's own tap
    // closes edit mode, and a tap with a widget's resize frame up takes the
    // frame down (onCanvasTap): the launcher acted on those, so they are not
    // the wallpaper's. The drawer, search, the feed and the previews sit over
    // the page and take its touches themselves, and a swipe that opens one
    // cancels the page's stream mid-gesture - but one that is already coming
    // in as the finger lifts must not slip a tap through underneath it, as
    // the wallpaper's own "direct touch" mode does.
    private fun wallpaperTakesTaps(): Boolean =
        !(::editMode.isInitialized && editMode.isOpen) &&
            widgets.activeResizeFrame == null &&
            !desktopPreviews.isShowing &&
            !(::drawer.isInitialized && drawer.isVisible) &&
            !(::search.isInitialized && search.isOpen) &&
            !feedOpen

    override fun reportWidgetSize(item: LauncherItem, view: View) = widgets.reportWidgetSize(item, view)

    override fun currentCellSizePx(): Pair<Int, Int> {
        val prefs = viewModel.state.value.prefs
        // Mirrors WorkspacePagerAdapter: pages carry the desktopPadding prefs.
        val width = (binding.workspacePager.width.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels) - dp(prefs.desktopPaddingH) * 2
        val height = (binding.workspacePager.height.takeIf { it > 0 }
            ?: resources.displayMetrics.heightPixels) - dp(prefs.desktopPaddingV) * 2
        return max(1, width / max(1, prefs.gridCols)) to max(1, height / max(1, prefs.gridRows))
    }

    companion object {
        private const val LISTENER_REBIND_CHECK_MS = 5000L
        private const val STATE_PAGE = "workspace_page"

        // Every live launcher activity, for closeOtherLaunchers. Main thread
        // only.
        private val liveLaunchers = mutableListOf<java.lang.ref.WeakReference<LauncherActivity>>()

        // Settings' Add card → Widget: pick and bind one onto a new feed card.
        const val EXTRA_ADD_FEED_WIDGET = "extra_add_feed_widget"

        // Same vertical bias the gesture detector uses for swipe-up/down.
        private const val DRAWER_PULL_BIAS = 1.2f
        // The band at the bottom where one-handed mode's swipe can start.
        private const val ONE_HANDED_ZONE_DP = 80f
        // How long the Circle takes to fill the screen before the app opens.
        private const val CIRCLE_FILL_MS = 280L
        // How long a folder member action waits for its change to be saved.
        private const val FOLDER_SAVE_WAIT_MS = 1_000L
        private const val PAGE_REBIND_WAIT_MS = 100L
        // How long the window must have held focus for a home press to count
        // as made on the home screen.
        private const val HOME_FOCUS_SETTLE_MS = 100L

        // Undo snackbar lifetime after a removal.
        private const val UNDO_DURATION_MS = 4000
        // Above the drawer (12dp), the edit sheet (14dp) and the search
        // window (16dp); below the drop targets (20dp).
        private const val OVER_OVERLAYS_ELEVATION_DP = 18f
        // Above the Desktop previews scrim (24dp).
        private const val OVER_PREVIEWS_ELEVATION_DP = 26f
        // How close to rest a settling page lets a press through as a press.
        private const val SETTLE_TAP_THROUGH_DP = 48

        // The icon box and item padding item_icon declares, and the padding a
        // dock icon column keeps around it instead. Kept here because the
        // dock derives its own height from them rather than from a fixed bar
        // height, and a drop's settle works out where a desktop item's icon
        // will sit from them.
        private const val ICON_BASE_DP = IconFitRoom.BASE_DP
        // The dock keeps item_icon's vertical padding only.
        private const val ICON_ITEM_PADDING_DP = IconFitRoom.PADDING_DP
        private const val DOCK_ITEM_PADDING_V_DP = IconFitRoom.PADDING_DP
        private const val DOCK_SLOT_PADDING_V_DP = 2
        // A dock page turn; Launcher3 settles a flicked page in about this.
        private const val DOCK_SLIDE_MS = 300L
        // The dock background's room above and below the icons.
        private const val DOCK_BG_PADDING_V_DP = 8
        // The corner rounding an icon is taken to have, as a share of its
        // size, when keeping it clear of a behind-nav dock's corners.
        private const val DOCK_ICON_CORNER = 0.2f

        // The dim behind a dialog that previews on the home screen.
        private const val PREVIEW_DIALOG_DIM = 0.15f

        // Frames dockChromeWatch may drop in a row while the dock's height
        // settles.
        private const val MAX_DOCK_CHROME_HOLDS = 2

        // Landscape cap on the dock and desktop search bar, as a multiple of
        // the display's short edge: wide enough to use the extra room, narrow
        // enough that five dock icons still read as a row.
        private const val LANDSCAPE_CHROME_WIDTH = 1.35f
        private const val SIDE_BY_SIDE_GAP_DP = 16
        // Start, middle and end.
        private const val SIDE_BY_SIDE_GAPS = 3
        // The shortest bar the shared row keeps; a dock that leaves less stacks.
        private const val SHARED_BAR_MIN_DP = 200
        // Dock slots in landscape: a roomy one, and the tightest kept.
        private const val DOCK_SLOT_ROOMY_DP = 72
        private const val DOCK_SLOT_ROOMY_EXTRA_DP = 24
        private const val DOCK_SLOT_TIGHT_DP = 56
        private const val DOCK_SLOT_TIGHT_EXTRA_DP = 8

        private const val WALLPAPER_ZOOM_MS = 250L
    }
}
