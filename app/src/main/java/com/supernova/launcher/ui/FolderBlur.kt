package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.annotation.RequiresApi
import com.supernova.launcher.data.Pref
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// A glass folder window's Background blur (folderGlassBlur): what lies
// behind the card, blurred by the compositor. The card's PopupWindow has no
// Window to ask for it, so the blur is a window of its own under the card's:
// a Dialog's, made a panel of the activity's window as the popup is, shown
// first so the popup goes over it.
//
// Android blurs where the window's root view draws its background, rounded
// by that background's corners, and the region follows the view's own
// scale and translation. So the window fills the screen and its root is
// scaled and moved onto the card every frame (cover), out of its icon and
// back: resizing the window instead lagged it, and a blur that waited at
// the open card's size showed outside the card while it moved.
//
// One UI has no window background blur; there the same root takes
// Samsung's blur instead (SamsungBlur), the same drawable Android uses for
// a window's, so it follows the root just as well. One UI rounds it by the
// corners given as they are while the root's scale differs across and
// down, as it does on any card that isn't the screen's shape.
//
// Clearing that blur leaves the root with no background, and Android takes
// a window whose root has none for an opaque one: the full-screen window
// showed black, the screen over, for the last frames of a folder's close
// (#642, S22 Ultra). So the window is always translucent, and the root
// gets its clear background back.
//
// Made only from Android 12 (S), where windows blur what lies behind them.
class FolderBlur @RequiresApi(Build.VERSION_CODES.S) constructor(context: Context, percent: Int, cornerPx: Float) {

    private val dialog = Dialog(context, android.R.style.Theme_Panel)
    private val window = checkNotNull(dialog.window)
    private val radiusPx = (
        WindowBlur.MAX_RADIUS_DP * context.resources.displayMetrics.density *
            percent.coerceIn(0, Pref.BG_BLUR_MAX) / Pref.BG_BLUR_MAX
        ).roundToInt()
    // Always past the SDK check: it is only made from S on.
    private val samsung = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !window.windowManager.isCrossWindowBlurEnabled && SamsungBlur.isSupported(context)
    // What Samsung's blur on the root was last given.
    private var samsungRadius = 0
    private val samsungCorners = FloatArray(CORNERS) { cornerPx }
    // The window's background: nothing to see, only the blur's shape.
    private val clear = GradientDrawable().apply {
        cornerRadius = cornerPx
        setColor(Color.TRANSPARENT)
    }
    private var ramp: ValueAnimator? = null
    private var level = 0f
    private var gone = false
    private val root: View get() = window.decorView
    // The last rect asked for, for a root not laid out yet.
    private var pending: RectF? = null
    // The rect the last frame covered, and when: the card's move since.
    private var last: RectF? = null
    private var lastAt = 0L

    init {
        // After the content, which lays the window out from its theme.
        dialog.setContentView(View(context))
        window.setBackgroundDrawable(clear)
        // Not left to the root's background, which Samsung's blur takes.
        window.setFormat(PixelFormat.TRANSLUCENT)
        window.setWindowAnimations(0)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        )
        window.attributes = window.attributes.apply {
            // A panel takes the activity window's token, as a popup does.
            type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
            gravity = Gravity.TOP or Gravity.START
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
            // The whole screen, the bars and cutout included.
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        root.pivotX = 0f
        root.pivotY = 0f
        // Nothing until the first cover lands on a laid-out root.
        root.scaleX = 0f
        root.scaleY = 0f
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> pending?.let { cover(it) } }
    }

    // Before the card's window is shown, so it lies over this one.
    fun show() {
        dialog.show()
    }

    // Blurs this rect of the screen, the card as it is drawn now: the root,
    // which fills the window, scaled and moved onto it. Properties only.
    //
    // This window's frame can reach the screen a frame after the card's
    // (Pixel 8): the blur sat where the card had just been, outside it, for
    // a frame. So while the card moves, an edge moving in keeps the blur a
    // frame's move inside it, the last move taken as the next.
    fun cover(rect: RectF) {
        if (gone) return
        pending = RectF(rect)
        val view = root
        if (view.width == 0 || view.height == 0) return
        val now = SystemClock.uptimeMillis()
        val previous = last.takeIf { now - lastAt <= MOVING_GAP_MS }
        last = RectF(rect)
        lastAt = now
        val blurred = RectF(rect)
        if (previous != null) {
            blurred.left = max(rect.left, 2 * rect.left - previous.left)
            blurred.top = max(rect.top, 2 * rect.top - previous.top)
            blurred.right = min(rect.right, 2 * rect.right - previous.right)
            blurred.bottom = min(rect.bottom, 2 * rect.bottom - previous.bottom)
        }
        val at = IntArray(2).also(view::getLocationOnScreen)
        // The window's own place on screen, the root's move taken out.
        val left = at[0] - view.translationX
        val top = at[1] - view.translationY
        view.scaleX = blurred.width().coerceAtLeast(0f) / view.width
        view.scaleY = blurred.height().coerceAtLeast(0f) / view.height
        view.translationX = blurred.left - left
        view.translationY = blurred.top - top
    }

    fun fadeIn(delayMs: Long, durationMs: Long) = rampTo(1f, delayMs, durationMs) {}

    // Gone at 0, the window with it.
    fun fadeOut(durationMs: Long) = rampTo(0f, 0L, durationMs, ::dismiss)

    fun dismiss() {
        if (gone) return
        gone = true
        ramp?.cancel()
        if (dialog.isShowing) dialog.dismiss()
    }

    private fun rampTo(to: Float, delayMs: Long, durationMs: Long, onEnd: () -> Unit) {
        if (gone) return
        ramp?.cancel()
        if (durationMs <= 0L) {
            setLevel(to)
            onEnd()
            return
        }
        ramp = ValueAnimator.ofFloat(level, to).apply {
            startDelay = delayMs
            duration = durationMs
            interpolator = Motion.OUT
            addUpdateListener { setLevel(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) onEnd()
                }
            })
            start()
        }
    }

    // Only the radius: no relayout, and it lands with the window's next frame.
    private fun setLevel(value: Float) {
        level = value
        // Always so: it is only made from S on.
        if (gone || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val radius = (radiusPx * value).roundToInt()
        if (samsung) applySamsung(radius) else window.setBackgroundBlurRadius(radius)
    }

    private fun applySamsung(radius: Int) {
        val stepped = SamsungBlur.stepped(radius)
        if (stepped == samsungRadius) return
        samsungRadius = stepped
        if (stepped == 0) {
            SamsungBlur.clear(root)
            root.background = clear
        } else {
            SamsungBlur.apply(root, stepped, Color.TRANSPARENT, samsungCorners)
        }
    }

    private companion object {
        // Covers further apart than this are a card at rest, not a move.
        const val MOVING_GAP_MS = 50L
        const val CORNERS = 4
    }
}
