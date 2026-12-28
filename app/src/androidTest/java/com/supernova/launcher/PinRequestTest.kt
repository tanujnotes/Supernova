package com.supernova.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class PinRequestTest {
    @Test
    fun systemPinActionsResolveToTheConfirmationActivity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val expected = ComponentName(context, PinRequestActivity::class.java)
        for (action in listOf(LauncherApps.ACTION_CONFIRM_PIN_APPWIDGET, LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT)) {
            val intent = Intent(action).setPackage(context.packageName)
            val handler = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            val actual = handler?.activityInfo?.takeIf { it.exported }?.let { ComponentName(it.packageName, it.name) }
            assertEquals(action, expected, actual)
        }
    }
}
