package com.supernova.launcher.ui.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SystemColorsTest {

    @Test
    fun keyFollowsEveryColorAndItsPlace() {
        val colors = listOf(0xFFB3C6F9.toInt(), 0xFF2A3042.toInt(), 0xFFB8C6EE.toInt())
        val key = SystemColors.keyOf(colors)
        assertEquals(key, SystemColors.keyOf(colors.toList()))
        assertEquals(16, key.length)
        for (i in colors.indices) {
            val moved = colors.toMutableList().also { it[i] = it[i] xor 1 }
            assertNotEquals(key, SystemColors.keyOf(moved))
        }
        assertNotEquals(key, SystemColors.keyOf(colors.reversed()))
    }

    @Test
    fun sameColorsOutdateNothing() {
        assertFalse(LOOK.outdates(LOOK.copy(), themedIcons = true, iconPack = true))
        assertFalse(LOOK.outdates(null, themedIcons = true, iconPack = true))
    }

    @Test
    fun themedColorsOutdateThemedIconsOnly() {
        for (drawn in listOf(LOOK.copy(plate = 9), LOOK.copy(glyph = 9))) {
            assertTrue(LOOK.outdates(drawn, themedIcons = true, iconPack = false))
            assertFalse(LOOK.outdates(drawn, themedIcons = false, iconPack = true))
        }
    }

    // A Custom palette's plate and glyph stay as they are when Android's
    // palette changes: only a pack's icons may be out of date.
    @Test
    fun systemColorsOutdatePackIconsOnly() {
        val drawn = LOOK.copy(systemColors = "old")
        assertTrue(LOOK.outdates(drawn, themedIcons = false, iconPack = true))
        assertFalse(LOOK.outdates(drawn, themedIcons = true, iconPack = false))
    }

    private companion object {
        val LOOK = IconLook(plate = 1, glyph = 2, systemColors = "new")
    }
}
