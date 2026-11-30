package com.supernova.launcher.ui.theme

import kotlin.test.Test
import kotlin.test.assertEquals

class ThemedBarStyleTest {

    @Test
    fun plainBarWearsTheIconsColors() {
        for (night in listOf(false, true)) {
            val bar = ThemedColors.barStyle(SurfaceStyle(), themedIcons = true, night)
            assertEquals(ThemedColors.plate(night).spec, bar.surface)
            assertEquals(ThemedColors.glyph(night).spec, bar.text)
            assertEquals(ThemedColors.glyph(night).spec, bar.accent)
        }
    }

    @Test
    fun withoutThemedIconsNothingChanges() {
        assertEquals(SurfaceStyle(), ThemedColors.barStyle(SurfaceStyle(), themedIcons = false, night = true))
    }

    @Test
    fun anyColorOfItsOwnKeepsTheWholeBar() {
        val color = ColorSpec(fixed = "#FF102030")
        val own = listOf(SurfaceStyle(surface = color), SurfaceStyle(text = color), SurfaceStyle(accent = color))
        for (style in own) assertEquals(style, ThemedColors.barStyle(style, themedIcons = true, night = false))
    }

    // Both modes', today's and v0.3.0's, with an opacity of their own too.
    @Test
    fun setupsTintTurnsWithTheIcons() {
        assertEquals(4, ThemedColors.TINTED_BARS.distinct().size)
        for (tint in ThemedColors.TINTED_BARS) {
            for (night in listOf(false, true)) {
                assertEquals(ThemedColors.bar(night), ThemedColors.barStyle(tint, themedIcons = true, night))
            }
            assertEquals(tint, ThemedColors.barStyle(tint, themedIcons = false, night = false))
            val faded = tint.copy(alpha = 0.5f)
            assertEquals(
                ThemedColors.bar(night = true).copy(alpha = 0.5f),
                ThemedColors.barStyle(faded, themedIcons = true, night = true)
            )
            val recoloured = tint.copy(text = ColorSpec(fixed = "#FFFFFFFF"))
            assertEquals(recoloured, ThemedColors.barStyle(recoloured, themedIcons = true, night = false))
        }
    }

    @Test
    fun opacityAndContrastOfItsOwnStay() {
        val bar = ThemedColors.barStyle(SurfaceStyle(alpha = 0.5f, minContrast = 40), themedIcons = true, night = false)
        assertEquals(0.5f, bar.alpha)
        assertEquals(40, bar.minContrast)
        assertEquals(ThemedColors.plate(night = false).spec, bar.surface)
    }
}
