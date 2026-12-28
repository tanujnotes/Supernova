package com.supernova.launcher.ui.settings

import com.supernova.launcher.R
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.DockBgStyle
import com.supernova.launcher.ui.theme.ColorSpec
import com.supernova.launcher.ui.theme.StyleConfig
import com.supernova.launcher.ui.theme.SurfaceId
import com.supernova.launcher.ui.theme.SurfaceStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackgroundRowTest {

    @Test
    fun backgroundRowsKeepOpacitySearchAndOpenTheirOwnStyleEditor() {
        val opened = mutableListOf<SurfaceId>()
        val actions = SettingsCatalogue.Actions(openStylePicker = { opened.add(it) })
        val rows = SettingsCatalogue.BackgroundRows(actions)
        fun checkRow(item: SettingItem, surface: SurfaceId, oldName: Int) {
            val row = assertIs<SettingItem.StyleTarget>(item)
            assertEquals(R.string.style_slot_surface, row.title)
            assertEquals(oldName, row.keywords)
            assertEquals(surface, row.surface)
            row.onClick()
        }
        checkRow(rows.dock, SurfaceId.DOCK, R.string.dock_bg_opacity)
        checkRow(rows.drawer, SurfaceId.DRAWER, R.string.drawer_bg_opacity)
        assertEquals(listOf(SurfaceId.DOCK, SurfaceId.DRAWER), opened)
    }

    @Test
    fun onlyTheDockBackgroundDependsOnTheDockSwitches() {
        val rows = SettingsCatalogue.BackgroundRows(SettingsCatalogue.Actions())
        val off = LauncherPrefs(dockEnabled = false, dockBgStyle = DockBgStyle.NONE)
        assertEquals(1, rows.dock.nestLevel)
        assertFalse(rows.dock.shownIn(off))
        assertEquals(R.string.dock_bg_style, rows.dock.hiddenBy(off)?.setting)
        assertTrue(rows.drawer.shownIn(off))
        assertNull(rows.drawer.waitingOn(off))

        val rounded = off.copy(dockBgStyle = DockBgStyle.ROUNDED)
        assertTrue(rows.dock.shownIn(rounded))
        assertEquals(R.string.dock_enabled, rows.dock.waitingOn(rounded))
        assertNull(rows.dock.waitingOn(rounded.copy(dockEnabled = true)))
    }

    @Test
    fun previewUsesTheEditedOpacityAndKeepsTheOtherSurfaceAndColors() {
        val drawer = SurfaceStyle(surface = ColorSpec(fixed = "#123456"), alpha = 1f)
        val dock = SurfaceStyle(alpha = 0.65f)
        val styles = StyleConfig.EMPTY.with(SurfaceId.DRAWER, drawer).with(SurfaceId.DOCK, dock)
        val prefs = LauncherPrefs(drawerBgOpacity = 0.2f, styleConfig = styles.encode())
        assertTrue(SurfaceOpacity.isOpaque(prefs, SurfaceId.DRAWER))
        assertEquals(65, SurfaceOpacity.effective(prefs, SurfaceId.DOCK))

        val preview = SurfaceOpacity.preview(prefs, SurfaceId.DRAWER, 42)
        assertFalse(SurfaceOpacity.isOpaque(preview, SurfaceId.DRAWER))
        assertEquals(0.42f, preview.drawerBgOpacity)
        assertEquals(prefs.dockBgOpacity, preview.dockBgOpacity)
        assertEquals(styles.with(SurfaceId.DRAWER, drawer.copy(alpha = null)), StyleConfig.decode(preview.styleConfig))
    }
}
