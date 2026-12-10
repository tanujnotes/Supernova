package com.supernova.launcher.data

import androidx.core.graphics.toColorInt
import java.util.Locale

// A glass pane as the Glass settings make it: how frosted, from clear (0) to
// frosted (FROST_MAX), and the colour over it, its opacity in its alpha
// (0 = no tint). The icons, the search bars and the open folder's window
// wear one (PanePainter).
data class PaneGlass(val frost: Int, val tint: Int) {

    val frostFraction: Float get() = frost.coerceIn(0, FROST_MAX) / FROST_MAX.toFloat()

    // What a Glass setting stores: its style (OFF; CLEAR, with Frost and Tint
    // beside it; or FROSTED or SMOKED from before those two), Frost, and Tint
    // as the colour setting stores it ("" = none).
    data class Stored(val style: IconGlass, val frost: Int, val tint: String)

    companion object {
        const val FROST_MAX = 100
        // The slider moves in fives, as the other percent sliders do.
        const val FROST_STEP = 5
        // A tint's opacity moves in fives too, and a colour starts at half
        // when it's picked: a solid one would hide everything behind the pane.
        const val TINT_STEP = 5
        const val TINT_PICK_OPACITY = 50

        // The Frosted and Smoked styles from before Frost and Tint, as those two.
        private const val LEGACY_FROSTED = 70
        private const val LEGACY_SMOKED = 15
        private const val SMOKE_TINT = 0x800C0E16.toInt()

        // The pane a setting's values make, or null while its glass is off.
        fun of(stored: Stored): PaneGlass? = when (stored.style) {
            IconGlass.OFF -> null
            IconGlass.FROSTED -> PaneGlass(LEGACY_FROSTED, 0)
            IconGlass.SMOKED -> PaneGlass(LEGACY_SMOKED, SMOKE_TINT)
            IconGlass.CLEAR -> PaneGlass(stored.frost, tintOf(stored.tint))
        }

        // The values once one of them changes. On is stored as CLEAR with
        // Frost and Tint written out beside it, so an old style becomes its
        // values the first time any of the three is touched.
        fun edit(
            stored: Stored,
            on: Boolean? = null,
            frost: Int? = null,
            tint: String? = null
        ): Stored {
            val now = of(stored) ?: PaneGlass(stored.frost, tintOf(stored.tint))
            val glassOn = on ?: (stored.style != IconGlass.OFF)
            return Stored(
                if (glassOn) IconGlass.CLEAR else IconGlass.OFF,
                frost ?: now.frost,
                tint ?: tintText(now)
            )
        }

        // Tint as the colour setting stores it, an old Smoked style's included.
        fun tintText(stored: Stored): String = of(stored)?.let(::tintText) ?: stored.tint

        fun tintOf(stored: String): Int =
            stored.takeIf { it.isNotEmpty() }?.let { runCatching { it.toColorInt() }.getOrNull() } ?: 0

        // A pane's tint as stored: "" for none.
        private fun tintText(pane: PaneGlass): String =
            if (pane.tint == 0) "" else String.format(Locale.ROOT, "#%08X", pane.tint)
    }
}
