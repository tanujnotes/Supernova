package com.supernova.launcher.ui

import android.os.Build
import android.view.RoundedCorner
import android.view.WindowInsets
import androidx.annotation.RequiresApi
import kotlin.math.sqrt

// The screen's rounded corners in px. 0 for a corner the system
// doesn't report: before Android 12, on a phone whose maker left its corner
// radius out of the display config, and for a window that doesn't reach that
// corner of the screen (split screen, a pop-up window).
data class ScreenCorners(val bottomLeft: Int, val bottomRight: Int, val topLeft: Int, val topRight: Int) {
    // Dock background, blur and clipping use [TL, TR, BR, BL]. Only the
    // bottom corners meet the screen when the dock extends behind navigation.
    fun dockRadii(radiusPx: Float, edgeToEdge: Boolean, behindNav: Boolean): FloatArray {
        if (behindNav) return floatArrayOf(radiusPx, radiusPx, bottomRight.toFloat(), bottomLeft.toFloat())
        val bottom = if (edgeToEdge) 0f else radiusPx
        return floatArrayOf(radiusPx, radiusPx, bottom, bottom)
    }

    // GradientDrawable takes an x/y pair per corner, clockwise from top left.
    fun drawerRadii(fallbackPx: Float): FloatArray {
        val left = if (topLeft > 0) topLeft.toFloat() else fallbackPx
        val right = if (topRight > 0) topRight.toFloat() else fallbackPx
        return floatArrayOf(left, left, right, right, 0f, 0f, 0f, 0f)
    }

    companion object {
        val NONE = ScreenCorners(0, 0, 0, 0)

        fun of(insets: WindowInsets?): ScreenCorners {
            if (insets == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return NONE
            return ScreenCorners(
                radius(insets, RoundedCorner.POSITION_BOTTOM_LEFT),
                radius(insets, RoundedCorner.POSITION_BOTTOM_RIGHT),
                radius(insets, RoundedCorner.POSITION_TOP_LEFT),
                radius(insets, RoundedCorner.POSITION_TOP_RIGHT)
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
