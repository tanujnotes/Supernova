package com.supernova.launcher.ui

import com.supernova.launcher.data.LauncherPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DrawerStyleKeyTest {

    private val prefs = LauncherPrefs(drawerBgOpacity = 0f, drawerBgBlur = 0)

    // Blur alone moving restyles the drawer, opacity held (#628).
    @Test
    fun blurOnlyChangeIsNewStyle() {
        var last = DrawerStyleKey.of(prefs, 1f)
        for (blur in listOf(100, 50, 0)) {
            val next = DrawerStyleKey.of(prefs.copy(drawerBgBlur = blur), 1f)
            assertNotEquals("blur $blur", last, next)
            last = next
        }
    }

    @Test
    fun opacityOnlyChangeIsNewStyle() {
        assertNotEquals(
            DrawerStyleKey.of(prefs.copy(drawerBgBlur = 50), 1f),
            DrawerStyleKey.of(prefs.copy(drawerBgBlur = 50, drawerBgOpacity = 0.5f), 1f)
        )
    }

    @Test
    fun samePrefsSameStyle() {
        val blurred = prefs.copy(drawerBgBlur = 40)
        assertEquals(DrawerStyleKey.of(blurred, 1f), DrawerStyleKey.of(blurred.copy(), 1f))
    }
}
