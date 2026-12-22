package com.supernova.launcher.ui.settings

import android.view.View
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.supernova.launcher.databinding.ActivitySettingsBinding
import com.supernova.launcher.ui.Animations
import com.supernova.launcher.ui.TabSwipeDrag
import kotlin.math.abs

// Both tabs use the same live list. Slide the other tab's first rows in
// beside it, then let the usual tab selection take over on landing.
internal class SettingsTabSwipe(
    binding: ActivitySettingsBinding,
    private val previews: PreviewController,
    private val cards: SettingsGroupDecoration,
    private val otherRows: () -> List<SettingItem>
) : TabSwipeDrag.Host {
    private val tabs = binding.settingsTabs
    private val list = binding.settingsRecycler
    private val incoming = binding.tabPreview
    private val rows = SettingsAdapter(previews)
    private val background = SettingsGroupDecoration(list.context, rows)
    private val drag = TabSwipeDrag(list, this)
    private var from = 0
    private var side = 1
    var enabled = false

    init {
        incoming.layoutManager = LinearLayoutManager(list.context)
        incoming.itemAnimator = null
        incoming.adapter = rows
        incoming.addItemDecoration(background)
        list.addOnItemTouchListener(drag)
    }

    // Finish before the next press is hit-tested, even if the live list
    // is still off to one side.
    fun finishSettle() = drag.settle?.end()

    override fun swipeable() = enabled && list.scrollState != RecyclerView.SCROLL_STATE_DRAGGING

    override fun animate() = Animations.enabled(previews.latestPrefs)

    override fun hasTab(delta: Int) = delta == side

    override fun onMoving(moving: Boolean) {
        if (!moving) {
            incoming.isVisible = false
            return
        }
        from = tabs.selectedTabPosition
        val rtl = tabs.layoutDirection == View.LAYOUT_DIRECTION_RTL
        side = if ((from == 0) != rtl) 1 else -1
        background.cardColor = cards.cardColor
        background.dividerColor = cards.dividerColor
        rows.submit(otherRows(), previews.latestPrefs, tiled = true)
        incoming.translationX = side * list.width.toFloat()
        incoming.isVisible = true
    }

    override fun onOffset(offset: Float) {
        incoming.translationX = side * list.width + offset
        val progress = (-side * offset / list.width.coerceAtLeast(1)).coerceIn(0f, 1f)
        tabs.setScrollPosition(0, abs(from - progress), true)
    }

    override fun onLanded(delta: Int) {
        list.translationX = 0f
        incoming.isVisible = false
        if (enabled && tabs.selectedTabPosition == from) {
            val target = 1 - from
            tabs.getTabAt(target)?.select()
            tabs.setScrollPosition(target, 0f, true)
        }
    }
}
