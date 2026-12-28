package com.supernova.launcher.ui.settings

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.Pref
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.theme.StyleConfig
import com.supernova.launcher.ui.theme.SurfaceId
import kotlin.math.roundToInt

// The Style sheet edits the Dock and App drawer background opacity prefs
// in percent. An older style.alpha takes precedence until the next edit.
object SurfaceOpacity {

    fun handles(id: SurfaceId): Boolean = id == SurfaceId.DOCK || id == SurfaceId.DRAWER

    // What is drawn: an alpha the sheet stored before, else the pref.
    fun effective(prefs: LauncherPrefs, id: SurfaceId): Int =
        ((StyleConfig.decode(prefs.styleConfig).styleFor(id).alpha ?: pref(prefs, id)) * PERCENT).roundToInt()

    // At 100%: nothing behind the surface shows through.
    fun isOpaque(prefs: LauncherPrefs, id: SurfaceId): Boolean = effective(prefs, id) >= PERCENT

    // Default in the sheet restores the original preference value.
    fun defaultPercent(id: SurfaceId): Int = (pref(LauncherPrefs(), id) * PERCENT).roundToInt()

    // The sheet clears style.alpha itself, in the config it is editing.
    fun setPref(viewModel: LauncherViewModel, id: SurfaceId, percent: Int) {
        val value = percent / PERCENT
        when (id) {
            SurfaceId.DOCK -> viewModel.set(Pref.dockBgOpacity, value)
            SurfaceId.DRAWER -> viewModel.set(Pref.drawerBgOpacity, value)
            else -> Unit
        }
    }

    // The sheet previews the slider position before it is written.
    fun preview(prefs: LauncherPrefs, id: SurfaceId, percent: Int): LauncherPrefs {
        val cleared = prefs.copy(styleConfig = withoutAlpha(prefs, id))
        val value = percent / PERCENT
        return when (id) {
            SurfaceId.DOCK -> cleared.copy(dockBgOpacity = value)
            SurfaceId.DRAWER -> cleared.copy(drawerBgOpacity = value)
            else -> prefs
        }
    }

    private fun pref(prefs: LauncherPrefs, id: SurfaceId): Float =
        if (id == SurfaceId.DRAWER) prefs.drawerBgOpacity else prefs.dockBgOpacity

    private fun withoutAlpha(prefs: LauncherPrefs, id: SurfaceId): String {
        val config = StyleConfig.decode(prefs.styleConfig)
        return config.with(id, config.styleFor(id).copy(alpha = null)).encode()
    }

    private const val PERCENT = 100f
}
