package com.supernova.launcher.ui.settings

import android.content.Context
import android.graphics.Color
import com.supernova.launcher.R
import com.supernova.launcher.data.PaneGlass

// The Glass settings' values as their rows show them.
internal object GlassLabels {

    // Frost: Clear at none, Frosted at full, a percent between.
    fun frost(context: Context, frost: Int): String = when (frost) {
        0 -> context.getString(R.string.icon_glass_clear)
        PaneGlass.FROST_MAX -> context.getString(R.string.icon_glass_frosted)
        else -> context.getString(R.string.opacity_percent, frost)
    }

    // A tint's name, None while there's none.
    fun tint(context: Context, stored: String): String = if (stored.isEmpty()) {
        context.getString(R.string.option_none)
    } else {
        SettingsCatalogue.colorLabel(context, stored, Color.TRANSPARENT)
    }
}
