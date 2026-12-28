package com.supernova.launcher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.core.view.isEmpty
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import com.supernova.launcher.R
import com.supernova.launcher.data.SettingEnumSerializer
import com.supernova.launcher.ui.theme.ResolvedSurface
import android.os.Build

// The visible card stays between the system bars. Only its shadow gutter
// can extend beyond those bounds (#647).
internal class PopupMenuBounds(windowHeight: Int, insetTop: Int, insetBottom: Int, edge: Int, pad: Int) {
    val top = insetTop + edge
    val bottom = windowHeight - insetBottom
    val maxWindowHeight = minOf(windowHeight, (bottom - top).coerceAtLeast(0) + 2 * pad)

    fun cardTop(preferred: Int, height: Int): Int =
        preferred.coerceIn(top, maxOf(top, bottom - height))
}

// The optional extra rows an item popup can carry, configured per surface by
// the popupItemsHome / popupItemsDrawer prefs.
enum class PopupExtraRow {
    HIDE,
    UNINSTALL,
    PLAY_STORE,
    CLOSE_APP,
    RELAUNCH,
    SAVE_APK,

    // The drawer menu's tick list of drawer tabs and folders (#533).
    DRAWER_GROUPS;

    companion object {
        fun fromName(name: String): PopupExtraRow? =
            entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
    }
}

// Codec for the popupItems* prefs: "" = surface defaults (today's behavior),
// "NONE" = explicitly nothing, else comma-joined PopupExtraRow names. The
// NONE token exists because "" already means "defaults", so an all-unchecked
// selection needs its own spelling.
object PopupRows {
    const val NONE_TOKEN = "NONE"

    // HIDE only makes sense in the drawer (the workspace has Remove).
    val homeChoices = listOf(
        PopupExtraRow.PLAY_STORE, PopupExtraRow.CLOSE_APP,
        PopupExtraRow.RELAUNCH, PopupExtraRow.SAVE_APK
    )
    // UNINSTALL is drawer-only too: the workspace menu removes the item, it
    // never uninstalls the app.
    val drawerChoices = listOf(PopupExtraRow.HIDE, PopupExtraRow.UNINSTALL) + homeChoices + PopupExtraRow.DRAWER_GROUPS

    // Defaults reproduce the pre-phase-6 menus: the drawer had a Hide row,
    // the workspace menu had no extras.
    val homeDefaults: Set<PopupExtraRow> = emptySet()
    // Uninstall was an unconditional row before it became configurable, so it
    // has to be in the defaults for the menu to look unchanged.
    val drawerDefaults: Set<PopupExtraRow> = setOf(PopupExtraRow.HIDE, PopupExtraRow.UNINSTALL)

    fun decode(stored: String, defaults: Set<PopupExtraRow>): Set<PopupExtraRow> = when {
        stored.isEmpty() -> defaults
        stored.equals(NONE_TOKEN, ignoreCase = true) -> emptySet()
        else -> stored.split(',').mapNotNull(PopupExtraRow::fromName).toSet()
    }

    fun encode(rows: Set<PopupExtraRow>): String =
        if (rows.isEmpty()) NONE_TOKEN
        else PopupExtraRow.entries.filter { it in rows }.joinToString(",") { it.name }
}

// The launcher's own item context menu: a PopupWindow styled by the resolved
// POPUP surface, with leading icons, an optional notification-preview block
// on top and an app-shortcut block below, both divider-separated.
//
// Contract parity with android.widget.PopupMenu (the drag interplay in
// LauncherActivity depends on it): rows run their action and dismiss, and the
// dismiss listener fires exactly once on any dismissal path.
// Long-press menu layout (popupStyle pref, C4). BLOCK is the classic single
// slab; PILLS floats every row as its own pill; ANDROID12 is the large-radius
// spaced look of the platform's 12-era menus.
@kotlinx.serialization.Serializable(with = PopupMenuStyle.Names::class)
enum class PopupMenuStyle {
    BLOCK,
    PILLS,
    ANDROID12;

    // "Visually group shortcuts" splits a group into tiles; pills are
    // one row each already, so there it has nothing to do.
    val canGroup: Boolean get() = this != PILLS

    // Its name in the store and in a backup, read back leniently.
    object Names : SettingEnumSerializer<PopupMenuStyle>("PopupMenuStyle", entries, BLOCK)

    companion object {
        fun fromName(name: String): PopupMenuStyle = Names.parse(name)
    }
}

// Where an action goes among a menu's actions, whatever order they are
// added in: what takes the item away (Remove, Uninstall) always ends them,
// with App info right before it.
enum class MenuPlace { ACTION, APP_INFO, REMOVE }

class SupernovaPopupMenu(
    private val context: Context,
    surface: ResolvedSurface,
    // Animations.factor; 0 and the menu neither grows in nor shrinks away.
    private val speed: Float = 1f,
    // popupCardBg pref: app-shortcut rows render inside a rounded inner card
    // instead of behind a divider.
    private val cardBackground: Boolean = false,
    private val style: PopupMenuStyle = PopupMenuStyle.BLOCK,
    // "Visually group shortcuts": the shortcut and notification groups
    // leave the menu's slab for tile groups of their own (newTileGroup).
    groupShortcuts: Boolean = false
) {

    // popupActionIcons: addRow's rows go into rows of icons instead. Set
    // before any row is added.
    var actionIcons: Boolean = false

    private val surfaceColor = surface.surface
    private val grouped = groupShortcuts && style.canGroup

    private enum class Group { NOTIFICATION, MAIN, SHORTCUT }

    private val density = context.resources.displayMetrics.density
    private val textColor = surface.text
    private val subTextColor = (0xB3 shl 24) or (surface.text and 0xFFFFFF)
    private val dividerColor = (0x33 shl 24) or (surface.text and 0xFFFFFF)

    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        minimumWidth = context.dp(216)
        when (style) {
            // Pills carry the surface per row; the container stays bare.
            PopupMenuStyle.PILLS -> setPadding(0, context.dp(2), 0, context.dp(2))
            PopupMenuStyle.BLOCK, PopupMenuStyle.ANDROID12 -> {
                setPadding(0, context.dp(if (style == PopupMenuStyle.ANDROID12) 10 else 8), 0, context.dp(if (style == PopupMenuStyle.ANDROID12) 10 else 8))
                background = com.supernova.launcher.ui.theme.SurfaceShapes.background(
                    surface.surface,
                    null,
                    context.dp(if (style == PopupMenuStyle.ANDROID12) 28 else 20).toFloat()
                )
                clipToOutline = true
            }
        }
    }

    // Menus stay short (<= ~12 rows) but notifications + shortcuts can push a
    // small screen past its height; the scroll container caps it.
    // BLOCK and ANDROID12 are one slab, so the lift belongs on the scroller
    // and the shadow follows the slab's rounded outline. PILLS has no slab -
    // each row is its own floating pill - so those rows carry their own lift
    // instead, and a shadow here would draw a rectangle behind the gaps.
    private val scroller = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        if (style != PopupMenuStyle.PILLS) {
            background = content.background
            content.background = null
            clipToOutline = true
            elevation = ELEVATION_DP * density
        }
        addView(
            content,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    // A transparent gutter for the shadow to fall into. The popup window is
    // sized to its content, so without this the window ends at the menu's edge
    // and clips the shadow away - which is what elevation on the window itself
    // has been doing all along.
    private val shadowRoom: android.widget.FrameLayout = object : android.widget.FrameLayout(context) {
        override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
            // The fixed window extends past the card. Treat a down in that
            // transparent space like an outside touch, before routing to children.
            val outside = event.y < scroller.top || event.y >= scroller.bottom
            if (fixedWindow && outside && event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                dismiss()
                return true
            }
            return super.dispatchTouchEvent(event)
        }
    }.apply {
        clipToPadding = false
        clipChildren = false
        setPadding(context.dp(SHADOW_PAD_DP), context.dp(SHADOW_PAD_DP), context.dp(SHADOW_PAD_DP), context.dp(SHADOW_PAD_DP))
        addView(
            scroller,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    // Shown non-focusable and non-touch-modal: item menus appear DURING the
    // long-press gesture, and a touch-modal window would take over the still
    // -down stream - killing the lazy drag start that move-to-drag
    // depends on. makeModal() upgrades the window once the finger lifts.
    private val popup = PopupWindow(
        shadowRoom,
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
        false
    ).apply {
        setBackgroundDrawable(ColorDrawable(0))
        isOutsideTouchable = true
        // Lets the window extend past the screen edge so the menu can sit
        // where it was asked to with its shadow gutter hanging off; otherwise
        // the system pushes an oversized window back inside and drags the menu
        // off its mark by the gutter's width.
        isClippingEnabled = false
        // FLAG_NOT_FOCUSABLE already implies not-touch-modal, so the
        // still-down gesture keeps streaming on Android 9 too; setTouchModal
        // (API 29+) just makes it explicit.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isTouchModal = false
        setOnDismissListener {
            resize?.cancel()
            onDismiss?.invoke()
            returnFocus()
        }
    }

    // A screen reader that explores by touch (TalkBack): its long-press is a
    // double-tap and hold, or the Long press action with no finger down at
    // all, and either way the menu has to be a window it can move into the
    // moment it shows (#604).
    private val accessibility = context.getSystemService(AccessibilityManager::class.java)
    private val screenReader: Boolean
        get() = accessibility?.isEnabled == true && accessibility.isTouchExplorationEnabled

    // What the menu was opened from, for the screen reader's focus to go back
    // to when the menu closes without a row being chosen (back, or a tap
    // outside).
    private var anchorView: View? = null
    private var rowChosen = false
    private var onDismiss: (() -> Unit)? = null

    private fun returnFocus() {
        val anchor = anchorView ?: return
        anchorView = null
        if (rowChosen || !screenReader || !anchor.isAttachedToWindow) return
        focusForReader(anchor)
    }

    // A menu opening takes the screen reader into it, and one closed with
    // back puts it back on the item, as any menu does: the reader would
    // otherwise stay on the item behind the menu, and after back on
    // nothing (#604).
    @android.annotation.SuppressLint("AccessibilityFocus")
    private fun focusForReader(view: View) {
        view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
    }

    // The menu's first row, where the screen reader starts.
    private fun firstRow(view: View = content): View? = when {
        !view.isShown -> null
        view.isClickable && view !== content -> view
        else -> (view as? ViewGroup)?.children?.firstNotNullOfOrNull { firstRow(it) }
    }

    // What a screen reader calls the menu as it opens: the item's own name
    // with "options", as in "Chrome options".
    private fun paneTitle(anchor: View): CharSequence {
        val name = nameOf(anchor)?.toString()?.trim()
        return if (name.isNullOrEmpty()) {
            context.getString(R.string.group_popup)
        } else {
            context.getString(R.string.popup_menu_title, name)
        }
    }

    private fun nameOf(view: View): CharSequence? =
        view.contentDescription?.takeIf { it.isNotBlank() }
            ?: (view as? TextView)?.text?.takeIf { it.isNotBlank() }
            ?: (view as? ViewGroup)?.children?.firstNotNullOfOrNull { nameOf(it) }

    // Whether the menu has been handed back to the user - finger up, no drag -
    // and should now behave like any other menu. The host reads it to decide
    // whether a touch landing outside belongs to the menu.
    var isModal: Boolean = false
        private set

    // The finger is up and no drag happened: behave like a normal menu again,
    // so back dismisses and an outside tap only closes it.
    //
    // Touch-modality cannot be turned back on here, though it reads as if it
    // can: PopupWindow.update() recomputes the window flags but never touches
    // FLAG_NOT_TOUCH_MODAL, so the window carries the value it was shown with
    // for life, and setTouchModal(true) now would silently do nothing. The
    // window therefore keeps letting outside touches through to the launcher,
    // and the host swallows them on this window's behalf.
    //
    // Which is why the window also stops watching for them itself: two owners
    // dismissing on the same tap is a race, and the tap that lost would fall
    // through and launch whatever it landed on.
    fun makeModal() {
        isModal = true
        popup.isFocusable = true
        popup.isOutsideTouchable = false
        popup.update()
    }

    val isShowing: Boolean get() = popup.isShowing

    private var lastGroup: Group? = null
    private var rowCount = 0

    val hasRows: Boolean get() = rowCount > 0

    fun setOnDismissListener(listener: (() -> Unit)?) {
        onDismiss = listener
    }

    // One "Title — text" line; tapping fires onClick (the notification's
    // contentIntent) and dismisses. With onSwipeAway, a sideways swipe
    // clears it and takes the line out of the open menu (#424).
    // SwipeAwayTouch hands every touch that isn't a swipe to the row's own
    // onTouchEvent, so a tap still clicks it, accessibility included.
    fun addNotification(title: String, text: String, onSwipeAway: (() -> Unit)? = null, onClick: () -> Unit) {
        beginGroup(Group.NOTIFICATION)
        val icon = MenuIcon.Glyph(R.drawable.ic_menu_notification, NOTIFICATION_ICON_DP)
        val row = buildRow(notificationLabel(title, text), icon, sub = true, rowClick(onClick))
        addGroupRow(row, content)
        notificationRows.add(row)
        swipeAway(row, onSwipeAway)
        rowCount++
    }

    // A notification line the menu has not shown yet.
    class NotificationLine(
        val title: String,
        val text: String,
        val onSwipeAway: (() -> Unit)?,
        val onClick: () -> Unit
    )

    // The line that takes a swiped one's place: the app's next notification
    // not shown yet, as Launcher3's popup brings up its next one, so each
    // notification behind the badge can be cleared here. Null, or a null
    // answer, leaves the line to go.
    var nextNotification: (() -> NotificationLine?)? = null

    private val notificationRows = ArrayList<View>()

    private fun notificationLabel(title: String, text: String): CharSequence = SpannableStringBuilder().apply {
        if (title.isNotBlank()) {
            append(title)
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (title.isNotBlank() && text.isNotBlank()) append("  —  ")
        if (text.isNotBlank()) append(text)
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun swipeAway(row: LinearLayout, onSwipeAway: (() -> Unit)?) {
        row.setOnTouchListener(
            onSwipeAway?.let {
                SwipeAwayTouch {
                    it()
                    replaceNotificationRow(row)
                }
            }
        )
    }

    // A cleared line's place goes to the next notification, faded in where
    // the swipe left it; with none waiting, the line leaves the menu.
    private fun replaceNotificationRow(row: LinearLayout) {
        val next = nextNotification?.invoke() ?: return removeNotificationRow(row)
        (row.getChildAt(1) as TextView).text = notificationLabel(next.title, next.text)
        row.setOnClickListener(rowClick(next.onClick))
        swipeAway(row, next.onSwipeAway)
        row.translationX = 0f
        row.animate().alpha(1f).setDuration((REFILL_MS * speed).toLong())
    }

    // A cleared notification's line leaves the open menu. The last one takes
    // its group's tile slab or the rule under the group along, and the card
    // shrinks toward its anchor.
    private fun removeNotificationRow(row: View) {
        val parent = row.parent as? ViewGroup ?: return
        parent.removeView(row)
        notificationRows.remove(row)
        rowCount--
        if (notificationRows.isEmpty()) {
            if (parent !== content && parent.isEmpty()) content.removeView(parent)
            while (content.childCount > 0 && content.getChildAt(0).tag == SEPARATOR) content.removeViewAt(0)
        }
        if (!hasRows) dismiss() else refit()
    }

    // Resize from the original edge, even if the taller list had to move
    // away from it to clear a system bar.
    private data class Placement(val left: Int, val edgeY: Int, val above: Boolean, val bounds: PopupMenuBounds) {
        fun cardTop(height: Int) = bounds.cardTop(if (above) edgeY - height else edgeY, height)
    }

    // WindowManager can move a popup separately from resizing its surface.
    // For switchable menus keep the window still and animate only the card.
    private var fixedWindow = false

    private fun prepareFixedWindow(at: Placement, height: Int): Int {
        popup.height = at.bounds.maxWindowHeight
        sizeCard(at, height)
        return at.bounds.top
    }

    private fun sizeCard(at: Placement, height: Int) {
        val params = scroller.layoutParams as android.widget.FrameLayout.LayoutParams
        params.topMargin = at.cardTop(height) - at.bounds.top
        params.height = height
        scroller.layoutParams = params
    }

    private var placed: Placement? = null

    private var resize: ValueAnimator? = null

    private fun refit(animate: Boolean = false) {
        val at = placed
        if (at == null || !popup.isShowing) return
        resize?.cancel()
        val pad = context.dp(SHADOW_PAD_DP)
        scroller.measure(
            View.MeasureSpec.makeMeasureSpec(popup.width - 2 * pad, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(at.bounds.maxWindowHeight - 2 * pad, View.MeasureSpec.AT_MOST)
        )
        val target = scroller.measuredHeight
        if (!fixedWindow) {
            popup.update(at.left - pad, at.cardTop(target) - pad, popup.width, target + 2 * pad)
        } else if (!animate || scroller.height == target) {
            sizeCard(at, target)
        } else {
            // A second tap reverses from the current size, even mid-transition.
            resize = ValueAnimator.ofInt(scroller.height, target).apply {
                duration = (REFILL_MS * speed).toLong()
                interpolator = Motion.OUT
                addUpdateListener { sizeCard(at, it.animatedValue as Int) }
                start()
            }
        }
    }

    // dimmed: greyed, for an action this item can't have. It still takes a
    // tap, for onClick to say why.
    fun addRow(
        label: CharSequence,
        @DrawableRes icon: Int,
        place: MenuPlace = MenuPlace.ACTION,
        dimmed: Boolean = false,
        onClick: () -> Unit
    ) {
        beginGroup(Group.MAIN)
        if (actionIcons) {
            val button = addActionIcon(label, icon, onClick)
            if (dimmed) dim(button, listOf(button))
            places[button] = place
        } else {
            val row = buildRow(label, MenuIcon.Glyph(icon), sub = false, rowClick(onClick))
            if (dimmed) dim(row, row.children.toList())
            val next = places.entries.firstOrNull { it.value > place }?.key
            // At the end, unless rows that go after it are in already.
            content.addView(row, next?.let(content::indexOfChild) ?: -1)
            places[row] = place
            if (next != null) sortPlaces()
        }
        rowCount++
    }

    // Only what the action draws fades, not its pill; a screen reader says
    // it is disabled.
    private fun dim(action: View, drawn: List<View>) {
        drawn.forEach { it.alpha = DIMMED_ALPHA }
        ViewCompat.setAccessibilityDelegate(action, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.isEnabled = false
            }
        })
    }

    // The actions' rows or icons and their places, in the order shown.
    private val places = LinkedHashMap<View, MenuPlace>()

    private fun sortPlaces() {
        val sorted = places.entries.sortedBy { it.value }.map { it.toPair() }
        places.clear()
        places.putAll(sorted)
    }

    // The icon row a menu's actions go into with popupActionIcons on. Past
    // ACTION_ICONS_PER_ROW they wrap onto another.
    private var actionStrip: LinearLayout? = null
    private val actionStrips = mutableListOf<LinearLayout>()

    // The icons in their places, shared out evenly over the rows they fill,
    // so six actions sit three and three rather than five over a lone one
    // (#237).
    private fun balanceActionStrips() {
        if (actionStrips.isEmpty()) return
        sortPlaces()
        val buttons = places.keys.toList()
        val perRow = (buttons.size + actionStrips.size - 1) / actionStrips.size
        actionStrips.forEach { it.removeAllViews() }
        buttons.forEachIndexed { index, button -> actionStrips[index / perRow].addView(button) }
    }

    // An action as an icon alone: its name is its tooltip (held) and what a
    // screen reader says.
    private fun addActionIcon(label: CharSequence, @DrawableRes icon: Int, onClick: () -> Unit): View {
        val strip = actionStrip?.takeIf { it.childCount < ACTION_ICONS_PER_ROW } ?: LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(context.dp(8), context.dp(2), context.dp(8), context.dp(2))
            if (style == PopupMenuStyle.PILLS) {
                background = GradientDrawable().apply {
                    setColor(surfaceColor)
                    cornerRadius = context.dp(24).toFloat()
                }
                elevation = ELEVATION_DP * density
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            content.addView(this)
            actionStrip = this
            actionStrips += this
        }
        val button = ImageView(context).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(textColor)
            // The glyph alone: the button's ripple keeps its strength.
            imageAlpha = MenuIcon.IMAGE_ALPHA
            val pad = context.dp(ACTION_ICON_PAD_DP)
            setPadding(pad, pad, pad, pad)
            foreground = rippleDrawable()
            contentDescription = label
            androidx.appcompat.widget.TooltipCompat.setTooltipText(this, label)
            setOnClickListener {
                rowChosen = true
                dismiss()
                onClick()
            }
            layoutParams = LinearLayout.LayoutParams(context.dp(ACTION_ICON_DP), context.dp(ACTION_ICON_DP))
        }
        strip.addView(button)
        return button
    }

    // The last group. In Minimised mode, wait for the first tap before
    // loading shortcut icons and wiring up drag, then reuse those rows.
    fun <T> addShortcuts(mode: PopupShortcutMode, items: List<T>, add: (T) -> Unit) {
        if (items.isEmpty() || mode == PopupShortcutMode.HIDE) return
        if (mode == PopupShortcutMode.SHOW) return items.forEach(add)

        fixedWindow = speed > 0f
        val menu = disclosure(R.string.popup_expand_menu, R.drawable.ic_menu_actions)
        menu.isVisible = false
        content.addView(menu)
        beginGroup(Group.SHORTCUT)
        val shortcuts = disclosure(R.string.picker_tab_shortcuts, R.drawable.ic_menu_shortcuts)
        addGroupRow(shortcuts, shortcutCard ?: content)
        val group = shortcuts.parent as ViewGroup

        fun expandShortcuts(expand: Boolean) {
            // Include any notifications still present, and icon-only strips.
            content.children.takeWhile { it !== menu }.forEach { it.isVisible = !expand }
            menu.isVisible = expand
            shortcuts.isVisible = !expand
            val first = group.indexOfChild(shortcuts) + 1
            if (expand && first == group.childCount) items.forEach(add)
            for (i in first until group.childCount) group.getChildAt(i).isVisible = expand
            scroller.scrollTo(0, 0)
            refit(animate = true)
            reveal(if (expand) menu else shortcuts)
        }
        shortcuts.setOnClickListener { expandShortcuts(true) }
        menu.setOnClickListener { expandShortcuts(false) }
    }

    private fun disclosure(@StringRes label: Int, @DrawableRes icon: Int): LinearLayout {
        val row = buildRow(context.getString(label), MenuIcon.Glyph(icon), sub = false, null)
        row.minimumHeight = context.dp(ACTION_ICON_DP)
        ViewCompat.setStateDescription(row, context.getString(R.string.a11y_collapsed))
        (row.getChildAt(1).layoutParams as LinearLayout.LayoutParams).weight = 1f
        val size = context.dp(MenuIcon.GLYPH_DP)
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_chevron_down)
            imageTintList = ColorStateList.valueOf(subTextColor)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, size, size)
        return row
    }

    private fun reveal(toggle: View) {
        if (!popup.isShowing) return
        if (screenReader) {
            content.doOnPreDraw { if (toggle.isShown) focusForReader(toggle) }
        }
        if (speed <= 0f) return
        content.animate().cancel()
        content.alpha = 0f
        content.animate().alpha(1f).setInterpolator(Motion.OUT)
            .setDuration((REFILL_MS * speed).toLong()).start()
    }

    // App shortcuts render with their own badged icon, untinted (the
    // caller's stand-in for one without, or the system's). A held
    // shortcut can be dragged out onto the home screen: onLongPress arms that
    // with the row, and this menu's own window (window) carries the gesture.
    fun addShortcut(
        label: CharSequence,
        icon: Drawable?,
        onLongPress: ((View) -> Unit)? = null,
        onClick: () -> Unit
    ) {
        beginGroup(Group.SHORTCUT)
        val art = MenuIcon.Art(icon ?: context.packageManager.defaultActivityIcon)
        val row = buildRow(label, art, sub = false, rowClick(onClick))
        if (onLongPress != null) {
            row.setOnLongClickListener { view ->
                view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                onLongPress(view)
                true
            }
        }
        addGroupRow(row, shortcutCard ?: content)
        rowCount++
    }

    // The menu's window, for a drag taken out of it: its touches can be handed
    // to the drag engine (setTouchInterceptor), and the engine keeps it open,
    // hidden, until the drop.
    val window: PopupWindow get() = popup

    // The tile group rows are going into while a grouped shortcut or
    // notification group is open; null otherwise.
    private var tileGroup: LinearLayout? = null

    // The grouped look: each row a filled tile two dp from the next, and
    // the group's rounded outline clipping the outer corners of the first
    // and last. Inset like the shortcut card, and rounded to sit concentric
    // with the menu's corners.
    private fun newTileGroup(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(0)
            cornerRadius = context.dp(if (style == PopupMenuStyle.ANDROID12) 20 else 12).toFloat()
        }
        clipToOutline = true
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = context.dp(GROUP_INSET_DP)
            rightMargin = context.dp(GROUP_INSET_DP)
            topMargin = if (content.childCount > 0) context.dp(6) else 0
            bottomMargin = context.dp(2)
        }
        content.addView(this)
    }

    // A row inside the shortcut card or a tile group gives back the group's
    // inset, so its icon and label line up with the slab's own rows.
    private fun addGroupRow(row: View, parent: LinearLayout) {
        val tiles = tileGroup
        if (tiles != null || parent === shortcutCard) {
            row.setPaddingRelative(
                row.paddingStart - context.dp(GROUP_INSET_DP), row.paddingTop, row.paddingEnd, row.paddingBottom
            )
        }
        if (tiles == null) {
            parent.addView(row)
            return
        }
        row.background = GradientDrawable().apply { setColor((0x1F shl 24) or (textColor and 0xFFFFFF)) }
        val spaced = tiles.isNotEmpty() && tiles.getChildAt(tiles.childCount - 1).isVisible
        (row.layoutParams as LinearLayout.LayoutParams).topMargin = if (spaced) context.dp(2) else 0
        tiles.addView(row)
    }

    // The shortcut group's card (cardBackground mode), created on the first
    // shortcut row: a slightly text-tinted rounded slab inset from the edges.
    private var shortcutCard: LinearLayout? = null

    private fun ensureShortcutCard(): LinearLayout = shortcutCard ?: LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor((0x14 shl 24) or (textColor and 0xFFFFFF))
            cornerRadius = context.dp(12).toFloat()
        }
        clipToOutline = true
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = context.dp(GROUP_INSET_DP)
            rightMargin = context.dp(GROUP_INSET_DP)
            topMargin = context.dp(6)
            bottomMargin = context.dp(2)
        }
        content.addView(this)
        shortcutCard = this
    }

    // touchX is where the finger went down, in window coordinates. An icon is
    // small enough that its own edge is the same answer, but a drawer row in
    // list style runs the full width of the screen, and a menu pinned to that
    // row's leading edge opens nowhere near the finger that opened it. Callers
    // with no touch to point at pass nothing and get the anchor's edge.
    // The menu as built, never shown: the Icons & labels preview draws it
    // beside its icons.
    fun previewView(): View {
        balanceActionStrips()
        return popup.contentView
    }

    fun show(anchor: View, touchX: Float? = null): SupernovaPopupMenu {
        // Before measuring: a menu long-pressed out of the drawer or the
        // search overlay opens with the keyboard up otherwise.
        anchor.hideKeyboardForWindow()
        balanceActionStrips()

        // Placed absolutely rather than as a drop-down: showAsDropDown only
        // slides a too-tall popup, it doesn't flip it, so an anchor near the
        // screen bottom pushes rows under the nav bar - and its offsets mirror
        // themselves under a right-to-left layout, where one measured from a
        // touch must not.
        val window = anchor.rootView
        val pad = context.dp(SHADOW_PAD_DP)
        val edge = context.dp(8)
        val bars = ViewCompat.getRootWindowInsets(anchor)?.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        val bounds = PopupMenuBounds(window.height, bars?.top ?: 0, bars?.bottom ?: 0, edge, pad)
        val root = popup.contentView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(window.width, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(bounds.maxWindowHeight, View.MeasureSpec.AT_MOST)
        )
        // The measurement includes the shadow gutter; the menu people see is
        // what sits inside it.
        val cardWidth = root.measuredWidth - pad * 2
        val cardHeight = root.measuredHeight - pad * 2
        content.minimumWidth = cardWidth

        val location = IntArray(2)
        anchor.getLocationInWindow(location)
        // Positions are the popup window's, and the window is the menu plus
        // its shadow gutter on every side - so what is clamped to the screen is
        // the menu, and the offsets handed to the window are the menu's minus
        // the gutter. The gutter is allowed off-screen (isClippingEnabled),
        // which is what lets the menu land exactly where it was asked to.
        popup.width = cardWidth + pad * 2
        popup.height = cardHeight + pad * 2

        val originX = touchX ?: (location[0] + anchor.width / 2f)
        val cardLeft = (touchX?.toInt() ?: location[0])
            .coerceIn(edge, maxOf(edge, window.width - cardWidth - edge))
        val gap = context.dp(2)
        val anchorBottom = location[1] + anchor.height
        val above = bounds.bottom - anchorBottom < cardHeight + gap
        val preferredTop = if (above) location[1] - cardHeight - gap else anchorBottom + gap
        val cardTop = bounds.cardTop(preferredTop, cardHeight)
        val at = Placement(cardLeft, if (above) cardTop + cardHeight else cardTop, above, bounds)
        val windowTop = if (fixedWindow) prepareFixedWindow(at, cardHeight) else cardTop
        // The application window's token, never the anchor's own: a folder
        // card is itself a panel window, and the window manager refuses a
        // panel whose parent is another panel (BadTokenException on a member
        // long-press). The card fills the window, so its coordinates are the
        // window's too.
        val appWindow = (context as? android.app.Activity)?.window?.decorView ?: anchor
        // Under a screen reader the menu is a window to move into at once,
        // not one waiting for a lift (makeModal): focusable, so back closes
        // it, and named, so it is announced. Still not touch-modal, so a
        // double-tap and hold can carry on into a drag as a finger would.
        val reader = screenReader
        anchorView = anchor
        rowChosen = false
        if (reader) popup.isFocusable = true
        ViewCompat.setAccessibilityPaneTitle(shadowRoom, paneTitle(anchor))
        // Out of the touch, or the anchor's middle, along the edge it faces.
        MenuMotion.show(
            popup,
            pivotX = pad + (originX - cardLeft).coerceIn(0f, cardWidth.toFloat()),
            pivotY = pad + (cardTop - windowTop) + if (above) cardHeight.toFloat() else 0f,
            speed = speed
        ) {
            popup.showAtLocation(appWindow, Gravity.NO_GRAVITY, cardLeft - pad, windowTop - pad)
        }
        placed = at
        // Once the window has its first layout: the screen reader's focus
        // goes to the first row, and leaves the item behind the menu.
        if (reader) {
            shadowRoom.post {
                val row = firstRow().takeIf { popup.isShowing }
                row?.let(::focusForReader)
            }
        }
        return this
    }

    fun dismiss() = popup.dismiss()

    private fun beginGroup(group: Group) {
        // Pills separate rows by their own margins; no dividers or cards.
        if (style == PopupMenuStyle.PILLS) {
            lastGroup = group
            return
        }
        // A tile group stands apart by its own margins: no divider or card.
        if (grouped && group != Group.MAIN) {
            if (lastGroup != group) tileGroup = newTileGroup()
            lastGroup = group
            return
        }
        val afterTiles = tileGroup != null
        tileGroup = null
        // Card mode replaces the shortcut group's divider with the card slab.
        if (cardBackground && group == Group.SHORTCUT) {
            if (lastGroup != group) ensureShortcutCard()
            lastGroup = group
            return
        }
        if (lastGroup != null && lastGroup != group && !afterTiles) {
            // Android 12 spaces groups instead of ruling them apart.
            if (style == PopupMenuStyle.ANDROID12) {
                content.addView(
                    View(context).apply { tag = SEPARATOR },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(6))
                )
            } else {
                content.addView(divider().apply { tag = SEPARATOR })
            }
        }
        lastGroup = group
    }

    private fun buildRow(
        label: CharSequence,
        icon: MenuIcon,
        sub: Boolean,
        onClick: View.OnClickListener?
    ): LinearLayout {
        val iconView = MenuIcon.view(context, icon, textColor)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val vPad = if (style == PopupMenuStyle.ANDROID12) 13 else 11
            setPaddingRelative(
                MenuIcon.rowStart(iconView), context.dp(vPad),
                context.dp(MenuIcon.ROW_END_DP), context.dp(vPad)
            )
            if (style == PopupMenuStyle.PILLS) {
                background = GradientDrawable().apply {
                    setColor(surfaceColor)
                    cornerRadius = context.dp(24).toFloat()
                }
                clipToOutline = true
                elevation = ELEVATION_DP * density
            }
            foreground = rippleDrawable()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (style == PopupMenuStyle.PILLS) {
                    topMargin = context.dp(2)
                    bottomMargin = context.dp(2)
                }
            }
            setOnClickListener(onClick)
        }
        row.addView(iconView)
        row.addView(
            FadingTextView(context).apply {
                text = label
                maxLines = 1
                maxWidth = context.dp(220)
                setTextColor(if (sub) subTextColor else textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (sub) 13f else 14f)
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        return row
    }

    private fun rowClick(onClick: () -> Unit) = View.OnClickListener {
        rowChosen = true
        dismiss()
        onClick()
    }

    private fun divider(): View = View(context).apply {
        setBackgroundColor(dividerColor)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, context.dp(1)
        ).apply {
            topMargin = context.dp(6)
            bottomMargin = context.dp(6)
            marginStart = context.dp(14)
            marginEnd = context.dp(14)
        }
    }

    private fun rippleDrawable(): Drawable? {
        val value = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return if (value.resourceId != 0) context.getDrawable(value.resourceId) else null
    }


    companion object {
        // The menu's lift, and the room the window leaves around it for the
        // shadow that lift casts.
        // The gutter is generous against the lift on purpose: a material
        // shadow reaches about twice its elevation below the card, and a
        // gutter that merely looks roomy cuts the gradient off mid-fade,
        // leaving a hard line under the menu. Overshooting is free - the
        // gutter is transparent and may hang off the screen.
        private const val ELEVATION_DP = 8
        private const val SHADOW_PAD_DP = 22
        // The action icons: a 48dp touch target round a 20dp glyph, five a row.
        private const val ACTION_ICON_DP = 48
        private const val ACTION_ICON_PAD_DP = 14
        private const val ACTION_ICONS_PER_ROW = 5
        private const val NOTIFICATION_ICON_DP = 18
        private const val REFILL_MS = 150L
        private const val DIMMED_ALPHA = 0.38f
        // How far the shortcut card and tile groups sit in from the edge.
        private const val GROUP_INSET_DP = 8
        // Marks the rule or gap between groups, for removeNotificationRow.
        private const val SEPARATOR = "popup-separator"
    }
}
