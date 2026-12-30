package com.supernova.launcher.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import com.supernova.launcher.data.LabelOrder
import java.io.File
import java.security.MessageDigest

internal object CustomFonts {
    private const val MAX_BYTES = 32 * 1024 * 1024
    private const val DIGEST_LENGTH = 64
    private const val CACHE_SIZE = 8
    private const val MAX_NAME = 64
    private const val TRUE_TYPE = 0x00010000
    private const val APPLE_TRUE_TYPE = 0x74727565
    private const val OPEN_TYPE = 0x4f54544f
    private val keyPattern = Regex("[a-f0-9]{$DIGEST_LENGTH}_[^/]{1,$MAX_NAME}")
    private val cache = LruCache<String, Typeface>(CACHE_SIZE)

    private fun directory(context: Context) = File(context.filesDir, "label-fonts")

    fun list(context: Context) = directory(context).list().orEmpty()
        .filter(keyPattern::matches).sortedWith(LabelOrder.by(label = ::name))

    fun name(key: String) = key.substringAfter('_')

    // A restored preference can refer to a missing file or contain untrusted text.
    fun load(context: Context, key: String): Typeface? {
        if (key.length <= DIGEST_LENGTH) return null
        return cache.get(key) ?: key.takeIf(keyPattern::matches)?.let {
            val file = File(directory(context), it)
            runCatching { Typeface.Builder(file).build() }.getOrNull()?.also { face -> cache.put(key, face) }
        }
    }

    private fun copy(input: java.io.InputStream, temp: File, digest: MessageDigest) {
        temp.outputStream().use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_BYTES)
                digest.update(buffer, 0, count)
                output.write(buffer, 0, count)
            }
        }
    }

    // Copy while the picker grant is valid. Only publish a complete, usable font.
    fun import(context: Context, uri: Uri): String {
        val resolver = context.contentResolver
        val column = OpenableColumns.DISPLAY_NAME
        val title = resolver.query(uri, arrayOf(column), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        val label = title.substringAfterLast('/').substringBeforeLast('.')
            .filterNot(Char::isISOControl).trim().take(MAX_NAME).ifEmpty { "Font" }
        val dir = directory(context).apply { mkdirs() }
        val temp = File.createTempFile("import", ".tmp", dir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            requireNotNull(resolver.openInputStream(uri)).use { copy(it, temp, digest) }
            val signature = temp.inputStream().use { java.io.DataInputStream(it).readInt() }
            require(signature == TRUE_TYPE || signature == OPEN_TYPE || signature == APPLE_TRUE_TYPE)
            val face = requireNotNull(Typeface.Builder(temp).build())
            val key = digest.digest().joinToString("") { "%02x".format(it) } + "_" + label
            check(temp.renameTo(File(dir, key)))
            cache.put(key, face)
            return key
        } finally {
            temp.delete()
        }
    }
}
