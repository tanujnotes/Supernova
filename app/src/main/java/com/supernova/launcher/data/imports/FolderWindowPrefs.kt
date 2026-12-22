package com.supernova.launcher.data.imports

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.FolderMode
import com.supernova.launcher.ui.FolderScroll
import com.supernova.launcher.ui.theme.ColorSpec
import com.supernova.launcher.ui.theme.PaletteRole
import com.supernova.launcher.ui.theme.StyleConfig
import com.supernova.launcher.ui.theme.SurfaceId
import com.supernova.launcher.ui.theme.SurfaceStyle
import com.supernova.launcher.ui.theme.ToneRamp

// The open folder's window as a backup's preferences state it (#597): its
// colour, for the light theme and the dark, and its kind, corners, name,
// scrolling and shadow. Null where the backup says nothing, which keeps the
// setting Super Launcher has.
internal data class ForeignFolderWindow(
    val color: ForeignColor? = null,
    val nightColor: ForeignColor? = null,
    val cornerDp: Int? = null,
    val immersive: Boolean? = null,
    val showName: Boolean? = null,
    val vertical: Boolean? = null,
    val shadow: Boolean? = null
) {
    // The one colour Super Launcher keeps: the theme's the phone is in, else the
    // other.
    fun inMode(night: Boolean): ForeignFolderWindow =
        copy(color = if (night) nightColor ?: color else color ?: nightColor, nightColor = null)
}

// The colour sits in the colour scheme preferences, in a slot of its own; the
// rest is one preference, "STYLE:alpha:#colour:radius:card:name:rows:cols:
// SCROLL:shadow:pin:night", whose alpha and colour an older version used
// before the schemes held them. Its columns are no help: they read 4 while
// the folder sizes its own grid.
internal object FolderWindowPrefs {

    private const val CONFIG = "folder_window_config"
    private const val WINDOW_SLOT = 4
    // The slot's background in the schemes a fresh install has: no pick.
    private const val DAY_DEFAULT = 72057598316118028L
    private const val NIGHT_DEFAULT = 72057598316118038L
    private const val STYLE_FIELD = 0
    private const val RADIUS_FIELD = 3
    private const val NAME_FIELD = 5
    private const val SCROLL_FIELD = 8
    private const val SHADOW_FIELD = 9

    fun read(prefs: Map<String, String>): ForeignFolderWindow? {
        val fields = prefs[CONFIG]?.let(StoredFields::split)
        val color = ColorSchemePrefs.color(prefs, WINDOW_SLOT, night = false, default = DAY_DEFAULT)
        val nightColor = ColorSchemePrefs.color(prefs, WINDOW_SLOT, night = true, default = NIGHT_DEFAULT)
        return if (fields == null && color == null && nightColor == null) {
            null
        } else {
            ForeignFolderWindow(
                color = color,
                nightColor = nightColor,
                cornerDp = StoredFields.int(fields?.getOrNull(RADIUS_FIELD)),
                immersive = fields?.getOrNull(STYLE_FIELD)?.let { it == FolderMode.IMMERSIVE.name },
                showName = StoredFields.bool(fields?.getOrNull(NAME_FIELD)),
                vertical = fields?.getOrNull(SCROLL_FIELD)?.let { it == FolderScroll.VERTICAL.name },
                shadow = StoredFields.bool(fields?.getOrNull(SHADOW_FIELD))
            )
        }
    }
}

// A palette colour of the window's own palette made the colour it is on this
// phone; those of the two palettes Super Launcher follows stay palette colours.
internal fun ForeignFolderWindow.resolved(paletteColor: (palette: Int, tone: Int) -> Int?): ForeignFolderWindow =
    when (val color = color) {
        is ForeignColor.Palette -> if (WindowPalette.role(color) != null) this else copy(
            color = paletteColor(color.palette, color.tone)
                ?.let { ForeignColor.Fixed((it and WindowPalette.RGB) or (color.alpha shl WindowPalette.ALPHA_SHIFT)) }
        )
        else -> this
    }

// The settings with the backup's folder window in place.
internal fun ForeignFolderWindow.appliedTo(prefs: LauncherPrefs): LauncherPrefs {
    val config = StyleConfig.decode(prefs.styleConfig)
    val style = config.styleFor(SurfaceId.FOLDER)
    val colored = WindowPalette.colored(style, color ?: nightColor)
    val shaped = cornerDp?.let { dp ->
        val radius = dp.coerceIn(0, WindowPalette.MAX_RADIUS_DP).toFloat()
        colored.copy(cornerRadii = List(WindowPalette.CORNERS) { radius })
    } ?: colored
    return prefs.copy(
        styleConfig = config.with(SurfaceId.FOLDER, shaped).encode(),
        folderMode = immersive?.let { if (it) FolderMode.IMMERSIVE else FolderMode.WINDOW } ?: prefs.folderMode,
        folderShowName = showName ?: prefs.folderShowName,
        folderScroll = vertical?.let { if (it) FolderScroll.VERTICAL else FolderScroll.HORIZONTAL }
            ?: prefs.folderScroll,
        folderShadow = shadow ?: prefs.folderShadow
    )
}

// The window's colour as the folder surface's style: a tone of the accent or
// the tinted neutral palette, which keeps following the wallpaper as it did,
// or a fixed colour; its alpha as the surface's opacity.
private object WindowPalette {
    const val RGB = 0xFFFFFF
    const val ALPHA_SHIFT = 24
    const val MAX_RADIUS_DP = 32
    const val CORNERS = 4
    private const val OPAQUE = 0xFF
    private const val PERCENT = 100

    // The backup's tones, lightest to darkest, as Material tones: the stops
    // from 99 down to 0.
    private val TONES = ToneRamp.TONES.reversed().drop(1)
    private val ROLES = mapOf(0 to PaletteRole.PRIMARY, 1 to PaletteRole.NEUTRAL_VARIANT)

    fun role(color: ForeignColor.Palette): PaletteRole? = ROLES[color.palette]

    fun colored(style: SurfaceStyle, color: ForeignColor?): SurfaceStyle = when (color) {
        is ForeignColor.Fixed -> style.copy(
            surface = ColorSpec(fixed = "#%08X".format(color.argb or (OPAQUE shl ALPHA_SHIFT))),
            alpha = opacity(color.argb ushr ALPHA_SHIFT)
        )
        is ForeignColor.Palette -> role(color)?.let { role ->
            style.copy(
                surface = ColorSpec(role = role, tone = TONES.getOrNull(color.tone)),
                alpha = opacity(color.alpha)
            )
        } ?: style
        null -> style
    }

    // Whole percent, as the opacity slider sets it; none for an opaque one.
    private fun opacity(alpha: Int): Float? =
        if (alpha >= OPAQUE) null else (alpha * PERCENT / OPAQUE) / PERCENT.toFloat()
}
