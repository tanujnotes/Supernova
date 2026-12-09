package com.supernova.launcher.ui

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.Toast
import com.google.android.material.snackbar.Snackbar
import com.supernova.launcher.R
import com.supernova.launcher.data.Pref

// Lock layout: nothing on the home screen is added, moved, removed or
// re-paged, by drag or by tap. Every path that would change it asks here
// first, so a refusal always says why rather than doing nothing.
object DesktopLock {

    // True, with the "locked" message, when the layout is locked.
    fun refused(context: Context, viewModel: LauncherViewModel): Boolean {
        if (!viewModel.state.value.prefs.desktopLocked) return false
        tellLocked(context, viewModel)
        return true
    }

    // The message carries an Unlock button (#403), so unlocking for one
    // change doesn't mean a trip to Settings > Home screen > Advanced.
    fun tellLocked(context: Context, viewModel: LauncherViewModel) {
        val host = (context as? Activity)?.findViewById<View>(android.R.id.content)
        if (host == null) {
            Toast.makeText(context, R.string.desktop_locked_toast, Toast.LENGTH_SHORT).show()
            return
        }
        Snackbar.make(host, R.string.desktop_locked_toast, Snackbar.LENGTH_LONG)
            .setAction(R.string.desktop_unlock) {
                viewModel.set(Pref.desktopLocked, false)
                Toast.makeText(context, R.string.desktop_unlocked_toast, Toast.LENGTH_SHORT).show()
            }
            .apply { view.elevation = host.resources.displayMetrics.density * OVER_OVERLAYS_ELEVATION_DP }
            .show()
    }

    // Above the dock, the drawer and the folder windows, as the undo bar.
    private const val OVER_OVERLAYS_ELEVATION_DP = 18f
}
