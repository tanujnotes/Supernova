package com.supernova.launcher.data

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoreRecoveryTest {
    @get:Rule
    val files = TemporaryFolder()

    @Test
    fun aBrokenNewestSnapshotFallsBackToTheLastReadableOne() = runBlocking {
        val broken = files.newFile("layout-3.json").apply { writeText("{") }
        val good = files.newFile("layout-2.json").apply { writeText("{}") }
        val older = files.newFile("layout-1.json").apply { writeText("{}") }
        val attempts = mutableListOf<String>()

        val restored = StoreRecovery.restoreLatest(listOf(broken, good, older)) { raw ->
            attempts += raw
            kotlinx.serialization.json.Json.parseToJsonElement(raw)
        }

        assertEquals(good, restored)
        assertEquals(listOf("{", "{}"), attempts)
    }

    // #583: a store file lost while files/ survived reads back like this.
    @Test
    fun aStoreWithNothingWrittenIsBlank() {
        assertTrue(StoreRecovery.isBlank(emptyPreferences()))
    }

    // The device profile writes the grid on every start, before recovery
    // looks: that alone isn't a store in use.
    @Test
    fun theDeviceProfileGridAloneStillReadsBlank() {
        val values = mutablePreferencesOf(
            StoreKeys.deviceProfileApplied to true,
            Pref.gridCols.key to 5,
            Pref.gridRows.key to 6
        )
        assertTrue(StoreRecovery.isBlank(values))
    }

    // Reset to default writes an empty layout: that store is in use.
    @Test
    fun aStoredLayoutEvenAnEmptyOneIsNotBlank() {
        assertFalse(StoreRecovery.isBlank(mutablePreferencesOf(StoreKeys.model to "{}")))
    }

    @Test
    fun anyFirstRunFlagIsNotBlank() {
        listOf(StoreKeys.onboardingDone, StoreKeys.homePromptShown, StoreKeys.defaultLayoutSeeded).forEach { key ->
            assertFalse(key.name, StoreRecovery.isBlank(mutablePreferencesOf(key to false)))
        }
    }
}
