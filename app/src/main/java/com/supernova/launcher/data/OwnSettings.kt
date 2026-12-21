package com.supernova.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import com.supernova.launcher.R
import com.supernova.launcher.SettingsActivity

// Super Launcher's Settings entry, listed only in Super Launcher itself. Other
// launchers and pickers see one launcher entry for the app, Super Launcher; a
// picker that kept one entry per app showed only Settings (#518). The entry
// keeps the activity-alias's name it had as a launcher entry, so icons,
// drawer groups and hidden-app choices made then still find it. No launcher
// entry means the system neither lists it, draws its icon nor starts it for
// a launcher: AppCatalog asks here for each.
object OwnSettings {
    // Named against SettingsActivity's package, the app's namespace, not R's:
    // R8 renames R in release builds, while a class the manifest names keeps
    // its name.
    val CLASS_NAME: String = SettingsActivity::class.java.name.substringBeforeLast('.') + ".SettingsLauncherAlias"

    fun isIt(packageName: String?, className: String?, ownPackage: String): Boolean =
        packageName == ownPackage && className == CLASS_NAME

    // Only in the profile the launcher runs in.
    fun isIt(context: Context, packageName: String?, className: String?, user: UserHandle?): Boolean =
        user == Process.myUserHandle() && isIt(packageName, className, context.packageName)

    // The app list with Settings in it, once.
    fun addedTo(apps: List<LaunchableApp>, settings: LaunchableApp): List<LaunchableApp> {
        val listed = apps.any {
            it.packageName == settings.packageName && it.className == settings.className &&
                it.userSerial == settings.userSerial
        }
        return if (listed) apps else apps + settings
    }

    fun app(context: Context, userSerial: Long) = LaunchableApp(
        packageName = context.packageName,
        className = CLASS_NAME,
        label = context.getString(R.string.settings_launcher_label),
        userSerial = userSerial,
        installTime = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
        }.getOrDefault(0L)
    )

    // Its icon as the manifest gives it; null for any other app.
    fun icon(context: Context, packageName: String, className: String, user: UserHandle): Drawable? =
        if (isIt(context, packageName, className, user)) {
            runCatching { context.packageManager.getActivityIcon(ComponentName(packageName, className)) }.getOrNull()
        } else {
            null
        }

    // Opens Settings when `app` is it; false leaves any other app to
    // LauncherApps.
    fun started(context: Context, app: LaunchableApp, user: UserHandle, bounds: Rect?, options: Bundle?): Boolean {
        if (!isIt(context, app.packageName, app.className, user)) return false
        val intent = Intent().setClassName(context, CLASS_NAME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.sourceBounds = bounds
        context.startActivity(intent, options)
        return true
    }
}
