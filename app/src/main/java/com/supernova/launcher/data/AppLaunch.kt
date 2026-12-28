package com.supernova.launcher.data

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Bundle

// Launches an app by the activity it names, or, when the app has since
// switched which of its launcher activities is on (an activity-alias per
// icon, #433), by the one on now: a swipe action or a gesture keeps the name
// it was set with. Placed icons are pointed at the new one (AppRetargets).
fun AppCatalog.launchFollowing(app: LaunchableApp, sourceBounds: Rect? = null, options: Bundle? = null) {
    try {
        launch(app, sourceBounds, options)
    } catch (e: SecurityException) {
        retryLaunch(app, sourceBounds, options, e)
    } catch (e: ActivityNotFoundException) {
        retryLaunch(app, sourceBounds, options, e)
    }
}

// A stale alias may have been replaced. Only retry an unchanged component
// for the platform's specific missing-category rejection.
internal fun retryActivity(requested: String, listed: List<String>, failure: RuntimeException): String? =
    when {
        requested !in listed -> listed.firstOrNull()
        failure is SecurityException &&
            failure.message.orEmpty().contains("without category Intent.CATEGORY_LAUNCHER") ->
            requested
        else -> null
    }

internal fun AppCatalog.retryLaunch(
    context: Context,
    app: LaunchableApp,
    bounds: android.graphics.Rect?,
    options: android.os.Bundle?,
    failure: RuntimeException
) {
    val user = userForSerial(app.userSerial) ?: throw failure
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val listed = launcherApps.getActivityList(app.packageName, user)
        .filter { it.user == user && it.componentName.packageName == app.packageName }
        .map { it.componentName.className }
    val target = retryActivity(app.className, listed, failure) ?: throw failure
    val component = ComponentName(app.packageName, target)
    if (target != app.className || user != android.os.Process.myUserHandle()) {
        launcherApps.startMainActivity(component, user, bounds, options)
        return
    }
    // A direct start is only valid for our own profile. makeMainActivity
    // sets both MAIN and LAUNCHER, including for an activity alias.
    val intent = Intent.makeMainActivity(component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    intent.sourceBounds = bounds
    context.startActivity(intent, options)
}
