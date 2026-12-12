package com.supernova.launcher.ui

import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.DrawerGroupType
import org.junit.Assert.assertEquals
import org.junit.Test

// The drawer menu's Drawer groups list (#571): tabs in their order, then
// folders in theirs, never the two interleaved by their shared stored order.
class DrawerGroupsPickOrderTest {

    private fun tab(name: String, order: Int) = DrawerGroup(name, emptySet(), order, DrawerGroupType.TAB)
    private fun folder(name: String, order: Int) = DrawerGroup(name, emptySet(), order, DrawerGroupType.FOLDER)

    @Test
    fun tabsComeFirstThenFolders() {
        // As drawerGroups() hands them over: sorted by the shared order.
        val stored = listOf(
            folder("Folder 1", 0),
            tab("Tab 1", 1),
            folder("Folder 2", 2),
            tab("Tab 2", 3),
            tab("Tab 3", 4)
        )
        assertEquals(
            listOf("Tab 1", "Tab 2", "Tab 3", "Folder 1", "Folder 2"),
            DrawerGroupsPick.listed(stored).map { it.name }
        )
    }

    @Test
    fun keepsEachKindsOwnOrder() {
        val stored = listOf(tab("B", 0), folder("Z", 1), tab("A", 2), folder("Y", 3))
        assertEquals(listOf("B", "A", "Z", "Y"), DrawerGroupsPick.listed(stored).map { it.name })
    }

    @Test
    fun onlyOneKind() {
        val folders = listOf(folder("A", 0), folder("B", 1))
        assertEquals(folders, DrawerGroupsPick.listed(folders))
        assertEquals(emptyList<DrawerGroup>(), DrawerGroupsPick.listed(emptyList()))
    }
}
