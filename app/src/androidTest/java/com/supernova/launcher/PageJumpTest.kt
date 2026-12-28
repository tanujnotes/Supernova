package com.supernova.launcher

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.viewpager2.widget.ViewPager2
import com.supernova.launcher.ui.PageTransformers
import com.supernova.launcher.ui.ScrollEffect
import org.junit.Assert.assertEquals
import org.junit.Test

class PageJumpTest {
    @Test
    fun twoAttachedPagesStayVisibleAndReportEveryDestinationOnce() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            for (direction in listOf(View.LAYOUT_DIRECTION_LTR, View.LAYOUT_DIRECTION_RTL)) {
                for (effect in listOf(ScrollEffect.NONE, ScrollEffect.ZOOM, ScrollEffect.GLASS)) {
                    val pager = ViewPager2(instrumentation.targetContext)
                    pager.layoutDirection = direction
                    pager.offscreenPageLimit = 1
                    pager.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                        override fun getItemCount() = 2
                        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
                            object : RecyclerView.ViewHolder(View(parent.context).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }) {}
                        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
                    }
                    val destinations = mutableListOf<Int>()
                    pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                        override fun onPageScrolled(position: Int, offset: Float, pixels: Int) {
                            if (pixels == 0) destinations.add(position)
                        }
                    })
                    pager.setPageTransformer(PageTransformers.forEffect(effect))
                    PageTransformers.attachImmediateJumpSync(pager) { destinations.add(it) }
                    val list = pager.getChildAt(0) as RecyclerView
                    val spec = View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY)
                    for (target in listOf(0, 1, 0, 1, 0)) {
                        pager.setCurrentItem(target, false)
                        pager.measure(spec, spec)
                        pager.layout(0, 0, 600, 600)
                        pager.viewTreeObserver.dispatchOnPreDraw()
                        assertEquals(2, list.childCount)
                        val page = requireNotNull(list.layoutManager?.findViewByPosition(target))
                        assertEquals(1f, page.alpha, 0.001f)
                        assertEquals(listOf(target), destinations)
                        destinations.clear()
                    }
                }
            }
        }
    }
}
