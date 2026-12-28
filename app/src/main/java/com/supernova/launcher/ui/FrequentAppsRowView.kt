package com.supernova.launcher.ui

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.isNotEmpty
import com.supernova.launcher.R
import com.supernova.launcher.data.LaunchableApp

// Horizontal strip of the most-launched apps for the search overlay's
// zero-query state. Icons come from the shared catalog cache; each gets a
// constantState copy because ImageView assigns its own bounds and the cached
// instance is simultaneously drawn at drawer bounds.
class FrequentAppsRowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    init {
        orientation = HORIZONTAL
        val horizontal = dp(12)
        setPadding(horizontal, dp(4), horizontal, dp(4))
    }

    // One cell: apps and search providers both reduce to this. onLongPress,
    // when set, gets the cell (the drawer's rows: menu and drag); it comes
    // before onTap so every caller keeps passing the tap as a trailing lambda.
    // The grid's icon box in px, and how it styles a label.
    class CellLook(val iconSizePx: Int, val styleLabel: (android.widget.TextView) -> Unit)

    class Entry(
        val label: String,
        val icon: Drawable?,
        val onLongPress: ((View) -> Unit)? = null,
        // The app's menu rows a screen reader also gets as actions on it.
        val actions: () -> List<IconAction> = { emptyList() },
        val onTap: (View) -> Unit
    )

    fun bind(
        apps: List<LaunchableApp>,
        iconFor: (LaunchableApp) -> Drawable?,
        onTap: (View, LaunchableApp) -> Unit
    ) = bind(apps.map { app -> Entry(app.label, iconFor(app)) { view -> onTap(view, app) } })

    private var providerAlignment: SearchGridAlignment? = null

    internal fun bindProviders(entries: List<Entry>, alignment: SearchGridAlignment? = null) {
        providerAlignment = alignment
        bindIcons(entries, resources.getDimensionPixelSize(R.dimen.search_result_icon))
    }

    // Spread the smaller marks between the grid edges. Give up horizontal
    // padding before shrinking the marks in a narrow window.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val alignment = providerAlignment
        if (alignment != null && isNotEmpty()) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            val first = getChildAt(0)
            val inset = alignment.inset(this, width)
            val mark = first.layoutParams.height - 2 * first.paddingTop
            val inner = width - 2 * inset
            val gap = (inner - mark * childCount) / (childCount - 1).coerceAtLeast(1)
            val pad = minOf(first.paddingTop, inset, (gap / 2).coerceAtLeast(0))
            val size = minOf(mark + 2 * pad, width / childCount)
            val margin = (inset - pad).coerceAtMost((width - size * childCount) / 2)
            setPadding(margin, paddingTop, margin, paddingBottom)
            val free = width - margin * 2 - size * childCount
            val gaps = (childCount - 1).coerceAtLeast(1)
            for (index in 0 until childCount) {
                val child = getChildAt(index)
                val params = child.layoutParams as LayoutParams
                params.weight = 0f
                params.width = size
                val spacing = if (index == 0) 0 else free * index / gaps - free * (index - 1) / gaps
                params.leftMargin = if (layoutDirection == LAYOUT_DIRECTION_RTL) 0 else spacing
                params.rightMargin = if (layoutDirection == LAYOUT_DIRECTION_RTL) spacing else 0
                child.setPadding(pad, child.paddingTop, pad, child.paddingBottom)
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    fun bind(entries: List<Entry>) {
        providerAlignment = null
        bindIcons(entries, dp(APP_ICON_DP))
    }

    private fun bindIcons(entries: List<Entry>, iconSize: Int) {
        removeAllViews()
        val cellPadding = dp(8)
        entries.take(MAX_ITEMS).forEach { entry ->
            val cell = ImageView(context).apply {
                PressScale.attach(this)
                setPadding(cellPadding, cellPadding, cellPadding, cellPadding)
                // With a shown badge's count, as a drawer tile (#603).
                contentDescription = context.iconDescription(entry.label, false, BadgeDrawable.countOf(entry.icon))
                foreground = context.getDrawable(R.drawable.ripple_icon)
                val icon = entry.icon
                setImageDrawable(
                    icon?.constantState?.newDrawable(resources)?.mutate() ?: icon
                )
                setOnClickListener { entry.onTap(it) }
                entry.onLongPress?.let { onLongPress ->
                    setOnLongClickListener {
                        onLongPress(it)
                        true
                    }
                }
                IconActions.attach(this, entry.actions)
            }
            addView(cell, LayoutParams(0, iconSize + cellPadding * 2, 1f))
        }
    }

    // The feed row: larger icons with labels in fixed cells from the
    // left, up to five, instead of the overlay's icon-only strip.
    // columns > 0 lines the cells up with a grid of that many columns under
    // the row (the drawer, the search window): one cell per column, the
    // grid's icon size, the grid's side padding. A CellLook lets a grid
    // with its own icon scale and label style (the drawer) size and style
    // the row's cells exactly like its tiles.
    fun bindLabeled(
        entries: List<Entry>,
        textColor: Int,
        columns: Int = 0,
        sidePaddingDp: Int = 12,
        look: CellLook? = null
    ) {
        removeAllViews()
        val gridAligned = columns > 0
        // Room above and below, clear of the field or pills over the row and
        // the hairline or pills under it.
        val vertical = dp(LABELED_ROW_VERTICAL_DP)
        setPadding(dp(sidePaddingDp), vertical, dp(sidePaddingDp), vertical)
        val iconSize = look?.iconSizePx ?: dp(if (gridAligned) APP_ICON_DP else LABELED_ICON_DP)
        val shown = entries.take(if (gridAligned) columns else MAX_LABELED)
        shown.forEach { entry ->
            val cell = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(6), dp(4), dp(6))
                // The icon's shadow falls outside its image view, into this
                // padding (data/ShadowedIconDrawable); clipped, it was cut
                // square at the icon's edges.
                clipChildren = false
                clipToPadding = false
                contentDescription = context.iconDescription(entry.label, false, BadgeDrawable.countOf(entry.icon))
                foreground = context.getDrawable(R.drawable.focus_icon)
                setOnClickListener { entry.onTap(it) }
                entry.onLongPress?.let { onLongPress ->
                    setOnLongClickListener {
                        onLongPress(it)
                        true
                    }
                }
                IconActions.attach(this, entry.actions)
            }
            val icon = ImageView(context).apply {
                // The drawer tile's id: a drag lifts its picture from it, and
                // a launch opens out of the icon rather than the whole cell.
                id = R.id.appIcon
                PressScale.attachIcon(this)
                val drawable = entry.icon
                setImageDrawable(drawable?.constantState?.newDrawable(resources)?.mutate() ?: drawable)
            }
            cell.addView(icon, LayoutParams(iconSize, iconSize))
            cell.addView(
                FadingTextView(context).apply {
                    text = entry.label
                    setTextColor(textColor)
                    textSize = 12f
                    maxLines = 1
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    setPadding(dp(LABEL_SIDE_PADDING_DP), 0, dp(LABEL_SIDE_PADDING_DP), 0)
                    look?.styleLabel?.invoke(this)
                },
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = resources.getDimensionPixelSize(R.dimen.icon_label_gap)
                }
            )
            addView(
                cell,
                if (gridAligned) LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                else LayoutParams(dp(LABELED_CELL_DP), LayoutParams.WRAP_CONTENT)
            )
        }
        // Empty columns keep the filled ones at the grid's width.
        if (gridAligned) repeat(columns - shown.size) { addView(View(context), LayoutParams(0, 1, 1f)) }
    }


    companion object {
        internal const val MAX_ITEMS = 8
        private const val APP_ICON_DP = 48
        private const val MAX_LABELED = 4
        private const val LABELED_ICON_DP = 56
        private const val LABELED_CELL_DP = 88
        private const val LABELED_ROW_VERTICAL_DP = 12
        // As item_icon.xml and item_drawer_app.xml give their labels.
        private const val LABEL_SIDE_PADDING_DP = 2
    }
}
