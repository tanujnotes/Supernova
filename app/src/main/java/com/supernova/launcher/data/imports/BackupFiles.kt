package com.supernova.launcher.data.imports

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.annotation.StringRes
import com.supernova.launcher.R
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

// A picked backup file, told apart by what is in it: Super Launcher's own backup
// is a JSON document, another launcher's an archive of its layout database
// and preferences.
internal sealed interface PickedBackup {
    class Own(val json: String) : PickedBackup
    class Other(val layout: ForeignLayout) : PickedBackup
}

// The file is no backup this can read, or too big to be one.
internal class UnreadableBackupException(@param:StringRes val reason: Int) : Exception("unreadable backup")

internal object BackupFiles {

    fun write(context: Context, uri: Uri, payload: String) {
        // Some providers overwrite from the start without truncating in "w" mode.
        val stream = checkNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "can't open the file" }
        stream.bufferedWriter().use { it.write(payload) }
    }

    fun read(context: Context, uri: Uri): PickedBackup {
        // The picker's own provider can refuse a file it listed (one outside
        // the folders it may read): said plainly, with what gets around it.
        val raw = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            ?: throw UnreadableBackupException(R.string.import_cant_open)
        BufferedInputStream(raw).use { stream ->
            stream.mark(ARCHIVE_MARK.size)
            val head = ByteArray(ARCHIVE_MARK.size)
            val read = stream.read(head)
            stream.reset()
            if (read == head.size && head.contentEquals(ARCHIVE_MARK)) {
                val layout = BackupLayouts.layout(archive(context, stream))
                    ?: throw UnreadableBackupException(R.string.import_no_layout)
                return PickedBackup.Other(layout)
            }
            return PickedBackup.Own(bytes(stream, OWN_LIMIT).toString(Charsets.UTF_8))
        }
    }

    // The archive's layout tables, preferences and details. Only those are
    // read: a wallpaper or a screenshot is passed over, and nothing is
    // written under a name the archive chose.
    private fun archive(context: Context, stream: InputStream): BackupContents {
        val dir = File(context.cacheDir, "backup-import-${System.nanoTime()}")
        try {
            check(dir.mkdirs()) { "can't make room to read the file" }
            val parts = Parts(dir)
            ZipInputStream(stream).use { zip ->
                generateSequence { zip.nextEntry }.forEachIndexed { index, entry ->
                    if (index >= ENTRY_LIMIT) throw UnreadableBackupException(R.string.import_too_many_files)
                    if (!entry.isDirectory) parts.take(entry.name.substringAfterLast('/').lowercase(), zip)
                }
            }
            val tables = LinkedHashMap<String, List<Row>>()
            parts.databases.forEach { file -> tables(file).forEach { (name, rows) -> tables.putIfAbsent(name, rows) } }
            return BackupContents(tables, parts.prefs, parts.info, parts.settings)
        } finally {
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
    }

    // What is kept of an archive as its entries go by.
    private class Parts(private val dir: File) {
        val databases = ArrayList<File>()
        val prefs = LinkedHashMap<String, String>()
        var info: ByteArray? = null
        var settings: ByteArray? = null

        fun take(name: String, stream: InputStream) {
            when {
                // A database is named "something.db", or for one of
                // preferences kept as tables, just that.
                (name.endsWith(".db") || name == PREFS_DATABASE) && databases.size < DATABASE_COUNT -> {
                    val file = File(dir, "layout-${databases.size}.db")
                    file.outputStream().use { copy(stream, it, DATABASE_LIMIT) }
                    databases += file
                }
                name.endsWith(".xml") -> prefs += PrefsXml.parse(bytes(stream, SMALL_LIMIT).toString(Charsets.UTF_8))
                name == "info.pb" -> info = bytes(stream, SMALL_LIMIT)
                name.endsWith(".preferences_pb") -> settings = bytes(stream, SMALL_LIMIT)
            }
        }
    }

    // Every layout table of the database, by lowercase name; none for a
    // file that is no database.
    private fun tables(file: File): Map<String, List<Row>> = runCatching {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val names = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor.getString(0) else null }.toList()
            }
            names.map { it.lowercase() }.filter { it in BackupLayouts.TABLES }.associateWith { table ->
                val quoted = table.replace("\"", "\"\"")
                val columns = when (table) {
                    DrawerEdits.APPS, DrawerEdits.ICONS -> drawerColumns(db, table)
                    else -> "*"
                }
                db.rawQuery("SELECT $columns FROM \"$quoted\" LIMIT $ROW_LIMIT", null).use(::rows)
            }
        }
    }.getOrDefault(emptyMap())

    // Skip ordinary app icon caches. Bound both saved layers before they
    // reach CursorWindow so one oversized image cannot lose the layout.
    private fun drawerColumns(db: SQLiteDatabase, table: String): String {
        val columns = db.rawQuery("SELECT * FROM $table LIMIT 0", null).use { cursor ->
            cursor.columnNames.map { it.lowercase() }.toSet()
        }
        val selected = columns.intersect(DRAWER_FIELDS).toMutableList()
        val conditions = buildList {
            if (table == DrawerEdits.APPS) {
                val source = if ("customiconsource" in columns) "customIconSource != ''" else "0"
                val flag = if ("flags" in columns) "(flags & 1) != 0" else "0"
                add("($source OR $flag)")
            }
            if ("adaptivefg" in columns) add("COALESCE(length(adaptivefg), 0) <= $LAYER_LIMIT")
            add("length(icon) <= $LAYER_LIMIT")
        }.joinToString(" AND ")
        if ("icon" in columns) {
            for (layer in listOf("icon", "adaptivefg").filter { it in columns }) {
                selected += "CASE WHEN $conditions THEN $layer END AS $layer"
            }
        }
        return selected.joinToString().ifEmpty { "NULL" }
    }

    private fun rows(cursor: Cursor): List<Row> {
        val columns = cursor.columnNames
        val out = ArrayList<Row>(cursor.count)
        while (cursor.moveToNext()) {
            val values = HashMap<String, Any?>(columns.size)
            columns.forEachIndexed { index, column ->
                values[column] = when (cursor.getType(index)) {
                    Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
                    Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
                    Cursor.FIELD_TYPE_STRING -> cursor.getString(index)
                    Cursor.FIELD_TYPE_BLOB -> cursor.getBlob(index)
                    else -> null
                }
            }
            out += Row(values)
        }
        return out
    }

    private fun bytes(stream: InputStream, limit: Long): ByteArray =
        ByteArrayOutputStream().also { copy(stream, it, limit) }.toByteArray()

    private fun copy(from: InputStream, to: java.io.OutputStream, limit: Long) {
        val buffer = ByteArray(BUFFER)
        var total = 0L
        while (true) {
            val count = from.read(buffer)
            if (count < 0) return
            total += count
            if (total > limit) throw UnreadableBackupException(R.string.import_too_big)
            to.write(buffer, 0, count)
        }
    }

    // A zip archive's first bytes.
    private val ARCHIVE_MARK = "PK\u0003\u0004".toByteArray(Charsets.ISO_8859_1)
    private const val PREFS_DATABASE = "preferences"
    private const val BUFFER = 64 * 1024
    private const val OWN_LIMIT = 64L * 1024 * 1024
    private const val DATABASE_LIMIT = 64L * 1024 * 1024
    private const val SMALL_LIMIT = 8L * 1024 * 1024
    private const val DATABASE_COUNT = 6
    private const val ENTRY_LIMIT = 20_000
    private val DRAWER_FIELDS =
        setOf("_id", "componentname", "profileid", "title", "flags", "customiconsource", "source")
    private const val LAYER_LIMIT = 900 * 1024
    private const val ROW_LIMIT = 10_000
}
