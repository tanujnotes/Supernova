package com.supernova.launcher.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// When the drawer raises its keyboard on open (#472).
class DrawerKeyboardRoomTest {

    @Test
    fun portraitAlwaysHasRoom() {
        assertTrue(DrawerKeyboardRoom.hasRoom(landscape = false, windowHeightDp = 300))
        assertTrue(DrawerKeyboardRoom.hasRoom(landscape = false, windowHeightDp = 900))
    }

    @Test
    fun aPhoneOnItsSideHasNone() {
        // A 412dp-wide phone turned sideways, less its status bar.
        assertFalse(DrawerKeyboardRoom.hasRoom(landscape = true, windowHeightDp = 388))
        assertFalse(DrawerKeyboardRoom.hasRoom(landscape = true, windowHeightDp = 450))
    }

    @Test
    fun aTabletOnItsSideKeepsTheKeyboard() {
        // The reporter's 2560x1600 tablet at 320dpi: 800dp less its bars.
        assertTrue(DrawerKeyboardRoom.hasRoom(landscape = true, windowHeightDp = 752))
        val shortest = DrawerKeyboardRoom.MIN_LANDSCAPE_HEIGHT_DP
        assertTrue(DrawerKeyboardRoom.hasRoom(landscape = true, windowHeightDp = shortest))
    }
}
