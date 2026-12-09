package com.supernova.launcher.ui

import android.content.Context
import android.os.Build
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
class WindowBlur(private val window: Window) {

    private val sources = mutableListOf<Source>()
    // What the window was last given, so an unchanged frame costs nothing:
    // each change is a window relayout.
    private var applied = 0

    fun source(): Source = Source().also(sources::add)

    // Hands the blur on to this activity's dialogs, called as one takes
    // focus. A dialog dims what is behind it, and Android draws one dim
    // layer for the task, the topmost dimming window's: a dialog opened over
    // the blurred drawer (a folder's menu, an app's Edit sheet) took it over
    // at its own radius of 0, and the blur cleared behind it. Dialogs come
    // from too many places to set each, so they are found among the
    // process's windows.
    fun lendToDialogs() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || applied == 0) return
        val token = window.attributes.token ?: return
        android.view.inspector.WindowInspector.getGlobalWindowViews()
            .filter { root -> (root.layoutParams as? WindowManager.LayoutParams)?.let { needsBlur(it, token) } == true }
            .forEach { root ->
                val params = root.layoutParams as WindowManager.LayoutParams
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                params.blurBehindRadius = applied
                window.windowManager.updateViewLayout(root, params)
            }
    }

    // One of this activity's dimming dialogs, not yet blurring at this radius.
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun needsBlur(params: WindowManager.LayoutParams, token: android.os.IBinder): Boolean {
        val dialog = params.token == token &&
            params.type == WindowManager.LayoutParams.TYPE_APPLICATION &&
            params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0
        val lent = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND != 0 &&
            params.blurBehindRadius == applied
        return dialog && !lent
    }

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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val radius = if (window.windowManager.isCrossWindowBlurEnabled) {
            sources.maxOfOrNull { it.radius } ?: 0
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
        // How far in the drawer or feed is when the blur starts.
        private const val BLUR_START = 0.5f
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
