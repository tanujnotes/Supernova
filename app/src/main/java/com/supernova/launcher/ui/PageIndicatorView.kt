package com.supernova.launcher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.MotionEvent
import android.util.AttributeSet
import android.view.View
import androidx.core.animation.doOnEnd
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import androidx.viewpager2.widget.ViewPager2
import com.supernova.launcher.R
import kotlin.math.roundToInt
import com.supernova.launcher.data.SettingEnumSerializer

@kotlinx.serialization.Serializable(with = IndicatorStyle.Names::class)
enum class IndicatorStyle {
    NONE,
    DOTS,
    LINE;

    // Its name in the store and in a backup, read back leniently. CIRCLE was
    // the dots as they are now, beside a DOTS whose current dot stretched
    // between pages; the two were too alike to keep both (#453).
    object Names : SettingEnumSerializer<IndicatorStyle>(
        "IndicatorStyle", entries, DOTS, aliases = mapOf("CIRCLE" to DOTS)
    )

    companion object {
        fun fromName(name: String): IndicatorStyle = Names.parse(name)
    }
}

// The workspace's page indicator, after Launcher3's WorkspacePageIndicator:
//
// - DOTS: 8dp dots 12dp apart, shrunk to fit when there are many, the current
//   page's half as big again and gliding with the scroll. A tap on one goes
//   to its page (#453, IndicatorTaps).
// - LINE: a 1dp line a 1/pages share of the width wide, gliding with the
//   scroll.
//
// With auto-hide it is out of sight at rest: it fades in as a page starts to
// move and out again 300ms after the pager comes to rest. The fade goes
// through the paint and never the view's alpha, which the drawer, the feed
// and edit mode use to fade the home screen away - a page moving under them
// must not bring the indicator back.
class PageIndicatorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val density = resources.displayMetrics.density

    private var style = IndicatorStyle.DOTS
    private var pageCount = 1
    private var autoHide = true
    private var color = Color.WHITE
    // The animation-speed factor; 0 with animations off.
    private var motion = 1f
    private var configured = false

    // The pager's position in pages, as it reports it.
    private var scroll = 0f

    // How far in the indicator is faded, 0 to 1.
    private var shown = 1f
    private var shownTarget = 1f
    private var fade: ValueAnimator? = null
    private var dragging = false
    private val hide = Runnable { fadeTo(0f, FADE_OUT_MS) }

    var onPageClick: ((Int) -> Unit)? = null
    private val pages = PageHelper()

    init {
        ViewCompat.setAccessibilityDelegate(this, pages)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        pages.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    // Auto-hide affects only the paint. A reader can still reach every
    // page while the indicator is enabled, even between swipes.
    private inner class PageHelper : ExploreByTouchHelper(this@PageIndicatorView) {
        private fun slots(): PageIndicatorMath.DotRow {
            if (style == IndicatorStyle.DOTS) return PageIndicatorMath.dotRow(pageCount, width.toFloat(), density)
            val spacing = width.toFloat() / pageCount
            return PageIndicatorMath.DotRow(0f, spacing / 2f, spacing)
        }

        override fun getVirtualViewAt(x: Float, y: Float): Int {
            if (visibility != VISIBLE || y < 0 || y >= height) return INVALID_ID
            val (_, first, spacing) = slots()
            val along = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x else x
            return PageIndicatorMath.dotAt(along, first, spacing, pageCount).takeIf { it >= 0 } ?: INVALID_ID
        }

        override fun getVisibleVirtualViews(ids: MutableList<Int>) {
            if (visibility == VISIBLE) ids.addAll(0 until pageCount)
        }

        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val (_, first, spacing) = slots()
            val center = first + id * spacing
            val x = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - center else center
            val left = (x - spacing / 2f).roundToInt()
            val right = (x + spacing / 2f).roundToInt()
            @Suppress("DEPRECATION")
            node.setBoundsInParent(Rect(left, 0, right, height))
            node.contentDescription = context.getString(R.string.page_desc, id + 1, pageCount)
            node.className = android.widget.Button::class.java.name
            node.isSelected = id == scroll.roundToInt() % pageCount
            node.isClickable = true
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, arguments: Bundle?): Boolean {
            val goTo = onPageClick
            val valid = visibility == VISIBLE && id in 0 until pageCount
            if (!valid || action != AccessibilityNodeInfoCompat.ACTION_CLICK || goTo == null) return false
            goTo(id)
            return true
        }
    }

    fun configure(style: IndicatorStyle, pageCount: Int, autoHide: Boolean, color: Int, motion: Float) {
        val count = pageCount.coerceAtLeast(1)
        val restyled = configured && style != this.style
        val changed = restyled || count != this.pageCount
        if (count != this.pageCount) {
            // A page went away under the position: jump to where it now is.
            this.pageCount = count
            scroll = scroll.coerceAtMost((count - 1).toFloat())
        }
        this.style = style
        this.color = color
        this.motion = motion
        visibility = if (style == IndicatorStyle.NONE || count <= 1) GONE else VISIBLE
        if (changed) pages.invalidateRoot()
        if (!configured) {
            configured = true
            this.autoHide = autoHide
            shown = if (autoHide) 0f else 1f
            shownTarget = shown
        } else if (autoHide != this.autoHide) {
            this.autoHide = autoHide
            if (autoHide) scheduleHide() else fadeTo(1f, FADE_IN_MS)
        }
        // A style picked in settings shows itself for a moment on the way back.
        if (restyled && visibility == VISIBLE) scheduleHide(showNow = true)
        invalidate()
    }

    // Straight from the pager's onPageScrolled: the page at the viewport's
    // left edge and how far past it the viewport is.
    fun onPageScrolled(page: Int, offset: Float) {
        val previous = scroll
        val scroll = page.coerceIn(0, pageCount - 1) + offset.coerceIn(0f, 1f)
        if (scroll == previous) return
        this.scroll = scroll
        if (previous.roundToInt() != scroll.roundToInt()) pages.invalidateRoot()
        invalidate()
        // Whole page to whole page is a jump - a restored page, a recentred
        // loop, a switch with animations off - not a page being moved: nothing
        // wakes. Faded out with the rest of the home screen (edit mode, the
        // drawer, the feed), it keeps up with the pages but stays out of sight.
        val jump = scroll == scroll.toInt().toFloat() && previous == previous.toInt().toFloat()
        if (!jump && alpha > 0f && visibility == VISIBLE) scheduleHide(showNow = true)
    }

    // Straight from the pager's onPageScrollStateChanged: held under a finger
    // it stays in sight, however still the page is.
    fun onScrollStateChanged(state: Int) {
        dragging = state == ViewPager2.SCROLL_STATE_DRAGGING
        if (dragging) removeCallbacks(hide) else scheduleHide()
    }

    // The page whose dot is under a point in this view's coordinates, or -1:
    // only DOTS takes taps, and only while it is in sight. A dot's target is
    // its slot in the row, the full spacing wide, and as tall as the strip
    // plus TAP_SLOP_DP above and below.
    fun pageAt(x: Float, y: Float): Int {
        val inSight = style == IndicatorStyle.DOTS && isShown &&
            alpha > 0f && shown > 0f && pageCount > 1
        if (!inSight || y < -dp(TAP_SLOP_DP) || y > height + dp(TAP_SLOP_DP)) return -1
        val (_, firstX, spacing) = PageIndicatorMath.dotRow(pageCount, width.toFloat(), density)
        val along = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x else x
        return PageIndicatorMath.dotAt(along, firstX, spacing, pageCount)
    }

    private fun scheduleHide(showNow: Boolean = false) {
        if (showNow) fadeTo(1f, FADE_IN_MS)
        removeCallbacks(hide)
        if (autoHide && !dragging) postDelayed(hide, HIDE_DELAY_MS)
    }

    private fun fadeTo(target: Float, durationMs: Long) {
        if (target == shownTarget && (fade != null || shown == target)) return
        shownTarget = target
        fade?.cancel()
        val duration = (durationMs * motion).toLong()
        if (duration <= 0L) {
            shown = target
            invalidate()
            return
        }
        fade = ValueAnimator.ofFloat(shown, target).apply {
            this.duration = duration
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
            doOnEnd { if (fade === it) fade = null }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hide)
        fade?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(dp(HEIGHT_DP).toInt(), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (pageCount <= 1 || shown <= 0f || style == IndicatorStyle.NONE) return
        // Mid-fade the marks are drawn whole into a layer that fades as one,
        // or the current page's mark would show the dot under it through.
        val layered = shown < 1f
        if (layered) canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (shown * 255).toInt())
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        if (rtl) {
            canvas.save()
            canvas.scale(-1f, 1f, width / 2f, 0f)
        }
        val centerY = height / 2f
        paint.color = color
        val baseAlpha = Color.alpha(color)
        if (style == IndicatorStyle.LINE) {
            val half = dp(LINE_HEIGHT_DP) / 2f
            val left = PageIndicatorMath.lineLeft(scroll, pageCount, width.toFloat())
            rect.set(left, centerY - half, left + width.toFloat() / pageCount, centerY + half)
            paint.alpha = (baseAlpha * LINE_ALPHA).toInt()
            canvas.drawRoundRect(rect, half, half, paint)
        } else {
            val (radius, firstX, spacing) = PageIndicatorMath.dotRow(pageCount, width.toFloat(), density)
            paint.alpha = (baseAlpha * INACTIVE_ALPHA).toInt()
            for (i in 0 until pageCount) {
                canvas.drawCircle(firstX + i * spacing, centerY, radius, paint)
            }
            paint.alpha = baseAlpha
            val x = firstX + PageIndicatorMath.wrapped(scroll, pageCount) * spacing
            canvas.drawCircle(x, centerY, radius * PageIndicatorMath.CIRCLE_CURRENT_SCALE, paint)
        }
        if (rtl) canvas.restore()
        if (layered) canvas.restore()
    }

    companion object {
        // The indicator's height: the strip the marks centre in.
        const val HEIGHT_DP = 24f
        // The tallest mark drawn, the current page's dot, for the room the
        // home screen keeps it.
        const val MARK_HEIGHT_DP = 12f

        // How far above and below the strip a tap still finds a dot: 48dp in all.
        private const val TAP_SLOP_DP = 12f
        private const val LINE_HEIGHT_DP = 1f
        // The line is 70% of its color; Launcher3's resting dots half.
        private const val LINE_ALPHA = 0.7f
        private const val INACTIVE_ALPHA = 0.5f
        // ViewConfiguration's scroll bar fade and delay.
        private const val FADE_IN_MS = 250L
        private const val FADE_OUT_MS = 250L
        private const val HIDE_DELAY_MS = 300L
    }
}
