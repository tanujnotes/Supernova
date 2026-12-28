package com.supernova.launcher

import android.animation.ValueAnimator
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.descendants
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.supernova.launcher.ui.PopupMenuStyle
import com.supernova.launcher.ui.PopupShortcutMode
import com.supernova.launcher.ui.SupernovaPopupMenu
import com.supernova.launcher.ui.theme.ResolvedSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PopupShortcutModeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Supernova)
    private val surface = ResolvedSurface(Color.BLACK, Color.WHITE, Color.BLUE, null)
    private val shortcuts = context.getString(R.string.picker_tab_shortcuts)
    private val menu = context.getString(R.string.popup_expand_menu)

    private fun ViewGroup.labels() = descendants.filterIsInstance<TextView>()
        .filter { it.visibility == View.VISIBLE && (it.parent as View).visibility == View.VISIBLE }
        .associateBy { it.text.toString() }

    private fun ViewGroup.tap(label: String) {
        assertTrue((labels().getValue(label).parent as View).performClick())
    }

    @Test
    fun minimisedSwitchesInPlaceAndOnlyBuildsTheShortcutsOnce() {
        instrumentation.runOnMainSync {
            for (style in PopupMenuStyle.entries) {
                for (icons in listOf(false, true)) {
                    val popup = SupernovaPopupMenu(
                        context, surface, speed = 0f, cardBackground = true, style = style, groupShortcuts = icons
                    )
                    popup.actionIcons = icons
                    popup.addRow("Edit", R.drawable.ic_menu_edit) {}
                    var built = 0
                    var chosen = ""
                    val items = listOf("One", "Two", "Three", "Four", "Five")
                    popup.addShortcuts(PopupShortcutMode.MINIMISED, items) { label ->
                        built++
                        popup.addShortcut(label, null) { chosen = label }
                    }
                    val root = popup.previewView() as ViewGroup
                    val initial = if (icons) listOf(shortcuts) else listOf("Edit", shortcuts)
                    assertEquals(initial, root.labels().keys.toList())
                    assertEquals(0, built)
                    root.tap(shortcuts)
                    assertEquals(listOf(menu) + items, root.labels().keys.toList())
                    root.tap(menu)
                    assertEquals(initial, root.labels().keys.toList())
                    root.tap(shortcuts)
                    assertEquals(items.size, built)
                    root.tap("Five")
                    assertEquals("Five", chosen)
                }
            }
        }
    }

    @Test
    fun expandingAndReturningResizesTheSameWindow() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var popup: SupernovaPopupMenu
            lateinit var root: ViewGroup
            scenario.onActivity { activity ->
                popup = SupernovaPopupMenu(activity, surface, speed = 0f)
                popup.addRow("Edit", R.drawable.ic_menu_edit) {}
                popup.addShortcuts(PopupShortcutMode.MINIMISED, listOf("One", "Two", "Three")) {
                    popup.addShortcut(it, null) {}
                }
                popup.show(activity.findViewById(R.id.settingsTabs))
                root = popup.window.contentView as ViewGroup
            }
            instrumentation.waitForIdleSync()
            val initialHeight = root.height
            scenario.onActivity { root.tap(shortcuts) }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertTrue(popup.isShowing)
                assertTrue(root.height > initialHeight)
                root.tap(menu)
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertEquals(initialHeight, root.height)
                root.tap("Edit")
                assertTrue(!popup.isShowing)
            }
        }
    }

    @Test
    fun downOutsideTheCardDismissesTheFixedWindow() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var popup: SupernovaPopupMenu
            scenario.onActivity { activity ->
                popup = SupernovaPopupMenu(activity, surface, speed = 1f)
                popup.addRow("Edit", R.drawable.ic_menu_edit) {}
                popup.addShortcuts(PopupShortcutMode.MINIMISED, listOf("One")) {
                    popup.addShortcut(it, null) {}
                }
                popup.show(activity.findViewById(R.id.settingsTabs))
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                val root = popup.window.contentView as ViewGroup
                val card = root.getChildAt(0)
                assertTrue(root.height > card.height && card.height > 0)
                val y = if (card.top > 0) 0f else card.bottom.toFloat()
                val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, root.width / 2f, y, 0)
                try {
                    assertTrue(root.dispatchTouchEvent(event))
                    assertTrue(!popup.isShowing)
                } finally {
                    event.recycle()
                    popup.dismiss()
                }
            }
        }
    }

    @Test
    fun switchingAnimatesThroughIntermediateHeightsInBothDirections() {
        // CI disables animations globally. Only change the disposable runner's
        // scale, and restore it before another test starts.
        if (InstrumentationRegistry.getArguments().getString("supernovaDisposable") != "true") {
            org.junit.Assume.assumeTrue(ValueAnimator.areAnimatorsEnabled())
            return checkAnimatedSwitch()
        }
        val device = UiDevice.getInstance(instrumentation)
        val scale = device.executeShellCommand("settings get global animator_duration_scale").trim()
        try {
            device.executeShellCommand("settings put global animator_duration_scale 1")
            awaitAnimatorState(true)
            checkAnimatedSwitch()
        } finally {
            val restore = if (scale == "null") "delete global animator_duration_scale"
                else "put global animator_duration_scale $scale"
            device.executeShellCommand("settings $restore")
            awaitAnimatorState(scale.toFloatOrNull() != 0f)
        }
    }

    private fun awaitAnimatorState(enabled: Boolean) {
        val deadline = android.os.SystemClock.uptimeMillis() + 5_000
        while (ValueAnimator.areAnimatorsEnabled() != enabled && android.os.SystemClock.uptimeMillis() < deadline) {
            android.os.SystemClock.sleep(20)
        }
        assertEquals(enabled, ValueAnimator.areAnimatorsEnabled())
    }

    private fun checkAnimatedSwitch() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var popup: SupernovaPopupMenu
            lateinit var root: ViewGroup
            scenario.onActivity { activity ->
                popup = SupernovaPopupMenu(activity, surface, speed = 2f)
                popup.addRow("Edit", R.drawable.ic_menu_edit) {}
                popup.addShortcuts(PopupShortcutMode.MINIMISED, listOf("One", "Two", "Three")) {
                    popup.addShortcut(it, null) {}
                }
                popup.show(activity.findViewById(R.id.settingsTabs))
                root = popup.window.contentView as ViewGroup
            }
            instrumentation.waitForIdleSync()
            val card = root.getChildAt(0)
            val heights = mutableListOf<Int>()
            val tops = mutableSetOf(card.top)
            val bottoms = mutableSetOf(card.bottom)
            scenario.onActivity {
                card.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                    heights.add(bottom - top)
                    tops.add(top)
                    bottoms.add(bottom)
                }
            }
            val initial = card.height
            fun switch(label: String): List<Int> {
                scenario.onActivity {
                    heights.clear()
                    root.tap(label)
                }
                android.os.SystemClock.sleep(600)
                instrumentation.waitForIdleSync()
                return heights.toList()
            }
            val growing = switch(shortcuts)
            val expanded = card.height
            val shrinking = switch(menu)
            scenario.onActivity {
                popup.dismiss()
                assertEquals(initial, card.height)
                assertTrue(tops.size == 1 || bottoms.size == 1)
                assertTrue(growing.any { it in (initial + 1) until expanded })
                assertTrue(shrinking.any { it in (initial + 1) until expanded })
            }
        }
    }

    @Test
    fun showHideAndEmptyListsHaveNoDisclosure() {
        instrumentation.runOnMainSync {
            for (mode in PopupShortcutMode.entries) {
                val popup = SupernovaPopupMenu(context, surface)
                popup.addRow("Edit", R.drawable.ic_menu_edit) {}
                val items = if (mode == PopupShortcutMode.MINIMISED) emptyList() else listOf("Home")
                popup.addShortcuts(mode, items) { popup.addShortcut(it, null) {} }
                val expected = if (mode == PopupShortcutMode.SHOW) listOf("Edit", "Home") else listOf("Edit")
                assertEquals(expected, (popup.previewView() as ViewGroup).labels().keys.toList())
            }
        }
    }
}
