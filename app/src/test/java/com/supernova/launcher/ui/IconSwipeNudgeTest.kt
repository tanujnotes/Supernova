package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class IconSwipeNudgeTest {
    @Test
    fun swipeUpNudgesTheIconUp() {
        assertEquals(-21f, IconSwipeNudge.offsetPx(density = 2.625f, up = true), 0.001f)
    }

    @Test
    fun swipeDownNudgesTheIconDown() {
        assertEquals(21f, IconSwipeNudge.offsetPx(density = 2.625f, up = false), 0.001f)
    }
}
