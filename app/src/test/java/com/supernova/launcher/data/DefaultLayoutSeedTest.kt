package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DefaultLayoutSeedTest {
    private val first = LauncherItem(id = "first", itemType = ItemType.APP)
    private val next = listOf(first.copy(id = "next", cellX = 3))

    @Test
    fun gridChangesCanReplaceOnlyTheLastLayoutPlanted() {
        val seed = DefaultLayoutSeed()
        val original = seed.plant(LauncherModel(), listOf(first))
        val changed = seed.replant(original, next)
        assertEquals(next, changed.items)
        assertEquals(original, seed.replant(changed, listOf(first)))
    }

    @Test
    fun aRestoredWizardCannotReplaceItemsAfterProcessDeath() {
        val original = DefaultLayoutSeed().plant(LauncherModel(), listOf(first))
        val restarted = DefaultLayoutSeed()
        assertSame(original, restarted.plant(original, next))
        assertSame(original, restarted.replant(original, next))
    }

    @Test
    fun movingRemovingOrReplacingAnItemStopsAReplantAlreadyInFlight() {
        val seed = DefaultLayoutSeed()
        val original = seed.plant(LauncherModel(), listOf(first))
        for (items in listOf(listOf(first.copy(cellY = 2)), emptyList(), listOf(first.copy(id = "restored")))) {
            val edited = original.copy(items = items)
            assertSame(edited, seed.replant(edited, next))
        }
    }
}
