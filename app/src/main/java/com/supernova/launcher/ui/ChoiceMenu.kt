package com.supernova.launcher.ui

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import com.supernova.launcher.R
import com.supernova.launcher.ui.theme.ResolvedSurface
import com.supernova.launcher.ui.theme.SurfaceShapes

// A choice opens where the setting is: a small menu at the row you
// tapped, not a dialog in the middle of a dimmed screen. This is that menu -
// the options, the current one tinted and ticked, and nothing else. No title, because
// the row it hangs off already carries one, and no Cancel, because tapping
// away is how a menu is dismissed. Used by the settings screen and by the
// per-app Edit sheet, which asks the same kind of question about a row.
//
// Deliberately not SupernovaPopupMenu: that one is built non-focusable and
// non-touch-modal so a long-press drag can keep streaming through it, which is
// exactly wrong for a settings menu, and its rows are icon-led. The look is
// kept in step by resolving the same POPUP surface.
object ChoiceMenu {

    // The menu on screen, if any. A feed card opens its menu the moment it
    // is held, before the finger lifts, so a drag that follows has to take
    // the menu away again (FeedCardDrag).
    private var current: android.widget.PopupWindow? = null

    fun dismissCurrent() {
        current?.dismiss()
        current = null
    }

    // How much of the screen a long list may cover before it scrolls inside
    // the menu instead of growing past the anchor.
    private const val MAX_HEIGHT_FRACTION = 0.6f
    private const val MIN_WIDTH_DP = 236
    private const val CORNER_DP = 16
    private const val ROW_HEIGHT_DP = 48
    private const val LIST_PADDING_DP = 6
    private const val MEDIUM_FAMILY = "sans-serif-medium"
    // The tick's slot: the settings rows' 48dp control column.
    private const val TICK_SLOT_DP = 48
    // The current option's accent wash: 10% on a light menu, 18% on a dark.
    private const val CHECKED_ALPHA_LIGHT = 0x1A
    private const val CHECKED_ALPHA_DARK = 0x2E
    private const val OPAQUE = 0xFF000000.toInt()
    private const val HALF = 0.5
    private const val SWATCH_DP = 20
    private const val RING_ALPHA = 0x66

    // The card's lift, and the room the window has to leave around it for the
    // shadow that lift casts. A PopupWindow is sized to its content, so a
    // shadow with no padding to fall into is simply clipped away - which is
    // why setting elevation on the window itself drew nothing.
    //
    // The gutter is generous against the lift on purpose. A material shadow
    // reaches about twice its elevation below the card once the key light's
    // offset and blur are added together, and a gutter that merely looks
    // roomy cuts the gradient off mid-fade - a hard line under the card, which
    // is worse than no shadow at all. It costs nothing to overshoot: the
    // gutter is transparent, and the window is free to hang off the screen.
    private const val ELEVATION_DP = 8
    private const val SHADOW_PAD_DP = 22
    private const val MIN_HEIGHT_DP = 96

    fun show(
        anchor: View,
        // Where the finger went down, in window coordinates. A settings row
        // spans the screen and its value sits at the far end of it, so a menu
        // pinned to the row's leading edge opens nowhere near the thing that
        // was pressed. The menu follows the touch instead, and is pushed back
        // inside the window when the touch is close to an edge.
        touchX: Float,
        surface: ResolvedSurface,
        labels: List<CharSequence>,
        // Index of the option currently in force, or -1 when the menu is a
        // plain list of things to do rather than a choice with a value.
        selected: Int,
        // Animations.factor; 0 and the menu neither grows in nor shrinks away.
        speed: Float = 1f,
        // A settings row opens its menu against its card's end instead of at
        // the touch, so the tick lands in the column of the chevron that
        // opened it: the row spans its card, so its end is the card's.
        alignToAnchorEnd: Boolean = false,
        // Where the finger went down vertically, in window coordinates:
        // the menu opens from there, not from the row's edge. Null leaves
        // the placement to the anchor, as a settings row wants it.
        touchY: Float? = null,
        // A colour per option, drawn as a dot before its label; null for none.
        swatches: List<Int?>? = null,
        // An icon per option, for a menu of actions; null for none.
        icons: List<MenuIcon>? = null,
        onPick: (Int) -> Unit
    ) {
        val context = anchor.context
        val density = context.resources.displayMetrics.density

        // The keyboard goes first, so the menu is measured against the layout
        // the user is left with. Placement below reads the layout as it
        // stands, which holds because no window that opens this menu resizes
        // for the keyboard: the launcher is adjustNothing, and in Settings
        // only search mode raises a keyboard and its rows navigate rather than
        // open menus. A window that did resize would need this to wait for the
        // resize to land.
        anchor.hideKeyboardForWindow()

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // Wide enough that a two-word option doesn't wrap, and at least as
            // wide as the row it drops out of so it reads as belonging to it.
            minimumWidth = maxOf(context.dp(MIN_WIDTH_DP), anchor.width / 2)
            setPadding(0, context.dp(LIST_PADDING_DP), 0, context.dp(LIST_PADDING_DP))
            background = SurfaceShapes.background(
                surface.surface,
                null,
                context.dp(CORNER_DP).toFloat()
            )
            clipToOutline = true
        }

        // The card carries the background, the rounded outline and the lift,
        // so the shadow follows the menu's actual shape.
        val card = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            background = content.background
            clipToOutline = true
            elevation = ELEVATION_DP * density
            addView(
                content.apply { background = null },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        // A transparent gutter for the shadow to fall into. Without it the
        // window ends at the card's edge and clips the shadow off.
        val pad = context.dp(SHADOW_PAD_DP)
        val shadowRoom = android.widget.FrameLayout(context).apply {
            clipToPadding = false
            clipChildren = false
            setPadding(pad, pad, pad, pad)
            addView(
                card,
                android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        current?.dismiss()
        val popup = PopupWindow(
            shadowRoom,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            // Focusable: a settings menu is modal, so back closes it and an
            // outside tap doesn't also press whatever is under it.
            true
        ).apply {
            setBackgroundDrawable(ColorDrawable(0))
            isOutsideTouchable = true
            // Lets the window extend past the screen edge, so the card can sit
            // where it was asked to with its shadow gutter hanging off. Without
            // it the system pushes an oversized window back inside and drags
            // the card off its mark by the gutter's width.
            isClippingEnabled = false
            setOnDismissListener { if (current === this) current = null }
        }
        current = popup

        labels.forEachIndexed { index, label ->
            val swatch = swatches?.let { Swatch(it.getOrNull(index)) }
            val option = Option(label, index == selected, swatch, icons?.get(index))
            content.addView(row(context, surface, option, density) {
                popup.dismiss()
                onPick(index)
            })
        }

        // Placed by absolute window position rather than as a drop-down: the
        // menu has to answer to the touch horizontally and to the row
        // vertically, and showAsDropDown offers neither - it never flips a
        // too-tall popup above its anchor, and its offsets mirror themselves
        // under a right-to-left layout.
        val window = anchor.rootView
        val location = IntArray(2)
        anchor.getLocationInWindow(location)

        // Beside the row, or over a screen-filling anchor (verticalSlot).
        val bars = androidx.core.view.ViewCompat.getRootWindowInsets(anchor)
            ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        // A press point is a line, not a row: the menu opens below it, or
        // above it when the room is there instead.
        val anchorTop = touchY?.toInt() ?: location[1]
        val span = anchorTop..(anchorTop + if (touchY == null) anchor.height else 0)
        val slot = verticalSlot(anchor, span, bars, pad) { cap ->
            shadowRoom.measure(
                View.MeasureSpec.makeMeasureSpec(window.width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(cap + pad * 2, View.MeasureSpec.AT_MOST)
            )
            shadowRoom.measuredHeight - pad * 2
        }
        val maxCardHeight = slot.maxHeight
        val cardWidth = shadowRoom.measuredWidth - pad * 2
        val cardHeight = minOf(shadowRoom.measuredHeight - pad * 2, maxCardHeight)

        // Positions are the popup window's, and the window is the card plus
        // its shadow gutter on every side - so what is clamped to the screen is
        // the card, and the offsets handed to the window are the card's minus
        // the gutter. The gutter is allowed off-screen (isClippingEnabled),
        // which is what lets the card land exactly where it was asked to.
        popup.width = cardWidth + pad * 2
        popup.height = cardHeight + pad * 2

        val edge = context.dp(8)
        // The touch is the card's leading edge until that would hang it off
        // the screen, at which point it slides back in rather than being
        // clipped - so a tap on the value at the far end still opens beside it.
        val cardLeft = if (alignToAnchorEnd) location[0] + anchor.width - cardWidth else touchX.toInt()
        val clampedLeft = cardLeft.coerceIn(edge, maxOf(edge, window.width - cardWidth - edge))
        val cardTop = slot.top(cardHeight)
        // Out of what opened it: the touch, or the row's end, where its
        // chevron is.
        val originX = if (alignToAnchorEnd) (location[0] + anchor.width).toFloat() else touchX
        MenuMotion.show(
            popup,
            pivotX = pad + (originX - clampedLeft).coerceIn(0f, cardWidth.toFloat()),
            pivotY = pad + pivotY(span, cardTop, cardHeight),
            speed = speed
        ) {
            popup.showAtLocation(anchor, Gravity.NO_GRAVITY, clampedLeft - pad, cardTop - pad)
        }

        // Open on the current value rather than at the top: on a long list it
        // is the one thing the user came to look at.
        if (selected > 0) {
            card.post {
                val target = content.getChildAt(selected) ?: return@post
                card.scrollTo(0, maxOf(0, target.top - cardHeight / 2 + target.height / 2))
            }
        }
    }

    // Where up and down its card a menu grows from: the edge of the row it
    // faces, which over a screen-filling anchor is the menu's top.
    private fun pivotY(span: IntRange, cardTop: Int, cardHeight: Int): Float {
        val origin = if (cardTop >= span.last) span.last else span.first
        return (origin - cardTop).coerceIn(0, cardHeight).toFloat()
    }

    // Where a menu goes up and down, and how tall it may be. measure takes
    // a height cap and gives the menu's height under it.
    private class Slot(val maxHeight: Int, val top: (cardHeight: Int) -> Int)

    // A menu belongs against its row, so it is never taller than the room
    // on the side it opens towards - it takes the roomier side and scrolls
    // inside whatever that side has. Sizing it first and placing it after
    // is what stranded a long list: too tall for either side, it overflowed
    // the screen, got clamped to the top, and ended up floating nowhere
    // near the row it came from.
    // The system bars are off limits too: edge to edge, the window runs
    // under them, and a long list ended under the navigation bar.
    // An anchor that fills the screen (a feed card set to fill the page)
    // leaves no room on either side, and the menu was squeezed into the
    // sliver above it with its last rows cut off. When the whole menu fits
    // over the anchor's visible part, it opens there, at its top.
    // `span` is what the menu opens beside: a row's top and bottom, or a
    // press point, where both are the finger.
    private fun verticalSlot(
        anchor: View,
        span: IntRange,
        bars: androidx.core.graphics.Insets?,
        pad: Int,
        measure: (cap: Int) -> Int
    ): Slot {
        val context = anchor.context
        val windowHeight = anchor.rootView.height
        val anchorTop = span.first
        val anchorBottom = span.last
        val roomBelow = windowHeight - anchorBottom - pad - (bars?.bottom ?: 0)
        val roomAbove = anchorTop - pad - (bars?.top ?: 0)
        // The fraction still applies on top of that: even with the room for
        // it, a menu that covers the screen stops reading as a menu.
        val heightCap = (windowHeight * MAX_HEIGHT_FRACTION).toInt()
        val edge = context.dp(8)
        val overTop = maxOf(anchorTop, (bars?.top ?: 0) + edge)
        val overBottom = minOf(anchorBottom, windowHeight - (bars?.bottom ?: 0) - edge)
        val natural = measure(heightCap)
        val side = maxOf(roomBelow, roomAbove)
        return when {
            natural > side && natural <= overBottom - overTop -> Slot(natural) { overTop }
            roomBelow >= roomAbove ->
                Slot(minOf(side, heightCap).coerceAtLeast(context.dp(MIN_HEIGHT_DP))) { anchorBottom }
            else -> Slot(minOf(side, heightCap).coerceAtLeast(context.dp(MIN_HEIGHT_DP))) { anchorTop - it }
        }
    }

    // An option: its label, then the tick in a 48dp slot 4dp in from the
    // menu's end - the settings rows' control column. The current one is
    // tinted with the accent and its label set in it. An action has its icon
    // first instead, placed as in the item menus, and no tick to leave room for.
    private fun row(
        context: Context,
        surface: ResolvedSurface,
        option: Option,
        density: Float,
        onClick: () -> Unit
    ): View {
        val label = option.label
        val checked = option.checked
        fun dp(value: Int) = (value * density).toInt()
        val dark = androidx.core.graphics.ColorUtils.calculateLuminance(surface.surface or OPAQUE) < HALF
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ROW_HEIGHT_DP)
            val icon = option.icon?.let { MenuIcon.view(context, it, surface.text) }
            if (icon == null) {
                setPadding(dp(16), dp(4), dp(4), dp(4))
            } else {
                setPaddingRelative(MenuIcon.rowStart(icon), dp(4), dp(MenuIcon.ROW_END_DP), dp(4))
                addView(icon)
            }
            isClickable = true
            if (checked) {
                setBackgroundColor(androidx.core.graphics.ColorUtils.setAlphaComponent(
                    surface.accent, if (dark) CHECKED_ALPHA_DARK else CHECKED_ALPHA_LIGHT
                ))
            }
            foreground = rippleFor(context)
            setOnClickListener { onClick() }

            option.swatch?.let { swatch ->
                addView(
                    swatchDot(context, surface, swatch, density),
                    LinearLayout.LayoutParams(dp(SWATCH_DP), dp(SWATCH_DP)).apply { marginEnd = dp(14) }
                )
            }

            addView(
                TextView(context).apply {
                    text = label
                    setTextColor(if (checked) surface.accent else surface.text)
                    textSizeOf(R.dimen.text_body)
                    if (checked) {
                        typeface = android.graphics.Typeface.create(MEDIUM_FAMILY, android.graphics.Typeface.NORMAL)
                    }
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            // The slot stays on every row so the labels wrap alike.
            if (icon == null) {
                addView(
                    tick(context, surface, checked, density),
                    LinearLayout.LayoutParams(dp(TICK_SLOT_DP), dp(20)).apply { marginStart = dp(8) }
                )
            }
        }
    }

    private fun tick(context: Context, surface: ResolvedSurface, checked: Boolean, density: Float): View =
        ImageView(context).apply {
            if (checked) {
                setImageResource(R.drawable.ic_check)
                imageTintList = android.content.res.ColorStateList.valueOf(surface.accent)
            }
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = (14 * density).toInt()
            setPadding(pad, 0, pad, 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    // A plain list of things to do off a button (a card's ⋮) or off a
    // press: this menu, styled by the POPUP surface as item menus are.
    // With a press point it opens there, under the finger that asked for
    // it; without one, against the anchor's end.
    fun showActions(
        anchor: View,
        prefs: com.supernova.launcher.data.LauncherPrefs,
        actions: List<Action>,
        at: android.graphics.PointF? = null
    ) {
        val location = IntArray(2).also(anchor::getLocationInWindow)
        show(
            anchor, at?.x ?: location[0].toFloat(),
            com.supernova.launcher.ui.theme.Styles.resolve(anchor.context, prefs)
                .of(com.supernova.launcher.ui.theme.SurfaceId.POPUP),
            actions.map { it.label }, selected = -1, speed = Animations.factor(prefs),
            alignToAnchorEnd = at == null, touchY = at?.y, icons = actions.map { it.icon }
        ) { actions[it].run() }
    }

    private class Swatch(val color: Int?)

    // One thing an actions menu does. Every one has an icon.
    class Action(val label: CharSequence, val icon: MenuIcon, val run: () -> Unit)

    private class Option(val label: CharSequence, val checked: Boolean, val swatch: Swatch?, val icon: MenuIcon?)

    // An option's colour; with none of its own (Default), a ring.
    private fun swatchDot(context: Context, surface: ResolvedSurface, swatch: Swatch, density: Float): View =
        View(context).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                if (swatch.color != null) {
                    setColor(swatch.color)
                } else {
                    setStroke(
                        (2 * density).toInt(),
                        androidx.core.graphics.ColorUtils.setAlphaComponent(surface.text, RING_ALPHA)
                    )
                }
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    private fun rippleFor(context: Context): android.graphics.drawable.Drawable? {
        val attrs = intArrayOf(android.R.attr.selectableItemBackground)
        val typed = context.obtainStyledAttributes(attrs)
        val drawable = typed.getDrawable(0)
        typed.recycle()
        return drawable
    }
}
