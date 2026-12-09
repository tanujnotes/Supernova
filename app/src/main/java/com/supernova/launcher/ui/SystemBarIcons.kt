package com.supernova.launcher.ui

import android.content.Context
import android.content.res.Configuration
import com.supernova.launcher.data.LauncherPrefs

// Which icon tint the home screen's system bars get. True means the
// light-bar appearance, i.e. dark icons (isAppearanceLight*Bars).
object SystemBarIcons {
    // AUTO follows the theme (light theme = light bar = dark icons). WALLPAPER
    // asks what is under the bar each time (a wallpaper change re-applies):
    // the open drawer's surface while it covers the bar, as the reference
    // launcher's icons turn dark over a light drawer and back over the
    // wallpaper (#502), else the wallpaper. An opaque bar is drawn black
    // whatever is under it. A wallpaper with no colours (some live ones) has
    // no dark text hint, so it gets light icons, as a wallpaper with no hints
    // does; it used to fall back to the theme, and a light theme put dark
    // icons over a dark wallpaper.
    fun lightBar(
        choice: StatusBarIcons,
        night: Boolean,
        transparent: Boolean,
        surfaceDarkIcons: Boolean? = null,
        wallpaperDarkIcons: () -> Boolean?
    ): Boolean = when (choice) {
        StatusBarIcons.AUTO -> !night
        StatusBarIcons.WALLPAPER -> transparent && (surfaceDarkIcons ?: wallpaperDarkIcons() ?: false)
        StatusBarIcons.LIGHT -> true
        StatusBarIcons.DARK -> false
    }

    // A surface over the bar decides when it hides what is behind it: at
    // least half opaque, by its own lightness. Null for none, or one the
    // wallpaper shows through.
    fun surfaceDarkIcons(surface: Int?): Boolean? {
        if (surface == null || surface ushr ALPHA_SHIFT < HALF_OPAQUE) return null
        return WallpaperStatusIcons.darkIconsForColor(surface or OPAQUE)
    }

    // The nav bar's own choice, or the status bar's choice applied to the
    // nav bar (its own transparency decides an opaque, black bar).
    fun navChoice(prefs: LauncherPrefs): StatusBarIcons = when (prefs.navBarButtons) {
        NavBarButtons.STATUS_BAR -> prefs.darkStatusIcons
        NavBarButtons.AUTO -> StatusBarIcons.AUTO
        NavBarButtons.WALLPAPER -> StatusBarIcons.WALLPAPER
        NavBarButtons.LIGHT -> StatusBarIcons.LIGHT
        NavBarButtons.DARK -> StatusBarIcons.DARK
    }

    // surface: the open drawer's colour while it covers the bars.
    fun lightStatusBar(context: Context, prefs: LauncherPrefs, surface: Int? = null): Boolean =
        lightBar(prefs.darkStatusIcons, isNight(context), prefs.transparentStatus, surfaceDarkIcons(surface)) {
            WallpaperStatusIcons.darkIcons(context)
        }

    fun lightNavBar(context: Context, prefs: LauncherPrefs, surface: Int? = null): Boolean =
        lightBar(navChoice(prefs), isNight(context), prefs.transparentNav, surfaceDarkIcons(surface)) {
            WallpaperStatusIcons.darkIcons(context)
        }

    private fun isNight(context: Context): Boolean =
        context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private const val ALPHA_SHIFT = 24
    private const val HALF_OPAQUE = 0x80
    private const val OPAQUE = -0x1000000
}
