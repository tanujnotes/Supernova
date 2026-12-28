package com.supernova.launcher.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.core.graphics.ColorUtils

// "Automatic" status bar icons: dark icons when the system says dark
// text reads on the home wallpaper (WallpaperColors.HINT_SUPPORTS_DARK_TEXT,
// the hint the system's own launchers theme by), else light icons. Before
// Android 12 the hints are hidden API, read by reflection; if that is
// refused, the wallpaper's main colour decides.
// Null when the wallpaper gives no colours (some live wallpapers); the caller
// then reads it as it reads one with no hints (SystemBarIcons).
object WallpaperStatusIcons {
    // Android's WallpaperColors.HINT_SUPPORTS_DARK_TEXT, public from API 31.
    private const val HINT_SUPPORTS_DARK_TEXT = 1

    // The colours the system last announced for the home wallpaper
    // (LauncherActivity's colours listener). A read can come back empty
    // where the announcement carried them (#502), so it stands in for one.
    @Volatile
    var announced: WallpaperColors? = null

    fun darkIcons(context: Context): Boolean? {
        val colors = runCatching {
            WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        }.getOrNull() ?: announced ?: return null
        return darkIcons(colors)
    }

    private fun darkIcons(colors: WallpaperColors): Boolean {
        val hints = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) colors.colorHints else hiddenHints(colors)
        return darkIconsForWallpaper(hints, ColorUtils.calculateLuminance(colors.primaryColor.toArgb()))
    }

    private fun hiddenHints(colors: WallpaperColors): Int? = runCatching {
        WallpaperColors::class.java.getMethod("getColorHints").invoke(colors) as Int
    }.getOrNull()

    // A dark-text hint can disagree with a dark primary colour (#741).
    // Below 0.18 relative luminance white has more contrast than black.
    fun darkIconsForWallpaper(hints: Int?, luminance: Double): Boolean =
        if (hints == null) luminance > DARK_TEXT_LUMINANCE
        else hints and HINT_SUPPORTS_DARK_TEXT != 0 && luminance >= MIN_DARK_TEXT_LUMINANCE

    // A light main colour wants dark icons.
    fun darkIconsForColor(argb: Int): Boolean = ColorUtils.calculateLuminance(argb) > DARK_TEXT_LUMINANCE

    private const val DARK_TEXT_LUMINANCE = 0.5
    private const val MIN_DARK_TEXT_LUMINANCE = 0.18
}
