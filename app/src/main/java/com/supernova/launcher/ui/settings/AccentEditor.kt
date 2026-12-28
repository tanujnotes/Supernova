package com.supernova.launcher.ui.settings

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.toColorInt
import com.supernova.launcher.R
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.Pref
import com.supernova.launcher.data.PrefWrite
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.theme.AccentColor
import com.supernova.launcher.ui.theme.ThemeEngine
import java.util.Locale

internal object AccentEditor {
    private const val RGB = 0xFFFFFF

    private fun hex(prefs: LauncherPrefs) =
        String.format(Locale.ROOT, "#%06X", prefs.customAccentColor and RGB)

    private fun swatch(context: Context, prefs: LauncherPrefs, accent: AccentColor): Int =
        if (accent == AccentColor.CUSTOM) prefs.customAccentColor or Color.BLACK else context.getColor(accent.colorRes)

    fun row(context: Context, viewModel: LauncherViewModel, actions: SettingsCatalogue.Actions) = SettingItem.Row(
        R.string.accent_color,
        subtitle = { prefs ->
            if (prefs.accentColor == AccentColor.CUSTOM) {
                SettingsCatalogue.colorLabel(context, hex(prefs), Color.WHITE)
            } else {
                context.getString(EnumLabels.of(prefs.accentColor))
            }
        },
        onClick = {
            val prefs = viewModel.state.value.prefs
            val accents = listOf(AccentColor.CUSTOM) + AccentColor.presets
            actions.pickChoice(
                Choice(
                    R.string.accent_color,
                    accents.map { context.getString(EnumLabels.of(it)) },
                    accents.indexOf(prefs.accentColor),
                    onPick = { index ->
                        val accent = accents[index]
                        if (accent == AccentColor.CUSTOM) {
                            actions.pickColor(picker(prefs)) { viewModel.setAll(writes(it.toColorInt())) }
                        } else {
                            viewModel.set(Pref.accentColor, accent)
                        }
                    },
                    swatches = accents.map { swatch(context, prefs, it) }
                )
            )
        },
        look = SettingItem.RowLook(R.drawable.ic_style_accent, swatch = { ThemeEngine.accentColor(context, it) })
    )

    internal fun picker(prefs: LauncherPrefs) =
        ColorPick(R.string.accent_color, hex(prefs), Color.WHITE, isAccent = true)

    internal fun writes(color: Int) = listOf(
        PrefWrite(Pref.customAccentColor, color or Color.BLACK),
        PrefWrite(Pref.accentColor, AccentColor.CUSTOM)
    )
}
