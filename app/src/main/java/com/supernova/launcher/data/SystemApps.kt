package com.supernova.launcher.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.os.UserHandle

// Apps that came with the phone and so can't be uninstalled. An updated one
// is still one: only its updates can go, which App info offers.
object SystemApps {

    // Looked up in the app's own profile; null when it isn't there.
    fun isSystem(context: Context, packageName: String, user: UserHandle?): Boolean? {
        if (user == null) return null
        return runCatching {
            context.getSystemService(LauncherApps::class.java).getApplicationInfo(packageName, 0, user)
        }.getOrNull()?.let { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 }
    }
}
