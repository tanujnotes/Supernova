package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityManager
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.PopupWindow
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.doOnPreDraw
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.supernova.launcher.R
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.databinding.FolderFooterBinding
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sqrt

private const val DIVIDER_ALPHA = 0x1C
private const val COUNT_ALPHA = 0xB3

internal fun FolderFooterBinding.applyFooterColors(text: Int) {
    val line = ColorUtils.setAlphaComponent(text, DIVIDER_ALPHA)
    val clear = ColorUtils.setAlphaComponent(text, 0)
    // Fade the outer quarters and keep the middle half at full divider opacity.
    folderDivider.background = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(clear, line, line, line, clear)
    )
    folderTitle.setTextColor(text)
    folderCount.setTextColor(ColorUtils.setAlphaComponent(text, COUNT_ALPHA))
    folderEditButton.imageTintList = android.content.res.ColorStateList.valueOf(text)
    folderAction.setTextColor(text)
}

// Back is handled by PopupWindow itself. Speak while its content still
// has focus, before dismiss hands the window back to the launcher (#650).
private class FolderWindow(private val content: View, private var announceClose: Boolean) :
    PopupWindow(content, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, true) {

    override fun dismiss() {
        if (announceClose && isShowing) {
            content.announceForAccessibility(content.context.getString(R.string.folder_closed))
        }
        super.dismiss()
    }

    fun dismissSilently(animate: Boolean) {
        announceClose = false
        dismiss(animate)
    }
}

// Launches, replacements and cleanup are not a manual return to the launcher.
internal fun PopupWindow.dismissForAction(animate: Boolean = true) {
    if (this is FolderWindow) dismissSilently(animate) else dismiss(animate)
}

// Opens a folder in place over the workspace instead of in a modal dialog.
// WINDOW mode is the classic anchored card; IMMERSIVE fills the screen over a
// dimmed scrim. Content lives in a RecyclerView grid that scrolls vertically
// or pages horizontally per FolderScroll. Reveal: the card expands
// out of the folder icon that was tapped and collapses back into it,
// whatever closes it.
class FolderPopup(private val context: Context) {

    private val parts = FolderParts(context)

    // A folder of this many was touched, or let go of.
    fun onFolderTouched(count: Int, down: Boolean) = if (down) parts.prepare(count) else parts.stop()

    fun onScreenChanged() = parts.clear()

    fun show(
        anchor: View,
        title: String,
        members: List<LauncherItem>,
        adapter: FolderMemberAdapter,
        columnsOverride: Int = 0,
        mode: FolderMode = FolderMode.WINDOW,
        scroll: FolderScroll = FolderScroll.VERTICAL,
        // Resolved FOLDER surface; null keeps the drawable's default color.
        surfaceColor: Int? = null,
        // The resolved FOLDER text, for the name, its hint, the count and the
        // menu button; null keeps the theme's text color.
        textColor: Int? = null,
        // Style-engine radii/cuts for the card, in dp; null keeps bg_folder's
        // built-in 24dp round corners.
        cornerRadiiDp: FloatArray? = null,
        // folderShowName pref: hides the title row, its menu button too. The
        // folder's long-press menu still has what that menu held.
        showTitle: Boolean = true,
        // folderShowCount pref: the number of apps beside the name.
        showCount: Boolean = false,
        // folderShadow pref: the card's own elevation, not the window's - the
        // popup background is transparent, so the layout's 8dp is the shadow
        // anyone actually sees. Matches the menus; the window fills the screen,
        // so the only thing that could cut this shadow off is the card sitting
        // too close to the window's edge, which the margin below covers.
        shadow: Boolean = true,
        // The folder glass settings (GlassPrefs.folder): the card as a glass
        // pane in place of its colour, with no shadow, which would show
        // through it. Null keeps the colour.
        glass: com.supernova.launcher.data.PaneGlass? = null,
        // The glass's Background blur in percent (GlassPrefs.folderBlur): what
        // lies behind the card, blurred, where the phone blurs. 0 = none.
        blurPercent: Int = 0,
        // Animations.enabled: false skips the open/close transition.
        animate: Boolean = true,
        // Duration multiplier from the animation-speed pref.
        speed: Float = 1f,
        // False: the title is a name to read, not a field to rename in (the
        // private space card's).
        titleEditable: Boolean = true,
        // A text button on the title row, before the menu (the private space
        // card's Lock).
        actionLabel: CharSequence? = null,
        onAction: ((View) -> Unit)? = null,
        onRename: (String) -> Unit,
        // The title row's overflow button, handed over to anchor a menu on.
        onMenu: ((View) -> Unit)? = null,
        onDismiss: (() -> Unit)? = null,
        // The screen y the card stays above: the dock's top, so a folder
        // opened from the dock or the home grid never covers the dock's
        // icons. Null leaves the whole screen to it.
        keepAboveScreenY: Int? = null
    ): PopupWindow {
        // A drawer folder can be opened with the drawer's search keyboard up;
        // the card takes focus and would drop it a step late otherwise.
        anchor.hideKeyboardForWindow()

        parts.stop()
        val binding = parts.takeCard()
        adapter.newTile = parts::takeTile
        val footer = binding.folderFooter
        footer.folderTitle.setText(title)

        if (cornerRadiiDp != null) {
            // Style-engine corners replace the stock drawable outright.
            val density = context.resources.displayMetrics.density
            binding.folderCard.background = com.supernova.launcher.ui.theme.SurfaceShapes.background(
                surfaceColor ?: context.getColor(com.supernova.launcher.R.color.drawerBackground),
                FloatArray(4) { cornerRadiiDp[it] * density },
                context.dp(DEFAULT_WINDOW_RADIUS_DP).toFloat()
            )
        } else {
            surfaceColor?.let { color ->
                // The card shares bg_drawer's constant state with the drawer
                // sheet; mutate before recoloring so the sheet keeps its color.
                (binding.folderCard.background?.mutate() as? GradientDrawable)?.setColor(color)
            }
        }
        if (glass != null) {
            val density = context.resources.displayMetrics.density
            binding.folderCard.background = GlassPillDrawable(
                glass,
                context.dp(DEFAULT_WINDOW_RADIUS_DP).toFloat(),
                cornerRadiiDp?.let { dp -> FloatArray(dp.size) { dp[it] * density } },
                edgePx = GLASS_EDGE_DP * density
            )
        }
        // The title row reads on the card's own color: a fixed hint was white
        // on the light theme's white card. The hint only shows while the name
        // is being edited, as a cleared name shows nothing (#426). It is
        // clear the rest of the time, not gone, so the row keeps its height
        // and a screen reader still has words for the field.
        val text = textColor ?: context.getColor(com.supernova.launcher.R.color.textPrimary)
        footer.applyFooterColors(text)
        footer.folderTitle.setHintTextColor(
            android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                intArrayOf(
                    androidx.core.graphics.ColorUtils.setAlphaComponent(text, HINT_ALPHA),
                    android.graphics.Color.TRANSPARENT
                )
            )
        )
        footer.root.visibility = if (showTitle) View.VISIBLE else View.GONE
        if (!titleEditable) {
            footer.folderTitle.apply {
                isFocusable = false
                isFocusableInTouchMode = false
                isLongClickable = false
                isCursorVisible = false
                keyListener = null
            }
        }

        val immersive = mode == FolderMode.IMMERSIVE
        val metrics = context.resources.displayMetrics
        val columns = columnsFor(context, members.size, columnsOverride, immersive, adapter.iconScale)

        // Cells are wide enough for a typical label at 12sp, and the grid
        // width is fixed so GridLayoutManager centres each tile in its span
        // instead of packing wrap_content tiles against the left edge.
        val gridWidth = gridWidthPx(context, columns, adapter.iconScale)
        val rowsNeeded = ceil(members.size / columns.toFloat()).toInt().coerceAtLeast(1)
        // Window folders cap at ~60% of the screen so long folders scroll;
        // immersive gets most of the height. Over the dock, no more than
        // the room above it (less the title row and the card's padding,
        // estimated: the card isn't measured yet).
        val screenTop = IntArray(2).also(anchor.rootView::getLocationOnScreen)[1]
        val roomAboveDock = keepAboveScreenY?.let { y ->
            y - screenTop - context.dp(STATUS_ROOM_DP) - context.dp(DOCK_GAP_DP) - 2 * context.dp(CARD_MARGIN_DP) -
                context.dp(if (showTitle) CARD_CHROME_DP else CARD_PADDING_DP)
        }
        val maxGridHeight = minOf(
            (metrics.heightPixels * if (immersive) 0.72f else 0.6f).toInt(),
            roomAboveDock ?: Int.MAX_VALUE
        ).coerceAtLeast(context.dp(MIN_GRID_DP))
        // A full-screen card centres between the bars and, over the dock,
        // above it.
        val dockClearance = keepAboveScreenY?.let { y ->
            screenTop + anchor.rootView.height - y + context.dp(DOCK_GAP_DP)
        } ?: 0
        adapter.cellWidthPx = gridWidth / columns

        var closing = false
        when (scroll) {
            FolderScroll.VERTICAL -> {
                binding.folderGrid.layoutManager = GridLayoutManager(context, columns)
                // Content-sized up to the cap, scrolling beyond it.
                binding.folderGrid.maxHeight = maxGridHeight
                binding.folderGrid.layoutParams = binding.folderGrid.layoutParams.apply {
                    width = gridWidth
                }
            }
            FolderScroll.HORIZONTAL -> {
                val cellHeight = measureCellHeight(adapter, members, gridWidth / columns)
                val visibleRows = rowsNeeded.coerceAtMost((maxGridHeight / cellHeight).coerceAtLeast(1))
                // Pages filled row by row, the order the preview reads.
                binding.folderGrid.layoutManager = PagedGridLayoutManager(columns, visibleRows)
                // Fixed viewport so paging has a page to snap to.
                binding.folderGrid.layoutParams = binding.folderGrid.layoutParams.apply {
                    width = gridWidth
                    height = visibleRows * cellHeight
                }
                attachColumnPaging(binding.folderGrid, gridWidth, smooth = animate) { page, pages ->
                    if (!closing && binding.folderCard.hasWindowFocus()) {
                        val description = context.getString(R.string.page_desc, page + 1, pages)
                        binding.folderCard.announceForAccessibility(description)
                    }
                }
            }
        }
        // A screen reader says it as the card shows, and its page as that
        // changes (#605). Set once its window has focus: set any sooner, the
        // window was not yet the screen reader's, the card never appeared to
        // it, and the window's own title ("Popup Window") was said instead.
        // A card used before still has its last one. The pages are counted
        // before the grid has laid out.
        val perPage = (binding.folderGrid.layoutManager as? PagedGridLayoutManager)?.perPage ?: members.size
        val pages = ceil(members.size / perPage.coerceAtLeast(1).toFloat()).toInt()
        binding.folderCard.accessibilityPaneTitle = null
        val nameOnFocus = object : ViewTreeObserver.OnWindowFocusChangeListener {
            override fun onWindowFocusChanged(hasFocus: Boolean) {
                if (!hasFocus) return
                binding.folderCard.viewTreeObserver.removeOnWindowFocusChangeListener(this)
                binding.folderCard.accessibilityPaneTitle = context.folderOpenedPaneTitle(title, pages)
            }
        }
        binding.folderCard.viewTreeObserver.addOnWindowFocusChangeListener(nameOnFocus)

        if (!shadow || glass != null) binding.folderCard.elevation = 0f

        binding.folderGrid.adapter = adapter
        adapter.submit(members)
        if (showTitle && showCount) {
            // Kept to the folder's contents as apps leave or are added.
            fun showCount() {
                footer.folderCount.text = com.supernova.launcher.AppFormat.number(context, adapter.itemCount)
            }
            footer.folderCount.visibility = View.VISIBLE
            showCount()
            adapter.registerAdapterDataObserver(
                object : androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
                    override fun onChanged() = showCount()
                }
            )
        }

        if (actionLabel != null && onAction != null && showTitle) {
            footer.folderAction.text = actionLabel
            footer.folderAction.visibility = View.VISIBLE
            footer.folderAction.setOnClickListener { onAction(it) }
        }

        if (onMenu != null && showTitle) {
            footer.folderEditButton.visibility = View.VISIBLE
            footer.folderEditButton.setOnClickListener { onMenu(it) }
        }

        val popup = FolderWindow(binding.root, announceClose = titleEditable).apply {
            setBackgroundDrawable(ColorDrawable(0))
            elevation = 16f
            isOutsideTouchable = true
            // Both ways are animated in-view below, the close as the
            // window's exit transition. 0, not the -1 default, keeps the
            // system's own popup animation out of it.
            animationStyle = 0
            // Below Android 11 a resizing window is what reports the keyboard
            // at all; the card is lifted clear of it below either way. From
            // 11 the keyboard arrives as an inset, so the window keeps its
            // size: resized, it squeezed a long full-screen card into the
            // space above the keyboard, centred on the middle of its grid.
            softInputMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            } else {
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
        }

        // Under the glass, in a window of its own (FolderBlur); null where
        // there's no glass, no blur asked for, or the phone doesn't blur.
        val cornerPx = context.dp((cornerRadiiDp?.min() ?: DEFAULT_WINDOW_RADIUS_DP.toFloat()).coerceAtLeast(0f))
        val blurAsked = if (glass != null && WindowBlur.isSupported(context)) blurPercent else 0
        val blur = if (blurAsked > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            FolderBlur(context, blurPercent, cornerPx)
        } else {
            null
        }
        // The root always fills the window so the card can expand from the
        // icon underneath it; WINDOW mode just keeps the scrim transparent.
        if (immersive) binding.folderScrim.setBackgroundColor(IMMERSIVE_SCRIM)
        binding.folderCard.layoutParams = FrameLayout.LayoutParams(
            if (immersive) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            if (immersive) Gravity.CENTER else Gravity.TOP or Gravity.START
        ).apply { if (immersive) setMargins(context.dp(24), context.dp(24), context.dp(24), context.dp(24)) }
        // The card swallows taps; only true outside taps reach the scrim.
        binding.folderCard.isClickable = true

        // Where the card rests once positioned: over its icon in WINDOW mode,
        // centred in IMMERSIVE.
        var restingY = 0f

        // Out of the folder icon and back into it, set once the card is laid
        // out. Closed before that, there is nothing to see go.
        var reveal: FolderReveal? = null

        // The blur onto the card as it is drawn now: its outline's box, through
        // its scale and move, on screen. Out of its icon and back into it,
        // the outline is the reveal's.
        val outline = android.graphics.Outline()
        val box = android.graphics.Rect()
        val onScreen = android.graphics.RectF()
        fun coverBlur() {
            val card = binding.folderCard
            if (blur == null || !card.isLaidOut) return
            outline.setEmpty()
            card.outlineProvider?.getOutline(card, outline)
            if (!outline.getRect(box)) box.set(0, 0, card.width, card.height)
            // Scale and move only, so the box maps to a box.
            onScreen.set(box)
            card.matrix.mapRect(onScreen)
            val rootAt = IntArray(2).also(binding.root::getLocationOnScreen)
            onScreen.offset(rootAt[0] + card.left.toFloat(), rootAt[1] + card.top.toFloat())
            blur.cover(onScreen)
        }
        fun collapse(): Animator {
            binding.root.animate().cancel()
            binding.folderCard.animate().cancel()
            val closeMs = (FolderReveal.CLOSE_MS * speed).toLong()
            // The card keeps its color most of the way, so it is seen to go
            // back into the icon, and fades as it gets there. A full-screen
            // card's dimming goes with it.
            val fade = ObjectAnimator.ofFloat(binding.root, View.ALPHA, 0f).apply {
                startDelay = (closeMs * FADE_AFTER).toLong()
                duration = closeMs - startDelay
            }
            return AnimatorSet().apply {
                reveal?.let { playTogether(it.close(closeMs), fade) } ?: play(fade)
            }
        }
        if (animate) popup.exitTransition = PopupExit(anchor, ::collapse)
        binding.folderScrim.setOnClickListener { popup.dismiss() }

        // Renaming in the title brings up the keyboard, which covered a card
        // opened low on the screen, title and all. While it is up the card
        // rises until its title row clears it, as a panned window would, and
        // it settles back when the keyboard goes.
        var imeBottom = 0
        fun clearKeyboard() {
            val card = binding.folderCard
            if (!card.isLaidOut || closing || reveal?.isRunning == true) return
            val keyboardTop = binding.root.height - imeBottom
            val cardBottom = card.top + restingY + card.height + context.dp(KEYBOARD_GAP_DP)
            val target = restingY - (cardBottom - keyboardTop).coerceAtLeast(0f)
            if (card.translationY == target) return
            if (animate) {
                card.animate().translationY(target)
                    .setDuration((LIFT_MS * speed).toLong()).setInterpolator(Motion.MOVE)
                    .setUpdateListener { coverBlur() }
                    // Once more at rest, so the blur fills the card again.
                    .withEndAction { coverBlur() }.start()
            } else {
                card.translationY = target
                coverBlur()
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            if (immersive) {
                // The scrim runs behind the bars (layOutBehindBars); the card
                // centres in what is left between them.
                val bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                root.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, dockClearance))
            }
            clearKeyboard()
            insets
        }
        // A window the keyboard resized (below Android 11) reports no
        // overlap, only a shorter root.
        binding.root.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) clearKeyboard()
        }

        popup.setOnDismissListener {
            closing = true
            // Gone before the card is far from where it opened.
            blur?.fadeOut(if (animate) (FolderReveal.CLOSE_MS * speed * BLUR_OUT).toLong() else 0L)
            // Touches elsewhere still reach the window while it collapses,
            // as outside ones; they are no business of a closed card's.
            popup.setTouchInterceptor(null)
            val newName = footer.folderTitle.text?.toString().orEmpty()
            // Blank too: the caller's onRename decides whether its name can
            // be cleared.
            if (newName != title) onRename(newName)
            onDismiss?.invoke()
        }

        // Start invisible either way: WINDOW mode can only be positioned once
        // the card has a measured size, and showing it centred for one frame
        // before that would flash.
        binding.root.alpha = 0f

        fun startExpand() {
            if (!animate) {
                binding.root.alpha = 1f
                coverBlur()
                blur?.fadeIn(0L, 0L)
                return
            }
            val opening = FolderReveal(binding.folderCard, anchor, cornerPx)
            opening.onFrame = ::coverBlur
            reveal = opening
            opening.prepare()
            // With its first frame, as the menus do: a new window takes a few
            // to come up, and most of the opening was over before it showed.
            binding.root.doOnPreDraw {
                if (closing) return@doOnPreDraw
                binding.root.animate().alpha(1f).setInterpolator(Motion.OUT)
                    .setDuration((SCRIM_MS * speed).toLong()).start()
                val openMs = (FolderReveal.OPEN_MS * speed).toLong()
                opening.open(openMs) {
                    coverBlur()
                    clearKeyboard()
                }
                // As the card's contents come in: by then it is a card, not
                // its icon's round tile.
                blur?.fadeIn((openMs * BLUR_IN_FROM).toLong(), (openMs * BLUR_IN_FOR).toLong())
            }
        }

        binding.folderCard.doOnLayout { card ->
            if (!immersive) {
                // The card opens centred over its own icon, clamped inside
                // the screen with a small margin. A folder in the dock opens
                // above it instead, its card clear of the dock.
                // Positioned via translation - a margin change here
                // would need a second layout pass, and requestLayout from
                // inside a layout listener is unreliable.
                val anchorAt = IntArray(2).also(anchor::getLocationOnScreen)
                val rootAt = IntArray(2).also(binding.root::getLocationOnScreen)
                // Wide enough for the card's own shadow to fade out inside
                // the window rather than being cut off against its edge; a
                // material shadow reaches about twice the card's elevation.
                val margin = context.dp(CARD_MARGIN_DP)
                val left = (anchorAt[0] - rootAt[0] + (anchor.width - card.width) / 2)
                    .coerceIn(margin, (binding.root.width - card.width - margin).coerceAtLeast(margin))
                // Its bottom stays above the dock, when there is one.
                val bottom = keepAboveScreenY?.let { y -> y - rootAt[1] - context.dp(DOCK_GAP_DP) }
                    ?.coerceAtMost(binding.root.height - margin) ?: (binding.root.height - margin)
                val anchorTop = anchorAt[1] - rootAt[1]
                val inDock = keepAboveScreenY != null && anchorAt[1] >= keepAboveScreenY
                val top = (
                    if (inDock) {
                        anchorTop - context.dp(ICON_GAP_DP) - card.height
                    } else {
                        anchorTop + (anchor.height - card.height) / 2
                    }
                    ).coerceIn(margin, (bottom - card.height).coerceAtLeast(margin))
                card.translationX = left.toFloat()
                restingY = top.toFloat()
                card.translationY = restingY
            }
            startExpand()
        }
        // It follows the card when the card resizes (apps taken out) or the
        // window moves (a full-screen card going under the bars).
        binding.folderCard.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> coverBlur() }
        if (blur != null) {
            binding.root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit

                // However the card's window goes, the blur's goes with it.
                override fun onViewDetachedFromWindow(v: View) {
                    v.removeOnAttachStateChangeListener(this)
                    blur.dismiss()
                }
            })
        }

        if (immersive) layOutInScreen(popup, binding.root)
        // The blur's window first, so the card's lies over it.
        blur?.show()
        try {
            popup.showAtLocation(anchor, Gravity.CENTER, 0, 0)
        } catch (e: WindowManager.BadTokenException) {
            blur?.dismiss()
            throw e
        }
        if (immersive) layOutBehindBars(binding.root)
        return popup
    }

    // A popup window fits inside the system bars by default, so the
    // full-screen scrim stopped at them and transparent bars showed the
    // undimmed wallpaper as two bright bands (#256). These let the window
    // run under the bars; the insets listener pads the card back clear.
    @Suppress("DEPRECATION")
    private fun layOutInScreen(popup: PopupWindow, root: View) {
        popup.isClippingEnabled = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) popup.setIsLaidOutInScreen(true)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // Before insets types, the layout flags are what reach the nav bar.
            root.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    // From Android 11 the window's own fit-insets types decide, and
    // PopupWindow has no setter for them: clear them on the shown window's
    // params, which PopupWindow.update() edits in place and so keeps.
    private fun layOutBehindBars(root: View) {
        val decor = root.rootView
        val params = decor.layoutParams as? WindowManager.LayoutParams ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0)
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        context.getSystemService(WindowManager::class.java)?.updateViewLayout(decor, params)
    }


    // Real height of one member tile at the cell width, from a probe holder
    // bound off-screen with the longest label (the one most likely to wrap)
    // and its icon box sized as every member's is. Horizontal paging needs
    // it to size a viewport of whole rows.
    // Horizontal folders page by the viewport: a whole page of columns per
    // swipe, settling with its columns square to the edges. PagerSnapHelper
    // centred a single column instead, so with an even column count the
    // tiles at both edges were cut in half after every swipe, and a fling
    // moved one column.
    // onPage: the page come to rest, and how many there are.
    private fun attachColumnPaging(
        grid: androidx.recyclerview.widget.RecyclerView,
        pageWidth: Int,
        smooth: Boolean,
        onPage: (page: Int, pages: Int) -> Unit
    ) {
        if (pageWidth <= 0) return
        watchFolderBoundary(grid, pageWidth, onPage)
        val announcements = PageAnnouncements(initialPage = 0)
        fun settled(offset: Int) {
            val page = offset / pageWidth
            val pages = (grid.computeHorizontalScrollRange() + pageWidth - 1) / pageWidth
            if (announcements.select(page, pages) == PageAnnouncements.Change.TURN) onPage(page, pages)
        }
        fun snap(offset: Int, target: Int) {
            if (offset == target) {
                settled(offset)
            } else if (smooth) {
                grid.smoothScrollBy(target - offset, 0)
            } else {
                // An instant fling or snap need not send another idle callback.
                grid.scrollBy(target - offset, 0)
                if (grid.computeHorizontalScrollOffset() == target) settled(target)
            }
        }
        fun maxOffset(rv: androidx.recyclerview.widget.RecyclerView) =
            (rv.computeHorizontalScrollRange() - rv.computeHorizontalScrollExtent()).coerceAtLeast(0)
        grid.onFlingListener = object : androidx.recyclerview.widget.RecyclerView.OnFlingListener() {
            override fun onFling(velocityX: Int, velocityY: Int): Boolean {
                val offset = grid.computeHorizontalScrollOffset()
                val page = offset / pageWidth
                val target = (if (velocityX > 0) page + 1 else page) * pageWidth
                snap(offset, target.coerceIn(0, maxOffset(grid)))
                return true
            }
        }
        grid.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: androidx.recyclerview.widget.RecyclerView, newState: Int) {
                if (newState != androidx.recyclerview.widget.RecyclerView.SCROLL_STATE_IDLE) return
                // A drag let go without a fling settles on the nearer page.
                val offset = rv.computeHorizontalScrollOffset()
                val target = (((offset + pageWidth / 2) / pageWidth) * pageWidth).coerceIn(0, maxOffset(rv))
                snap(offset, target)
            }
        })
    }

    // Outward swipes at an edge never turn a page, so the normal
    // settled-page callback has nothing to announce.
    private fun watchFolderBoundary(grid: RecyclerView, width: Int, onPage: (Int, Int) -> Unit) {
        val reader = context.getSystemService(AccessibilityManager::class.java)
        val slop = ViewConfiguration.get(context).scaledPagingTouchSlop
        grid.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private var start = -1
            private var x = 0f
            private var y = 0f

            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        start = if (reader?.isTouchExplorationEnabled == true) {
                            rv.computeHorizontalScrollOffset()
                        } else -1
                        x = e.x
                        y = e.y
                    }
                    MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> start = -1
                    MotionEvent.ACTION_UP -> if (start >= 0 && start == rv.computeHorizontalScrollOffset()) {
                        // PagedGridLayoutManager always lays pages out left to right.
                        val forward = placementPageTurn(e.x - x, e.y - y, slop, rtl = false)
                        val count = rv.computeHorizontalScrollRange() / width
                        if (forward != null && count > 1 && PageSwipeGuard.atBoundary(start / width, count, forward)) {
                            onPage(start / width, count)
                        }
                        start = -1
                    }
                }
                return false
            }
        })
    }

    private fun measureCellHeight(adapter: FolderMemberAdapter, members: List<LauncherItem>, cellWidth: Int): Int {
        val sample = members.maxByOrNull { it.shownLabel.length } ?: return context.dp(72)
        adapter.submit(listOf(sample))
        val holder = adapter.createViewHolder(FrameLayout(context), 0)
        adapter.bindViewHolder(holder, 0)
        holder.itemView.measure(
            View.MeasureSpec.makeMeasureSpec(cellWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        return holder.itemView.measuredHeight.coerceAtLeast(1)
    }

    companion object {
        // The window's corners while the style config sets none, as round as
        // the Window corner radius slider goes; bg_folder's too.
        const val DEFAULT_WINDOW_RADIUS_DP = 32
        // Between a dock folder's card and its icon.
        private const val ICON_GAP_DP = 8
        // The glass rim, about the search bar's.
        const val GLASS_EDGE_DP = 1.25f
        private const val HINT_ALPHA = 0x80

        // A member's icon box grows with the folder's icon size
        // (FolderMemberAdapter), so its cell grows with it, as the drawer's
        // automatic cell does; a smaller icon keeps the base cell for its
        // label.
        private fun cellWidthPx(context: Context, iconScale: Float): Int =
            (context.dp(CELL_WIDTH_DP) * iconScale.coerceAtLeast(1f)).toInt()

        // The member grid's width: a cell per column, as wide as the icon
        // size needs, held inside the screen. The settings preview draws
        // its window at this width too.
        fun gridWidthPx(context: Context, columns: Int, iconScale: Float): Int =
            min(
                columns * cellWidthPx(context, iconScale),
                context.resources.displayMetrics.widthPixels - context.dp(48)
            )

        // How many columns a folder of `count` apps opens with. The preview
        // asks too, to show the window's top-left corner.
        fun columnsFor(context: Context, count: Int, columnsOverride: Int, immersive: Boolean, iconScale: Float): Int {
            if (columnsOverride > 0) return columnsOverride
            val metrics = context.resources.displayMetrics
            val narrowest = (context.dp(MIN_CELL_WIDTH_DP) * iconScale.coerceAtLeast(1f)).toInt()
            val fits = (metrics.widthPixels - context.dp(48)) / narrowest
            val portraitColumns = if (immersive) 4 else autoColumns(count, fits)
            // Landscape has width to spare and very little height: the same
            // column count there makes a tall card that has to scroll before
            // it has shown four apps, so the members lay out wider instead.
            // Capped by what the window can actually hold, and never wider
            // than the folder has members to fill.
            return if (metrics.widthPixels <= metrics.heightPixels) {
                portraitColumns
            } else {
                val fitsWidth = ((metrics.widthPixels - context.dp(48)) / cellWidthPx(context, iconScale))
                    .coerceAtLeast(2)
                (portraitColumns + LANDSCAPE_EXTRA_COLUMNS)
                    .coerceAtMost(fitsWidth)
                    .coerceAtMost(count.coerceAtLeast(2))
            }
        }

        // Auto: the squarest grid for the folder's size, as the reference
        // launcher's folders open (#517): 4 apps 2x2, 9 apps 3x3, 12 apps
        // 4x3, 25 apps 5x5. Past what the screen fits, as many as fit.
        fun autoColumns(count: Int, fits: Int): Int =
            ceil(sqrt(count.toDouble())).toInt().coerceAtLeast(2).coerceAtMost(fits.coerceAtLeast(MIN_AUTO_COLUMNS))

        // 70%-black dim behind the immersive card (#B3000000).
        private const val IMMERSIVE_SCRIM = -0x4D000000

        // Member tile width at the base icon size: the 48dp icon plus room
        // for a one-line 12sp label.
        private const val CELL_WIDTH_DP = 76

        // The narrowest cell Auto packs a big folder into, its label
        // shortened to fit; gridWidthPx narrows the cells to the screen.
        private const val MIN_CELL_WIDTH_DP = 64

        // Auto's columns on the narrowest screen, as before #517.
        private const val MIN_AUTO_COLUMNS = 4

        // Columns a landscape folder gains over its portrait count, trading
        // the height it does not have for the width it does.
        private const val LANDSCAPE_EXTRA_COLUMNS = 2

        // The card takes over from its icon, and a full-screen card's
        // dimming comes in. The card's own motion is FolderReveal's.
        private const val SCRIM_MS = 100L

        // How far into the close the card starts to fade.
        private const val FADE_AFTER = 0.45f

        // The blur follows the card all the way, so it can come in with the
        // card's contents, from 15% to 65% of the opening, and go over the
        // first 60% of the close, before the card fades.
        private const val BLUR_IN_FROM = 0.15f
        private const val BLUR_IN_FOR = 0.5f
        private const val BLUR_OUT = 0.6f

        private const val LIFT_MS = 200L

        // Room left between the card's title row and the keyboard's top.
        private const val KEYBOARD_GAP_DP = 12
        // A window card's distance from the screen's edges, wide enough for
        // its shadow to fade out inside the window.
        private const val CARD_MARGIN_DP = 20
        // Between a card and the dock it stays above.
        private const val DOCK_GAP_DP = 8
        // Estimates for sizing the grid above the dock before the card is
        // measured: the status bar, the title row with the card's padding,
        // the padding alone, and the least grid left to scroll in.
        private const val STATUS_ROOM_DP = 48
        private const val CARD_CHROME_DP = 88
        private const val CARD_PADDING_DP = 32
        private const val MIN_GRID_DP = 96
    }
}
