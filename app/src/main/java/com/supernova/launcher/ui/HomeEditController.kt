package com.supernova.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.supernova.launcher.R
import com.supernova.launcher.databinding.ActivityLauncherBinding
import com.supernova.launcher.databinding.ViewEditModeBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Long-press edit mode: the page zooms out under a home-page marker,
// Wallpapers/Settings float as chips, and an add sheet peeks from the bottom
// (widgets and shortcuts per app; swipe up to browse, swipe down to leave).
// The workspace stays live so pages can still be swiped while editing, and
// past the last page an add-page slot rides along: an empty page with a "+"
// that opens a real page there and leaves edit mode on it.
class HomeEditController(
    private val activity: AppCompatActivity,
    private val binding: ActivityLauncherBinding,
    private val viewModel: LauncherViewModel,
    private val host: Host
) {
    interface Host {
        fun currentPage(): Int
        fun defaultPage(): Int
        fun setDefaultPage(page: Int)
        fun openWallpapers()
        fun openSettings()
        fun pickWidget(info: AppWidgetProviderInfo)
        // A widget long-pressed in the sheet; true picks it up for a drag.
        fun dragWidget(info: AppWidgetProviderInfo, preview: View): Boolean
        // A shortcut row long-pressed in the sheet; true picks it up.
        fun dragShortcut(target: ShortcutTarget, icon: View): Boolean
        fun pickShortcut(target: ShortcutTarget)
        fun cellSizePx(): Pair<Int, Int>
        fun grid(): Pair<Int, Int>
        fun cancelPageDrag()

        // The add-page slot past the last page: shown for the length of edit
        // mode; onAddPage while the pager sits on it. addPageFromSlot asks
        // for the page it stands for, and runs `then` once edit mode has
        // closed on that page.
        fun setAddPageSlot(show: Boolean)
        // Remove page, beside the marker: offered while there is another
        // page to fall back on; a page with content goes with an Undo bar.
        fun canRemoveCurrentPage(): Boolean
        fun removeCurrentPage()
        fun onAddPage(): Boolean
        fun addPageFromSlot(then: (() -> Unit)?)
    }

    var isOpen = false
        private set

    // Inflated on first use; the overlay carries the marker and the chips.
    private var overlay: ViewEditModeBinding? = null

    private val behavior: BottomSheetBehavior<*> =
        BottomSheetBehavior.from(binding.editWidgetSheet).apply {
            isHideable = true
            skipCollapsed = false
            peekHeight = 0
            state = BottomSheetBehavior.STATE_HIDDEN
        }

    // Locked, the sheet holds the padlock in place of the widgets. When the
    // lock changes with edit mode open (the padlock, or Unlock on the
    // "locked" message) the sheet turns at its peek, as if it had been
    // that way when edit mode opened.
    val lockedPanel = EditLockedPanel(binding, viewModel, isOpen = { isOpen }) {
        fitSheetHeight()
        val instant = !Animations.enabled(viewModel.state.value.prefs)
        behavior.settle(binding.editWidgetSheet, BottomSheetBehavior.STATE_COLLAPSED, instant)
    }

    private val adapter = WidgetPickerAdapter(
        onPickWidget = { info -> leaveFor { host.pickWidget(info) } },
        onPickShortcut = { target -> leaveFor { host.pickShortcut(target) } },
        // Edit mode stays open while the finger rests; the drag itself (in
        // the activity) closes the sheet once the widget actually moves.
        onDragWidget = { info, preview -> host.dragWidget(info, preview) },
        onDragShortcut = { target, icon -> host.dragShortcut(target, icon) }
    )

    // Edge-to-edge: the widget sheet runs under the navigation bar (enter()
    // paints the bar with the sheet's own surface), so only its list pads out.
    // The overlay's marker takes the status bar inset when edit mode opens.
    private var barInsets: androidx.core.graphics.Insets = androidx.core.graphics.Insets.NONE
    private val chromeRect = android.graphics.Rect()

    init {
        ViewCompat.setOnApplyWindowInsetsListener(binding.editWidgetSheet) { view, insets ->
            barInsets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            // The window doesn't resize for the keyboard (adjustNothing), so
            // the list ends above it by itself.
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val density = view.resources.displayMetrics.density
            binding.editWidgetRecycler.setPadding(
                0, 0, 0, (24 * density).toInt() + maxOf(barInsets.bottom, keyboard)
            )
            lockedPanel.padBottom(barInsets.bottom)
            fitSheetHeight()
            overlay?.let(::applyOverlayInsets)
            insets
        }
        // The parent's height can change after the insets land (first layout,
        // rotation, split screen); the sheet's height follows it.
        binding.root.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) binding.root.post { fitSheetHeight() }
        }
        binding.editWidgetRecycler.layoutManager = LinearLayoutManager(activity)
        binding.editWidgetRecycler.adapter = adapter
        binding.editWidgetRecycler.itemAnimator = null
        binding.editWidgetSearch.doAfterTextChanged { adapter.filter(it?.toString().orEmpty()) }
        adapter.onNoMatches = { none ->
            binding.editWidgetNoMatches.text = activity.getString(
                R.string.widget_search_no_matches, binding.editWidgetSearch.text.toString().trim()
            )
            binding.editWidgetNoMatches.visibility = if (none) View.VISIBLE else View.GONE
        }
        fun expandWidgets() {
            if (!isOpen || lockedPanel.isShown) return
            val instant = !Animations.enabled(viewModel.state.value.prefs)
            behavior.settle(binding.editWidgetSheet, BottomSheetBehavior.STATE_EXPANDED, instant)
        }
        // Browse from the header without focusing search or bringing up the keyboard.
        binding.editWidgetHeader.setOnClickListener { expandWidgets() }
        binding.editWidgetSearch.setOnFocusChangeListener { _, focused ->
            if (focused) expandWidgets()
        }
        behavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                // Swiping the sheet away leaves edit mode as a whole.
                if (newState == BottomSheetBehavior.STATE_HIDDEN && isOpen) exit()
                // Back at its peek, the field is out of sight under the
                // keyboard: the keyboard goes.
                if (newState == BottomSheetBehavior.STATE_COLLAPSED && binding.editWidgetSearch.hasFocus()) {
                    activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        ?.hideSoftInputFromWindow(binding.editWidgetSearch.windowToken, 0)
                    binding.editWidgetSearch.clearFocus()
                }
            }

            override fun onSlide(bottomSheet: View, slideOffset: Float) = Unit
        })
    }

    // A pick from the sheet lands on the current page. On the add-page slot
    // that page doesn't exist yet: it is asked for first, the way the "+"
    // asks, and the pick runs once edit mode has closed on it.
    private fun leaveFor(action: () -> Unit) {
        if (host.onAddPage()) {
            host.addPageFromSlot(action)
        } else {
            exit()
            action()
        }
    }

    // Expanded, the sheet stops under the status bar rather than running its
    // handle up into it: a sheet opens to its own height, so it is the parent's
    // height less the bar. Not a top margin: the behaviour adds a margin to
    // the collapsed sheet when it lays it out but not when it settles after a
    // drag, so the sheet came back a status bar higher, over the chips (#161).
    private fun fitSheetHeight() {
        val sheet = binding.editWidgetSheet
        val parentHeight = binding.root.height
        if (parentHeight <= 0) return
        // The locked panel is short: the sheet rises only as far as it goes.
        val height = if (lockedPanel.isShown) {
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        } else {
            parentHeight - barInsets.top
        }
        val params = sheet.layoutParams
        if (params.height != height) {
            params.height = height
            sheet.layoutParams = params
        }
    }

    private fun applyOverlayInsets(ov: ViewEditModeBinding) {
        (ov.editPageButtons.layoutParams as FrameLayout.LayoutParams).topMargin = barInsets.top + activity.dp(8)
        ov.editPageButtons.requestLayout()
    }

    fun enter() {
        if (isOpen) return
        isOpen = true
        val ov = overlay ?: ViewEditModeBinding.bind(binding.editModeStub.inflate()).also { inflated ->
            overlay = inflated
            listOf(
                inflated.editHomeMarker, inflated.editRemovePage, inflated.editChipWallpapers, inflated.editChipSettings
            ).forEach(PressScale::attach)
            inflated.root.alpha = 0f
            inflated.editHomeMarker.onTapWhen(::isOpen) {
                // The slot isn't a page to make home.
                if (host.onAddPage()) return@onTapWhen
                if (DesktopLock.refused(activity, viewModel)) return@onTapWhen
                host.setDefaultPage(host.currentPage())
                it.announceForAccessibility(activity.getString(R.string.edit_home_page_set))
                // Saved in the background, so the stored home page is still
                // the old one here: the marker lights for the page just set,
                // where before it stayed dim until a swipe away and back.
                showMarker(isDefault = true)
            }
            inflated.editRemovePage.onTapWhen(::isOpen) {
                if (DesktopLock.refused(activity, viewModel)) return@onTapWhen
                if (!host.onAddPage() && host.canRemoveCurrentPage()) host.removeCurrentPage()
            }
            inflated.editChipWallpapers.onTapWhen(::isOpen) {
                exit()
                host.openWallpapers()
            }
            inflated.editChipSettings.onTapWhen(::isOpen) {
                exit()
                host.openSettings()
            }
        }
        applyOverlayInsets(ov)
        // It fades in from where it is: clear, or part way through fading out.
        ov.root.visibility = View.VISIBLE
        host.setAddPageSlot(true)

        // Layout, bottom up: the sheet peeks, the chips sit just above it, and
        // the page shrinks toward the top until its bottom clears the chips.
        val rootHeight = binding.root.height
        // The sheet runs under the navigation bar, so the bar's height is
        // added: what shows above it is the same on gesture and 3-button nav.
        val peek = (rootHeight * PEEK_FRACTION).toInt() + barInsets.bottom
        fitSheetHeight()
        behavior.peekHeight = peek
        val chips = ov.editChips
        (chips.layoutParams as FrameLayout.LayoutParams).bottomMargin = peek + activity.dp(12)
        chips.requestLayout()
        chips.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val chipHeight = chips.measuredHeight.takeIf { it > 0 } ?: activity.dp(100)
        refreshMarker()

        val pager = binding.workspacePager
        // The page's top edge moves down to clear the marker; its bottom must
        // clear the chips, which fixes the scale.
        val markerBottom = (ov.editPageButtons.layoutParams as FrameLayout.LayoutParams).topMargin +
            ov.editHomeMarker.layoutParams.height
        val shift = (markerBottom + activity.dp(10) - pager.top).coerceAtLeast(0)
        val chipsTop = rootHeight - peek - activity.dp(12) - chipHeight
        val available = chipsTop - activity.dp(16) - (pager.top + shift)
        val scale = (available.toFloat() / pager.height.coerceAtLeast(1)).coerceIn(MIN_SCALE, MAX_SCALE)

        val prefs = viewModel.state.value.prefs
        val duration = Animations.duration(prefs, ZOOM_MS)
        pager.pivotX = pager.width / 2f
        pager.pivotY = 0f
        pager.animate().scaleX(scale).scaleY(scale).translationY(shift.toFloat()).setDuration(duration).start()
        val fadeMs = Animations.duration(prefs, FADE_MS)
        fadeHomeChrome(0f, fadeMs)
        ov.root.fade(1f, fadeMs)

        // The sheet wears the drawer surface color, and the nav bar takes the
        // same color so the sheet reads as running under it; the window's
        // normal nav color comes back on exit. Opaque, whatever the drawer's
        // transparency: the home screen showing through the list made it
        // unreadable.
        val surface = androidx.core.graphics.ColorUtils.setAlphaComponent(
            com.supernova.launcher.ui.theme.Styles.resolve(activity, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.DRAWER).surface,
            OPAQUE
        )
        (binding.editWidgetSheet.background?.mutate() as? android.graphics.drawable.GradientDrawable)
            ?.setColor(surface)
        // Contrast scrim control is Android 10+; Android 9 keeps its default.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            activity.window.isNavigationBarContrastEnforced = false
        }
        activity.window.navigationBarColor = surface
        binding.navBarBand.setBackgroundColor(surface)
        // Buttons that read on the sheet's colour, whatever the home choice.
        androidx.core.view.WindowInsetsControllerCompat(activity.window, binding.root)
            .isAppearanceLightNavigationBars =
            androidx.core.graphics.ColorUtils.calculateLuminance(surface) > LIGHT_SURFACE
        val ink = WidgetPickerSheet.readableContext(activity, surface)
        paintWidgetSheetInk(binding, adapter, ink)
        lockedPanel.paint(ink)

        binding.editWidgetSearch.setText("")
        // Locked, the sheet holds the padlock in place of the widgets, and
        // is only as tall as that.
        lockedPanel.show(prefs.desktopLocked)
        fitSheetHeight()
        behavior.settle(binding.editWidgetSheet, BottomSheetBehavior.STATE_COLLAPSED, !Animations.enabled(prefs))

        activity.lifecycleScope.launch {
            val (cellWidth, cellHeight) = host.cellSizePx()
            val (cols, rows) = host.grid()
            val icons = WidgetPickerIcons.of(viewModel.appCatalog())
            // The launcher's own row heads the list and is all that shows
            // as the sheet rises, so the first time it goes in at once; the
            // apps follow. Later the last list stays until the new one is
            // ready: cut to one row, the sheet lost its place and came back
            // at the top every time.
            val own = withContext(Dispatchers.Default) { WidgetPickerGroups.launcherGroup(activity, icons) }
            if (isOpen && adapter.isEmpty) adapter.submit(listOf(own), expandAll = false)
            val apps = withContext(Dispatchers.Default) {
                WidgetPickerGroups.build(activity, cellWidth, cellHeight, cols, rows, icons = icons)
            }
            if (isOpen) adapter.submit(listOf(own) + apps, expandAll = false)
        }
    }

    // The home screen's own chrome, which makes way for edit mode's.
    private fun fadeHomeChrome(alpha: Float, durationMs: Long) =
        listOf(binding.dockBar, binding.dockSwipeIndicator, binding.desktopSearchBar, binding.pageIndicator)
            .forEach { it.fade(alpha, durationMs) }

    // animate = false: its buttons are gone at once, for a reset nobody sees.
    fun exit(animate: Boolean = true) {
        if (!isOpen) return
        isOpen = false
        host.cancelPageDrag()
        // The search field would keep the window's focus on the home screen,
        // and the keyboard would come back with it on every return home.
        if (binding.editWidgetSearch.hasFocus()) {
            activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(binding.editWidgetSearch.windowToken, 0)
            binding.editWidgetSearch.clearFocus()
        }
        val prefs = viewModel.state.value.prefs
        val fadeMs = Animations.duration(prefs, FADE_MS)
        overlay?.root?.let { root ->
            root.fade(0f, if (animate) fadeMs else 0L) { if (!isOpen) root.visibility = View.GONE }
        }
        host.setAddPageSlot(false)
        val duration = Animations.duration(prefs, ZOOM_MS)
        binding.workspacePager.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(duration).start()
        fadeHomeChrome(1f, fadeMs)
        // Mirror applySystemChrome's resting nav-bar state.
        activity.window.navigationBarColor =
            if (prefs.transparentNav) android.graphics.Color.TRANSPARENT else android.graphics.Color.BLACK
        binding.navBarBand.setBackgroundColor(android.graphics.Color.BLACK)
        androidx.core.view.WindowInsetsControllerCompat(activity.window, binding.root)
            .isAppearanceLightNavigationBars = SystemBarIcons.lightNavBar(activity, prefs)
        // Contrast scrim control is Android 10+; Android 9 keeps its default.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            activity.window.isNavigationBarContrastEnforced = !prefs.transparentNav
        }
        if (behavior.state != BottomSheetBehavior.STATE_HIDDEN) {
            val instant = !animate || !Animations.enabled(prefs)
            behavior.settle(binding.editWidgetSheet, BottomSheetBehavior.STATE_HIDDEN, instant)
        }
    }

    // Whether a touch is the press of a gesture on the marker, the chips or the
    // sheet, rather than on the page under them.
    fun pressOnChrome(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked != android.view.MotionEvent.ACTION_DOWN) return false
        val chrome = listOfNotNull(
            binding.editWidgetSheet, overlay?.editChips, overlay?.editHomeMarker, overlay?.editRemovePage
        )
        return chrome.any { view ->
            view.isShown && view.getGlobalVisibleRect(chromeRect) &&
                chromeRect.contains(ev.rawX.toInt(), ev.rawY.toInt())
        }
    }

    // The marker reflects whether the page under it is the home page.
    fun onPageChanged() {
        if (isOpen) refreshMarker()
    }

    private fun refreshMarker() {
        showMarker(!host.onAddPage() && host.currentPage() == host.defaultPage())
        overlay?.editRemovePage?.visibility =
            if (!host.onAddPage() && host.canRemoveCurrentPage()) View.VISIBLE else View.GONE
    }

    private fun showMarker(isDefault: Boolean) {
        val marker = overlay?.editHomeMarker ?: return
        marker.isActivated = isDefault
        marker.isSelected = isDefault
        marker.alpha = if (isDefault) 1f else 0.55f
        // Said as well as shown: dim and lit sound the same to a screen reader.
        marker.contentDescription = activity.getString(
            if (isDefault) R.string.edit_home_page else R.string.edit_make_home_page
        )
    }


    private companion object {
        const val MIN_SCALE = 0.5f
        const val MAX_SCALE = 0.84f
        const val PEEK_FRACTION = 0.22f
        const val ZOOM_MS = 220L
        const val FADE_MS = 150L
        const val OPAQUE = 0xFF
        const val LIGHT_SURFACE = 0.5
    }
}

// What comes and goes eases out, quicker than the page's zoom, which moves
// what is already there and keeps its own curve.
private fun View.fade(alpha: Float, durationMs: Long, end: () -> Unit = {}) {
    animate().cancel()
    if (durationMs <= 0L) {
        this.alpha = alpha
        end()
    } else {
        animate().alpha(alpha).setDuration(durationMs).setInterpolator(Motion.OUT).withEndAction(end).start()
    }
}

// Edit mode's buttons are still there to tap as they fade out with it
// closed, and do nothing then.
private fun View.onTapWhen(open: () -> Boolean, action: (View) -> Unit) = setOnClickListener {
    if (open()) action(it)
}

// The sheet's text and icons in the shade that reads on its color, as
// the standalone picker's (#498). Rows made for another shade are made
// again.
private fun paintWidgetSheetInk(binding: ActivityLauncherBinding, adapter: WidgetPickerAdapter, ink: Context) {
    val primary = ink.getColor(R.color.textPrimary)
    val secondary = ink.getColor(R.color.textSecondary)
    androidx.core.widget.ImageViewCompat.setImageTintList(binding.editWidgetIcon, ColorStateList.valueOf(primary))
    binding.editWidgetTitle.setTextColor(primary)
    binding.editWidgetSearch.setTextColor(primary)
    binding.editWidgetSearch.setHintTextColor(secondary)
    androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(
        binding.editWidgetSearch, ColorStateList.valueOf(secondary)
    )
    binding.editWidgetNoMatches.setTextColor(secondary)
    val uiMode = ink.resources.configuration.uiMode
    if (adapter.inflationContext?.resources?.configuration?.uiMode != uiMode) {
        adapter.inflationContext = ink
        val list = binding.editWidgetRecycler
        list.adapter = null
        list.recycledViewPool.clear()
        list.adapter = adapter
    }
}

// The sheet settles on a scroller, which the system's animation scale
// doesn't reach. With animations off (instant) it is put where the state
// rests first, so the settle has nowhere to go and the state lands at once.
// A layout pending puts the sheet back where its old state rests and the
// behaviour settles after it, from a post: so the sheet is put in place
// again from a post queued just ahead of that one.
private fun BottomSheetBehavior<*>.settle(sheet: View, target: Int, instant: Boolean) {
    if (instant && sheet.isLaidOut) {
        placeSheet(sheet, target)
        sheet.post { if (state != target) placeSheet(sheet, target) }
    }
    state = target
}

private fun BottomSheetBehavior<*>.placeSheet(sheet: View, target: Int) {
    val parent = sheet.parent as? View ?: return
    val top = when (target) {
        BottomSheetBehavior.STATE_HIDDEN -> parent.height
        BottomSheetBehavior.STATE_COLLAPSED -> parent.height - peekHeight
        BottomSheetBehavior.STATE_EXPANDED -> expandedOffset
        else -> return
    }
    androidx.core.view.ViewCompat.offsetTopAndBottom(sheet, top - sheet.top)
}
