package com.supernova.launcher

import android.content.pm.LauncherApps
import android.os.UserManager
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.AppCatalog
import com.supernova.launcher.data.launchUser
import com.supernova.launcher.data.listedProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileLaunchTest {
    @Test
    fun everyVisibleProfileResolvesToItsOwnHandle() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(UserManager::class.java)
        val catalog = AppCatalog(context)
        for (profile in context.getSystemService(LauncherApps::class.java).profiles) {
            val serial = manager.getSerialNumberForUser(profile)
            if (serial < 0) continue
            assertEquals(profile, context.listedProfile(serial))
            assertEquals(profile, catalog.launchUser(context, serial))
        }
        assertNull(catalog.launchUser(context, -1))
    }
}
