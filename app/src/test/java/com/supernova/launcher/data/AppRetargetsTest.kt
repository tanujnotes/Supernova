package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// An app that switches its launcher activity-alias to change its icon or
// name (#433): its placed icons follow it to the one now on.
class AppRetargetsTest {

    private fun app(cls: String, label: String, user: Long = 0L, pkg: String = "com.vault") =
        LaunchableApp(pkg, cls, label, user)

    private fun icon(
        id: String,
        cls: String,
        label: String,
        container: ContainerType = ContainerType.WORKSPACE,
        user: Long = 0L
    ) = LauncherItem(
        id = id, itemType = ItemType.APP, container = container, label = label,
        packageName = "com.vault", className = cls, userSerial = user
    )

    private val vault = app("com.vault.Default", "Vault")
    private val masked = app("com.vault.Masked", "Calculator")

    @Test
    fun placedIconsFollowTheAliasNowOn() {
        val edit = AppOverride(customLabel = "Mine", iconShape = "SQUARE")
        val model = LauncherModel(
            items = listOf(
                icon("home", "com.vault.Default", "Vault").copy(cellX = 2, cellY = 3, page = 1),
                icon("dock", "com.vault.Default", "Vault", ContainerType.DOCK),
                icon("folder", "com.vault.Default", "Vault", ContainerType.FOLDER).copy(folderId = "f"),
                icon("edited", "com.vault.Default", "Vault").copy(appEdit = edit)
            )
        )
        val after = AppRetargets.followed(model, listOf(vault), listOf(masked))
        after.items.forEach {
            assertEquals(it.id, "com.vault.Masked", it.className)
            assertEquals(it.id, "Calculator", it.label)
        }
        // Its place and its own edit stay.
        assertEquals(listOf(1, 2, 3), after.items[0].let { listOf(it.page, it.cellX, it.cellY) })
        assertEquals("f", after.items[2].folderId)
        assertEquals(edit, after.items[3].appEdit)
    }

    @Test
    fun aNameOfTheIconsOwnStays() {
        val model = LauncherModel(items = listOf(icon("imported", "com.vault.Default", "My files")))
        val after = AppRetargets.followed(model, listOf(vault), listOf(masked))
        assertEquals("com.vault.Masked", after.items.single().className)
        assertEquals("My files", after.items.single().label)
    }

    // Left so by an older version: the old alias isn't in the last list.
    @Test
    fun anIconLeftBehindEarlierIsFixedOnTheNextScan() {
        val model = LauncherModel(items = listOf(icon("home", "com.vault.Default", "Vault")))
        assertTrue(AppRetargets.needed(model, listOf(masked)))
        val after = AppRetargets.followed(model, listOf(masked), listOf(masked))
        assertEquals("com.vault.Masked" to "Calculator", after.items.single().let { it.className to it.label })
    }

    @Test
    fun anAppWithSeveralTakesItsMainActivity() {
        val model = LauncherModel(items = listOf(icon("home", "com.vault.Default", "Vault")))
        val now = listOf(app("com.vault.A", "A"), app("com.vault.B", "B"))
        val after = AppRetargets.followed(model, listOf(vault), now) { pkg, user ->
            if (pkg == "com.vault" && user == 0L) "com.vault.B" else null
        }
        assertEquals("com.vault.B", after.items.single().className)
    }

    @Test
    fun nothingElseMoves() {
        val model = LauncherModel(
            items = listOf(
                icon("listed", "com.vault.Masked", "Calculator"),
                // Not listed at all: being updated, or a locked profile.
                icon("gone", "com.other.Main", "Other").copy(packageName = "com.other"),
                // Another profile's copy, whose app hasn't switched.
                icon("work", "com.vault.Default", "Vault", user = 10L),
                icon("shortcut", "com.vault.Default", "Vault").copy(itemType = ItemType.SHORTCUT)
            )
        )
        val now = listOf(masked, app("com.vault.Default", "Vault", user = 10L))
        assertFalse(AppRetargets.needed(model, now))
        assertSame(model, AppRetargets.followed(model, listOf(vault), now))
    }
}
