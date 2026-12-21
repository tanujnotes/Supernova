package com.supernova.launcher.ui

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.R
import com.supernova.launcher.data.imports.PickedBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// Backup export and import through the system file picker, for every screen
// that offers them (Settings, the first-run wizard). A field of the activity,
// so both pickers are registered before it starts.
// An import takes Super Launcher's own backup or another launcher's backup file,
// told apart by what is inside.
//
// Export and a confirmed restore finish across recreation. Preview belongs to
// the screen that shows it. All file access takes place off the main thread,
// since opening a file in a cloud provider can start a download.
class BackupTransfer(
    private val activity: ComponentActivity,
    private val viewModel: () -> LauncherViewModel,
    // Once a backup has been restored, seen through like the restore itself:
    // what has to land with it even if the screen goes.
    private val onRestored: suspend () -> Unit = {},
    // After a backup has been restored, with the activity still alive.
    private val onImported: () -> Unit = {}
) {
    private val exportLauncher =
        activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) export(uri)
        }

    private val importLauncher =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) import(uri)
        }

    fun pickExportFile() = exportLauncher.launch(exportFileName())

    // SuperLauncher_v0.2.5_2026-11-20_19-05-42.json: the version that wrote it
    // and a readable local time, where it ended in a raw millisecond count
    // (#296). No colons: some file providers refuse them.
    private fun exportFileName(): String {
        val version = runCatching {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        }.getOrNull().orEmpty()
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", java.util.Locale.ROOT)
            .format(java.util.Date())
        return if (version.isEmpty()) "SuperLauncher_$stamp.json" else "SuperLauncher_${version}_$stamp.json"
    }

    // Any file: another launcher's backup has an extension of its own, which
    // the picker knows no type for.
    fun pickImportFile() = importLauncher.launch(arrayOf("*/*"))

    private fun export(uri: Uri) {
        val app = activity.applicationContext
        activity.lifecycleScope.launch {
            val outcome = withContext(NonCancellable) {
                runCatching {
                    val payload = viewModel().exportBackup()
                    withContext(Dispatchers.IO) {
                        val stream = checkNotNull(app.contentResolver.openOutputStream(uri)) { "can't open the file" }
                        stream.bufferedWriter().use { it.write(payload) }
                    }
                }
            }
            outcome.onSuccess {
                Toast.makeText(app, R.string.backup_exported, Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(
                    app, app.getString(R.string.backup_export_failed, it.reason(app)), Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // The file is read before anything changes, so an unreadable one fails
    // here; a readable one is confirmed, since it replaces the layout (and,
    // for Super Launcher's own, every setting).
    private fun import(uri: Uri) = preview {
        viewModel().readBackupFile(uri) to displayName(uri)
    }

    fun pickAutomaticBackup(file: File, name: String) = preview {
        PickedBackup.Own(file.readText()) to name
    }

    private fun preview(read: suspend () -> Pair<PickedBackup, String?>) {
        val app = activity.applicationContext
        activity.lifecycleScope.launch {
            val preview = withContext(Dispatchers.IO) {
                com.supernova.launcher.runLogged("preview backup") {
                    val (picked, name) = read()
                    val result = viewModel().importPicked(picked, preview = true)
                    Triple(picked, name, result.summary(app.resources, preview = true))
                }
            }
            preview.onFailure {
                Toast.makeText(
                    app, app.getString(R.string.backup_import_failed, it.reason(app)), Toast.LENGTH_LONG
                ).show()
            }
            val (picked, name, summary) = preview.getOrNull() ?: return@launch
            if (activity.isFinishing || activity.isDestroyed) return@launch
            val effect = activity.getString(
                if (picked is PickedBackup.Own) R.string.import_confirm_own else R.string.import_confirm_other_look
            )
            val message = listOfNotNull(name, effect, summary).joinToString("\n\n")
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.restore_backup_q)
                .setMessage(message)
                .setPositiveButton(R.string.restore) { _, _ -> restore(picked) }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        activity.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun restore(picked: PickedBackup) {
        val app = activity.applicationContext
        activity.lifecycleScope.launch {
            val outcome = withContext(NonCancellable) {
                runCatching {
                    viewModel().importPicked(picked).also { onRestored() }
                }
            }
            outcome.onSuccess { result ->
                Toast.makeText(app, result.summary(app.resources), Toast.LENGTH_LONG).show()
                if (!activity.isDestroyed) onImported()
            }.onFailure {
                Toast.makeText(
                    app, app.getString(R.string.backup_import_failed, it.reason(app)), Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
