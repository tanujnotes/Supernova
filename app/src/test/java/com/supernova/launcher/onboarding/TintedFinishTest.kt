package com.supernova.launcher.onboarding

import com.supernova.launcher.data.GlassPrefs
import com.supernova.launcher.data.IconGlass
import com.supernova.launcher.data.LauncherPreferences
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.Pref
import com.supernova.launcher.ui.SearchBarConfig
import com.supernova.launcher.ui.theme.ColorSpec
import com.supernova.launcher.ui.theme.PaletteRole
import com.supernova.launcher.ui.theme.StyleConfig
import com.supernova.launcher.ui.theme.SurfaceId
import com.supernova.launcher.ui.theme.SurfaceStyle
import com.supernova.launcher.ui.theme.ThemedColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TintedFinishTest {

    @Test
    fun themedColorsAreAndroids() {
        assertEquals(ColorSpec(PaletteRole.PRIMARY, 90), ThemedColors.plate(night = false).spec)
        assertEquals(ColorSpec(PaletteRole.PRIMARY, 30), ThemedColors.glyph(night = false).spec)
        assertEquals(ColorSpec(PaletteRole.SECONDARY, 20), ThemedColors.plate(night = true).spec)
        assertEquals(ColorSpec(PaletteRole.PRIMARY, 80), ThemedColors.glyph(night = true).spec)
    }

    @Test
    fun tintedBarsMatchTheIcons() {
        for (night in listOf(false, true)) {
            val bar = styles(OnboardingChoices.Finish.TINTED, LauncherPrefs(), night).styleFor(SurfaceId.SEARCH_BAR)
            assertEquals(ThemedColors.plate(night).spec, bar.surface)
            assertEquals(ThemedColors.glyph(night).spec, bar.text)
            assertEquals(ThemedColors.glyph(night).spec, bar.accent)
        }
    }

    @Test
    fun anotherFinishTakesOffNewAndOldTintsOnly() {
        val tints = listOf(false, true).map { night ->
            styles(OnboardingChoices.Finish.TINTED, LauncherPrefs(), night).styleFor(SurfaceId.SEARCH_BAR)
        } + listOf(tint(90, 40), tint(20, 80))
        for (style in tints) assertEquals(StyleConfig.EMPTY, afterOriginal(style))

        val own = SurfaceStyle(surface = ColorSpec(fixed = "#FF102030"))
        assertEquals(own, afterOriginal(own).styleFor(SurfaceId.SEARCH_BAR))
    }

    @Test
    fun glassTurnsTheGlassOnAsItWasSetAndOthersTurnItOff() {
        val set = LauncherPrefs(iconGlass = IconGlass.OFF, iconGlassFrost = 40)
        val glass = applied(OnboardingChoices.Finish.GLASS, set)
        assertEquals(IconGlass.CLEAR, glass.iconGlass)
        assertEquals(40, glass.iconGlassFrost)
        assertEquals(IconGlass.CLEAR, bars(glass).desktop.glassStored.style)
        assertEquals(IconGlass.CLEAR, bars(glass).drawer.glassStored.style)
        assertEquals(OnboardingChoices.Finish.GLASS, OnboardingChoices.Finish.of(glass))

        val original = applied(OnboardingChoices.Finish.ORIGINAL, glass)
        assertNull(GlassPrefs.icons(original))
        assertNull(bars(original).desktop.pane)
        assertNull(bars(original).drawer.pane)
        assertEquals(40, original.iconGlassFrost)
        assertEquals(OnboardingChoices.Finish.ORIGINAL, OnboardingChoices.Finish.of(original))
    }

    @Test
    fun anOldGlassStyleIsTheGlassFinish() {
        for (style in listOf(IconGlass.FROSTED, IconGlass.CLEAR, IconGlass.SMOKED)) {
            assertEquals(OnboardingChoices.Finish.GLASS, OnboardingChoices.Finish.of(LauncherPrefs(iconGlass = style)))
        }
    }

    private fun applied(finish: OnboardingChoices.Finish, prefs: LauncherPrefs): LauncherPrefs =
        LauncherPreferences.applied(prefs, finish.writes(prefs, night = false))

    private fun bars(prefs: LauncherPrefs) = SearchBarConfig.decode(prefs.searchBarConfig)

    // The tint the Tinted finish gave the bars up to v0.3.0.
    private fun tint(plate: Int, ink: Int): SurfaceStyle {
        val text = ColorSpec(PaletteRole.PRIMARY, ink)
        return SurfaceStyle(surface = ColorSpec(PaletteRole.NEUTRAL, plate), text = text, accent = text)
    }

    private fun afterOriginal(bar: SurfaceStyle): StyleConfig {
        val prefs = LauncherPrefs(styleConfig = StyleConfig.EMPTY.with(SurfaceId.SEARCH_BAR, bar).encode())
        return styles(OnboardingChoices.Finish.ORIGINAL, prefs, night = false)
    }

    private fun styles(finish: OnboardingChoices.Finish, prefs: LauncherPrefs, night: Boolean): StyleConfig =
        StyleConfig.decode(finish.writes(prefs, night).first { it.spec == Pref.styleConfig }.value as String)
}
