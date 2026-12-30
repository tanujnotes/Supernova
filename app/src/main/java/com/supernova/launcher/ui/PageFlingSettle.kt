package com.supernova.launcher.ui

import android.util.DisplayMetrics
import android.view.View
import android.view.animation.Interpolator
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SnapHelper
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

// Home page flings settle in the classic launcher pager's time.
// A fling settles sooner the faster it was (#188): ViewPager2's
// PagerSnapHelper settles every fling in about 300ms however fast it was, so
// a quick flick sat ~100ms behind. A slow release takes the classic pager's
// longer settle too, where that 300ms ceiling had the page race off from
// under a slow finger (#501).
internal object PageFlingSettle {
    fun attach(recycler: RecyclerView, animationsOff: () -> Boolean) {
        val snap = recycler.onFlingListener as? SnapHelper ?: return
        val home = HomeFlings(recycler, snap, animationsOff)
        recycler.onFlingListener = home
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) home.reset()
            }
        })
    }

    // With animations off the reference launcher still glides after release,
    // but a second flick can carry on from the page already coming in (#188).
    // ViewPager2 publishes that destination only on its first scroll frame.
    private class HomeFlings(
        private val recycler: RecyclerView,
        private val snap: SnapHelper,
        private val animationsOff: () -> Boolean
    ) : RecyclerView.OnFlingListener() {
        private var pending = 0
        private var direction = 0

        fun reset() {
            direction = 0
        }

        override fun onFling(velocityX: Int, velocityY: Int): Boolean {
            val layout = recycler.layoutManager
            val target = layout?.let { snap.findTargetSnapPosition(it, velocityX, velocityY) }
                ?: RecyclerView.NO_POSITION
            if (layout == null || target !in 0 until layout.itemCount) return false
            val page = layout.findViewByPosition(target)
            if (animationsOff() && page != null && velocityX != 0) {
                glide(layout, page, target, velocityX)
            } else {
                reset()
                settle(layout, target, velocityX, velocityY)
            }
            return true
        }

        private fun glide(layout: RecyclerView.LayoutManager, page: View, target: Int, velocity: Int) {
            val rtl = recycler.layoutDirection == View.LAYOUT_DIRECTION_RTL
            val step = if ((velocity > 0) != rtl) 1 else -1
            pending = destination(target, step, layout.itemCount, pending, direction)
            direction = step
            val offset = (pending - target) * recycler.width * if (rtl) -1 else 1
            val dx = page.left + offset
            val density = recycler.resources.displayMetrics.density
            val ms = durationMs(abs(dx), recycler.width, abs(velocity).toFloat(), density)
            // Start on this release, without waiting a frame for a smooth
            // scroller to find a page that's already on screen.
            if (ms > 0) recycler.smoothScrollBy(dx, 0, QuinticOut, ms) else recycler.stopScroll()
        }

        // RecyclerView only calls this past its minimum fling speed.
        private fun settle(layout: RecyclerView.LayoutManager, target: Int, velocityX: Int, velocityY: Int) {
            val horizontal = layout.canScrollHorizontally()
            val velocity = abs(if (horizontal) velocityX else velocityY).toFloat()
            val pageSize = if (horizontal) recycler.width else recycler.height
            val density = recycler.resources.displayMetrics.density
            val scroller = object : LinearSmoothScroller(recycler.context) {
                override fun onTargetFound(targetView: View, state: RecyclerView.State, action: Action) {
                    val distance = snap.calculateDistanceToFinalSnap(layout, targetView) ?: return
                    val (dx, dy) = distance[0] to distance[1]
                    val duration = durationMs(abs(if (horizontal) dx else dy), pageSize, velocity, density)
                    if (duration > 0) action.update(dx, dy, duration, QuinticOut)
                }

                override fun calculateSpeedPerPixel(displayMetrics: DisplayMetrics): Float =
                    MS_PER_INCH / displayMetrics.densityDpi
            }
            scroller.targetPosition = target
            layout.startSmoothScroll(scroller)
        }
    }

    // Each consecutive flick earns one page, even before the previous
    // destination has scrolled into the centre. A reversal starts at the
    // visible pages. Never add another page if the drag already got there.
    fun destination(target: Int, step: Int, count: Int, pending: Int, previousStep: Int): Int {
        val next = when {
            step != previousStep -> target
            step > 0 -> maxOf(target, pending + 1)
            else -> minOf(target, pending - 1)
        }
        return next.coerceIn(0, count - 1)
    }

    // The classic pager's snap time: under its fling speed, a fixed page
    // snap; otherwise the remaining distance, weighted toward half a page,
    // over the fling's speed (never under a floor), times four.
    fun durationMs(distancePx: Int, pageSizePx: Int, velocityPxPerS: Float, density: Float): Int {
        if (distancePx <= 0 || pageSizePx <= 0) return 0
        val half = pageSizePx / 2f
        val ratio = (distancePx / (2f * half)).coerceAtMost(1f)
        val weighted = half + half * distanceInfluence(ratio)
        val speed = velocityPxPerS.coerceAtLeast(MIN_SNAP_VELOCITY_DP * density)
        val flung = velocityPxPerS >= MIN_FLING_VELOCITY_DP * density
        return if (flung) {
            (SNAP_FACTOR * (MS_PER_S * weighted / speed).roundToInt()).coerceAtMost(PAGE_SNAP_MS)
        } else {
            PAGE_SNAP_MS
        }
    }

    private fun distanceInfluence(ratio: Float): Float =
        sin((ratio - HALF) * INFLUENCE * Math.PI.toFloat() / 2f)

    val QuinticOut = Interpolator { t ->
        val u = t - 1f
        u * u * u * u * u + 1f
    }

    private const val MS_PER_INCH = 100f
    private const val MS_PER_S = 1000f
    private const val SNAP_FACTOR = 4
    private const val MIN_SNAP_VELOCITY_DP = 1500f
    private const val MIN_FLING_VELOCITY_DP = 250f
    private const val PAGE_SNAP_MS = 750
    private const val HALF = 0.5f
    private const val INFLUENCE = 0.3f
}
