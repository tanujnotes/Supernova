package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Picture
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.Interpolator
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import androidx.core.view.isEmpty
import kotlin.math.abs

// Where each dock page sits. Page 0, the dock a one-page dock has and the one
// Home brings back, is drawn in the middle; the pages added after it go right,
// then left, then right again. Stored ranks stay page * dockCount + slot, so
// only the order on screen depends on this.
object DockPages {
    // The page's place on screen, 0 = leftmost.
    fun position(page: Int, pages: Int): Int {
        val middle = (pages - 1) / 2
        return when {
            page <= 0 -> middle
            page % 2 == 1 -> middle + (page + 1) / 2
            else -> middle - page / 2
        }
    }

    // The page drawn at a place on screen.
    fun pageAt(position: Int, pages: Int): Int =
        (0 until pages).firstOrNull { position(it, pages) == position } ?: 0

    // The page a flick lands on. toRight: the page to the right of this one
    // comes in (the finger moved left). wrap: infinite scroll.
    fun step(page: Int, pages: Int, toRight: Boolean, wrap: Boolean): Int {
        if (pages <= 1) return 0
        val next = position(page, pages) + if (toRight) 1 else -1
        val landed = if (wrap) next.mod(pages) else next.coerceIn(0, pages - 1)
        return pageAt(landed, pages)
    }

    // Which side `to` comes in from when the dock turns from `from`: 1 from
    // the right, -1 from the left, 0 when it is the same page.
    fun direction(from: Int, to: Int, pages: Int): Int =
        position(to, pages).compareTo(position(from, pages))

    // Whether a drag let go at `offset` (the finger's travel, negative to the
    // left) with `velocity` lands on the next page, as Launcher3's pages do:
    // a fling that way, or most of the way there without a fling back.
    fun turnsOnLift(offset: Float, velocity: Float, travel: Float, flingVelocity: Float): Boolean {
        if (offset == 0f || travel <= 0f) return false
        val fling = abs(velocity) > flingVelocity
        val sameWay = velocity == 0f || (velocity < 0f) == (offset < 0f)
        return if (fling) sameWay else abs(offset) > travel * TURN_SHARE
    }

    private const val TURN_SHARE = 0.4f
}

// The dock's page turn: the page that was showing slides out one way while the
// new page's slots slide in from the other. The old page is recorded as a
// Picture before the slots are rebuilt (its icon views are reused by the new
// page) and drawn in the bar's overlay; both stay inside the dock's background
// (DockBar.slideClip), and a page travels the background's whole width, so
// the leaving one is gone as the new one lands.
// A finger drag holds the two pages where the finger puts them (hold, moveTo)
// and lets go with settle; a turn with no finger (Home, the Default page
// action) plays the whole way from the start.
class DockSlide(private val bar: DockBar) {
    private var running: ValueAnimator? = null
    private var leaving: LeavingPage? = null
    // Where the slots' page sits beside the leaving one: 1 to its right, -1 to
    // its left; 0 with no leaving page, when the slots themselves move (a pull
    // past the last page, sprung back on the lift).
    private var side = 0
    // The leaving page's offset from its place; the slots sit a page's travel
    // away from it, on `side`.
    private var offset = 0f

    private val travel: Float get() = bar.width.toFloat()

    // Whether pages are held or settling: the slots' places aren't their own.
    val isMoving: Boolean get() = running != null || leaving != null || offset != 0f

    // What the bar's slots draw now, or null when there is nothing to move.
    fun capture(): Picture? {
        if (!bar.isLaidOut || bar.width == 0 || bar.isEmpty()) return null
        val picture = Picture()
        val canvas = picture.beginRecording(bar.width, bar.height)
        for (i in 0 until bar.childCount) {
            val child = bar.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            canvas.withTranslation(child.left + child.translationX, child.top + child.translationY) {
                child.draw(this)
            }
        }
        picture.endRecording()
        return picture
    }

    // direction 1: the new page comes in from the right; -1 from the left.
    fun play(old: Picture, direction: Int, durationMs: Long) {
        cancel()
        if (direction == 0 || durationMs <= 0L) return
        hold(old, direction, 0f)
        settle(durationMs)
    }

    // Holds `old` (null: no page beyond, the slots move alone) at `offset`,
    // with the slots' page beside it on `side`.
    fun hold(old: Picture?, side: Int, offset: Float) {
        stopRunning()
        leaving?.let(bar.overlay::remove)
        leaving = old?.let { picture ->
            LeavingPage(picture, bar).also {
                it.setBounds(0, 0, bar.width, bar.height)
                bar.overlay.add(it)
            }
        }
        this.side = if (old == null) 0 else side
        moveTo(offset)
    }

    fun moveTo(offset: Float) {
        this.offset = offset
        place()
    }

    // Before the slots are rebuilt: pages held or settling keep their places
    // through it (afterRebuild puts the new slots back); a new turn
    // (slide != 0) or a dock turned off lands them first.
    fun beforeRebuild(slide: Int, dockEnabled: Boolean) {
        if (slide != 0 || !dockEnabled || !isMoving) cancel()
    }

    // After: the page turn to play from `old`, or the held pages put back.
    fun afterRebuild(old: Picture?, direction: Int, durationMs: Long) {
        if (old != null) play(old, direction, durationMs) else if (isMoving) place()
    }

    // The rest of the way: the leaving page out and the slots' page in, or,
    // with no leaving page, the slots back home. The whole travel takes
    // durationMs; what is left of it, its share.
    fun settle(durationMs: Long) {
        stopRunning()
        val target = -side * travel
        val share = if (travel > 0f) abs(target - offset) / travel else 0f
        val duration = (durationMs * share).toLong().coerceAtLeast(minOf(durationMs, MIN_SETTLE_MS))
        if (durationMs <= 0L || offset == target) {
            cancel()
            return
        }
        val from = offset
        running = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            interpolator = SCROLL
            addUpdateListener { moveTo(from + (target - from) * (it.animatedValue as Float)) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (running !== animation) return
                    running = null
                    cancel()
                }
            })
            start()
        }
    }

    // Lands a turn still in flight, so the slots it moves are back in place.
    fun cancel() {
        stopRunning()
        leaving?.let(bar.overlay::remove)
        leaving = null
        side = 0
        offset = 0f
        for (i in 0 until bar.childCount) bar.getChildAt(i).translationX = 0f
        bar.clipping = false
    }

    private fun stopRunning() {
        val animator = running ?: return
        running = null
        animator.cancel()
    }

    private fun place() {
        leaving?.let {
            it.offset = offset
            it.invalidateSelf()
        }
        val slots = offset + side * travel
        for (i in 0 until bar.childCount) bar.getChildAt(i).translationX = slots
        bar.clipping = true
    }

    private class LeavingPage(private val picture: Picture, private val bar: DockBar) : Drawable() {
        var offset = 0f

        override fun draw(canvas: Canvas) {
            canvas.withClip(bar.slideClip()) {
                translate(offset, 0f)
                drawPicture(picture)
            }
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private companion object {
        // A short settle still reads as one rather than a jump.
        const val MIN_SETTLE_MS = 80L

        // Launcher3's page scroll curve (quintic ease-out), the one its paged
        // views settle with.
        val SCROLL = Interpolator { t ->
            val u = t - 1f
            u * u * u * u * u + 1f
        }
    }
}
