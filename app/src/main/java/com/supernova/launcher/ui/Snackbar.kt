package com.supernova.launcher.ui

import android.view.View
import androidx.annotation.StringRes
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.supernova.launcher.R
import com.supernova.launcher.ui.theme.Contrast

private const val MIN_ACTION_TONE_DIFFERENCE = 51

internal fun snackbar(host: View, @StringRes message: Int, duration: Int = Snackbar.LENGTH_LONG) =
    snackbar(host, host.context.getText(message), duration)

internal fun snackbar(host: View, message: CharSequence, duration: Int = Snackbar.LENGTH_LONG): Snackbar =
    Snackbar.make(host, message, duration).apply {
        // Keep pale custom accents legible on the solid raised surface.
        val accent = MaterialColors.getColor(view, R.attr.colorAccentOnRaised)
        setActionTextColor(Contrast.ensure(accent, view.context.getColor(R.color.raised), MIN_ACTION_TONE_DIFFERENCE))
        anchorAboveDock(host)
    }

// The drawer and feed fade the dock out without changing its visibility.
internal fun Snackbar.anchorAboveDock(host: View) {
    anchorView = host.findViewById<DockBar>(R.id.dockBar)?.takeIf { !it.vertical && it.isShown && it.alpha > 0f }
}
