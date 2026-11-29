package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// A smart-folder regeneration rewrites only the smart groups. A dismissed
// folder - one the user deleted, or one a fresh install left out as too big -
// stays out whichever pass writes last, and the user's own groups are never
// touched, whatever they're called.
class SmartGroupsMergeTest {

    private fun folder(name: String, vararg members: String, order: Int = Int.MAX_VALUE, smart: Boolean = false) =
        DrawerGroup(name, members.toSet(), order, DrawerGroupType.FOLDER, smart)

    private fun merge(stored: List<DrawerGroup>, generated: List<DrawerGroup>, dismissed: Set<String> = emptySet()) =
        LauncherPreferences.withSmartGroups(stored.map { it.encode() }.toSet(), generated, dismissed)
            .mapNotNull(DrawerGroup::decode)
            .associateBy { it.name }

    private val games = folder("Games", "a", "b", "c")
    private val social = folder("Social", "d", "e", "f", "g", "h")

    @Test
    fun theLauncherPassLandingAfterTheWizardsLeavesItsCutOut() {
        // The wizard's fresh-install pass kept Games and dismissed Social; the
        // launcher's own first pass generated both.
        val merged = merge(
            stored = listOf(games.copy(smart = true)),
            generated = listOf(games, social),
            dismissed = setOf("Social")
        )
        assertEquals(setOf("Games"), merged.keys)
        assertTrue(merged.getValue("Games").smart)
    }

    @Test
    fun theWizardPassLandingAfterTheLaunchersReplacesItsFolders() {
        val merged = merge(
            stored = listOf(games.copy(smart = true), social.copy(smart = true)),
            generated = listOf(games),
            dismissed = setOf("Social")
        )
        assertEquals(setOf("Games"), merged.keys)
    }

    @Test
    fun theUsersOwnGroupsStayAsTheyWere() {
        // Named like a generated folder and like a dismissed one: both stay
        // the user's, as they were.
        val mine = folder("Social", "x", order = 0)
        val myGames = folder("Games", "y", "z")
        val work = DrawerGroup("Work", setOf("w"), type = DrawerGroupType.TAB)
        val merged = merge(
            stored = listOf(mine, myGames, work),
            generated = listOf(social, folder("Maps", "a", "b", "c")),
            dismissed = setOf("Games")
        )
        assertEquals(setOf("Social", "Games", "Work", "Maps"), merged.keys)
        assertEquals(mine, merged.getValue("Social"))
        assertEquals(myGames, merged.getValue("Games"))
        assertEquals(work, merged.getValue("Work"))
        assertFalse(merged.getValue("Social").smart)
        assertTrue(merged.getValue("Maps").smart)
    }

    @Test
    fun aMovedSmartFolderKeepsItsPlace() {
        val merged = merge(
            stored = listOf(games.copy(order = 2, smart = true)),
            generated = listOf(games.copy(members = games.members + "n"))
        )
        assertEquals(2, merged.getValue("Games").order)
        assertEquals(setOf("a", "b", "c", "n"), merged.getValue("Games").members)
    }

    @Test
    fun aGeneratedFolderNeverTakesTheIdOfAUserGroup() {
        // A group from before ids, renamed since, still goes by its old name.
        val renamed = folder("Arcade", "y").copy(id = "Games")
        val stored = setOf(renamed.encode())
        val merged = LauncherPreferences.withSmartGroups(stored, listOf(games), emptySet())
            .mapNotNull(DrawerGroup::decode)
        assertEquals(2, merged.map { it.id }.toSet().size)
        assertEquals(renamed, merged.single { it.name == "Arcade" })
        assertTrue(merged.single { it.name == "Games" }.smart)
    }

    // Generated in French: the name is translated, the id stays the key.
    private val jeux = games.copy(name = "Jeux")

    @Test
    fun aDismissedFolderStaysOutInAnotherLanguage() {
        assertTrue(merge(stored = emptyList(), generated = listOf(jeux), dismissed = setOf("Games")).isEmpty())
    }

    @Test
    fun aFolderKeepsItsPlaceAndIdInAnotherLanguage() {
        val stored = listOf(games.copy(smart = true, order = 4))
        val merged = merge(stored, generated = listOf(jeux))
        assertEquals(setOf("Jeux"), merged.keys)
        assertEquals(4, merged.getValue("Jeux").order)
        assertEquals("Games", merged.getValue("Jeux").id)
    }

    @Test
    fun theUsersFolderUnderTheEnglishNameIsNotDoubled() {
        val merged = merge(stored = listOf(folder("Games", "y")), generated = listOf(jeux))
        assertEquals(setOf("Games"), merged.keys)
    }

    @Test
    fun onlySmartFoldersTakeTheNewLanguagesNames() {
        val prefixed = social.copy(smart = true, id = "smart:Social")
        val groups = listOf(games.copy(smart = true, order = 2), prefixed, folder("News", "n"))
        val named = LauncherPreferences.withSmartNames(
            groups, mapOf("Games" to "Jeux", "Social" to "Réseaux", "News" to "Actualités")
        )
        assertEquals(listOf("Jeux", "Réseaux", "News"), named.map { it.name })
        assertEquals(groups.map { it.id }, named.map { it.id })
        assertEquals(groups.map { it.members }, named.map { it.members })
        named.forEach { assertEquals(it, DrawerGroup.decode(it.encode())) }
    }

    @Test
    fun keysAreTheNamesStoresAlreadyHold() {
        assertEquals(
            listOf("Games", "Entertainment", "Photos", "Social", "News", "Travel", "Productivity", "Finance"),
            SmartCategory.entries.map { it.key }
        )
    }
}
