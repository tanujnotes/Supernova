package com.supernova.launcher.ui

import com.supernova.launcher.data.ItemType
import com.supernova.launcher.ui.IconActionPlan.Kind.ADD_TO_HOME
import com.supernova.launcher.ui.IconActionPlan.Kind.APP_INFO
import com.supernova.launcher.ui.IconActionPlan.Kind.EDIT
import com.supernova.launcher.ui.IconActionPlan.Kind.MOVE_ITEM
import com.supernova.launcher.ui.IconActionPlan.Kind.MOVE_TO_GROUP
import com.supernova.launcher.ui.IconActionPlan.Kind.REMOVE
import com.supernova.launcher.ui.IconActionPlan.Kind.UNINSTALL
import org.junit.Assert.assertEquals
import org.junit.Test

// A screen reader's actions on an icon, most used first (#615).
class IconActionPlanTest {

    private fun placed(
        type: ItemType = ItemType.APP,
        locked: Boolean = false,
        moves: Boolean = true,
        hasAppInfo: Boolean = true,
        uninstallable: Boolean = true
    ) = IconActionPlan.placed(type, locked, moves, hasAppInfo, uninstallable)

    @Test
    fun `a home app leads with Move item and Remove, then Uninstall, App info and Edit`() {
        assertEquals(listOf(MOVE_ITEM, REMOVE, UNINSTALL, APP_INFO, EDIT), placed())
    }

    @Test
    fun `an app that came with the phone has no Uninstall`() {
        assertEquals(listOf(MOVE_ITEM, REMOVE, APP_INFO, EDIT), placed(uninstallable = false))
    }

    @Test
    fun `a shortcut is never uninstalled from its icon`() {
        assertEquals(listOf(MOVE_ITEM, REMOVE, APP_INFO, EDIT), placed(type = ItemType.SHORTCUT))
    }

    @Test
    fun `a folder moves, goes and is edited, with no app to show or uninstall`() {
        assertEquals(listOf(MOVE_ITEM, REMOVE, EDIT), placed(type = ItemType.FOLDER))
    }

    @Test
    fun `a widget moves like an icon and keeps Remove and App info`() {
        assertEquals(listOf(MOVE_ITEM, REMOVE, APP_INFO), placed(type = ItemType.WIDGET))
        assertEquals(listOf(APP_INFO), placed(type = ItemType.WIDGET, locked = true))
    }

    @Test
    fun `a locked desktop keeps its layout but still uninstalls`() {
        assertEquals(listOf(UNINSTALL, APP_INFO, EDIT), placed(locked = true))
    }

    @Test
    fun `an icon with nowhere to move has no Move item`() {
        assertEquals(listOf(REMOVE, UNINSTALL, APP_INFO, EDIT), placed(moves = false))
    }

    @Test
    fun `a drawer app leads with Add to Home and moving between groups`() {
        assertEquals(
            listOf(ADD_TO_HOME, MOVE_TO_GROUP, UNINSTALL, APP_INFO, EDIT),
            IconActionPlan.drawer(locked = false, privateSpace = false, uninstallable = true)
        )
    }

    @Test
    fun `locking Home leaves drawer groups available and system apps have no Uninstall`() {
        assertEquals(
            listOf(MOVE_TO_GROUP, APP_INFO, EDIT),
            IconActionPlan.drawer(locked = true, privateSpace = false, uninstallable = false)
        )
    }

    @Test
    fun `a private app cannot be moved to a group or added to Home`() {
        assertEquals(
            listOf(UNINSTALL, APP_INFO, EDIT),
            IconActionPlan.drawer(locked = false, privateSpace = true, uninstallable = true)
        )
    }
}
