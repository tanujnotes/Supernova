package com.supernova.launcher.ui

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.LockMethod
import com.supernova.launcher.gesture.Gesture
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.gesture.GestureDefaults
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityNeedTest {
    private fun home(action: GestureAction) = GestureDefaults.encodeBinding(GestureBinding(action))

    // Home set to lock the screen asks for the accessibility service as a
    // gesture bound to it does (#586), unless device admin or root does the
    // locking (#599).
    @Test
    fun homeButtonLockNeedsTheService() {
        val prefs = LauncherPrefs(homeButtonAction = home(GestureAction.LOCK_SCREEN))
        assertTrue(PermissionPrompts.gesturesNeedAccessibility(prefs))
        assertFalse(PermissionPrompts.gesturesNeedAccessibility(prefs.copy(lockMethod = LockMethod.DEVICE_ADMIN)))
        assertFalse(PermissionPrompts.gesturesNeedAccessibility(prefs.copy(lockMethod = LockMethod.ROOT)))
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

    // A double tap bound to Lock screen with Root picked needs no service.
    @Test
    fun rootLockNeedsNoService() {
        val lock = setOf(GestureDefaults.encode(Gesture.DOUBLE_TAP, GestureBinding(GestureAction.LOCK_SCREEN)))
        val prefs = LauncherPrefs(gestureBindings = lock, lockMethod = LockMethod.ROOT)
        assertFalse(PermissionPrompts.gesturesNeedAccessibility(prefs))
        assertTrue(PermissionPrompts.gesturesNeedAccessibility(prefs.copy(lockMethod = LockMethod.ACCESSIBILITY)))
    }
}
