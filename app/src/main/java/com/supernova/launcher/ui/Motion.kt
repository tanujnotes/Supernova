package com.supernova.launcher.ui

import android.view.animation.PathInterpolator

// The launcher's easing. Durations go through Animations.duration.
object Motion {
    private const val OUT_X1 = 0.23f
    private const val OUT_X2 = 0.32f
    private const val MOVE_X1 = 0.4f
    private const val MOVE_X2 = 0.2f

    // For whatever comes or goes: it answers at once and eases into place.
    // Stronger than the platform's decelerate curve, whose start is slow
    // enough to read as lag. res/interpolator/ease_out is the same curve.
    val OUT = PathInterpolator(OUT_X1, 1f, OUT_X2, 1f)

    // For what is on screen already and only moves.
    val MOVE = PathInterpolator(MOVE_X1, 0f, MOVE_X2, 1f)
}
