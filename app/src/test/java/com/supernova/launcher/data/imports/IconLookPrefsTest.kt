package com.supernova.launcher.data.imports

import com.supernova.launcher.data.LauncherPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Icon sizes, labels and the icon pack from a backup's preferences (#597).
class IconLookPrefsTest {

    private val packs = setOf("com.pack.lines")

    private fun applied(prefs: Map<String, String>, base: LauncherPrefs = LauncherPrefs()) =
        IconLookPrefs.read(prefs)!!.withPacks { it in packs }.appliedTo(base)

    @Test
    fun smallerIconsWithoutNamesAndAnInstalledPack() {
        val prefs = applied(
            mapOf(
                "desktop_cellspecs" to "0.8:false:12.0:0:true:{sans-serif:NORMAL}:true:false",
                "dock_cellspecs" to "1.0:false:12.0:0:true:{sans-serif:NORMAL}:true:true",
                "drawer_cellspecs" to "1.1:true:12.0:0:true:{sans-serif:NORMAL}:true:false",
                "folder_cellspecs" to "0.9:false:12.0:0:true:{sans-serif:NORMAL}:true:true",
                "icon_theme" to "Lines:ADW:com.pack.lines:false:"
            )
        )
        assertEquals(0.8f, prefs.iconScale, 0.001f)
        assertFalse(prefs.showLabels)
        // The dock and the folder follow the home pages' size.
        assertEquals(0.8f, prefs.dockIconScale, 0.001f)
        assertTrue(prefs.dockMatchDesktop)
        assertFalse(prefs.drawerMatchDesktop)
        assertFalse(prefs.dockLabels)
        assertEquals(1.1f, prefs.drawerIconScale, 0.001f)
        assertTrue(prefs.drawerLabels)
        assertEquals(0.8f, prefs.folderIconScale, 0.001f)
        assertTrue(prefs.folderMatchDesktop)
        assertFalse(prefs.folderLabels)
        assertEquals("com.pack.lines", prefs.iconPack)
    }

    @Test
    fun aPercentageScaleIsAFraction() {
        val prefs = applied(mapOf("desktop_cellspecs" to "120:true"))
        assertEquals(1.2f, prefs.iconScale, 0.001f)
        assertTrue(prefs.showLabels)
    }

    @Test
    fun aScaleBelowTheMinimumUsesTheSmallestSize() {
        assertEquals(0.5f, applied(mapOf("desktop_cellspecs" to "0.3:true")).iconScale, 0.001f)
    }

    @Test
    fun smallIndependentIconsKeepTheirScaleAndNormalization() {
        val prefs = applied(
            mapOf(
                "desktop_cellspecs" to "0.6:true",
                "dock_cellspecs" to "0.5:false:12:0:true:{sans-serif:NORMAL}:true:false",
                "drawer_cellspecs" to "0.9:true:12:0:true:{sans-serif:NORMAL}:true:true",
                "icon_normalization" to "false"
            ),
            LauncherPrefs(drawerMatchDesktop = false)
        )
        assertFalse(prefs.iconNormalization)
        assertEquals(0.6f, prefs.iconScale)
        assertEquals(0.5f, prefs.dockIconScale)
        assertFalse(prefs.dockMatchDesktop)
        assertTrue(prefs.drawerMatchDesktop)
        assertEquals(0.6f, prefs.drawerIconScale)
    }

    @Test
    fun modernPackWinsOverTheLegacyValueAndStillRequiresAnInstalledPack() {
        val base = LauncherPrefs(iconPack = "com.pack.other")
        val modern = "theme_icon_pack" to "Lines:GO:com.pack.lines:false"
        val legacy = "icon_theme" to "System:BUILTIN::false:"
        assertEquals("com.pack.lines", applied(mapOf(modern, legacy), base).iconPack)
        val gone = "theme_icon_pack" to "Missing:GO:com.pack.gone:false"
        assertEquals(base.iconPack, applied(mapOf(gone), base).iconPack)
    }

    @Test
    fun aPackThisPhoneLacksKeepsTheIcons() {
        val base = LauncherPrefs(iconPack = "com.pack.other")
        val prefs = applied(mapOf("icon_theme" to "Gone:ADW:com.pack.gone:false:"), base)
        assertEquals("com.pack.other", prefs.iconPack)
    }

    @Test
    fun theAppsOwnIconsClearThePack() {
        val base = LauncherPrefs(iconPack = "com.pack.other")
        assertEquals("", applied(mapOf("icon_theme" to "System:BUILTIN::false:"), base).iconPack)
    }

    @Test
    fun whatTheBackupLeavesOutStays() {
        val base = LauncherPrefs(iconScale = 1.3f, dockLabels = true, iconPack = "com.pack.lines")
        val prefs = applied(mapOf("drawer_cellspecs" to "1.0:false"), base)
        assertEquals(1.3f, prefs.iconScale, 0.001f)
        assertTrue(prefs.dockLabels)
        assertFalse(prefs.drawerLabels)
        assertEquals("com.pack.lines", prefs.iconPack)
    }

    @Test
    fun nothingWithoutThePreferences() {
        assertNull(IconLookPrefs.read(mapOf("desktop_grid" to "6x5")))
    }

    @Test
    fun theConversionTakesThePack() {
        val layout = ForeignLayout(
            items = listOf(
                ForeignItem(
                    1, ForeignKind.APP, ForeignPlace.DESKTOP, title = "mail",
                    intent = IntentText.parse("#Intent;component=com.mail/.Main;end")
                )
            ),
            grid = ForeignGrid(),
            iconLook = ForeignIconLook(iconPack = "com.pack.lines", desktop = ForeignCells(labels = false))
        )
        val prefs = LayoutConverter.convert(layout, LauncherPrefs()).prefs
        assertEquals("com.pack.lines", prefs.iconPack)
        assertFalse(prefs.showLabels)
    }
}
