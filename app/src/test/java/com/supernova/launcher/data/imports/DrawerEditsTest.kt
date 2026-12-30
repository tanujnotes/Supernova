package com.supernova.launcher.data.imports

import com.supernova.launcher.data.AppOverride
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherPrefs
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DrawerEditsTest {
    private val owner = "0/mail/mail.Main"
    private val work = "12/mail/mail.Main"
    private val selected = "android.resource://com.pack.lines/drawable/ic_letter"
    private val link = "icontheme_content_table://settings/customIcons/37"
    private val phone = LayoutConverter.Phone(
        appName = { pkg, cls, serial ->
            "Mail".takeIf { pkg == "mail" && cls == "mail.Main" && serial in listOf(0L, 12L) }
        },
        hasPackDrawable = { pkg, name -> pkg == "com.pack.lines" && name == "ic_letter" },
        encodeIcon = { it.firstOrNull()?.let { byte -> "picture-$byte" } },
        encodeAdaptiveIcon = { image, fg -> "layers-${image.first()}-${fg.first()}" }
    )

    private fun app(vararg fields: Pair<String, Any?>) = Row(
        mapOf("componentName" to "mail/.Main", "profileId" to -1L, "flags" to 0L) + fields
    )

    private fun merged(
        vararg apps: Row,
        pictures: List<Row> = emptyList(),
        stored: Map<String, AppOverride> = emptyMap(),
        prefs: Map<String, String> = emptyMap()
    ): Map<String, AppOverride> {
        val contents = BackupContents(
            mapOf("favorites" to emptyList(), "allapps" to apps.toList(), "customicons" to pictures), prefs
        )
        val layout = checkNotNull(BackupLayouts.layout(contents))
        return layout.drawerEdits?.merged(stored, phone) ?: stored
    }

    @Test
    fun previewKeepsTheDrawerAndConfirmedEditsSurviveSaving() {
        val placed = Row(
            mapOf(
                "_id" to 1, "itemType" to 0, "container" to -100,
                "intent" to "#Intent;component=mail/.Main;end", "title" to "Placed"
            )
        )
        val drawer = app("title" to "Drawer", "customIconSource" to link)
        val icon = Row(mapOf("_id" to 37, "icon" to byteArrayOf(5)))
        val tables = mapOf("favorites" to listOf(placed), "allapps" to listOf(drawer), "customicons" to listOf(icon))
        val layout = checkNotNull(BackupLayouts.layout(BackupContents(tables)))
        val result = LayoutConverter.convert(layout, LauncherPrefs(), phone)
        val before = mapOf(work to AppOverride(customLabel = "Work"))
        val current = LauncherModel(appOverrides = before)
        val preview = result.model(current, layout.drawerEdits, phone, preview = true)
        assertEquals(before, preview.appOverrides)
        val model = result.model(current, layout.drawerEdits, phone, preview = false)
        val saved = Json.decodeFromString<LauncherModel>(Json.encodeToString(LauncherModel.serializer(), model))
        assertEquals("Placed", saved.items.single().label)
        val expected = before + (owner to AppOverride(customLabel = "Drawer", iconBase64 = "picture-5"))
        assertEquals(expected, saved.appOverrides)
        assertEquals(before, current.appOverrides)
    }

    @Test
    fun namesAreScopedToTheActivityAndProfile() {
        val before = mapOf(
            owner to AppOverride(customLabel = "Personal"),
            work to AppOverride(iconBase64 = "photo", hideLabel = true),
            "0/maps/maps.Main" to AppOverride(customLabel = "Routes")
        )
        val after = merged(
            app("profileId" to 12, "title" to "Inbox"),
            app("profileId" to 13, "title" to "Absent profile"),
            app("componentName" to "mail/.Other", "title" to "Absent activity"),
            app("componentName" to "gone/.Main", "title" to "Absent package"),
            stored = before
        )
        assertEquals(before + (work to AppOverride(customLabel = "Inbox", iconBase64 = "photo")), after)
        assertTrue(before.getValue(work).hideLabel)
    }

    @Test
    fun cachedNamesAndIconsLeaveExistingEditsAlone() {
        val before = mapOf(owner to AppOverride(customLabel = "Inbox", iconBase64 = "picked"))
        val otherLanguage = if (Locale.getDefault().language == "de") "fr_FR" else "de_DE"
        assertEquals(before, merged(app("title" to "Mail", "icon" to byteArrayOf(1)), stored = before))
        assertEquals(before, merged(app("title" to "", "icon" to byteArrayOf(1)), stored = before))
        val prefs = mapOf("allapps_locale" to otherLanguage)
        assertEquals(before, merged(app("title" to "Cached name"), prefs = prefs, stored = before))
        val renamed = merged(app("title" to "Chosen", "flags" to 2), prefs = prefs)
        assertEquals("Chosen", renamed.getValue(owner).customLabel)
        assertTrue(merged(app("title" to "", "flags" to 2)).getValue(owner).hideLabel)
    }

    @Test
    fun installedPackBeatsTheImageAndKeepsUnrelatedEdits() {
        val row = app("customIconSource" to link, "icon" to byteArrayOf(1))
        val picture = Row(mapOf("_id" to 37, "source" to selected, "icon" to byteArrayOf(2)))
        val before = AppOverride(customLabel = "Inbox", iconBase64 = "old", iconShape = "CIRCLE")
        val after = merged(row, pictures = listOf(picture), stored = mapOf(owner to before)).getValue(owner)
        assertEquals(
            before.copy(iconPackPackage = "com.pack.lines", iconDrawableName = "ic_letter", iconBase64 = null),
            after
        )
        assertEquals(after.iconDrawableName, merged(app("customIconSource" to selected))[owner]?.iconDrawableName)
    }

    @Test
    fun missingPackUsesSavedLayersAndReplacesOnlyTheOldIcon() {
        val row = app("customIconSource" to link, "icon" to byteArrayOf(1))
        val picture = Row(
            mapOf(
                "_id" to 37, "source" to selected.replace("ic_letter", "missing"),
                "icon" to byteArrayOf(2), "adaptivefg" to byteArrayOf(3)
            )
        )
        val stored = mapOf(owner to AppOverride(hideLabel = true, iconPackPackage = "old", iconDrawableName = "old"))
        val after = merged(row, pictures = listOf(picture), stored = stored).getValue(owner)
        assertEquals(AppOverride(hideLabel = true, iconBase64 = "layers-2-3"), after)
        assertEquals("picture-1", merged(row).getValue(owner).iconBase64)
        assertEquals("picture-4", merged(app("flags" to 1, "icon" to byteArrayOf(4))).getValue(owner).iconBase64)
    }

    @Test
    fun unreadableIconDoesNotLoseTheRenameOrReplaceExistingArtwork() {
        val row = app("customIconSource" to link, "title" to "Post", "icon" to byteArrayOf())
        val before = mapOf(owner to AppOverride(iconBase64 = "mine"))
        assertEquals(AppOverride(customLabel = "Post", iconBase64 = "mine"), merged(row, stored = before)[owner])
        assertFalse(merged(app("customIconSource" to "content://external/picture")).containsKey(owner))
        assertNull(merged(app("icon" to byteArrayOf(1)))[owner])
    }
}
