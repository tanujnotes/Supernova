package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelConfigTest {

    @Test
    fun importedFontSurvivesWithoutOverrides() {
        val config = LabelConfig.decode(LabelConfig(desktopFont = "custom").encode())
        assertEquals("custom", config.fontKey(LabelFont.CUSTOM, LabelContext.DESKTOP))
        assertEquals("custom", config.fontKey(LabelFont.CUSTOM, LabelContext.DRAWER))
        assertEquals("SERIF", config.fontKey(LabelFont.SERIF, LabelContext.DESKTOP))
        assertEquals("DEFAULT", LabelConfig.EMPTY.fontKey(LabelFont.CUSTOM))
    }

    @Test
    fun disablingCustomDrawerFontRestoresDesktopFont() {
        val config = LabelConfig(desktopFont = "desktop", drawer = LabelOverride(font = "drawer"))
        val decoded = LabelConfig.decode(config.encode())
        assertEquals("drawer", decoded.fontKey(LabelFont.CUSTOM, LabelContext.DRAWER))
        val disabled = decoded.copy(drawer = decoded.drawer.copy(off = true))
        assertEquals("desktop", disabled.fontKey(LabelFont.CUSTOM, LabelContext.DRAWER))
    }

    @Test
    fun emptyEncodesToBlankAndDecodesBack() {
        assertEquals("", LabelConfig().encode())
        assertEquals(LabelConfig.EMPTY, LabelConfig.decode(""))
        assertTrue(LabelConfig.decode("").of(LabelContext.DOCK).isEmpty())
    }

    @Test
    fun roundTripsEveryField() {
        val config = LabelConfig()
            .with(LabelContext.DOCK, LabelOverride(size = 10, font = "SERIF"))
            .with(LabelContext.DRAWER, LabelOverride(shadow = true))
            .with(LabelContext.FOLDER, LabelOverride(singleLine = false))
        val decoded = LabelConfig.decode(config.encode())
        assertEquals(config, decoded)
        assertEquals(10, decoded.of(LabelContext.DOCK).size)
        assertEquals("SERIF", decoded.of(LabelContext.DOCK).font)
        assertEquals(true, decoded.of(LabelContext.DRAWER).shadow)
        assertEquals(false, decoded.of(LabelContext.FOLDER).singleLine)
    }

    @Test
    fun desktopContextNeverOverrides() {
        val config = LabelConfig()
            .with(LabelContext.DESKTOP, LabelOverride(size = 18))
        assertTrue(config.of(LabelContext.DESKTOP).isEmpty())
        assertEquals("", config.encode())
    }

    @Test
    fun clearingTheLastOverrideEncodesBlankAgain() {
        val config = LabelConfig()
            .with(LabelContext.FOLDER, LabelOverride(size = 14))
            .with(LabelContext.FOLDER, LabelOverride())
        assertEquals("", config.encode())
    }

    @Test
    fun switchedOffKeepsValuesButDrawsLikeTheDesktop() {
        val config = LabelConfig()
            .with(LabelContext.DOCK, LabelOverride(size = 12, shadow = true, off = true))
        val back = LabelConfig.decode(config.encode())
        assertTrue(back.of(LabelContext.DOCK).isEmpty())
        assertEquals(12, back.stored(LabelContext.DOCK).size)
        val on = back.with(LabelContext.DOCK, back.stored(LabelContext.DOCK).copy(off = false))
        assertEquals(12, on.of(LabelContext.DOCK).size)
    }

    @Test
    fun garbageAndUnknownKeysDecodeSafely() {
        assertEquals(LabelConfig.EMPTY, LabelConfig.decode("not json"))
        val decoded = LabelConfig.decode("""{"dock":{"size":11,"future":"x"},"future":{}}""")
        assertEquals(11, decoded.of(LabelContext.DOCK).size)
    }
}
