package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Folders inside folders go along both ways between the drawer and the home
// screen (#420).
class NestedFolderCopyTest {

    private class Ids(private val prefix: String) : () -> String {
        private var next = 0
        override fun invoke() = "$prefix${next++}"
    }

    // ---- Drawer to home ----

    private fun drawerApp(name: String) = LaunchableApp("p.$name", "c.$name", name, 0L)

    private fun drawerFolder(name: String, vararg holds: String, icon: String? = null) = DrawerGroup(
        name, holds.mapTo(linkedSetOf()) { if (it.startsWith("/")) TabFolders.keyOf(it.drop(1)) else it },
        type = DrawerGroupType.FOLDER, iconPack = icon?.let { "pack" }, iconName = icon
    )

    // As the drawer's card lists them: folders first, then apps.
    private fun shown(groups: List<DrawerGroup>): (DrawerGroup) -> List<GroupPick> = { group ->
        TabFolders.heldBy(group, groups).map { GroupPick.Folder(it) } +
            group.members.filter { TabFolders.idOf(it) == null }.map { GroupPick.App(drawerApp(it)) }
    }

    private fun placed(groups: List<DrawerGroup>, id: String): List<LauncherItem> {
        val contents = FolderFromDrawer.contents(groups.first { it.id == id }, shown(groups))
        return FolderFromDrawer.items("root", contents, Ids("i"))
    }

    private fun List<LauncherItem>.named(name: String) = single { it.label == name }
    private fun List<LauncherItem>.inside(id: String) =
        NestedFolders.members(this, id).sortedBy { it.rank }.map { it.label }

    @Test
    fun everyLevelOfADrawerFolderIsCopiedInOrder() {
        val groups = listOf(
            drawerFolder("Top", "/Mid", "a", "b"),
            drawerFolder("Mid", "/Deep", "c", icon = "mid"),
            drawerFolder("Deep", "d", "e")
        )
        val items = placed(groups, "Top")
        assertEquals(listOf("Mid", "a", "b"), items.inside("root"))
        assertEquals(listOf("Deep", "c"), items.inside(items.named("Mid").id))
        assertEquals(listOf("d", "e"), items.inside(items.named("Deep").id))
        assertEquals("pack" to "mid", items.named("Mid").run { customIconPack to customIconName })
        assertEquals(items.size, items.map { it.id }.toSet().size)
        assertTrue(items.all { it.container == ContainerType.FOLDER })
        assertEquals("p.d" to "c.d", items.named("d").run { packageName to className })
    }

    @Test
    fun anAppOrFolderHeldTwiceIsCopiedIntoEach() {
        val groups = listOf(
            drawerFolder("Top", "/Left", "/Right", "a"),
            drawerFolder("Left", "/Shared", "a"),
            drawerFolder("Right", "/Shared"),
            drawerFolder("Shared", "s")
        )
        val items = placed(groups, "Top")
        assertEquals(2, items.count { it.label == "a" })
        val shared = items.filter { it.label == "Shared" }
        assertEquals(listOf("Left", "Right"), shared.map { copy -> items.single { it.id == copy.folderId }.label })
        shared.forEach { assertEquals(listOf("s"), items.inside(it.id)) }
    }

    @Test
    fun aLoopEndsAndAFolderWithNothingToShowIsLeftOut() {
        val groups = listOf(
            drawerFolder("Top", "/Back", "/Only", "a"),
            drawerFolder("Back", "/Top", "b"),
            drawerFolder("Only", "/Top"),
            drawerFolder("Empty")
        )
        val items = placed(groups, "Top")
        assertEquals(listOf("Back", "a"), items.inside("root"))
        assertEquals(listOf("b"), items.inside(items.named("Back").id))
        assertTrue(FolderFromDrawer.contents(groups.last(), shown(groups)).isEmpty())
    }

    @Test
    fun aDrawerFolderOfFoldersOnlyIsCopied() {
        val items = placed(listOf(drawerFolder("Top", "/Mid"), drawerFolder("Mid", "a")), "Top")
        assertEquals(listOf("Mid"), items.inside("root"))
        assertEquals(listOf("a"), items.inside(items.named("Mid").id))
    }

    // ---- Home to drawer ----

    private fun folder(id: String, holder: String? = null, rank: Int = 0, icon: String? = null) = LauncherItem(
        id = id, itemType = ItemType.FOLDER,
        container = if (holder == null) ContainerType.WORKSPACE else ContainerType.FOLDER,
        folderId = holder, rank = rank, label = "Folder $id", page = 1, cellX = if (holder == null) 2 else 0,
        iconBase64 = icon
    )

    private fun app(id: String, holder: String, rank: Int = 0) = LauncherItem(
        id = id, itemType = ItemType.APP, container = ContainerType.FOLDER, folderId = holder, rank = rank,
        label = id, packageName = "p.$id", className = "c.$id"
    )

    private fun shortcut(id: String, holder: String, rank: Int = 0) = LauncherItem(
        id = id, itemType = ItemType.SHORTCUT, container = ContainerType.FOLDER, folderId = holder, rank = rank,
        label = id, packageName = "p.$id", shortcutId = "s.$id"
    )

    private fun move(model: LauncherModel, id: String, target: DrawerTarget = DrawerTarget.MainList) =
        FolderToDrawer.moved(model, id, target, "Folder", Ids("#"))

    private fun undone(moved: MovedFolder) =
        ItemRemoval.replaced(moved.home, moved.move.items, cols = 5, rows = 6, dockSlots = 5)

    // O on the page holds a, M and z; M holds b and D; D holds c.
    private val apps = LauncherModel(
        pageCount = 2,
        items = listOf(
            folder("O"), app("a", "O", 0), folder("M", "O", 1, icon = "photo"), app("z", "O", 2),
            app("b", "M", 0), folder("D", "M", 1), app("c", "D")
        )
    )

    @Test
    fun everyLevelOfAHomeFolderMoves() {
        val moved = move(apps, "O")!!
        assertTrue(moved.home.items.isEmpty())
        val (o, m, d) = moved.groups
        assertEquals(listOf("Folder O", "Folder M", "Folder D"), listOf(o, m, d).map { it.name })
        assertTrue(moved.groups.all { it.type == DrawerGroupType.FOLDER && it.keepInMain == false })
        assertEquals(setOf("0/p.a/c.a", "0/p.z/c.z", TabFolders.keyOf(m.id)), o.members)
        assertEquals(setOf("0/p.b/c.b", TabFolders.keyOf(d.id)), m.members)
        assertEquals(setOf("0/p.c/c.c"), d.members)
        assertEquals(listOf("0/p.a/c.a", TabFolders.keyOf(m.id), "0/p.z/c.z"), o.memberOrder)
        assertEquals(listOf("0/p.b/c.b", TabFolders.keyOf(d.id)), m.memberOrder)
        assertEquals("photo", m.iconBase64)
        assertNull(o.iconBase64)
        assertEquals(0, moved.move.leftBehind)
    }

    @Test
    fun onlyTheMovedFolderBecomesTheTab() {
        val moved = move(apps, "O", DrawerTarget.OwnTab)!!
        assertEquals(
            listOf(DrawerGroupType.TAB, DrawerGroupType.FOLDER, DrawerGroupType.FOLDER), moved.groups.map { it.type }
        )
        val folders = moved.groups.drop(1)
        assertTrue(moved.groups.first().memberOrder.isEmpty())
        assertEquals(listOf("Folder M"), TabFolders.inTab(moved.groups.first(), folders).map { it.name })
    }

    @Test
    fun onlyTheMovedFolderGoesInTheTabAndUndoForgetsEveryGroup() {
        val stored = listOf(DrawerGroup("Fun", setOf("0/x/y")), DrawerGroup("Other", setOf("0/q/r")))
        val target = DrawerTarget.InTab("Fun")
        val moved = move(apps, "O", target)!!
        val after = FolderToDrawer.withGroupsAdded(stored, moved.groups, target)
        assertEquals(setOf("0/x/y", TabFolders.keyOf(moved.groups.first().id)), after.first().members)
        assertEquals(stored, FolderToDrawer.withGroupsRemoved(after, moved.move.groupIds))
        // Saved and read back, the groups still hold one another.
        assertEquals(moved.groups, moved.groups.map { DrawerGroup.decode(it.encode()) })
    }

    @Test
    fun aFolderOfFoldersOnlyMovesAndComesBack() {
        val model = LauncherModel(pageCount = 2, items = listOf(folder("O"), folder("M", "O"), app("a", "M")))
        val moved = move(model, "O")!!
        assertEquals(setOf(TabFolders.keyOf(moved.groups[1].id)), moved.groups[0].members)
        assertTrue(moved.home.items.isEmpty())
        assertEquals(model.items.toSet(), undone(moved).items.toSet())
    }

    @Test
    fun shortcutsStayInTheirOwnFolders() {
        // M keeps two shortcuts; D's lone one takes D's place in M.
        val model = apps.copy(
            items = apps.items + shortcut("s", "M", 2) + shortcut("t", "D", 1) + folder("E", "O", 3) + app("e", "E")
        )
        val moved = move(model, "O")!!
        assertEquals(2, moved.move.leftBehind)
        assertEquals(setOf("M", "s", "t"), moved.home.items.map { it.id }.toSet())
        // M is all O had left, so it takes O's cell.
        val m = moved.home.items.first { it.id == "M" }
        assertEquals(ContainerType.WORKSPACE, m.container)
        assertEquals(2 to null, m.cellX to m.folderId)
        assertEquals(listOf("t", "s"), moved.home.items.inside("M"))
        assertEquals(model.items.toSet(), undone(moved).items.toSet())
    }

    @Test
    fun aFolderOfShortcutsInsideIsLeftAsItWas() {
        val model = LauncherModel(
            pageCount = 2,
            items = listOf(folder("O"), app("a", "O"), shortcut("x", "O", 1), folder("M", "O", 2), shortcut("s", "M"))
        )
        val moved = move(model, "O")!!
        assertEquals(1, moved.groups.size)
        assertEquals(setOf("0/p.a/c.a"), moved.groups.single().members)
        assertEquals(model.items.filterNot { it.id == "a" }, moved.home.items)
        assertEquals(model.items.toSet(), undone(moved).items.toSet())
    }

    @Test
    fun aFolderMovedOutOfAnotherLeavesNoEmptyOrLoneOne() {
        // D out of M leaves M one app, which takes its place; Undo brings M back.
        val moved = move(apps, "D")!!
        assertFalse(moved.home.items.any { it.id == "M" || it.id == "D" })
        assertEquals(listOf("a", "b", "z"), moved.home.items.inside("O"))
        assertEquals(apps.items.toSet(), undone(moved).items.toSet())
        // The only thing at every level: they all go.
        val only = LauncherModel(
            pageCount = 2, items = listOf(folder("O"), folder("M", "O"), folder("D", "M"), app("c", "D"))
        )
        val last = move(only, "D")!!
        assertTrue(last.home.items.isEmpty())
        assertEquals(only.items.toSet(), undone(last).items.toSet())
    }

    @Test
    fun nothingMovesWithoutAnApp() {
        val model = LauncherModel(
            items = listOf(folder("O"), folder("M", "O"), shortcut("s", "M"), shortcut("t", "M", 1))
        )
        assertNull(move(model, "O"))
        assertNull(move(model, "gone"))
    }

    @Test
    fun aLoopedModelStillEnds() {
        val model = LauncherModel(items = listOf(folder("O", "M"), folder("M", "O"), app("a", "O"), app("b", "M")))
        assertEquals(2, move(model, "O")!!.groups.size)
    }

    @Test
    fun theRoundTripKeepsEveryLevel() {
        val groups = move(apps, "O")!!.groups
        val named = { key: String -> GroupPick.App(drawerApp(key.substringAfterLast('.'))) }
        val contents = FolderFromDrawer.contents(groups.first()) { group ->
            TabFolders.heldBy(group, groups).map { GroupPick.Folder(it) } +
                group.members.filter { TabFolders.idOf(it) == null }.map(named)
        }
        val items = FolderFromDrawer.items("root", contents, Ids("i"))
        assertEquals(listOf("Folder M", "a", "z"), items.inside("root"))
        assertEquals("photo", items.named("Folder M").iconBase64)
        assertEquals(listOf("Folder D", "b"), items.inside(items.named("Folder M").id))
        assertEquals(listOf("c"), items.inside(items.named("Folder D").id))
    }

    // ---- Hidden labels (#426) ----

    @Test
    fun aHiddenLabelGoesToHome() {
        val groups = listOf(
            drawerFolder("Top", "/Mid", "a"),
            drawerFolder("Mid", "b").copy(hideLabel = true)
        )
        assertTrue(placed(groups, "Top").named("Mid").hideLabel)
        assertFalse(placed(groups, "Top").named("a").hideLabel)
    }

    @Test
    fun aHiddenLabelGoesToTheDrawerButNotOntoATab() {
        val model = LauncherModel(
            items = listOf(
                folder("top").copy(hideLabel = true), app("a", "top"),
                folder("mid", holder = "top", rank = 1).copy(hideLabel = true), app("b", "mid")
            )
        )
        val asFolder = move(model, "top")!!
        assertEquals(listOf(true, true), asFolder.groups.map { it.hideLabel })
        assertTrue(asFolder.move.items.first { it.id == "top" }.hideLabel)
        val asTab = move(model, "top", DrawerTarget.OwnTab)!!
        assertEquals(listOf(false, true), asTab.groups.map { it.hideLabel })
    }
}
