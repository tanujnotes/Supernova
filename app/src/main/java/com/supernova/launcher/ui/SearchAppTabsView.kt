package com.supernova.launcher.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import com.supernova.launcher.R
import kotlin.math.abs

// The empty WINDOW search card's apps (#590): a strip of the Frequent,
// Recent and Latest tabs, the picked one underlined, over two rows of
// the picked tab's apps. A tap on a tab or a sideways swipe over the rows
// picks another, as in the reference launcher. The rows keep their height
// when a tab has fewer apps, so the card doesn't jump between tabs.
class SearchAppTabsView(context: Context) : LinearLayout(context) {

    // A tab picked by a tap or a swipe.
    var onPick: (SearchAppTab) -> Unit = {}

    private val tabs = SearchAppTab.entries
    private val labels: List<TextView>
    private val underlines: List<View>
    private val rows = List(SearchAppTabs.ROWS) { FrequentAppsRowView(context) }
    private var selected = SearchAppTab.RECENT
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var swiping = false

    init {
        orientation = VERTICAL
        val strip = LinearLayout(context).apply { orientation = HORIZONTAL }
        val built = tabs.map(::tab)
        labels = built.map { it.first }
        underlines = built.map { it.second }
        built.forEach { (_, _, cell) -> strip.addView(cell, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)) }
        addView(strip, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        rows.forEach { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
    }

    // apps: the picked tab's, up to two rows of `columns`.
    @Suppress("LongParameterList")
    fun bind(
        tab: SearchAppTab,
        apps: List<FrequentAppsRowView.Entry>,
        columns: Int,
        textColor: Int,
        accent: Int,
        sidePaddingDp: Int,
        look: FrequentAppsRowView.CellLook?
    ) {
        selected = tab
        val side = dp(sidePaddingDp)
        (getChildAt(0) as LinearLayout).setPadding(side, 0, side, 0)
        tabs.forEachIndexed { index, each ->
            val on = each == tab
            labels[index].setTextColor(if (on) accent else (DIM_ALPHA shl ALPHA_SHIFT) or (textColor and RGB))
            labels[index].isSelected = on
            underlines[index].background.setTint(accent)
            underlines[index].visibility = if (on) VISIBLE else INVISIBLE
        }
        val cut = apps.chunked(columns.coerceAtLeast(1))
        rows.forEachIndexed { index, row ->
            val entries = cut.getOrNull(index).orEmpty()
            // Keep the height of an empty row across tab changes.
            val shown = entries.ifEmpty { listOf(FrequentAppsRowView.Entry(" ", null) {}) }
            row.bindLabeled(shown, textColor, columns, sidePaddingDp, look)
            row.visibility = if (entries.isEmpty()) INVISIBLE else VISIBLE
        }
        // The two rows sit as close as a grid's: the room a lone row keeps
        // above and below stays only outside the pair.
        rows.first().let { it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, 0) }
        rows.last().let { it.setPadding(it.paddingLeft, 0, it.paddingRight, it.paddingBottom) }
    }

    // A tab: its label over its underline, in a cell that picks it.
    private fun tab(tab: SearchAppTab): Triple<TextView, View, LinearLayout> {
        val label = FadingTextView(context).apply {
            setText(
                when (tab) {
                    SearchAppTab.FREQUENT -> R.string.search_tab_frequent
                    SearchAppTab.RECENT -> R.string.search_tab_recent
                    SearchAppTab.NEW_UPDATED -> R.string.search_tab_new_updated
                }
            )
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SP)
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(0, dp(LABEL_PAD_DP), 0, dp(LABEL_PAD_DP))
        }
        val underline = View(context).apply {
            background = GradientDrawable().apply { cornerRadius = dp(UNDERLINE_DP).toFloat() }
        }
        val cell = LinearLayout(context).apply {
            orientation = VERTICAL
            val ripple = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
            if (ripple.resourceId != 0) background = AppCompatResources.getDrawable(context, ripple.resourceId)
            setOnClickListener { if (tab != selected) onPick(tab) }
            addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(underline, LayoutParams(dp(UNDERLINE_WIDTH_DP), dp(UNDERLINE_DP)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        return Triple(label, underline, cell)
    }

    // A sideways drag over the rows is the swipe to the next tab; the cells
    // under it get a cancel instead of a tap.
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                swiping = false
            }
            MotionEvent.ACTION_MOVE -> if (!swiping) {
                val dx = abs(ev.x - downX)
                if (dx > slop && dx > abs(ev.y - downY)) {
                    swiping = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
        }
        return swiping
    }

    // Down on blank space is kept too, so a swipe can start there.
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_MOVE -> if (!swiping) onInterceptTouchEvent(ev)
            MotionEvent.ACTION_UP -> if (swiping) {
                val dx = ev.x - downX
                if (abs(dx) > slop * SWIPE_SLOPS) step(if (dx < 0) 1 else -1)
            } else {
                performClick()
            }
        }
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) swiping = false
        return true
    }

    // A tap on blank space: nothing of its own, but accessibility hears it.
    override fun performClick(): Boolean = super.performClick()

    // The swipe stops at the first and last tab.
    private fun step(by: Int) {
        val next = tabs.getOrNull(selected.ordinal + by) ?: return
        onPick(next)
    }

    private companion object {
        const val LABEL_SP = 14f
        const val LABEL_PAD_DP = 14
        const val UNDERLINE_DP = 3
        const val UNDERLINE_WIDTH_DP = 18
        const val SWIPE_SLOPS = 3
        // The tabs not picked, a step back from the picked one.
        const val DIM_ALPHA = 0xBF
        const val RGB = 0xFFFFFF
        const val ALPHA_SHIFT = 24
    }
}
