package com.supernova.launcher.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
}
