package com.supernova.launcher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.ImageViewCompat
import com.supernova.launcher.R
import com.supernova.launcher.data.Pref
import com.supernova.launcher.databinding.ActivityLauncherBinding

// Edit mode's sheet with the layout locked (#539): in place of the widgets,
// a padlock that a long-press unlocks the layout with, and Relock
// automatically, which says whether it locks again after the next app
// launch or screen off.
class EditLockedPanel(
    private val binding: ActivityLauncherBinding,
    private val viewModel: LauncherViewModel,
    private val isOpen: () -> Boolean,
    // The panel came or went with edit mode open: the sheet refits.
    private val onTurned: () -> Unit
) {
    val isShown: Boolean get() = binding.editLockedPanel.isVisible

    init {
        binding.editLockedPadlock.setOnLongClickListener { padlock ->
            if (!isOpen()) return@setOnLongClickListener false
            DesktopLock.unlock(viewModel)
            onLockChanged(locked = false)
            padlock.announceForAccessibility(padlock.context.getString(R.string.desktop_unlocked_toast))
            true
        }
        binding.editLockedRelock.setOnCheckedChangeListener { _, on ->
            if (on != viewModel.state.value.prefs.desktopAutoRelock) viewModel.set(Pref.desktopAutoRelock, on)
            showRelockSummary(on)
        }
    }

    // The lock changed with edit mode open: the sheet follows it.
    fun onLockChanged(locked: Boolean) {
        if (!isOpen() || isShown == locked) return
        show(locked)
        onTurned()
    }

    // Locked, the panel shows and the widgets' header, search and list go.
    fun show(locked: Boolean) {
        binding.editLockedPanel.isVisible = locked
        binding.editWidgetHeader.isVisible = !locked
        binding.editWidgetSearch.isVisible = !locked
        binding.editWidgetRecycler.isVisible = !locked
        if (!locked) return
        binding.editWidgetNoMatches.isVisible = false
        val relock = viewModel.state.value.prefs.desktopAutoRelock
        binding.editLockedRelock.isChecked = relock
        showRelockSummary(relock)
    }

    // The sheet runs under the navigation bar; the panel's last line clears it.
    fun padBottom(navigationBar: Int) = binding.editLockedContent.updatePadding(bottom = navigationBar)

    // In the shades that read on the sheet's colour, as the widget rows.
    fun paint(ink: Context) {
        val primary = ink.getColor(R.color.textPrimary)
        val secondary = ink.getColor(R.color.textSecondary)
        binding.editLockedTitle.setTextColor(primary)
        ImageViewCompat.setImageTintList(binding.editLockedPadlock, ColorStateList.valueOf(primary))
        binding.editLockedHint.setTextColor(secondary)
        binding.editLockedRelock.setTextColor(primary)
        binding.editLockedRelockSummary.setTextColor(secondary)
    }

    private fun showRelockSummary(on: Boolean) {
        binding.editLockedRelockSummary.setText(
            if (on) R.string.desktop_auto_relock_on else R.string.desktop_auto_relock_off
        )
    }
}
