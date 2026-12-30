package com.supernova.launcher

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.LauncherUiState
import com.supernova.launcher.ui.WorkspacePagerAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class WidgetReturnTest {
    @Test
    fun returnWithoutSwipingReclaimsOnlyMissingViews() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            for (loop in listOf(false, true)) {
                val widget = View(context)
                val host = TestHost(widget, loop)
                val pages = WorkspacePagerAdapter(host)
                val list = RecyclerView(context).apply {
                    layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
                    adapter = pages
                }
                pages.refresh()
                val spec = View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY)
                list.measure(spec, spec)
                list.layout(0, 0, 900, 900)
                val canvas = requireNotNull(widget.parent as? ViewGroup)
                val initial = host.binds
                pages.reclaimWidgetsOnResume()
                assertEquals(initial, host.binds)
                canvas.removeView(widget)
                FrameLayout(context).addView(widget)
                pages.reclaimWidgetsOnResume()
                assertSame(canvas, widget.parent)
                assertEquals(initial + 1, host.binds)
                list.adapter = null
            }
        }
    }

    @Test
    fun loopingPagesKeepScrollingThroughSuccessiveSwipesWithoutAnIdleFrame() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val pages = WorkspacePagerAdapter(TestHost(View(context), loop = true, count = 3))
            val list = RecyclerView(context).apply {
                layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
                adapter = pages
            }
            pages.refresh()
            val spec = View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY)
            for (direction in listOf(1, -1)) {
                list.scrollToPosition(pages.centerPosition(0))
                list.measure(spec, spec)
                list.layout(0, 0, 900, 900)
                repeat(12) { step ->
                    list.scrollBy(direction * 900, 0)
                    val position = list.getChildAdapterPosition(list.getChildAt(0))
                    assertEquals(Math.floorMod(direction * (step + 1), 3), pages.realPage(position))
                }
            }
        }
    }

    private class TestHost(val widget: View, loop: Boolean, count: Int = 2) : WorkspacePagerAdapter.Host {
        var binds = 0
        private val state = LauncherUiState(
            model = LauncherModel(
                items = listOf(LauncherItem("test", ItemType.WIDGET, appWidgetId = 1)),
                pageCount = if (loop) count else 1
            ),
            prefs = LauncherPrefs(infiniteScroll = loop)
        )
        override fun state() = state
        override fun viewForItem(item: LauncherItem) = widget.also { binds++ }
        override fun reportWidgetSize(item: LauncherItem, view: View) = Unit
        override fun onCanvasLongPress() = Unit
        override fun onCanvasTap(page: Int, cellX: Int, cellY: Int, workspaceX: Float, workspaceY: Float) = Unit
        override fun onAddPageTap() = Unit
        override fun onAddPageBackgroundTap() = Unit
        override fun landscape() = false
        override fun isSettling(itemId: String) = false
        override fun onPageBound(canvas: ViewGroup) = Unit
    }
}
