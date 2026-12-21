package com.supernova.launcher.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import com.supernova.launcher.LauncherActivity
import com.supernova.launcher.gesture.ActionShortcut
import com.supernova.launcher.gesture.GestureBinding

// A launcher action placed by another app (#591): KWGT's touch actions,
// Tasker, another launcher's shortcut picker. They take it from the
// "Super Launcher action" shortcut screen, which answers with an intent that
// brings the launcher forward and runs the action there, as a home icon's
// tap does.
object ExternalActions {

    const val ACTION_RUN = "com.supernova.launcher.action.RUN_ACTION"

    // Opens the launcher and runs [bound]: "supernova://action/<ACTION>",
    // the home icons' own encoding, with Jump to page's page.
    fun intentFor(context: Context, bound: GestureBinding): Intent =
        Intent(ACTION_RUN, ActionShortcut.encode(bound.action, bound.payload).toUri())
            .setClass(context, LauncherActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // The action an intent to the launcher asks for, when it is one of
    // these. The launcher is open to every app, so anything else - another
    // action, another target, a different intent action - is not run.
    fun read(intent: Intent?): GestureBinding? =
        intent?.takeIf { it.action == ACTION_RUN }?.let { ActionShortcut.decodeExternal(it.dataString) }

    // The shortcut screen's answer, in the form every caller reads: the
    // intent, its name and a bitmap icon (EXTRA_SHORTCUT_*). Newer apps'
    // pinned-shortcut answer needs the default launcher to accept it, which
    // KWGT and Tasker are not.
    @Suppress("DEPRECATION")
    fun result(context: Context, bound: GestureBinding, label: String, icon: Drawable?): Intent {
        val result = Intent()
            .putExtra(Intent.EXTRA_SHORTCUT_INTENT, intentFor(context, bound))
            .putExtra(Intent.EXTRA_SHORTCUT_NAME, label)
        iconBitmap(context, icon)?.let { result.putExtra(Intent.EXTRA_SHORTCUT_ICON, it) }
        return result
    }

    private fun iconBitmap(context: Context, icon: Drawable?): Bitmap? {
        val size = context.getSystemService(ActivityManager::class.java)?.launcherLargeIconSize ?: 0
        return icon?.takeIf { size > 0 }?.let { runCatching { it.toBitmap(size, size) }.getOrNull() }
    }
}
