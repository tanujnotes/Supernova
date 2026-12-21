package com.supernova.launcher.data.imports

// How folder icons look, as a backup's preferences state it (#534): the
// preview's layout, the plate's shape, its outline, and its colour, the
// folder window's or one of its own. Null where the backup says nothing,
// which keeps the setting Super Launcher has.
internal data class ForeignFolderLook(
    // A FolderPreviewStyle name.
    val style: String? = null,
    // An IconShape name; "" follows the icon shape.
    val shape: String? = null,
    val outline: Boolean? = null,
    val matchWindow: Boolean? = null,
    val plate: ForeignColor? = null,
    // The plate's colour for the dark theme.
    val nightPlate: ForeignColor? = null,
    // The first app drawn bigger than the rest.
    val prioritizeFirst: Boolean? = null
) {
    // The one colour Super Launcher keeps: the theme's the phone is in, else the
    // other.
    fun inMode(night: Boolean): ForeignFolderLook =
        copy(plate = if (night) nightPlate ?: plate else plate ?: nightPlate, nightPlate = null)
}

// A colour as a backup keeps it: a fixed one, or a tone of the phone's
// system palette, which is turned into a colour on this phone.
internal sealed interface ForeignColor {
    data class Fixed(val argb: Int) : ForeignColor

    // [palette]: 0 the accent, 1 the tinted neutral, 2 the third accent;
    // [tone]: 0 lightest to 11 darkest.
    data class Palette(val palette: Int, val tone: Int, val alpha: Int) : ForeignColor
}

// The look kept as one preference, "SHAPE:LAYOUT:clip:#colour:n:outline:first",
// where the colour field is a plain colour while the plate has a colour of
// its own and a reference while it takes the folder window's. The plate's
// own colour sits in the colour scheme preferences, the light theme's and the
// dark's, in a slot of its own.
internal object FolderLookPrefs {

    private const val LOOK = "folder_icon_config"
    private const val PLATE_SLOT = 11
    private const val SHAPE_FIELD = 0
    private const val LAYOUT_FIELD = 1
    private const val COLOR_FIELD = 3
    private const val OUTLINE_FIELD = 5
    private const val FIRST_FIELD = 6

    // The platform layouts stand the icons on the plate, rising out of it;
    // Super Launcher keeps them inside, laid out the same way.
    private val LAYOUTS = mapOf(
        "GRID" to "GRID",
        "GRID_PLATFORM" to "GRID",
        "GRID_9" to "GRID_3X3",
        "RADIAL" to "RADIAL",
        "RADIAL_5" to "RADIAL",
        "RADIAL_9" to "RADIAL_DENSE",
        "STACK" to "STACK",
        "FAN" to "FAN",
        "FAN_PLATFORM" to "FAN",
        "LINE" to "LINE"
    )

    // Its own shape names that Super Launcher has too, and those it draws
    // another way: the icons' own shape, or the nearest one.
    private val SHAPES = setOf(
        "CIRCLE", "SQUIRCLE", "ROUNDED_SQUARE", "SQUARE", "TEARDROP", "HEXAGON", "PEBBLE",
        "PENTAGON", "OCTAGON", "FLOWER", "PLATFORM"
    ).associateWith { it } + mapOf(
        "DEFAULT" to "",
        "ADAPTIVE" to "",
        "SAMSUNG_SQUIRCLE" to "SQUIRCLE",
        "SAMSUNG_SQUIRCLE_LEGACY" to "SQUIRCLE"
    )

    private val PLAIN_COLOR = Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")

    // A colour reference's mark, in its top byte; below it the alpha, and
    // the palette entry in the low bytes.
    private const val REFERENCE = 1L
    private const val MARK_SHIFT = 56
    private const val ALPHA_SHIFT = 24
    private const val BYTE = 0xFFL
    private const val ENTRY = 0xFFFFFFL
    private const val ARGB = 0xFFFFFFFFL
    private const val TONES = 12
    private const val PALETTES = 3

    fun read(prefs: Map<String, String>): ForeignFolderLook? {
        val fields = prefs[LOOK]?.split(':') ?: return null
        val matchWindow = fields.getOrNull(COLOR_FIELD)?.let { !PLAIN_COLOR.matches(it) }
        return ForeignFolderLook(
            style = fields.getOrNull(LAYOUT_FIELD)?.let(LAYOUTS::get),
            shape = fields.getOrNull(SHAPE_FIELD)?.let(SHAPES::get),
            outline = fields.getOrNull(OUTLINE_FIELD)?.toBooleanStrictOrNull(),
            matchWindow = matchWindow,
            plate = ColorSchemePrefs.color(prefs, PLATE_SLOT).takeIf { matchWindow == false },
            nightPlate = ColorSchemePrefs.color(prefs, PLATE_SLOT, night = true).takeIf { matchWindow == false },
            prioritizeFirst = fields.getOrNull(FIRST_FIELD)?.toBooleanStrictOrNull()
        )
    }

    fun color(value: Long): ForeignColor? {
        val mark = value ushr MARK_SHIFT
        return when {
            mark == 0L && value <= ARGB -> ForeignColor.Fixed(value.toInt())
            mark == REFERENCE -> {
                val entry = (value and ENTRY).toInt()
                val alpha = ((value ushr ALPHA_SHIFT) and BYTE).toInt()
                ForeignColor.Palette(entry / TONES, entry % TONES, alpha).takeIf { it.palette < PALETTES }
            }
            else -> null
        }
    }
}

// The look with a palette colour made the colour it is on this phone now;
// [paletteColor] is the phone's system palette, null where it has none, and
// then the plate keeps the colour it has.
internal fun ForeignFolderLook.resolved(paletteColor: (palette: Int, tone: Int) -> Int?): ForeignFolderLook =
    when (val color = plate) {
        is ForeignColor.Palette -> copy(
            plate = paletteColor(color.palette, color.tone)
                ?.let { ForeignColor.Fixed(ColorAlpha.with(it, color.alpha)) }
        )
        else -> this
    }

// The settings with the backup's folder look in place. A palette colour
// not yet resolved leaves the plate's colour as it is.
internal fun ForeignFolderLook.appliedTo(
    prefs: com.supernova.launcher.data.LauncherPrefs
): com.supernova.launcher.data.LauncherPrefs {
    val plateArgb = ((plate ?: nightPlate) as? ForeignColor.Fixed)?.argb
    return prefs.copy(
        folderPreviewStyle = style?.let(com.supernova.launcher.ui.FolderPreviewStyle::fromName)
            ?: prefs.folderPreviewStyle,
        folderIconShape = shape ?: prefs.folderIconShape,
        folderIconOutline = outline ?: prefs.folderIconOutline,
        folderMatchWindowColor = matchWindow ?: prefs.folderMatchWindowColor,
        folderPlateColor = plateArgb?.let { "#%08X".format(it) } ?: prefs.folderPlateColor,
        folderPrioritizeFirst = prioritizeFirst ?: prefs.folderPrioritizeFirst
    )
}

private object ColorAlpha {
    private const val RGB = 0xFFFFFF
    private const val SHIFT = 24

    fun with(color: Int, alpha: Int): Int = (color and RGB) or (alpha shl SHIFT)
}
