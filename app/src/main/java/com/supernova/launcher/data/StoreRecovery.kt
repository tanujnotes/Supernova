package com.supernova.launcher.data

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.preferences.core.Preferences
import com.supernova.launcher.Diagnostics
import com.supernova.launcher.runLogged
import com.supernova.launcher.widget.SupernovaWidgetHost
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

// A settings store that can't be read (a write cut short, a bad disk) used to
// throw on every read, so the launcher crashed on every start. The store is
// replaced with an empty one instead: its file is kept beside it for a report,
// and the newest automatic backup is restored before anything draws.
// A store that reads back blank, with no layout and no first-run flag, while
// automatic backups survive beside it is restored the same way (#583): only a
// lost store file does that (missing, or emptied to nothing, which DataStore
// reads as empty rather than as corrupt). A fresh install has no automatic
// backups, and clearing the app's data takes them with the store.
object StoreRecovery {
    @Volatile
    private var filesDir: File? = null

    @Volatile
    var corrupted = false
        private set

    // From the application's onCreate, before the store is first read.
    fun install(context: Context) {
        filesDir = context.filesDir
    }

    // DataStore's corruption handler: the unreadable file is about to be
    // replaced.
    fun onCorrupt(failure: CorruptionException) {
        corrupted = true
        Diagnostics.caught("read settings store", failure)
        runLogged("keep unreadable settings store") {
            val dir = File(filesDir ?: return@runLogged, "datastore")
            File(dir, "supernova_store.preferences_pb")
                .copyTo(File(dir, "supernova_store.unreadable"), overwrite = true)
        }
    }

    // After a corrupt store was replaced, or a store found blank: the newest
    // readable automatic backup back in (layout and settings), and the
    // first-run wizard kept away. True when a backup was restored.
    suspend fun recover(
        context: Context,
        repository: LauncherRepository,
        preferences: LauncherPreferences,
        catalog: AppCatalog
    ): Boolean {
        val lost = corrupted || withContext(Dispatchers.IO) {
            isBlank(context.supernovaStore.data.first()) && repository.autoBackups().isNotEmpty()
        }
        if (!lost) return false
        val why = if (corrupted) "settings store unreadable" else "settings store empty"
        val restored = withContext(Dispatchers.IO) {
            val manager = AppWidgetManager.getInstance(context)
            val bound = SupernovaWidgetHost(context, SupernovaWidgetHost.HOST_ID).appWidgetIds.toSet()
            restoreLatest(repository.autoBackups()) { raw ->
                repository.importBackup(
                    raw, catalog::isInstalled,
                    widgetBound = { id, provider ->
                        id in bound && manager.getAppWidgetInfo(id)?.provider?.flattenToString() == provider
                    },
                    snapshotFirst = false
                )
            }
        }
        if (restored != null) {
            corrupted = false
            preferences.markOnboardingComplete()
            Diagnostics.note(why, "Restored ${restored.name}")
        }
        return restored != null
    }

    // Nothing this install ever wrote: no layout (a reset writes an empty
    // one) and none of the first-run flags. The grid the device profile
    // writes on every start doesn't count.
    internal fun isBlank(values: Preferences): Boolean =
        values[StoreKeys.model] == null &&
            values[StoreKeys.onboardingDone] == null &&
            values[StoreKeys.homePromptShown] == null &&
            values[StoreKeys.defaultLayoutSeeded] == null

    internal suspend fun restoreLatest(backups: List<File>, restore: suspend (String) -> Unit): File? =
        backups.firstOrNull { file ->
            runLogged("restore automatic backup ${file.name}") { restore(file.readText()) }.isSuccess
        }
}
