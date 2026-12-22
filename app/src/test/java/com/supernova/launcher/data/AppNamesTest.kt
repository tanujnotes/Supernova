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
    fun restoresFormerLauncherLabelsInTheCurrentLanguage() {
        val pkg = "com.supernova.launcher"
        val settings = icon("settings", "Supernova Settings").copy(
            packageName = pkg, className = OwnSettings.CLASS_NAME
        )
        val launcher = settings.copy(id = "app", label = "Supernova", className = "$pkg.LauncherActivity")
        val unchanged = listOf(
            settings.copy(id = "renamed", label = "My settings"),
            settings.copy(id = "custom", appEdit = AppOverride(customLabel = "My preferences")),
            settings.copy(id = "other", packageName = "another.app"),
            settings.copy(id = "shortcut", itemType = ItemType.SHORTCUT),
            launcher.copy(id = "customApp", label = "Home")
        )
        val model = LauncherModel(
            items = listOf(launcher, settings, settings.copy(id = "es", label = "Ajustes de Supernova")) + unchanged,
            pageCount = 1
        )
        val restored = AppNames.restored(model, pkg, "Super Launcher", "Super Settings")
        assertEquals("Super Launcher", labels(restored)["app"])
        assertEquals("Super Settings", labels(restored)["settings"])
        assertEquals("Super Settings", labels(restored)["es"])
        assertEquals(unchanged, restored.items.drop(3))
        assertEquals(restored, AppNames.restored(restored, pkg, "Super Launcher", "Super Settings"))
    }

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

    // #610: an older import left folder apps with no name.
    @Test
    fun appIconsWithNoNameTakeTheirAppsName() {
        val model = LauncherModel(
            items = listOf(
                icon("blank", "").copy(container = ContainerType.FOLDER, folderId = "f"),
                icon("space", " "),
                icon("named", "Alarm"),
                icon("shortcut", "", ItemType.SHORTCUT),
                icon("work", "", user = 10L),
                icon("gone", "").copy(packageName = "com.gone")
            ),
            pageCount = 1
        )
        val apps = listOf(app("Clock"))
        assertEquals(2, AppNames.blanks(model, apps))

        val filled = AppNames.filled(model, apps)
        assertEquals(
            mapOf(
                "blank" to "Clock", "space" to "Clock", "named" to "Alarm", "shortcut" to "", "work" to "", "gone" to ""
            ),
            labels(filled)
        )
        assertEquals(0, AppNames.blanks(filled, apps))
        assertSame(filled, AppNames.filled(filled, apps))
        // An app with no name of its own gives none.
        assertSame(model, AppNames.filled(model, listOf(app(""))))
    }
}
