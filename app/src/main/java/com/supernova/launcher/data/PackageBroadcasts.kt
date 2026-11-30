package com.supernova.launcher.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat

// The app changes of the launcher's own profile, from the system's package
// broadcasts. Only for a launcher inside a private profile (Samsung's Secure
// Folder on newer phones, #399): without the home role, LauncherApps'
// callbacks there skip even its own apps, so a new app was never listed and
// an uninstalled one stayed.
class PackageBroadcasts(
    private val context: Context,
    private val ownSerial: () -> Long,
    private val onChange: (AppChange) -> Unit
) {
    private var receiver: BroadcastReceiver? = null

    fun register() {
        if (receiver != null) return
        val created = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                changeOf(
                    action = intent.action,
                    packageName = intent.data?.schemeSpecificPart,
                    replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false),
                    archival = intent.getBooleanExtra(EXTRA_ARCHIVAL, false),
                    serial = ownSerial()
                )?.let(onChange)
            }
        }
        receiver = created
        val packages = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        // These name their apps in an extra, so a filter with a data scheme
        // would never match them.
        val suspensions = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGES_SUSPENDED)
            addAction(Intent.ACTION_PACKAGES_UNSUSPENDED)
        }
        listOf(packages, suspensions).forEach { filter ->
            ContextCompat.registerReceiver(context, created, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    fun unregister() {
        receiver?.let(context::unregisterReceiver)
        receiver = null
    }

    companion object {
        // Intent.EXTRA_ARCHIVAL, which needs Android 15.
        private const val EXTRA_ARCHIVAL = "android.intent.extra.ARCHIVAL"

        // Told apart as the system does for LauncherApps' callbacks: an
        // update is a removal and an addition, both marked as replacing, and
        // only the addition counts. Archiving is marked so too, but has no
        // addition after it: the app stays, with a new icon.
        fun changeOf(
            action: String?,
            packageName: String?,
            replacing: Boolean,
            archival: Boolean,
            serial: Long
        ): AppChange? = when (action) {
            Intent.ACTION_PACKAGES_SUSPENDED, Intent.ACTION_PACKAGES_UNSUSPENDED -> AppChange.Suspension
            else -> packageName?.let { packageChange(action, it, replacing, archival, serial) }
        }

        private fun packageChange(
            action: String?,
            packageName: String,
            replacing: Boolean,
            archival: Boolean,
            serial: Long
        ): AppChange? {
            val updated = AppChange.Updated(serial, listOf(packageName))
            return when (action) {
                Intent.ACTION_PACKAGE_ADDED -> if (replacing) updated else AppChange.Added(packageName, serial)
                Intent.ACTION_PACKAGE_REMOVED -> when {
                    !replacing -> AppChange.Removed(packageName, serial)
                    archival -> updated
                    else -> null
                }
                Intent.ACTION_PACKAGE_CHANGED -> updated
                else -> null
            }
        }
    }
}
