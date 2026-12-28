package com.supernova.launcher

import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.AppCatalog
import com.supernova.launcher.data.LaunchableApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchRecoveryTest {
    @Test
    fun categoryRejectionBuildsAnExplicitLauncherIntentForAListedActivity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val target = context.getSystemService(LauncherApps::class.java)
            .getActivityList(context.packageName, Process.myUserHandle()).first().componentName
        lateinit var started: Intent
        val catalog = AppCatalog(object : ContextWrapper(context) {
            override fun startActivity(intent: Intent, options: Bundle?) {
                started = intent
            }
        })
        val app = LaunchableApp(target.packageName, target.className, "Test", catalog.ownSerial)
        val failure = SecurityException("Attempt to launch activity without category Intent.CATEGORY_LAUNCHER")
        catalog.retryLaunch(app, null, null, failure)
        assertEquals(target, started.component)
        assertEquals(Intent.ACTION_MAIN, started.action)
        assertTrue(started.hasCategory(Intent.CATEGORY_LAUNCHER))
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
