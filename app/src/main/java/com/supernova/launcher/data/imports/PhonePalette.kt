package com.supernova.launcher.data.imports

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.RequiresApi

// ForeignColor.Palette as a colour on this phone: the same tone of its own
// system palette, as it is now. A backup's palette colours follow the
// wallpaper there; here they are kept as the colour they are today. Null
// before Android 12, which has no system palette.
internal object PhonePalette {

    // The layout with its folder colours for the theme the phone is in, and
    // their palette colours resolved here.
    fun applied(context: Context, layout: ForeignLayout): ForeignLayout {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val color = { palette: Int, tone: Int -> color(context, palette, tone) }
        return layout.copy(
            folderLook = layout.folderLook?.inMode(night)?.resolved(color),
            folderWindow = layout.folderWindow?.inMode(night)?.resolved(color)
        )
    }

    fun color(context: Context, palette: Int, tone: Int): Int? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Shades.color(context, palette, tone) else null
}

@RequiresApi(Build.VERSION_CODES.S)
private object Shades {
    // Lightest to darkest, as a backup numbers the tones.
    private val ALL = listOf(
        listOf(
            android.R.color.system_accent1_10, android.R.color.system_accent1_50,
            android.R.color.system_accent1_100, android.R.color.system_accent1_200,
            android.R.color.system_accent1_300, android.R.color.system_accent1_400,
            android.R.color.system_accent1_500, android.R.color.system_accent1_600,
            android.R.color.system_accent1_700, android.R.color.system_accent1_800,
            android.R.color.system_accent1_900, android.R.color.system_accent1_1000
        ),
        listOf(
            android.R.color.system_neutral2_10, android.R.color.system_neutral2_50,
            android.R.color.system_neutral2_100, android.R.color.system_neutral2_200,
            android.R.color.system_neutral2_300, android.R.color.system_neutral2_400,
            android.R.color.system_neutral2_500, android.R.color.system_neutral2_600,
            android.R.color.system_neutral2_700, android.R.color.system_neutral2_800,
            android.R.color.system_neutral2_900, android.R.color.system_neutral2_1000
        ),
        listOf(
            android.R.color.system_accent3_10, android.R.color.system_accent3_50,
            android.R.color.system_accent3_100, android.R.color.system_accent3_200,
            android.R.color.system_accent3_300, android.R.color.system_accent3_400,
            android.R.color.system_accent3_500, android.R.color.system_accent3_600,
            android.R.color.system_accent3_700, android.R.color.system_accent3_800,
            android.R.color.system_accent3_900, android.R.color.system_accent3_1000
        )
    )

    fun color(context: Context, palette: Int, tone: Int): Int? =
        ALL.getOrNull(palette)?.getOrNull(tone)?.let { id -> runCatching { context.getColor(id) }.getOrNull() }
}
