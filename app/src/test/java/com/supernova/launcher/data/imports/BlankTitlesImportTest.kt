package com.supernova.launcher.data.imports

import com.supernova.launcher.data.AppOverride
import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.HiddenLabels
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// #610: a home screen folder whose apps the backup keeps with a blank title.
// Each gets its app's name, so its label shows when the folder opens; only
// a blank name the user gave an icon hides its label, as a Hide label that
// Reset hidden labels finds.
class BlankTitlesImportTest {

    private fun appIntent(component: String) =
        "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;" +
            "launchFlags=0x10200000;component=$component;end"

    private fun favorite(id: Long, type: Int, container: Long, vararg more: Pair<String, Any?>) =
        Row(mapOf("_id" to id, "itemType" to type.toLong(), "container" to container, "zOrder" to 0L) + more)

    // The favorites table as the backup has it: a folder on the home screen
    // holding three apps with blank titles (null, empty, a space), one the
    // user renamed, and one the user gave a blank name; an app on the home
    // screen with its title; and a shortcut the user gave a blank name. A
    // real backup has a name the user blanked as title '' with flag 2 set,
    // and a drag-made folder as a row with title ''.
    private val rows = listOf(
        favorite(1, 2, -100, "screen" to 0L, "cellX" to 0.0, "cellY" to 0.0, "title" to "Social", "novaFlags" to 0L),
        favorite(2, 0, 1, "rank" to 0L, "intent" to appIntent("com.chat/.Main"), "title" to null, "novaFlags" to 0L),
        favorite(3, 0, 1, "rank" to 1L, "intent" to appIntent("com.mail/.Inbox"), "title" to "", "novaFlags" to 0L),
        favorite(4, 0, 1, "rank" to 2L, "intent" to appIntent("com.photos/.Grid"), "title" to " "),
        favorite(5, 0, 1, "rank" to 3L, "intent" to appIntent("com.maps/.Map"), "title" to "Go", "novaFlags" to 2L),
        favorite(6, 0, 1, "rank" to 4L, "intent" to appIntent("com.notes/.Pad"), "title" to "", "novaFlags" to 3L),
        favorite(
            7, 0, -100, "screen" to 0L, "cellX" to 2.0, "cellY" to 0.0,
            "intent" to appIntent("com.clock/.Alarm"), "title" to "Clock", "novaFlags" to 0L
        ),
        favorite(
            8, 1, -100, "screen" to 0L, "cellX" to 3.0, "cellY" to 0.0,
            "intent" to "#Intent;action=android.intent.action.VIEW;data=https://example.com;end",
            "title" to "", "novaFlags" to 2L
        )
    )

    private val names = mapOf(
        "com.chat/com.chat.Main" to "Chat",
        "com.mail/com.mail.Inbox" to "Mail",
        "com.photos/com.photos.Grid" to "Photos",
        "com.maps/com.maps.Map" to "Maps",
        "com.notes/com.notes.Pad" to "Notes",
        "com.clock/com.clock.Alarm" to "Clock app"
    )

    private var nextId = 0
    private val phone = LayoutConverter.Phone(
        appName = { pkg, cls, _ -> names["$pkg/$cls"] },
        newId = { "id${nextId++}" }
    )

    private fun layout() = BackupLayouts.layout(BackupContents(tables = mapOf("favorites" to rows)))!!

    private fun imported() = LayoutConverter.convert(layout(), LauncherPrefs(), phone).items

    @Test
    fun readsWhetherATitleIsTheUsersOwn() {
        val own = layout().items.associate { it.id to it.ownTitle }
        assertEquals(false, own[2])
        assertNull(own[4])
        assertEquals(true, own[5])
        assertEquals(true, own[6])
        assertEquals(true, own[8])
    }

    @Test
    fun folderAppsWithABlankTitleTakeTheirAppsName() {
        val members = imported().filter { it.container == ContainerType.FOLDER }.associateBy { it.packageName }
        assertEquals("Chat", members.getValue("com.chat").label)
        assertEquals("Mail", members.getValue("com.mail").label)
        assertEquals("Photos", members.getValue("com.photos").label)
        listOf("com.chat", "com.mail", "com.photos").forEach { assertNull(members.getValue(it).appEdit) }
    }

    @Test
    fun aNameTheUserGaveStays() {
        val items = imported()
        assertEquals("Go", items.single { it.packageName == "com.maps" }.label)
        assertEquals("Clock", items.single { it.packageName == "com.clock" }.label)
    }

    @Test
    fun aBlankNameTheUserGaveIsAHiddenLabel() {
        val items = imported()
        val notes = items.single { it.packageName == "com.notes" }
        assertEquals("Notes", notes.label)
        assertEquals(AppOverride(hideLabel = true), notes.appEdit)
        val link = items.single { it.intentUri != null }
        assertEquals(AppOverride(hideLabel = true), link.shortcutEdit)

        val model = LauncherModel(items = items)
        assertEquals(HiddenLabels.Count(apps = 1, shortcuts = 1), HiddenLabels.count(model))
        val reset = HiddenLabels.reset(model).items
        assertTrue(reset.none { it.appEdit?.hideLabel == true || it.shortcutEdit?.hideLabel == true })
        assertEquals("Notes", reset.single { it.packageName == "com.notes" }.label)
    }

    @Test
    fun withNoNameForTheAppTheTitleStaysBlank() {
        val unnamed = LayoutConverter.convert(layout(), LauncherPrefs(), LayoutConverter.Phone()).items
        assertEquals("", unnamed.single { it.packageName == "com.chat" }.label)
        assertEquals("Go", unnamed.single { it.packageName == "com.maps" }.label)
    }
}
