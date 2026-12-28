package com.supernova.launcher.search

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.supernova.launcher.data.BackupPayload
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherPreferences
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.ui.SearchMarks
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomSearchChipTest {
    private val books = CustomSearchChip("Books, \"rare\"", "https://example.org/find/%s?q=%s&lang=en")
    private val maps = CustomSearchChip("Maps", "https://maps.example.org/?q=%s", enabled = false)

    @Test
    fun encodedQueryCannotChangeThePathOrAddParameters() {
        val encoded = "caf%C3%A9%20%2B%2F%3F%26%23%3D%25s"
        assertEquals("https://example.org/find/$encoded?q=$encoded&lang=en", books.url("café +/?&#=%s"))
        assertNull(books.fallbackUrl("test"))
    }

    @Test
    fun onlyHttpsTemplatesWithAFixedHostAreAllowed() {
        listOf(
            "", "https://example.org/search", "http://example.org/?q=%s", "intent://example.org/%s",
            "javascript:alert('%s')", "https:///%s", "https://%s.example.org/", "https://example.org:%s/",
            "https://trusted.example@other.example/%s", "https://host:65536/%s", "https://host/%xx?q=%s",
            "https://invalid host/?q=%s", "https://host/path with spaces/%s"
        ).forEach { assertFalse(it, CustomSearchChip.isValidTemplate(it)) }
        assertTrue(CustomSearchChip.isValidTemplate("https://example.org:8443/?s=%s&tag=foo%20bar"))
    }

    @Test
    fun invalidRestoredEntriesAreSkippedIndividually() {
        val raw = """[{},{"name":"Bad","template":"http://example.org/%s"},
            {"name":" ","template":"https://example.org/%s"},
            {"name":"New","template":"https://example.org/%s","future":true}]"""
        assertEquals(listOf(CustomSearchChip("New", "https://example.org/%s")), CustomSearchChip.decode(raw))
        assertTrue(CustomSearchChip.decode("broken").isEmpty())
        assertTrue(CustomSearchChip.decode("").isEmpty())
    }

    @Test
    fun editsAndDisabledProvidersSurviveBackupAndStoreTogetherWithPresets() {
        val edited = books.copy(name = "My books", template = "https://books.example.org/#%s")
        val custom = listOf(edited, maps, books)
        val prefs = LauncherPrefs(searchChips = "MAPS,GOOGLE", customSearchChips = CustomSearchChip.encode(custom))
        val backup = BackupPayload(exportedAtEpochMs = 1, model = LauncherModel(), prefs = prefs)
        val restored = Json.decodeFromString<BackupPayload>(Json.encodeToString(backup))
        val store = mutablePreferencesOf()
        LauncherPreferences.writeAll(store, restored.prefs)
        val read = LauncherPreferences.decode(store)
        assertEquals(custom, CustomSearchChip.decode(read.customSearchChips))
        assertEquals(listOf(SearchChip.GOOGLE, SearchChip.MAPS, edited, books), SearchMarks.chipsFor(read))
    }

    @Test
    fun customOnlyRowAndRemovalRespectThePresetSelection() {
        val prefs = LauncherPrefs(
            searchChips = "NONE",
            searchWebProvider = WebProvider.BING,
            customSearchChips = CustomSearchChip.encode(listOf(books, maps))
        )
        assertEquals(listOf(books), SearchMarks.chipsFor(prefs))
        assertTrue(SearchMarks.hasProviders(prefs))
        assertFalse(SearchMarks.hasProviders(prefs.copy(customSearchChips = CustomSearchChip.encode(listOf(maps)))))
        assertFalse(SearchMarks.hasProviders(prefs.copy(customSearchChips = CustomSearchChip.encode(emptyList()))))
        assertEquals(SearchChip.defaults, SearchTarget.configured(LauncherPrefs()))
    }
}
