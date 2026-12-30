package com.supernova.launcher.ui.settings

import android.content.Context
import com.supernova.launcher.R
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.CustomFonts
import com.supernova.launcher.ui.LabelFont
import com.supernova.launcher.ui.LabelConfig
import com.supernova.launcher.ui.LabelContext

internal fun fontName(context: Context, prefs: LauncherPrefs, surface: LabelContext): String {
    val key = LabelConfig.decode(prefs.labelConfig).fontKey(prefs.labelFont, surface)
    return if (CustomFonts.load(context, key) != null) CustomFonts.name(key)
    else context.getString(EnumLabels.of(LabelFont.fromName(key)))
}

internal fun fontChoice(
    context: Context,
    prefs: LauncherPrefs,
    surface: LabelContext,
    importFont: () -> Unit,
    select: (String) -> Unit
): Choice {
    val current = LabelConfig.decode(prefs.labelConfig).fontKey(prefs.labelFont, surface)
    val builtIns = LabelFont.entries.filter { it != LabelFont.CUSTOM }
    val imported = CustomFonts.list(context)
    val fonts = builtIns.map { it.name } + imported
    val labels = builtIns.map { context.getString(EnumLabels.of(it)) } + imported.map(CustomFonts::name)
    return Choice(R.string.label_font, labels + context.getString(R.string.font_import),
        fonts.indexOf(current).coerceAtLeast(0), { index ->
            if (index == fonts.size) importFont()
            else select(fonts[index])
        })
}
