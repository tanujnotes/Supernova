package com.supernova.launcher.ui.settings

import android.content.Context
import android.graphics.Color
import com.supernova.launcher.R
import com.supernova.launcher.data.IconGlass
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.PaneGlass

// The Glass rows a page lists for a pane it styles (the icons, a search bar,
// the open folder's window): Glass background, then Frost and Tint color
// under it, each shown only while it is on. A page's own glass rows (the
// folder window's Background blur) go between Frost and Tint.
internal class GlassRows(private val context: Context, private val actions: SettingsCatalogue.Actions) {

    // One pane's setting: what it stores, how a change is written, the
    // prefs now, and (for a Preview row that draws it) a drag's prefs.
    // appColors: its default tint is each icon's own colour.
    class Pane(
        val stored: (LauncherPrefs) -> PaneGlass.Stored,
        val write: (PaneGlass.Stored) -> Unit,
        val prefs: () -> LauncherPrefs,
        val appColors: Boolean = false,
        val preview: ((LauncherPrefs, PaneGlass.Stored) -> LauncherPrefs)? = null
    )

    fun rows(pane: Pane, between: List<SettingItem> = emptyList()): List<SettingItem> {
        fun edit(on: Boolean? = null, frost: Int? = null, tint: String? = null) =
            pane.write(PaneGlass.edit(pane.stored(pane.prefs()), pane.appColors, on, frost, tint))
        fun tintOf(prefs: LauncherPrefs) = PaneGlass.tintText(pane.stored(prefs), pane.appColors)
        val off: (LauncherPrefs) -> SettingItem.HiddenBy? = { prefs ->
            SettingItem.HiddenBy(R.string.icon_glass, SettingItem.HiddenBy.Needs.ON)
                .takeIf { pane.stored(prefs).style == IconGlass.OFF }
        }
        val toggle = SettingItem.Toggle(
            R.string.icon_glass,
            get = { pane.stored(it).style != IconGlass.OFF },
            set = { edit(on = it) }
        )
        val frost = SettingItem.Slider(
            R.string.glass_frost,
            min = 0, max = PaneGlass.FROST_MAX,
            step = PaneGlass.FROST_STEP,
            get = { PaneGlass.of(pane.stored(it), pane.appColors)?.frost ?: pane.stored(it).frost },
            set = { edit(frost = it) },
            display = { frostLabel(it) },
            preview = pane.preview?.let { drawn ->
                { prefs, v -> drawn(prefs, PaneGlass.edit(pane.stored(prefs), pane.appColors, frost = v)) }
            }
        )
        val tint = SettingItem.Row(
            R.string.glass_tint,
            subtitle = { tintLabel(tintOf(it), pane.appColors) },
            onClick = {
                val pick = ColorPick(
                    R.string.glass_tint,
                    tintOf(pane.prefs()),
                    // Its opacity is the default's: App colors' 30%, or none.
                    if (pane.appColors) PaneGlass.APP_TINT else Color.TRANSPARENT,
                    PaneGlass.TINT_STEP,
                    if (pane.appColors) PaneGlass.APP_TINT_OPACITY else PaneGlass.TINT_PICK_OPACITY,
                    if (pane.appColors) R.string.glass_tint_app_colors else R.string.option_none
                )
                actions.pickColor(pick) { edit(tint = it) }
            },
            look = SettingItem.RowLook(swatch = { prefs -> PaneGlass.tintOf(tintOf(prefs)).takeIf { it != 0 } })
        )
        val under = listOf<SettingItem>(frost) + between + tint
        return listOf<SettingItem>(toggle) + under.map { it.hiddenWhen(off).nested() }
    }

    // Frost: Clear at none, Frosted at full, a percent between.
    private fun frostLabel(frost: Int): String = when (frost) {
        0 -> context.getString(R.string.icon_glass_clear)
        PaneGlass.FROST_MAX -> context.getString(R.string.icon_glass_frosted)
        else -> context.getString(R.string.opacity_percent, frost)
    }

    // A tint's name: the default's (None, or App colors) while there's none.
    private fun tintLabel(stored: String, appColors: Boolean): String = when {
        stored.isNotEmpty() -> SettingsCatalogue.colorLabel(context, stored, Color.TRANSPARENT)
        appColors -> context.getString(R.string.glass_tint_app_colors)
        else -> context.getString(R.string.option_none)
    }
}
