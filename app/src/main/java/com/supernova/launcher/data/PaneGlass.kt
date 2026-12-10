package com.supernova.launcher.data

import androidx.core.graphics.toColorInt
import java.util.Locale

// A glass pane as the Glass settings make it: how frosted, from clear (0) to
// frosted (FROST_MAX), and the colour over it, its opacity in its alpha
// (0 = no tint). The open folder's window wears one (GlassPainter.drawPane).
data class PaneGlass(val frost: Int, val tint: Int) {

    val frostFraction: Float get() = frost.coerceIn(0, FROST_MAX) / FROST_MAX.toFloat()

    companion object {
        const val FROST_MAX = 100
        // The slider moves in fives, as the other percent sliders do.
        const val FROST_STEP = 5
        // A tint's opacity moves in fives too, and a colour starts at half
        // when it's picked: a solid one would hide everything behind the pane.
        const val TINT_STEP = 5
        const val TINT_PICK_OPACITY = 50

        // The window's Frosted and Smoked styles from before Frost and Tint,
        // as those two.
        private const val LEGACY_FROSTED = 70
        private const val LEGACY_SMOKED = 15
        private const val SMOKE_TINT = 0x800C0E16.toInt()

        // The open folder's window, or null while its glass is off.
        fun folder(prefs: LauncherPrefs): PaneGlass? = when (prefs.folderGlass) {
            IconGlass.OFF -> null
            IconGlass.FROSTED -> PaneGlass(LEGACY_FROSTED, 0)
            IconGlass.SMOKED -> PaneGlass(LEGACY_SMOKED, SMOKE_TINT)
            IconGlass.CLEAR -> stored(prefs)
        }

        // The window's Background blur in percent: none while its glass is off.
        fun folderBlur(prefs: LauncherPrefs): Int = if (folder(prefs) == null) 0 else prefs.folderGlassBlur

        // What Frost and Tint hold, whether the glass is on or not.
        private fun stored(prefs: LauncherPrefs) = PaneGlass(prefs.folderGlassFrost, tintOf(prefs.folderGlassTint))

        // The window's settings once one of them changes. On is stored as
        // CLEAR with Frost and Tint written out beside it, so an old style
        // becomes its values the first time any of the three is touched.
        fun folderWrites(
            prefs: LauncherPrefs,
            on: Boolean = prefs.folderGlass != IconGlass.OFF,
            frost: Int? = null,
            tint: String? = null
        ): List<PrefWrite<*>> {
            val now = folder(prefs) ?: stored(prefs)
            return listOf(
                PrefWrite(Pref.folderGlass, if (on) IconGlass.CLEAR else IconGlass.OFF),
                PrefWrite(Pref.folderGlassFrost, frost ?: now.frost),
                PrefWrite(Pref.folderGlassTint, tint ?: tintText(now.tint))
            )
        }

        // The window's tint as the colour setting stores it ("" = none),
        // an old Smoked style's included.
        fun folderTint(prefs: LauncherPrefs): String =
            folder(prefs)?.let { tintText(it.tint) } ?: prefs.folderGlassTint

        fun tintOf(stored: String): Int =
            stored.takeIf { it.isNotEmpty() }?.let { runCatching { it.toColorInt() }.getOrNull() } ?: 0

        private fun tintText(tint: Int): String =
            if (tint == 0) "" else String.format(Locale.ROOT, "#%08X", tint)
    }
}
