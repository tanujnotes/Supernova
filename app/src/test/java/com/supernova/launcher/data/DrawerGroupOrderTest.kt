package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

// The Drawer groups page: a drag reorders one type's groups or carries one
// to the other kind, and Undo puts a deleted group back.
class DrawerGroupOrderTest {

    private val games = DrawerGroup("Games", setOf("0/a/A"), order = 0)
    private val social = DrawerGroup("Social", setOf("0/b/B"), order = 1, type = DrawerGroupType.FOLDER)
    private val travel = DrawerGroup("Travel", setOf("0/c/C"), order = 2)
    private val tools = DrawerGroup("Tools", setOf("0/d/D"), order = 3, type = DrawerGroupType.FOLDER)
    private val money = DrawerGroup("Money", setOf("0/e/E"), order = 4)
    private val all = listOf(games, social, travel, tools, money)

    private fun names(groups: List<DrawerGroup>, type: DrawerGroupType) =
        DrawerGroupOrder.sorted(groups).filter { it.type == type }.map { it.name }

    @Test
    fun manualOrderSurvivesReopeningWithNestedFoldersAndProfiles() {
        val child = TabFolders.keyOf("Maps, travel")
        val defaults = listOf(child, "0/a/A", "10/a/A")
        val folder = social.copy(members = defaults.toSet(), id = "#social", hideLabel = true)
        val manual = listOf("10/a/A", child, "0/a/A")
        val moved = DrawerGroupOrder.reorderMembers(folder, manual)
        val reopened = requireNotNull(DrawerGroup.decode(moved.encode()))
        assertEquals(folder.copy(memberOrder = manual), reopened)
        assertEquals(manual, DrawerGroupOrder.orderedMembers(reopened, defaults) { it })
    }

    @Test
    fun untouchedFoldersFollowDrawerOrderAndNewMembersFollowRankedOnes() {
        val folder = requireNotNull(DrawerGroup.decode("Tools|a,b,c,d|0|FOLDER|"))
        val defaults = listOf("d", "c", "b", "a")
        assertEquals(defaults, DrawerGroupOrder.orderedMembers(folder, defaults) { it })
        val moved = DrawerGroupOrder.reorderMembers(folder, listOf("b", "gone", "a"))
        assertEquals(folder.members, moved.members)
        assertEquals(listOf("b", "a", "d", "c"), DrawerGroupOrder.orderedMembers(moved, defaults) { it })
    }

    @Test
    fun filteredMembersKeepTheirSlotsAndRemovedKeysAreForgotten() {
        val folder = social.copy(members = setOf("a", "b", "c"), memberOrder = listOf("a", "b", "c"))
        val moved = DrawerGroupOrder.reorderMembers(folder, listOf("c", "a"))
        assertEquals(listOf("c", "b", "a"), moved.memberOrder)
        val edited = moved.copy(members = moved.members - "b")
        assertEquals(listOf("c", "a"), DrawerGroup.decode(edited.encode())?.memberOrder)
    }

    @Test
    fun aDragClaimsASmartFolderAndActivityChangesKeepTheOrder() {
        val folder = social.copy(members = setOf("a", "b"), smart = true)
        val moved = DrawerGroupOrder.reorderMembers(folder, listOf("b", "a"))
        assertFalse(moved.smart)
        val updated = AppKeyMoves.movedGroups(listOf(moved), mapOf("b" to "new")).single()
        assertEquals(listOf("new", "a"), updated.memberOrder)
    }

    @Test
    fun aDragReordersTheTabsAndLeavesTheFoldersInPlace() {
        val moved = DrawerGroupOrder.reordered(all, DrawerGroupType.TAB, listOf("Travel", "Money", "Games"))
        assertEquals(listOf("Travel", "Money", "Games"), names(moved, DrawerGroupType.TAB))
        assertEquals(listOf("Social", "Tools"), names(moved, DrawerGroupType.FOLDER))
        assertEquals(listOf(0, 1, 2, 3, 4), DrawerGroupOrder.sorted(moved).map { it.order })
        assertEquals(setOf("0/c/C"), moved.single { it.name == "Travel" }.members)
    }

    @Test
    fun foldersReorderAmongThemselves() {
        val moved = DrawerGroupOrder.reordered(all, DrawerGroupType.FOLDER, listOf("Tools", "Social"))
        assertEquals(listOf("Tools", "Social"), names(moved, DrawerGroupType.FOLDER))
        assertEquals(listOf("Games", "Travel", "Money"), names(moved, DrawerGroupType.TAB))
    }

    @Test
    fun aGroupTheDragNeverSawFollowsTheNamedOnes() {
        val moved = DrawerGroupOrder.reordered(all, DrawerGroupType.TAB, listOf("Money", "Games", "Gone"))
        assertEquals(listOf("Money", "Games", "Travel"), names(moved, DrawerGroupType.TAB))
    }

    @Test
    fun groupsThatNeverHadAnOrderGetOne() {
        val unordered = listOf(DrawerGroup("B", emptySet()), DrawerGroup("A", emptySet()))
        val moved = DrawerGroupOrder.reordered(unordered, DrawerGroupType.TAB, listOf("B", "A"))
        assertEquals(listOf("B", "A"), names(moved, DrawerGroupType.TAB))
        assertEquals(listOf(0, 1), DrawerGroupOrder.sorted(moved).map { it.order })
    }

    @Test
    fun undoPutsADeletedGroupBackAsTheUsers() {
        val smart = tools.copy(smart = true)
        val before = listOf(games, smart)
        val restored = DrawerGroupOrder.restored(listOf(games), before, "Tools")
        val back = restored.single { it.name == "Tools" }
        assertEquals(smart.members, back.members)
        assertEquals(smart.order, back.order)
        assertFalse(back.smart)
    }

    @Test
    fun undoGivesAFolderItsPlaceInItsTabsBack() {
        val key = TabFolders.keyOf("Social")
        val holder = games.copy(members = games.members + key)
        val before = listOf(holder, social, travel)
        // The delete took the folder and its key; a group made since stays.
        val now = listOf(games, travel, money)
        val restored = DrawerGroupOrder.restored(now, before, "Social")
        assertEquals(games.members + key, restored.single { it.name == "Games" }.members)
        assertEquals(travel, restored.single { it.name == "Travel" })
        assertEquals(money, restored.single { it.name == "Money" })
        assertEquals(4, restored.size)
    }

    @Test
    fun undoChangesNothingWhenTheNameIsTakenOrUnknown() {
        val now = listOf(games, social)
        assertEquals(now, DrawerGroupOrder.restored(now, all, "Social"))
        assertEquals(now, DrawerGroupOrder.restored(now, all, "Nope"))
    }

    @Test
    fun undoBringsBackTheGroupByIdBesideOneOfTheSameName() {
        val twin = DrawerGroup("Social", setOf("x"), type = DrawerGroupType.FOLDER, id = "#twin")
        val holder = games.copy(members = games.members + TabFolders.keyOf("#twin"))
        val restored = DrawerGroupOrder.restored(listOf(games, social), listOf(holder, social, twin), "#twin")
        assertEquals(listOf("Social", "Social"), restored.filter { it.type == DrawerGroupType.FOLDER }.map { it.name })
        assertEquals(holder.members, restored.single { it.id == "Games" }.members)
    }
    private val retype = { group: DrawerGroup, type: DrawerGroupType -> group.copy(type = type, smart = false) }

    @Test
    fun aFolderDraggedIntoTheTabsBecomesATabWhereItWasDropped() {
        val held = social.copy(members = social.members + TabFolders.keyOf("Tools"), smart = true)
        val moved = DrawerGroupOrder.arranged(
            listOf(games, held, travel, tools, money),
            listOf("Games", "Social", "Travel", "Money"),
            listOf("Tools"),
            retype
        )
        assertEquals(listOf("Games", "Social", "Travel", "Money"), names(moved, DrawerGroupType.TAB))
        assertEquals(listOf("Tools"), names(moved, DrawerGroupType.FOLDER))
        val social = moved.single { it.name == "Social" }
        assertFalse(social.smart)
        // The folder it held is now a folder in the tab.
        assertEquals(held.members, social.members)
    }

    @Test
    fun aTabDraggedIntoTheFoldersBecomesAFolder() {
        val moved =
            DrawerGroupOrder.arranged(all, listOf("Games", "Money"), listOf("Travel", "Social", "Tools"), retype)
        assertEquals(listOf("Games", "Money"), names(moved, DrawerGroupType.TAB))
        assertEquals(listOf("Travel", "Social", "Tools"), names(moved, DrawerGroupType.FOLDER))
    }
}
