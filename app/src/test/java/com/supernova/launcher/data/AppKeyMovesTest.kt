package com.supernova.launcher.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// What the drawer keeps by activity follows an app that swaps its launcher
// activity-alias (#433), and nothing else moves.
class AppKeyMovesTest {

    private fun app(cls: String, user: Long = 0L) = LaunchableApp("com.vault", cls, cls, user)

    private val default = "0/com.vault/Default"
    private val masked = "0/com.vault/Masked"
    private val clock = LaunchableApp("com.clock", "Main", "Clock", 0L)

    @Test
    fun aSwapMovesTheOldKeyToTheNewOne() {
        val moves = AppKeyMoves.moves(listOf(app("Default"), clock), listOf(app("Masked"), clock))
        assertEquals(mapOf(default to masked), moves)
    }

    @Test
    fun onlyASwapMovesAnything() {
        val both = listOf(app("Default"), app("Settings"))
        // An entry dropped while another stays: the remaining one was there
        // all along, so a hidden dropped entry mustn't hide it.
        assertTrue(AppKeyMoves.moves(both, listOf(app("Default"))).isEmpty())
        // Two came at once: which one would be a guess.
        assertTrue(AppKeyMoves.moves(listOf(app("Default")), listOf(app("A"), app("B"))).isEmpty())
        // Gone altogether (being updated, uninstalled, a locked profile).
        assertTrue(AppKeyMoves.moves(listOf(app("Default"), clock), listOf(clock)).isEmpty())
        // No list from before: nothing to tell a swap by.
        assertTrue(AppKeyMoves.moves(emptyList(), listOf(app("Masked"))).isEmpty())
        // Another profile's copy swapping moves only its own key.
        val work = AppKeyMoves.moves(
            listOf(app("Default"), app("Default", 10L)),
            listOf(app("Default"), app("Masked", 10L))
        )
        assertEquals(mapOf("10/com.vault/Default" to "10/com.vault/Masked"), work)
    }

    @Test
    fun hiddenBadgesAndGroupsFollow() {
        val moves = mapOf(default to masked)
        val tab = DrawerGroup(name = "Private", members = setOf(default, "folder:f1", "0/com.clock/Main"))
        val other = DrawerGroup(name = "Tools", members = setOf("0/com.clock/Main"))
        val prefs = mutablePreferencesOf(
            Pref.hiddenApps.key to setOf(default, "0/com.clock/Main"),
            Pref.badgeApps.key to setOf(default),
            Pref.drawerGroups.key to setOf(tab.encode(), other.encode())
        )
        AppKeyMoves.moveSettings(prefs, moves)
        assertEquals(setOf(masked, "0/com.clock/Main"), prefs[Pref.hiddenApps.key])
        assertEquals(setOf(masked), prefs[Pref.badgeApps.key])
        val groups = prefs[Pref.drawerGroups.key].orEmpty()
            .mapNotNull { DrawerGroup.decode(it) }
            .associateBy { it.name }
        assertEquals(setOf(masked, "folder:f1", "0/com.clock/Main"), groups.getValue("Private").members)
        assertEquals(other.members, groups.getValue("Tools").members)
    }

    @Test
    fun theDrawerEditFollowsUnlessTheNewOneHasItsOwn() {
        val moves = mapOf(default to masked)
        val icon = AppOverride(customLabel = "Notes", iconShape = "SQUARE")
        val clockEdit = AppOverride(hideLabel = true)
        val moved = AppKeyMoves.movedOverrides(mapOf(default to icon, "0/com.clock/Main" to clockEdit), moves)
        assertEquals(mapOf(masked to icon, "0/com.clock/Main" to clockEdit), moved)

        val own = AppOverride(customLabel = "Calc")
        assertEquals(mapOf(masked to own), AppKeyMoves.movedOverrides(mapOf(default to icon, masked to own), moves))

        val untouched = mapOf("0/com.clock/Main" to clockEdit)
        assertSame(untouched, AppKeyMoves.movedOverrides(untouched, moves))
    }
}
