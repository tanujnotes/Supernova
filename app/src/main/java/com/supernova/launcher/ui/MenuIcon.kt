package com.supernova.launcher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.DrawableRes

// The icon that starts a menu row, in the long-press menus
// (SupernovaPopupMenu) and the action menus (ChoiceMenu.showActions) alike:
// every row centres its icon on one line and starts its label on another,
// whatever the icon's size.
sealed interface MenuIcon {

    // One of the launcher's own, outlined, in the menu's text colour and
    // quieter than the label it stands by (ALPHA).
    class Glyph(@DrawableRes val res: Int, val sizeDp: Int = GLYPH_DP) : MenuIcon

    // An app's or a shortcut's own icon, as the app draws it.
    class Art(val drawable: Drawable) : MenuIcon

    companion object {
        private const val ALPHA = 0.5f
        // ALPHA as an image's, for a glyph on a button of its own.
        const val IMAGE_ALPHA = 0x80

        const val GLYPH_DP = 20
        private const val ART_DP = 24

        // From the menu's edge. The end padding matches the space before
        // a glyph, so a row is as clear on both sides.
        private const val CENTER_DP = 28
        private const val LABEL_START_DP = 61
        const val ROW_END_DP = CENTER_DP - GLYPH_DP / 2

        fun view(context: Context, icon: MenuIcon, tint: Int): ImageView = ImageView(context).apply {
            val size = when (icon) {
                is Glyph -> {
                    setImageResource(icon.res)
                    imageTintList = ColorStateList.valueOf(tint)
                    alpha = ALPHA
                    context.dp(icon.sizeDp)
                }
                is Art -> {
                    setImageDrawable(icon.drawable)
                    context.dp(ART_DP)
                }
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = context.dp(LABEL_START_DP - CENTER_DP) - size / 2
            }
        }

        // A row's start padding, which puts its icon (from view) on the line.
        fun rowStart(icon: ImageView): Int = icon.context.dp(CENTER_DP) - icon.layoutParams.width / 2
    }
}
