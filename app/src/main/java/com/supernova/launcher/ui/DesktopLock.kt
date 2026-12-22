package com.supernova.launcher.ui

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.Toast
import com.google.android.material.snackbar.Snackbar
import com.supernova.launcher.R
import com.supernova.launcher.data.Pref
import java.lang.ref.WeakReference

// Lock layout: nothing on the home screen is added, moved, removed or
// re-paged, by drag or by tap. Every path that would change it asks here
// first, so a refusal always says why rather than doing nothing.
object DesktopLock {

    // Unlocked from edit mode's padlock or the "locked" message, with
    // Relock automatically on, and not yet locked again (#539). Held in
    // memory only: it is cleared by the next app launch or screen off, and a
    // fresh process starts from the stored switch as it is.
    @Volatile
    private var relockPending = false

    // The "locked" message up now. Asked again while it is up, it stays and
    // starts its time again rather than giving way to a new one, which
    // flashes with animations off (#570).
    private var lockedBar: WeakReference<Snackbar>? = null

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
        val shown = lockedBar?.get()
        if (shown != null && shown.isShownOrQueued && shown.view.parent === host) {
            shown.show()
            return
        }
        val bar = Snackbar.make(host, R.string.desktop_locked_toast, Snackbar.LENGTH_LONG)
            .setAction(R.string.desktop_unlock) {
                val relocks = unlock(viewModel)
                Toast.makeText(
                    context,
                    if (relocks) R.string.desktop_unlocked_until_launch else R.string.desktop_unlocked_toast,
                    Toast.LENGTH_SHORT
                ).show()
            }
            .overOverlays(host)
        lockedBar = WeakReference(bar)
        bar.show()
    }

    // Unlocks for a change made now; true when Relock automatically will
    // lock it again.
    fun unlock(viewModel: LauncherViewModel): Boolean {
        val relocks = viewModel.state.value.prefs.desktopAutoRelock
        viewModel.set(Pref.desktopLocked, false)
        relockPending = relocks
        return relocks
    }

    // An app was opened or the screen went off: a layout unlocked with
    // Relock automatically on locks again.
    fun relockIfPending(viewModel: LauncherViewModel) {
        if (!relockPending) return
        relockPending = false
        if (!viewModel.state.value.prefs.desktopLocked) viewModel.set(Pref.desktopLocked, true)
    }

    // Lock layout set by hand in Settings: that is the layout's state from
    // now on, with nothing pending to undo it.
    fun forgetPendingRelock() {
        relockPending = false
    }

    private fun Snackbar.overOverlays(host: View): Snackbar = apply {
        view.elevation = host.resources.displayMetrics.density * OVER_OVERLAYS_ELEVATION_DP
    }

    // Above the dock, the drawer and the folder windows, as the undo bar.
    private const val OVER_OVERLAYS_ELEVATION_DP = 18f
}
