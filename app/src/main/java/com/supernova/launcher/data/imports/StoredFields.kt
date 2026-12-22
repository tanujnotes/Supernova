package com.supernova.launcher.data.imports

// Preferences a backup keeps as one text of fields, "a:b:{c:d}:e": the
// fields in a fixed order, one holding fields of its own in braces. A whole
// number may be written "#" and hexadecimal.
internal object StoredFields {

    private const val HEX = 16

    // The fields, braces kept, nothing split inside them.
    fun split(text: String): List<String> {
        val out = ArrayList<String>()
        val current = StringBuilder()
        var depth = 0
        text.forEach { ch ->
            when (ch) {
                '{' -> depth++
                '}' -> depth--
            }
            if (ch == ':' && depth == 0) {
                out += current.toString()
                current.clear()
            } else {
                current.append(ch)
            }
        }
        out += current.toString()
        return out
    }

    fun int(field: String?): Int? = field?.trim()?.let { text ->
        if (text.startsWith('#')) text.drop(1).toLongOrNull(HEX)?.toInt() else text.toIntOrNull()
    }

    fun bool(field: String?): Boolean? = field?.trim()?.toBooleanStrictOrNull()

    fun float(field: String?): Float? = field?.trim()?.toFloatOrNull()
}

// The colour scheme preferences, one for the light theme and one for the
// dark: a slot per surface, "{mode:background:...}", some slots left empty,
// one after another. A surface's colour is the background of its slot; one
// left at the scheme's own default is no pick.
internal object ColorSchemePrefs {

    private const val DAY = "color_scheme_day"
    private const val NIGHT = "color_scheme_night"
    private const val BACKGROUND = 1

    // The background as the backup stores it.
    fun background(prefs: Map<String, String>, slot: Int, night: Boolean = false): Long? =
        prefs[if (night) NIGHT else DAY]?.let(StoredFields::split)?.getOrNull(slot)
            ?.trim('{', '}')?.let(StoredFields::split)?.getOrNull(BACKGROUND)?.toLongOrNull()

    fun color(prefs: Map<String, String>, slot: Int, night: Boolean = false, default: Long? = null): ForeignColor? =
        background(prefs, slot, night)?.takeIf { it != default }?.let(FolderLookPrefs::color)
}
