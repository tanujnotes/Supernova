package com.supernova.launcher.ui

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.LockMethod
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.gesture.GestureDefaults
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityNeedTest {
    private fun home(action: GestureAction) = GestureDefaults.encodeBinding(GestureBinding(action))

    // Home set to lock the screen asks for the accessibility service as a
    // gesture bound to it does (#586), unless device admin does the locking.
    @Test
    fun homeButtonLockNeedsTheService() {
        val prefs = LauncherPrefs(homeButtonAction = home(GestureAction.LOCK_SCREEN))
        assertTrue(PermissionPrompts.gesturesNeedAccessibility(prefs))
        assertFalse(PermissionPrompts.gesturesNeedAccessibility(prefs.copy(lockMethod = LockMethod.DEVICE_ADMIN)))
        assertFalse(PermissionPrompts.gesturesNeedAccessibility(LauncherPrefs()))
    }

    // Home set to Recent apps or Quick settings needs the service too (#592),
    // whatever the lock method.
    @Test
    fun homeButtonRecentsAndQuickSettingsNeedTheService() {
        for (action in listOf(GestureAction.RECENTS, GestureAction.QUICK_SETTINGS)) {
            val prefs = LauncherPrefs(homeButtonAction = home(action), lockMethod = LockMethod.DEVICE_ADMIN)
            assertTrue(PermissionPrompts.gesturesNeedAccessibility(prefs))
        }
    }
}
