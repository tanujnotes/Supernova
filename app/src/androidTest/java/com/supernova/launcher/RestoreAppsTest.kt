package com.supernova.launcher

import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.BackupPayload
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherPrefs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeNotNull
import org.junit.Test

class RestoreAppsTest {
    @Test
    fun previewKeepsDisabledAppsButSkipsMissingAppsAndProfiles() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val graph = context.appGraph
        val catalog = graph.catalog
        val disabled = context.packageManager.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
            .firstOrNull { !it.enabled }
        assumeNotNull(disabled)
        val icon = LauncherItem(
            id = "disabled", itemType = ItemType.APP, label = "Disabled",
            packageName = requireNotNull(disabled).packageName, userSerial = catalog.ownSerial
        )
        val model = LauncherModel(items = listOf(
            icon, icon.copy(id = "gone", packageName = "example.absent.package"),
            icon.copy(id = "profile", userSerial = -1)
        ))
        val payload = BackupPayload(exportedAtEpochMs = 0, model = model, prefs = LauncherPrefs())
        val result = graph.repository.importBackup(
            Json.encodeToString(BackupPayload.serializer(), payload),
            catalog::isInstalled, widgetBound = { _, _ -> false }, preview = true
        )
        assertEquals(2, result.droppedMissingApps)
        assertEquals(1, result.restored)
    }
}
