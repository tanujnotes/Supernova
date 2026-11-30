package com.supernova.launcher.ui.theme

import android.content.Context
import android.os.Build
import java.nio.ByteBuffer
import java.security.MessageDigest

// Android's own palette as it is now, as one short key: the icons an icon
// pack draws in it have to be drawn again when the key changes.
object SystemColors {

    // Every colour a pack could use, in both dark and light: the key stays
    // the same when only the theme flips, so that alone redraws no icons.
    // Empty before Android 12, which has no palette.
    fun key(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return ""
        val colors = listOf(false, true).flatMap { night ->
            val mode = ThemedColors.inMode(context, night)
            ids.map { id -> runCatching { mode.getColor(id) }.getOrDefault(0) }
        }
        return keyOf(colors)
    }

    // A quick look at the same palette, cheap enough for every style lookup:
    // a colour from the middle of each of its ramps. Empty before Android 12.
    fun sample(context: Context): List<Int> =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            emptyList()
        } else {
            listOf(
                android.R.color.system_accent1_500, android.R.color.system_accent2_500,
                android.R.color.system_accent3_500, android.R.color.system_neutral1_500,
                android.R.color.system_neutral2_500
            ).map(context::getColor)
        }

    internal fun keyOf(colors: List<Int>): String {
        val bytes = ByteBuffer.allocate(colors.size * Int.SIZE_BYTES)
        colors.forEach(bytes::putInt)
        return MessageDigest.getInstance("SHA-256").digest(bytes.array())
            .take(KEY_BYTES).joinToString("") { "%02x".format(it) }
    }

    // Read off this Android's own list, which grows with its versions.
    private val ids: List<Int> by lazy {
        android.R.color::class.java.fields.filter { it.name.startsWith("system_") }
            .mapNotNull { field -> runCatching { field.getInt(null) }.getOrNull() }
            .sorted()
    }

    private const val KEY_BYTES = 8
}

// The colours the icons on screen were drawn in. Each view model keeps its
// own: they share the icon cache, and one that finds it already drawn afresh
// by another still has the old icons on its screen.
internal data class IconLook(val plate: Int, val glyph: Int, val systemColors: String) {

    fun outdates(drawn: IconLook?, themedIcons: Boolean, iconPack: Boolean): Boolean {
        if (drawn == null) return false
        val themedChanged = plate != drawn.plate || glyph != drawn.glyph
        return (themedIcons && themedChanged) || (iconPack && systemColors != drawn.systemColors)
    }
}
