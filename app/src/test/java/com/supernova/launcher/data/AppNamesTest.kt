package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

// A language change lists the apps under other names: the icons placed under
// the old ones follow, and nothing else does.
class AppNamesTest {

    private fun app(label: String, user: Long = 0L) = LaunchableApp("com.clock", "com.clock.Main", label, user)

    private fun icon(id: String, label: String, type: ItemType = ItemType.APP, user: Long = 0L) = LauncherItem(
        id = id, itemType = type, container = ContainerType.WORKSPACE,
        label = label, packageName = "com.clock", className = "com.clock.Main", userSerial = user
    )

    private fun labels(model: LauncherModel) = model.items.associate { it.id to it.label }

    @Test
    fun iconsFollowTheAppsName() {
        val model = LauncherModel(
            items = listOf(
                icon("placed", "Clock"),
                icon("own", "Alarm"),
                icon("shortcut", "Clock", ItemType.SHORTCUT),
                icon("work", "Clock", user = 10L)
            ),
            pageCount = 1
        )
        val before = listOf(app("Clock"), app("Clock", 10L))
        val after = AppNames.followed(model, before, listOf(app("Horloge"), app("Clock", 10L)))
        assertEquals(
            mapOf("placed" to "Horloge", "own" to "Alarm", "shortcut" to "Clock", "work" to "Clock"), labels(after)
        )
    }

    @Test
    fun nothingChangesWithoutANewName() {
        val model = LauncherModel(items = listOf(icon("placed", "Clock")), pageCount = 1)
        assertSame(model, AppNames.followed(model, listOf(app("Clock")), listOf(app("Clock"))))
        assertSame(model, AppNames.followed(model, emptyList(), listOf(app("Horloge"))))
        assertSame(model, AppNames.followed(model, listOf(app("Clock")), listOf(app(" "))))
    }
}
