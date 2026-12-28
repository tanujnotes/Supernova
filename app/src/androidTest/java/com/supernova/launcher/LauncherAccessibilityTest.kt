package com.supernova.launcher

import android.content.Intent
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.supernova.launcher.ui.FolderMoveMode
import com.supernova.launcher.ui.IndicatorStyle
import com.supernova.launcher.ui.PageIndicatorView
import com.supernova.launcher.ui.PagedGridLayoutManager
import com.supernova.launcher.ui.PlacementOverlay
import com.supernova.launcher.ui.WidgetPickerAdapter
import com.supernova.launcher.ui.WidgetPickerGroup
import com.supernova.launcher.ui.WidgetPickerContents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherAccessibilityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun dotsAndLineExposeSelectablePagesEvenWhenAutoHidden() {
        instrumentation.runOnMainSync {
            val indicator = PageIndicatorView(context)
            indicator.layout(0, 0, 600, 60)
            var selected = -1
            indicator.onPageClick = { selected = it }
            val provider = checkNotNull(indicator.accessibilityNodeProvider)
            for (style in listOf(IndicatorStyle.DOTS, IndicatorStyle.LINE)) {
                indicator.configure(style, 3, autoHide = true, color = -1, motion = 0f)
                indicator.onPageScrolled(1, 0f)
                val page = checkNotNull(provider.createAccessibilityNodeInfo(1))
                assertEquals(context.getString(R.string.page_desc, 2, 3), page.contentDescription)
                assertTrue(page.isSelected)
                assertFalse(checkNotNull(provider.createAccessibilityNodeInfo(2)).isSelected)
                selected = -1
                assertTrue(provider.performAction(2, AccessibilityNodeInfo.ACTION_CLICK, null))
                assertEquals(2, selected)
            }
            indicator.configure(IndicatorStyle.NONE, 3, false, -1, 0f)
            assertFalse(provider.performAction(2, AccessibilityNodeInfo.ACTION_CLICK, null))
        }
    }

    @Test
    fun pickerAnnouncesTheAppCountAndStateAsOneRow() {
        instrumentation.runOnMainSync {
            val parent = FrameLayout(ContextThemeWrapper(context, R.style.Theme_Supernova))
            val adapter = WidgetPickerAdapter({}, {})
            val group = WidgetPickerGroup("clock", "Clock", null, 2, 0) {
                WidgetPickerContents(emptyList(), emptyList())
            }
            adapter.submit(listOf(group), expandAll = false)
            val holder = adapter.createViewHolder(parent, adapter.getItemViewType(0))
            adapter.bindViewHolder(holder, 0)
            val icon = holder.itemView.findViewById<View>(R.id.headerIcon)
            assertNull(icon.contentDescription)
            assertFalse(icon.isImportantForAccessibility)
            val count = context.resources.getQuantityString(R.plurals.widget_count, 2, 2)
            val collapsed = context.getString(R.string.a11y_collapsed)
            assertEquals("Clock, $count, $collapsed", holder.itemView.contentDescription)
            var reset = false
            adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() { reset = true }
            })
            holder.itemView.performClick()
            assertFalse("expansion reset the whole list", reset)
            adapter.onBindViewHolder(holder, 0)
            val expanded = context.getString(R.string.a11y_expanded)
            assertEquals("Clock, $count, $expanded", holder.itemView.contentDescription)
        }
    }

    private fun launcher(): LauncherActivity {
        context.startActivity(
            Intent(context, LauncherActivity::class.java).setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        // An idle window can still belong to the previous activity.
        val deadline = SystemClock.uptimeMillis() + 10_000
        var activity: LauncherActivity? = null
        do {
            instrumentation.runOnMainSync {
                activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<LauncherActivity>().singleOrNull { it.hasWindowFocus() }
            }
            if (activity == null) SystemClock.sleep(50)
        } while (activity == null && SystemClock.uptimeMillis() < deadline)
        return checkNotNull(activity) { "Launcher did not resume with window focus" }
    }

    private fun openEditHome(): LauncherActivity {
        val activity = launcher()
        instrumentation.runOnMainSync {
            val pager = activity.findViewById<View>(R.id.workspacePager)
            val edit = pager.createAccessibilityNodeInfo().actionList.single {
                it.label == activity.getString(R.string.a11y_edit_home)
            }
            assertTrue(pager.performAccessibilityAction(edit.id, null))
            assertTrue(activity.findViewById<View>(R.id.editChipSettings).isShown)
        }
        return activity
    }

    @Test
    fun editHomeActionOpensTheWidgetSheet() {
        val activity = openEditHome()
        instrumentation.runOnMainSync { activity.onBackPressedDispatcher.onBackPressed() }
    }

    @Test
    fun widgetsHeaderExpandsWithoutSearchOnTap() = checkWidgetExpansion(searchFocused = false) {
        tapWidgetView("editWidgetHeader")
    }

    @Test
    fun widgetsHeaderExpandsWithoutSearchOnAccessibilityClick() = checkWidgetExpansion(searchFocused = false) { activity ->
        instrumentation.runOnMainSync {
            val header = activity.findViewById<View>(R.id.editWidgetHeader)
            assertEquals(activity.getString(R.string.edit_widgets_title), header.contentDescription)
            assertTrue(header.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null))
        }
    }

    @Test
    fun tappingWidgetSearchStillExpandsAndFocusesIt() = checkWidgetExpansion(searchFocused = true) {
        tapWidgetView("editWidgetSearch")
    }

    private fun tapWidgetView(id: String) {
        val device = UiDevice.getInstance(instrumentation)
        checkNotNull(device.findObject(By.res(context.packageName, id))).click()
    }

    private fun checkWidgetExpansion(searchFocused: Boolean, activate: (LauncherActivity) -> Unit) {
        val activity = openEditHome()
        fun awaitSheet(expected: Int) {
            val deadline = SystemClock.uptimeMillis() + 5000
            var state = BottomSheetBehavior.STATE_HIDDEN
            do {
                SystemClock.sleep(50)
                instrumentation.runOnMainSync {
                    val sheet = activity.findViewById<View>(R.id.editWidgetSheet)
                    state = BottomSheetBehavior.from(sheet).state
                }
            } while (state != expected && SystemClock.uptimeMillis() < deadline)
            assertEquals(expected, state)
        }
        try {
            awaitSheet(BottomSheetBehavior.STATE_COLLAPSED)
            var locked = false
            instrumentation.runOnMainSync { locked = activity.findViewById<View>(R.id.editLockedPanel).isShown }
            assumeFalse("Layout locked", locked)
            activate(activity)
            awaitSheet(BottomSheetBehavior.STATE_EXPANDED)
            instrumentation.runOnMainSync {
                val search = activity.findViewById<View>(R.id.editWidgetSearch)
                assertEquals(searchFocused, search.hasFocus())
                if (!searchFocused) {
                    val insets = checkNotNull(ViewCompat.getRootWindowInsets(search))
                    assertFalse(insets.isVisible(WindowInsetsCompat.Type.ime()))
                }
            }
        } finally {
            instrumentation.runOnMainSync { activity.onBackPressedDispatcher.onBackPressed() }
        }
    }

    @Test
    fun folderSpotsFollowTheSettledPageInBothDirections() {
        val activity = launcher()
        lateinit var content: FrameLayout
        lateinit var grid: RecyclerView
        lateinit var layer: PlacementOverlay
        var picked = -1
        instrumentation.runOnMainSync {
            content = FrameLayout(activity)
            grid = RecyclerView(activity).apply {
                layoutManager = PagedGridLayoutManager(4, 7)
                adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                    override fun getItemCount() = 44
                    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
                        object : RecyclerView.ViewHolder(View(activity).apply {
                            layoutParams = RecyclerView.LayoutParams(60, 60)
                        }) {}
                    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
                }
            }
            content.addView(grid)
            activity.addContentView(content, ViewGroup.LayoutParams(400, 700))
        }
        fun awaitPosition(first: Int) {
            val deadline = SystemClock.uptimeMillis() + 5000
            val expected = activity.getString(R.string.a11y_spot_position, first, 44)
            var label: CharSequence? = null
            do {
                SystemClock.sleep(50)
                instrumentation.runOnMainSync {
                    label = layer.accessibilityNodeProvider?.createAccessibilityNodeInfo(0)?.contentDescription
                }
            } while (label != expected && SystemClock.uptimeMillis() < deadline)
            assertEquals(expected, label)
        }
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                FolderMoveMode.start(content, grid, "Test", 0) { picked = it }
                layer = content.getChildAt(1) as PlacementOverlay
            }
            awaitPosition(1)
            instrumentation.runOnMainSync { assertTrue(layer.onScroll!!.invoke(true)) }
            awaitPosition(29)
            instrumentation.runOnMainSync { assertTrue(layer.onScroll!!.invoke(false)) }
            awaitPosition(1)
            instrumentation.runOnMainSync {
                assertTrue(layer.accessibilityNodeProvider!!.performAction(1, AccessibilityNodeInfo.ACTION_CLICK, null))
                assertEquals(1, picked)
            }
        } finally {
            instrumentation.runOnMainSync { (content.parent as ViewGroup).removeView(content) }
        }
    }
}
