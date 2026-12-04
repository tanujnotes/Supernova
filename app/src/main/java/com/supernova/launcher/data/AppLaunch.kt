package com.supernova.launcher.data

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
        val now = launchActivity(app.packageName, app.className, app.userSerial)
        if (now == null || now == app.className) throw e
        launch(app.copy(className = now), sourceBounds, options)
    }
}
