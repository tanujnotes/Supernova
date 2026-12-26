package com.supernova.launcher.ui

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import com.supernova.launcher.data.Pref
import kotlin.math.roundToInt

// Background blur (drawerBgBlur, feedBgBlur): the wallpaper blurred behind
// the open drawer, the search window over the desktop and the feed, once
// they are halfway in. A launcher can't read the wallpaper, so nothing here touches its
// pixels: the window asks the compositor to blur what lies behind it
// (FLAG_BLUR_BEHIND, Android 12+). Each page that wants it holds a Source
// with its own strength and progress, and the window takes the largest
// radius among them, since a window has only one.
//
// Android draws that blur on the task's dim layer and skips a dim layer with
// no colour, so the blur comes with a 1% dim. Without it the radius only
// showed once the drawer had fully opened, never under a pull (Pixel 8,
// Android 17). Window.setBackgroundBlurRadius would be the cheaper call, but
// it blurs only for a translucent window, which the launcher is not.
//
// One UI has no cross-window blur. There the same radius goes to a view of
// its own that fills the window, under all else in it (SamsungBlur): the
// wallpaper blurs behind it, and nothing of the window's moves.
class WindowBlur(private val window: Window) {

    private val sources = mutableListOf<Source>()
    // What the window was last given, so an unchanged frame costs nothing:
    // each change is a window relayout.
    private var applied = 0
    // What One UI's view was last given, and the view, made on first use.
    private var appliedSamsung = 0
    private var samsungView: View? = null

    fun source(): Source = Source().also(sources::add)

    // Whether the window blurs what lies behind it right now.
    val isBlurring: Boolean get() = applied > 0

    inner class Source internal constructor() {
        // The radius at full progress, in px; 0 = off.
        private var maxRadius = 0
        private var progress = 0f

        // Nothing until the page is halfway in, then the full radius by the
        // time it is open: a blur from the first pixel of a pull smeared the
        // desktop the finger was still looking at.
        internal val radius: Int get() {
            val ramp = ((progress - BLUR_START) / (1f - BLUR_START)).coerceIn(0f, 1f)
            return (ramp * maxRadius).roundToInt()
        }

        // percent: the pref, 0-100. opaque: the page's surface hides the
        // wallpaper anyway, so the compositor isn't asked for a blur no one
        // sees.
        fun setStrength(percent: Int, opaque: Boolean = false) {
            val density = window.context.resources.displayMetrics.density
            val share = percent.coerceIn(0, Pref.BG_BLUR_MAX) / Pref.BG_BLUR_MAX.toFloat()
            maxRadius = if (opaque) 0 else (MAX_RADIUS_DP * density * share).roundToInt()
            apply()
        }

        // 0 = closed, 1 = fully open.
        fun setProgress(p: Float) {
            progress = p
            apply()
        }
    }

    private fun apply() {
        val wanted = sources.maxOfOrNull { it.radius } ?: 0
        val crossWindow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            window.windowManager.isCrossWindowBlurEnabled
        // One UI is asked only once there is a radius to give or take back.
        val samsung = !crossWindow && (wanted > 0 || appliedSamsung > 0) && SamsungBlur.isSupported(window.context)
        applySamsung(if (samsung) SamsungBlur.stepped(wanted) else 0)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val radius = if (crossWindow) wanted else 0
        if (radius == applied) return
        applied = radius
        val attrs = window.attributes
        if (radius > 0) {
            attrs.flags = attrs.flags or BLUR_FLAGS
            attrs.dimAmount = DIM_AMOUNT
        } else {
            attrs.flags = attrs.flags and BLUR_FLAGS.inv()
        }
        attrs.blurBehindRadius = radius
        window.attributes = attrs
    }

    private fun applySamsung(radius: Int) {
        if (radius == appliedSamsung) return
        appliedSamsung = radius
        val view = samsungView ?: if (radius > 0) newSamsungView() else return
        if (radius == 0) {
            SamsungBlur.clear(view)
        } else {
            SamsungBlur.apply(view, radius, Color.TRANSPARENT, SQUARE)
        }
    }

    // First in the decor, so the window's own content draws over it; it
    // takes no touches and has nothing to say to accessibility.
    private fun newSamsungView(): View {
        val view = View(window.context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = false
            isFocusable = false
        }
        (window.decorView as ViewGroup).addView(
            view, 0, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        samsungView = view
        return view
    }

    companion object {
        const val MAX_RADIUS_DP = 48f
        private const val DIM_AMOUNT = 0.01f
        // How far in the drawer or feed is when the blur starts.
        private const val BLUR_START = 0.5f
        private const val BLUR_FLAGS =
            WindowManager.LayoutParams.FLAG_BLUR_BEHIND or WindowManager.LayoutParams.FLAG_DIM_BEHIND
        // The window's view fills the screen: no corners of its own.
        private val SQUARE = FloatArray(4)

        // Battery saver temporarily disables cross-window blur. Keep its
        // preferences editable without enabling the effect at runtime.
        fun canConfigure(context: Context): Boolean = isSupported(context) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true)

        // False on Android 11 and older, and wherever the phone turns
        // window blur off: a device that doesn't offer it (the Galaxy A32),
        // battery saver, or the developer option. True on a One UI model
        // that blurs behind views instead (SamsungBlur).
        fun isSupported(context: Context): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true ||
                SamsungBlur.isSupported(context)
    }
}
