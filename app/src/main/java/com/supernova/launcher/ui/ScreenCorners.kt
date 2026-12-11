package com.supernova.launcher.ui

import android.os.Build
import android.view.RoundedCorner
import android.view.WindowInsets
import androidx.annotation.RequiresApi
import kotlin.math.sqrt

// The screen's rounded corners along its bottom edge, in px: the ones a dock
// drawn behind the navigation bar runs into. 0 for a corner the system
// doesn't report: before Android 12, on a phone whose maker left its corner
// radius out of the display config, and for a window that doesn't reach that
// corner of the screen (split screen, a pop-up window).
data class ScreenCorners(val bottomLeft: Int, val bottomRight: Int) {
    val known: Boolean get() = bottomLeft > 0 || bottomRight > 0

    companion object {
        val NONE = ScreenCorners(0, 0)

        fun of(insets: WindowInsets?): ScreenCorners {
            if (insets == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return NONE
            return ScreenCorners(
                radius(insets, RoundedCorner.POSITION_BOTTOM_LEFT),
                radius(insets, RoundedCorner.POSITION_BOTTOM_RIGHT)
            )
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private fun radius(insets: WindowInsets, position: Int): Int =
            insets.getRoundedCorner(position)?.radius ?: 0

        // How much further down an icon has to sit to keep `gap` clear of a
        // top corner rounded at `corner`. The part of the icon nearest the
        // corner is taken as a disc of `iconRadius` (its own rounded corner,
        // or all of a round icon), its centre `centreX` in from the dock's
        // side and its top `iconTop` down from the dock's top. A disc stays inside the
        // rounded corner while its centre is within corner - (iconRadius +
        // gap) of the arc's centre; past `corner` from the side the edge is
        // straight and nothing needs to move. 0 when it already fits.
        fun extraTop(corner: Float, centreX: Float, iconRadius: Float, iconTop: Float, gap: Float): Float {
            val reach = iconRadius + gap
            if (corner <= reach || centreX >= corner) return 0f
            val room = corner - reach
            val across = corner - centreX
            // Too near the side to fit under the arc at all: below the corner.
            val centreY = if (across >= room) corner else corner - sqrt(room * room - across * across)
            return (centreY - (iconTop + iconRadius)).coerceAtLeast(0f)
        }
    }
}
