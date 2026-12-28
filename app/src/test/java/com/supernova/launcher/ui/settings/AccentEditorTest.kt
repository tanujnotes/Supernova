package com.supernova.launcher.ui.settings

import android.graphics.Color
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.supernova.launcher.data.LauncherPreferences
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.Pref
import com.supernova.launcher.ui.theme.AccentColor
import com.supernova.launcher.ui.theme.CustomAccent
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccentEditorTest {
    @Test
    fun `custom starts at white and only saving selects it`() {
        val prefs = LauncherPrefs()
        val picker = AccentEditor.picker(prefs)
        assertTrue(picker.isAccent)
        assertEquals("#FFFFFF", picker.current)
        assertNull(CustomAccent.selected(prefs))

        val store = mutablePreferencesOf()
        AccentEditor.writes(Color.WHITE).forEach { it.into(store) }
        val selected = LauncherPreferences.decode(store)
        assertEquals(AccentColor.CUSTOM, selected.accentColor)
        assertEquals(Color.WHITE, CustomAccent.selected(selected))
    }

    @Test
    fun `changing custom RGB survives backup and choosing a preset remembers it`() {
        val store = mutablePreferencesOf()
        AccentEditor.writes(Color.WHITE).forEach { it.into(store) }
        AccentEditor.writes(0xFF18B49D.toInt()).forEach { it.into(store) }
        val backup = Json.encodeToString(LauncherPrefs.serializer(), LauncherPreferences.decode(store))
        val restored = Json.decodeFromString(LauncherPrefs.serializer(), backup)
        assertEquals(0xFF18B49D.toInt(), CustomAccent.selected(restored))

        val after = mutablePreferencesOf()
        LauncherPreferences.writeAll(after, restored)
        Pref.accentColor.write(after, AccentColor.GREEN)
        val green = LauncherPreferences.decode(after)
        assertNull(CustomAccent.selected(green))
        assertEquals("#18B49D", AccentEditor.picker(green).current)
    }

    @Test
    fun `old backups keep their preset and custom is excluded from automatic suggestions`() {
        val prefs = Json.decodeFromString(LauncherPrefs.serializer(), """{"accentColor":"PINK"}""")
        assertEquals(AccentColor.PINK, prefs.accentColor)
        assertNull(CustomAccent.selected(prefs))
        assertFalse(AccentColor.CUSTOM in AccentColor.presets)
        assertEquals(10, AccentColor.presets.size)
    }
}
