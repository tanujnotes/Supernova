package com.supernova.launcher.ui

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.IntentSender
import android.os.Build
import android.os.Bundle

// A PendingIntent or IntentSender the launcher fires from a tap. Since
// Android 14 the sender has to pass on its own right to start activities
// (the user is looking at it); otherwise a creator that grants none is
// blocked as a background start. The system's private space senders
// (Install apps, Private space settings) are one such creator.
object PendingStarts {

    fun start(activity: Activity, sender: IntentSender) =
        activity.startIntentSender(sender, null, 0, 0, 0, options())

    fun send(intent: PendingIntent) = intent.send(null, 0, null, null, null, null, options())

    // Also for the host's widget setup launch (WidgetController), whose
    // system-made sender some builds refuse at once without it.
    fun options(): Bundle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
        } else {
            @Suppress("DEPRECATION")
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        }
        return ActivityOptions.makeBasic().apply { setPendingIntentBackgroundActivityStartMode(mode) }.toBundle()
    }

    // A widget tap's options (the framework's own: launch display, new-task
    // flag, shared elements) with the launcher's right to start activities
    // passed on, always: the tap is the user's, and a widget whose click
    // goes through its own receiver or service first (Todoist, Todo Agenda)
    // needs that right after the launcher's frame. The keys the mode adds
    // are found by comparing against a bare options bundle, since the
    // framework's bundle can't be turned back into ActivityOptions.
    fun widgetOptions(base: Bundle?): Bundle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return base
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
        } else {
            @Suppress("DEPRECATION")
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        }
        val marked = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle()
        if (base == null) return marked
        val bare = ActivityOptions.makeBasic().toBundle()
        val added = Bundle(marked).apply {
            @Suppress("DEPRECATION")
            for (key in marked.keySet()) if (bare.containsKey(key) && bare.get(key) == marked.get(key)) remove(key)
        }
        return Bundle(base).apply { putAll(added) }
    }
}
