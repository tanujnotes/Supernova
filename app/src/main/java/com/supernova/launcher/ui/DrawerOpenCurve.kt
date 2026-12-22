package com.supernova.launcher.ui

import kotlin.math.pow

// The drawer's open choreography as functions of open progress: 0 is the
// sheet parked off screen, 1 is open. Fractions are of the sheet's full
// travel, so a finger pull and the animated slide read the same curve.
//
// Tuned frame by frame (2026-09-19, a swipe-up flick and a 1.2 s drag
// on the Galaxy): the desktop drifts up at about a
// quarter of the finger's pace, fading fastest at the start. The apps
// start appearing as soon as the desktop disappears. The fling settles
// in about 240 ms, decelerating.
object DrawerOpenCurve {
    // Progress at which the desktop has fully faded.
    const val HOME_FADE_END = 0.2f
    // Desktop drift per unit of sheet travel while it can still be seen.
    const val HOME_DRIFT = 0.25f
    // Progress by which the drift has returned to rest, unseen.
    private const val HOME_DRIFT_REST = 0.5f
    const val CONTENT_FADE_START = HOME_FADE_END
    private const val KEYBOARD_START = 0.25f
    private const val SEARCH_BLEND_START = 0.35f
    const val CONTENT_FADE_END = 0.7f
    const val SCRIM_MAX = 0.5f

    // The animated opens and closes, before the Animation speed pref: the
    // slide, and Zoom and Fade, which play in place. All of them ease out
    // (Motion.OUT), the closes too: a close that starts slowly reads as lag.
    const val SLIDE_MS = 240L
    const val SLIDE_CLOSE_MS = 180L
    const val IN_PLACE_MS = 200L
    // Zoom comes in from twice its size, as if from in front of the
    // screen, and leaves the same way, on every open and close.
    const val ZOOM_FROM = 2f

    // Check the laid-out rows too: on a phone in landscape the dock and
    // bar can sit beside one another even with a dock placement selected.
    fun isDockBar(placement: SearchBarPlacement, top: Int, bottom: Int, dockTop: Int, dockBottom: Int): Boolean =
        when (placement) {
            SearchBarPlacement.DOCK_ABOVE -> bottom <= dockTop
            SearchBarPlacement.DOCK_BELOW -> top >= dockBottom
            else -> false
        }

    // The sheet starts on screen behind a dock bar, so bring in its fill
    // gradually until the app list and the drawer field are visible.
    fun sheetAlpha(progress: Float): Float = (progress / CONTENT_FADE_END).coerceIn(0f, 1f)

    fun homeAlpha(progress: Float): Float {
        val t = (progress / HOME_FADE_END).coerceIn(0f, 1f)
        // The desktop fades fastest at the start of the pull.
        return 1f - t.pow(0.7f)
    }

    // How far above its rest position the desktop sits, as a fraction of the
    // sheet's height. It rises with the finger while it can be seen, then
    // eases back to rest while invisible, so an open drawer leaves the pager
    // exactly where drops and taps expect it.
    fun homeShift(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        val peak = HOME_DRIFT * HOME_FADE_END
        return when {
            p <= HOME_FADE_END -> HOME_DRIFT * p
            p < HOME_DRIFT_REST -> peak * (HOME_DRIFT_REST - p) / (HOME_DRIFT_REST - HOME_FADE_END)
            else -> 0f
        }
    }

    fun contentAlpha(progress: Float): Float = fadeIn(progress, CONTENT_FADE_START)

    fun searchBarBlend(progress: Float): Float = fadeIn(progress, SEARCH_BLEND_START)

    private fun fadeIn(progress: Float, start: Float): Float =
        ((progress - start) / (CONTENT_FADE_END - start)).coerceIn(0f, 1f)

    // Use the same curve in both directions so reversing a swipe stays smooth.
    fun keyboardProgress(progress: Float): Float =
        ((progress - KEYBOARD_START) / (1f - KEYBOARD_START)).coerceIn(0f, 1f)

    // Dim the wallpaper only during the transition. Once the apps are in,
    // the drawer surface alone sets the opacity, just as in Settings.
    // A search window keeps its own dimming while the drawer closes.
    fun scrimAlpha(progress: Float, searchHold: Float = 0f): Float {
        val p = progress.coerceIn(0f, 1f)
        return SCRIM_MAX * maxOf(p * (1f - contentAlpha(p)), searchHold.coerceIn(0f, 1f))
    }
}
