package com.supernova.launcher.ui.theme

// One colour of the palette: always set, where a ColorSpec may be empty.
class PaletteTone(val role: PaletteRole, val tone: Int) {
    val spec: ColorSpec get() = ColorSpec(role, tone)

    fun of(palette: TonalPalette): Int = palette.tone(role, tone)
}

// The themed icons' plate and glyph, and the search bars tinted to match
// them. These are Android's own themed icon colours since 14, which Lawnicons
// uses too, so icons made for the apps it misses match its own (#423).
object ThemedColors {

    fun plate(night: Boolean): PaletteTone = if (night) NIGHT_PLATE else DAY_PLATE

    fun glyph(night: Boolean): PaletteTone = if (night) NIGHT_GLYPH else DAY_GLYPH

    private val DAY_PLATE = PaletteTone(PaletteRole.PRIMARY, tone = 90)
    private val NIGHT_PLATE = PaletteTone(PaletteRole.SECONDARY, tone = 20)
    private val DAY_GLYPH = PaletteTone(PaletteRole.PRIMARY, tone = 30)
    private val NIGHT_GLYPH = PaletteTone(PaletteRole.PRIMARY, tone = 80)
}
