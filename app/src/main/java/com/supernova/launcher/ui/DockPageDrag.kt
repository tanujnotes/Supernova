package com.supernova.launcher.ui

import android.graphics.Picture
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.sign

// A paged dock under the finger (#559), as the home pages and the drawer tabs
// are: a sideways drag on the dock carries the page with it and brings the
// next one in beside it, and the lift lands on whichever page the fling or
// the distance says. Past the last page (no infinite scroll) the page only
// gives a little and springs back.
//
// The page beside is the dock's real slots, rebuilt for it (Host.showDockPage);
// the page the drag started on is a picture of it (DockSlide holds both).
class DockPageDrag(private val slide: DockSlide, private val host: Host) {

    interface Host {
        val dockPage: Int
        val dockPages: Int
        val dockWraps: Boolean
        // The whole travel's settle, 0 with animations off.
        val settleMs: Long
        val touchSlop: Int
        val flingVelocity: Float
        // The width a page travels across.
        val travel: Float

        // Puts the dock on `page`, rebuilt in place.
        fun showDockPage(page: Int)

        // The drag landed on `page`: Remember position keeps it.
        fun landed(page: Int)
    }

    // Whether this drag has the stream: from the move that started it to the
    // lift, ahead of every other route in the activity's dispatchTouchEvent.
    var owns = false
        private set

    private var downX = Float.NaN
    private var downY = 0f
    private var downTime = 0L
    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var velocity: VelocityTracker? = null
    // The finger's x the offset counts from: the press, moved on by the slop
    // so the page doesn't jump the slop's width when it starts to follow.
    private var startX = 0f
    private var origin = 0
    private var target = 0
    private var side = 0
    private var originPicture: Picture? = null
    // The finger's travel, clamped to a page: where the first page is held.
    private var offset = 0f

    // The press: `canStart` says whether this stream may turn the dock at all
    // (a paged dock on screen, pressed inside it, nothing else holding it).
    fun onDown(ev: MotionEvent, canStart: Boolean) {
        reset()
        if (!canStart) return
        downX = ev.x
        downY = ev.y
        downTime = ev.downTime
        pointerId = ev.getPointerId(0)
        velocity = VelocityTracker.obtain().also { it.addMovement(ev) }
    }

    // A move before the drag has the stream. True when it takes it: the
    // caller cancels the views underneath and routes the rest here (onOwned).
    fun onMoveBeforeOwned(ev: MotionEvent): Boolean {
        // Dismissing an icon menu consumes the new down but lets moves
        // through. They can reuse the long press's pointer id (#653).
        if (downX.isNaN() || ev.downTime != downTime) {
            reset()
            return false
        }
        val index = ev.findPointerIndex(pointerId)
        if (index >= 0) {
            velocity?.addMovement(ev)
            val dx = ev.getX(index) - downX
            val dy = ev.getY(index) - downY
            val slop = host.touchSlop
            // Up or down first: the dock's swipe up and the home swipes keep it.
            if (abs(dy) > slop && abs(dy) >= abs(dx)) {
                reset()
            } else if (abs(dx) > slop && abs(dx) >= abs(dy)) {
                start(ev.getX(index), dx)
            }
        }
        return owns
    }

    private fun start(x: Float, dx: Float) {
        owns = true
        startX = downX + sign(dx) * host.touchSlop
        origin = host.dockPage
        target = origin
        side = 0
        // A drag caught a settle still in flight: landed first, so the
        // picture is the page as it rests.
        slide.cancel()
        originPicture = slide.capture()
        follow(x - startX)
    }

    // Always true: the stream is the drag's to the lift.
    fun onOwned(ev: MotionEvent): Boolean {
        velocity?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val index = ev.findPointerIndex(pointerId)
                if (index >= 0) follow(ev.getX(index) - startX)
            }
            MotionEvent.ACTION_POINTER_UP ->
                if (ev.getPointerId(ev.actionIndex) == pointerId) lift(cancelled = false)
            MotionEvent.ACTION_UP -> lift(cancelled = false)
            MotionEvent.ACTION_CANCEL -> lift(cancelled = true)
            else -> Unit
        }
        return true
    }

    // `offset`: the finger's travel since the drag started, negative to the left.
    private fun follow(rawOffset: Float) {
        val travel = host.travel
        offset = rawOffset.coerceIn(-travel, travel)
        // A drag to the left brings in the page on the right.
        val wanted = if (offset < 0f) 1 else if (offset > 0f) -1 else side
        val next = if (wanted == 0) {
            origin
        } else {
            DockPages.step(origin, host.dockPages, toRight = wanted > 0, wrap = host.dockWraps)
        }
        val picture = originPicture
        if (next == origin || picture == null) {
            // No page that way: the page itself gives a little.
            if (side != 0 || target != origin) {
                side = 0
                target = origin
                if (host.dockPage != origin) host.showDockPage(origin)
                slide.hold(null, 0, offset * EDGE_RESISTANCE)
            } else {
                slide.moveTo(offset * EDGE_RESISTANCE)
            }
            return
        }
        if (wanted != side || next != target) {
            side = wanted
            target = next
            if (host.dockPage != next) host.showDockPage(next)
            slide.hold(picture, side, offset)
        } else {
            slide.moveTo(offset)
        }
    }

    private fun lift(cancelled: Boolean) {
        val tracker = velocity
        var speed = 0f
        if (tracker != null) {
            tracker.computeCurrentVelocity(VELOCITY_UNITS)
            speed = tracker.getXVelocity(pointerId)
        }
        val travel = host.travel
        val turns = !cancelled && side != 0 &&
            DockPages.turnsOnLift(offset, speed, travel, host.flingVelocity)
        when {
            side == 0 -> slide.settle(host.settleMs)
            turns -> {
                host.landed(target)
                slide.settle(host.settleMs)
            }
            else -> {
                // Back to where it started: the page beside becomes the
                // picture, the slots go back to the first page, and the
                // turn plays that way from where the finger left them.
                slide.cancel()
                val beside = slide.capture()
                host.showDockPage(origin)
                if (beside != null) {
                    slide.hold(beside, -side, offset + side * travel)
                    slide.settle(host.settleMs)
                }
            }
        }
        reset()
    }

    private fun reset() {
        owns = false
        downX = Float.NaN
        pointerId = MotionEvent.INVALID_POINTER_ID
        velocity?.recycle()
        velocity = null
        originPicture = null
        side = 0
        offset = 0f
    }

    companion object {
        // How far a pull past the last page moves it, against the finger's.
        private const val EDGE_RESISTANCE = 0.3f
        private const val VELOCITY_UNITS = 1000

        fun flingVelocity(config: ViewConfiguration, density: Float): Float =
            maxOf(config.scaledMinimumFlingVelocity.toFloat(), FLING_DP_PER_S * density)

        // Launcher3's page fling threshold.
        private const val FLING_DP_PER_S = 500f
    }
}
