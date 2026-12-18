package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// A home folder moved into the drawer: its apps become a group's members
// under the folder's name and a new id, a tab can hold the new folder, and what a group can't
// hold stays on the home screen.
class FolderToDrawerTest {

    private val folder = LauncherItem(
        id = "f", itemType = ItemType.FOLDER, page = 1, cellX = 2, cellY = 3, label = "Games",
        customIconPack = "pack", customIconName = "games", iconRaw = true
    )

    private fun app(id: String, rank: Int, serial: Long = 0L) = LauncherItem(
        id = id, itemType = ItemType.APP, container = ContainerType.FOLDER, folderId = "f", rank = rank,
        packageName = "p.$id", className = "c.$id", userSerial = serial
    )

    private fun shortcut(id: String, rank: Int) = LauncherItem(
        id = id, itemType = ItemType.SHORTCUT, container = ContainerType.FOLDER, folderId = "f", rank = rank,
        packageName = "p.$id", shortcutId = "s.$id"
    )

    private val tab = DrawerGroup("Fun", setOf("0/x/y"), type = DrawerGroupType.TAB)

    @Test
    fun nameIsTheFolders() {
        assertEquals("Games", FolderToDrawer.groupName(" Games ", "Folder"))
        assertEquals("Folder", FolderToDrawer.groupName("  ", "Folder"))
        assertEquals("a/b", FolderToDrawer.groupName("a|b", "Folder"))
    }

    // Ids the new groups get, in the order they are made.
    private class Ids : () -> String {
        private var next = 0
        override fun invoke() = "#${next++}"
    }

    private fun moved(members: List<LauncherItem>, target: DrawerTarget) =
        FolderToDrawer.moved(LauncherModel(items = listOf(folder) + members), "f", target, "Folder", Ids())

    private fun groups(stored: List<DrawerGroup>, members: List<LauncherItem>, target: DrawerTarget) =
        FolderToDrawer.withGroupsAdded(stored, moved(members, target)!!.groups, target)

    @Test
    fun aNameAnotherGroupHasIsKept() {
        val games = DrawerGroup("Games", emptySet(), type = DrawerGroupType.TAB)
        val groups = groups(listOf(games), listOf(app("a", 0)), DrawerTarget.MainList)
        assertEquals(listOf("Games", "Games"), groups.map { it.name })
        assertEquals(games, groups.single { it.id == "Games" })
        assertEquals(setOf("0/p.a/c.a"), groups.single { it.id == "#0" }.members)
    }

    @Test
    fun aDrawerFolderInATabKeepsItsAppsAndIcon() {
        val members = listOf(app("a", 2), shortcut("s", 1), app("w", 0, serial = 10L))
        val groups = groups(listOf(tab), members, DrawerTarget.InTab("Fun"))
        val added = groups.single { it.id == "#0" }
        assertEquals("Games", added.name)
        assertEquals(setOf("0/p.a/c.a", "10/p.w/c.w"), added.members)
        assertEquals(listOf("10/p.w/c.w", "0/p.a/c.a"), added.memberOrder)
        assertEquals(DrawerGroupType.FOLDER, added.type)
        assertEquals(false, added.keepInMain)
        assertEquals("pack", added.iconPack)
        assertEquals("games", added.iconName)
        assertTrue(added.iconRaw)
        assertTrue(TabFolders.keyOf("#0") in groups.single { it.name == "Fun" }.members)
    }

    @Test
    fun aTabHasNoIconAndNoTabHoldsIt() {
        val groups = groups(listOf(tab), listOf(app("a", 0)), DrawerTarget.OwnTab)
        val added = groups.single { it.id == "#0" }
        assertEquals(DrawerGroupType.TAB, added.type)
        assertNull(added.iconPack)
        assertFalse(added.iconRaw)
        assertEquals(tab, groups.single { it.name == "Fun" })
    }

    @Test
    fun aFolderOfAppsLeavesHomeWhole() {
        val model = LauncherModel(items = listOf(folder, app("a", 0), app("b", 1)), pageCount = 2)
        assertTrue(FolderToDrawer.homeAfterMove(model, "f").items.isEmpty())
    }

    @Test
    fun shortcutsStayInTheFolder() {
        val model = LauncherModel(
            items = listOf(folder, app("a", 0), shortcut("s", 1), shortcut("t", 2)), pageCount = 2
        )
        val after = FolderToDrawer.homeAfterMove(model, "f")
        assertEquals(listOf("f", "s", "t"), after.items.map { it.id })
    }

    @Test
    fun aLoneShortcutTakesTheFoldersPlace() {
        val model = LauncherModel(items = listOf(folder, app("a", 0), shortcut("s", 1)), pageCount = 2)
        val left = FolderToDrawer.homeAfterMove(model, "f").items.single()
        assertEquals("s", left.id)
        assertEquals(ContainerType.WORKSPACE, left.container)
        assertEquals(1 to (2 to 3), left.page to (left.cellX to left.cellY))
        assertNull(left.folderId)
    }

    @Test
    fun aFolderOfShortcutsOnlyStays() {
        val model = LauncherModel(items = listOf(folder, shortcut("s", 0), shortcut("t", 1)), pageCount = 2)
        assertSame(model, FolderToDrawer.homeAfterMove(model, "f"))
    }

    @Test
    fun aDrawerFolderPlacedOnHomeWearsItsIcon() {
        val bare = LauncherItem(id = "h", itemType = ItemType.FOLDER, label = "Games")
        val packed = DrawerGroup(
            "Games", emptySet(), type = DrawerGroupType.FOLDER, iconPack = "pack", iconName = "games"
        ).withIconOn(bare)
        assertEquals("pack", packed.customIconPack)
        assertEquals("games", packed.customIconName)
        assertNull(packed.iconBase64)
        assertFalse(packed.iconRaw)
        val photo = DrawerGroup("Games", emptySet(), type = DrawerGroupType.FOLDER, iconBase64 = "png", iconRaw = true)
            .withIconOn(bare)
        assertEquals("png", photo.iconBase64)
        assertNull(photo.customIconName)
        assertTrue(photo.iconRaw)
        assertSame(bare, DrawerGroup("Games", emptySet(), type = DrawerGroupType.FOLDER).withIconOn(bare))
    }

    @Test
    fun anIconSurvivesTheRoundTripToTheDrawerAndBack() {
        val group = groups(emptyList(), listOf(app("a", 0)), DrawerTarget.MainList).single()
        val back = group.withIconOn(LauncherItem(id = "h", itemType = ItemType.FOLDER, label = "Games"))
        assertEquals(folder.customIconPack, back.customIconPack)
        assertEquals(folder.customIconName, back.customIconName)
        assertEquals(folder.iconRaw, back.iconRaw)
    }
}
