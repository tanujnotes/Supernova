package com.supernova.launcher.ui

import android.content.Context
import android.os.Build
import android.view.Window
import android.view.WindowManager
import com.supernova.launcher.data.Pref
import kotlin.math.roundToInt

// Background blur (drawerBgBlur): the wallpaper behind the open drawer, and
// behind the search window over the desktop, blurred as they come in. A
// launcher can't read the wallpaper, so nothing here touches its pixels:
// the launcher's window asks the compositor to blur what lies behind it
// (FLAG_BLUR_BEHIND, Android 12+), at a radius that follows the same
// progress as the wallpaper scrim.
//
// Android draws that blur on the task's dim layer and skips a dim layer with
// no colour, so the blur comes with a 1% dim. Without it the radius only
// showed once the drawer had fully opened, never under a pull (Pixel 8,
// Android 17). Window.setBackgroundBlurRadius would be the cheaper call, but
// it blurs only for a translucent window, which the launcher is not.
class DrawerBlur(private val window: Window) {

    // The radius at full progress, in px; 0 = off.
    private var maxRadius = 0
    private var progress = 0f
    // What the window was last given, so an unchanged frame costs nothing:
    // each change is a window relayout.
    private var applied = 0

    // percent: the pref, 0-100. opaque: the drawer's surface hides the
    // wallpaper anyway, so the compositor isn't asked for a blur no one sees.
    fun setStrength(percent: Int, opaque: Boolean) {
        val density = window.context.resources.displayMetrics.density
        val share = percent.coerceIn(0, Pref.DRAWER_BLUR_MAX) / Pref.DRAWER_BLUR_MAX.toFloat()
        maxRadius = if (opaque) 0 else (MAX_RADIUS_DP * density * share).roundToInt()
        apply()
    }

    // 0 = closed, 1 = fully open.
    fun setProgress(p: Float) {
        progress = p
        apply()
    }

    private fun apply() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val radius = if (maxRadius > 0 && window.windowManager.isCrossWindowBlurEnabled) {
            (progress.coerceIn(0f, 1f) * maxRadius).roundToInt()
        } else {
            0
        }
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

    companion object {
        const val MAX_RADIUS_DP = 48f
        private const val DIM_AMOUNT = 0.01f
        private const val BLUR_FLAGS =
            WindowManager.LayoutParams.FLAG_BLUR_BEHIND or WindowManager.LayoutParams.FLAG_DIM_BEHIND

        // False on Android 11 and older, and wherever the phone turns
        // window blur off: a device that doesn't offer it (the Galaxy A32),
        // battery saver, or the developer option.
        fun isSupported(context: Context): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    }
}
