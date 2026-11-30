package com.supernova.launcher.ui.theme

import android.content.Context
import android.content.res.Configuration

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

    // A search bar in the icons' colours: their plate, with the glyph's
    // colour for the text and icons.
    fun bar(night: Boolean): SurfaceStyle = bar(plate(night).spec, glyph(night).spec)

    private fun bar(plate: ColorSpec, ink: ColorSpec) = SurfaceStyle(surface = plate, text = ink, accent = ink)

    // The bars the setup's Tinted finish stores, dark or light as the
    // launcher was then, and the ones it stored up to v0.3.0.
    val TINTED_BARS: List<SurfaceStyle> by lazy {
        listOf(
            bar(night = false),
            bar(night = true),
            bar(ColorSpec(PaletteRole.NEUTRAL, tone = 90), ColorSpec(PaletteRole.PRIMARY, tone = 40)),
            bar(ColorSpec(PaletteRole.NEUTRAL, tone = 20), ColorSpec(PaletteRole.PRIMARY, tone = 80))
        )
    }

    // A search bar's style: its own, or with Themed icons on, the icons'
    // colours as they are now for one with no colours of its own. Those the
    // setup's Tinted finish stored aren't its own: left as they were, they
    // stayed dark or light when the icons turned. Its opacity stays either
    // way.
    fun barStyle(own: SurfaceStyle, themedIcons: Boolean, night: Boolean): SurfaceStyle {
        val colors = SurfaceStyle(surface = own.surface, text = own.text, accent = own.accent)
        val plain = colors.isEmpty() || colors in TINTED_BARS
        if (!themedIcons || !plain) return own
        val themed = bar(night)
        return own.copy(surface = themed.surface, text = themed.text, accent = themed.accent)
    }

    // The context in the launcher's dark or light rather than its own, for
    // reading system colours outside an activity: from Android 17 some
    // palette colours differ between the two (#423).
    fun inMode(context: Context, night: Boolean): Context {
        val config = Configuration(context.resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            if (night) {
                Configuration.UI_MODE_NIGHT_YES
            } else {
                Configuration.UI_MODE_NIGHT_NO
            }
        return context.createConfigurationContext(config)
    }

    private val DAY_PLATE = PaletteTone(PaletteRole.PRIMARY, tone = 90)
    private val NIGHT_PLATE = PaletteTone(PaletteRole.SECONDARY, tone = 20)
    private val DAY_GLYPH = PaletteTone(PaletteRole.PRIMARY, tone = 30)
    private val NIGHT_GLYPH = PaletteTone(PaletteRole.PRIMARY, tone = 80)
}
