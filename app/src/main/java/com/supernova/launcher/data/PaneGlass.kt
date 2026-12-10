package com.supernova.launcher.data

import android.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.toColorInt
import java.util.Locale

// A glass pane as the Glass settings make it: how frosted, from clear (0) to
// frosted (FROST_MAX), and the colour over it, its opacity in its alpha
// (0 = no tint). With appColors the tint is each icon's own colour at that
// opacity. The icons, the search bars and the open folder's window wear one
// (PanePainter).
data class PaneGlass(val frost: Int, val tint: Int, val appColors: Boolean = false) {

    val frostFraction: Float get() = frost.coerceIn(0, FROST_MAX) / FROST_MAX.toFloat()

    // The tint over a pane whose own colour (an icon's backing) is appColor.
    fun tintOver(appColor: Int): Int =
        if (appColors) ColorUtils.setAlphaComponent(appColor, Color.alpha(tint)) else tint

    // What a Glass setting stores: its style (OFF; CLEAR, with Frost and Tint
    // beside it; or FROSTED or SMOKED from before those two), Frost, and Tint
    // as the colour setting stores it ("" = the setting's default: none, or
    // the icons' App colors).
    data class Stored(val style: IconGlass, val frost: Int, val tint: String)

    companion object {
        const val FROST_MAX = 100
        // The slider moves in fives, as the other percent sliders do.
        const val FROST_STEP = 5
        // A tint's opacity moves in fives too, and a colour starts at half
        // when it's picked: a solid one would hide everything behind the pane.
        // On icons it starts at App colors' 30%.
        const val TINT_STEP = 5
        const val TINT_PICK_OPACITY = 50
        const val APP_TINT_OPACITY = 30

        // The Frosted and Smoked styles from before Frost and Tint, as those two.
        private const val LEGACY_FROSTED = 70
        private const val LEGACY_SMOKED = 15
        private const val SMOKE_TINT = 0x800C0E16.toInt()
        private const val FULL = 100
        private const val MAX_ALPHA = 255
        // App colors' opacity, in the alpha of a colour that stands for it.
        val APP_TINT = Color.argb(APP_TINT_OPACITY * MAX_ALPHA / FULL, 0, 0, 0)

        // The pane a setting's values make, or null while its glass is off.
        // appColors: the setting's default tint is each icon's own colour.
        fun of(stored: Stored, appColors: Boolean = false): PaneGlass? = when (stored.style) {
            IconGlass.OFF -> null
            IconGlass.FROSTED -> withTint(LEGACY_FROSTED, "", appColors)
            IconGlass.SMOKED -> PaneGlass(LEGACY_SMOKED, SMOKE_TINT)
            IconGlass.CLEAR -> withTint(stored.frost, stored.tint, appColors)
        }

        // The values once one of them changes. On is stored as CLEAR with
        // Frost and Tint written out beside it, so an old style becomes its
        // values the first time any of the three is touched.
        fun edit(
            stored: Stored,
            appColors: Boolean = false,
            on: Boolean? = null,
            frost: Int? = null,
            tint: String? = null
        ): Stored {
            val now = of(stored, appColors) ?: withTint(stored.frost, stored.tint, appColors)
            val glassOn = on ?: (stored.style != IconGlass.OFF)
            return Stored(
                if (glassOn) IconGlass.CLEAR else IconGlass.OFF,
                frost ?: now.frost,
                tint ?: tintText(now, appColors)
            )
        }

        // Tint as the colour setting stores it, an old Smoked style's included.
        fun tintText(stored: Stored, appColors: Boolean = false): String =
            of(stored, appColors)?.let { tintText(it, appColors) } ?: stored.tint

        fun tintOf(stored: String): Int =
            stored.takeIf { it.isNotEmpty() }?.let { runCatching { it.toColorInt() }.getOrNull() } ?: 0

        // "" on its own picks the default tint: App colors where appColors,
        // none elsewhere.
        private fun withTint(frost: Int, tint: String, appColors: Boolean): PaneGlass =
            if (tint.isEmpty() && appColors) PaneGlass(frost, APP_TINT, appColors = true)
            else PaneGlass(frost, tintOf(tint))

        // A pane's tint as stored. Without a default of App colors, no tint
        // is the default; with one, a picked no tint is kept as a colour.
        private fun tintText(pane: PaneGlass, appColors: Boolean): String = when {
            pane.appColors -> ""
            pane.tint == 0 && !appColors -> ""
            else -> String.format(Locale.ROOT, "#%08X", pane.tint)
        }
    }
}
