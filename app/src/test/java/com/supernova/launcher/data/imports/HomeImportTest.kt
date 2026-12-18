package com.supernova.launcher.data.imports

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.gesture.ActionShortcut
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.ui.DesktopSearchBarConfig
import com.supernova.launcher.ui.DrawerSearchBarConfig
import com.supernova.launcher.ui.SearchBarConfig
import com.supernova.launcher.ui.SearchBarPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeImportTest {
    private val bars = SearchBarConfig(DesktopSearchBarConfig.FRESH, DrawerSearchBarConfig(enabled = false))
    private val base = LauncherPrefs(searchBarConfig = bars.encode(), widgetPadding = 12)
    private val phone = LayoutConverter.Phone(
        installed = { pkg, _ -> pkg != "missing" },
        widgetPadding = { 8 }
    )

    private fun convert(vararg rows: Row, prefs: Map<String, String> = emptyMap()): LayoutConverter.Result {
        val contents = BackupContents(mapOf("favorites" to rows.toList()), prefs)
        return LayoutConverter.convert(BackupLayouts.layout(contents)!!, base, phone)
    }

    private fun row(id: Int, type: Int, vararg fields: Pair<String, Any?>) = Row(
        mapOf("_id" to id, "itemType" to type, "container" to -100, "cellX" to id) + fields
    )

    @Test
    fun searchPlacementChangesOnlyTheDesktopPlacement() {
        val placements = mapOf(
            "NONE" to SearchBarPlacement.NONE,
            "WIDGET" to SearchBarPlacement.NONE,
            "DOCK_ABOVE_ICONS" to SearchBarPlacement.DOCK_ABOVE,
            "DOCK_BELOW_ICONS" to SearchBarPlacement.DOCK_BELOW,
            "PERSISTENT" to SearchBarPlacement.TOP
        )
        for ((value, placement) in placements) {
            val prefs = convert(prefs = mapOf("searchbar_placement" to value)).prefs
            val expected = bars.copy(desktop = bars.desktop.copy(placement = placement.name))
            assertEquals(expected, SearchBarConfig.decode(prefs.searchBarConfig))
        }
        assertEquals(bars.encode(), convert().prefs.searchBarConfig)
        assertEquals(bars.encode(), convert(prefs = mapOf("searchbar_placement" to "unknown")).prefs.searchBarConfig)
    }

    @Test
    fun widgetPaddingUsesTheProvidersDefaultUnlessDisabled() {
        val provider = "appWidgetProvider" to "widgets/.Clock"
        val result = convert(
            row(0, 4, provider, "novaFlags" to 2),
            row(1, 4, provider, "novaFlags" to 3),
            row(2, 4, provider)
        )
        assertEquals(listOf(8, 0, null), result.items.map { it.widgetPadding })
        assertEquals(12, result.prefs.widgetPadding)
    }

    @Test
    fun folderAndAppSwipesKeepTheirTargetsAndProfiles() {
        val mail = "#Intent;action=android.intent.action.MAIN;component=mail/.Main;end"
        val result = convert(
            row(4, 2, "container" to -101, "novaFlags" to 6, "flingDownIntent" to "Inbox\$$mail 12"),
            row(1, 0, "container" to 4L, "intent" to mail),
            row(2, 2, "novaFlags" to 2),
            row(3, 0, "intent" to mail, "novaFlags" to 4,
                "flingUpIntent" to "Drawer\$#Intent;S.LAUNCHER_ACTION=APP_DRAWER;end",
                "flingDownIntent" to "Work\$#Intent;package=maps;S.shortcut_id=work%20route;end")
        )
        val folder = result.items.single { it.swipeToOpen }
        assertTrue(folder.swipeToOpen)
        assertEquals("mail/mail.Main@12", folder.swipeActionDown)
        assertEquals("Inbox", folder.swipeLabelDown)
        val app = result.items.single { it.swipeAction != null }
        assertFalse(app.swipeToOpen)
        assertEquals(ActionShortcut.encode(GestureAction.OPEN_DRAWER), app.swipeAction)
        assertEquals("Drawer", app.swipeLabel)
        assertEquals("maps|work route@0", app.swipeActionDown)
        assertEquals("Work", app.swipeLabelDown)
    }

    @Test
    fun missingAndInvalidSwipesLeaveTheIconUsable() {
        val item = convert(
            row(1, 0, "intent" to "#Intent;component=app/.Main;end",
                "flingUpIntent" to "Missing\$#Intent;component=missing/.Main;end",
                "flingDownIntent" to "broken")
        ).items.single()
        assertEquals("app", item.packageName)
        assertNull(item.swipeAction)
        assertNull(item.swipeActionDown)
        assertNull(item.swipeLabel)
        assertNull(item.swipeLabelDown)
    }
}
