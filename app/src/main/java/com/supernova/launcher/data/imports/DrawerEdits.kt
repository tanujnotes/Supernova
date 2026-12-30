package com.supernova.launcher.data.imports

import com.supernova.launcher.data.AppOverride
import java.util.Locale

// The reference launcher keeps drawer edits separately from placed copies.
internal class DrawerEdits private constructor(private val entries: List<Entry>) {
    private class Entry(
        val component: Pair<String, String>,
        val serial: Long,
        val title: String?,
        val icon: Icon?
    )

    private class Icon(
        val source: String?,
        val image: ByteArray?,
        val foreground: ByteArray?
    ) {
        fun appliedTo(base: AppOverride, phone: LayoutConverter.Phone): AppOverride {
            val pack = source?.let { DRAWABLE.matchEntire(it) }?.destructured
            if (pack != null) {
                val (pkg, name) = pack
                if (phone.hasPackDrawable(pkg, name)) {
                    return base.copy(iconPackPackage = pkg, iconDrawableName = name, iconBase64 = null)
                }
            }
            // The saved picture also works when the pack is no longer installed.
            // Never open a URI from the archive.
            val picture = when {
                image == null -> null
                foreground != null -> phone.encodeAdaptiveIcon(image, foreground)
                else -> phone.encodeIcon(image)
            }
            return if (picture == null) base else {
                base.copy(iconPackPackage = null, iconDrawableName = null, iconBase64 = picture)
            }
        }
    }

    fun merged(stored: Map<String, AppOverride>, phone: LayoutConverter.Phone): Map<String, AppOverride> {
        val result = stored.toMutableMap()
        for (entry in entries) {
            val (pkg, cls) = entry.component
            // Require the exact drawer entry. A package can have several launcher
            // activities, each with different edits in each profile.
            val original = phone.appName(pkg, cls, entry.serial) ?: continue
            val key = "${entry.serial}/$pkg/$cls"
            val current = result[key] ?: AppOverride()
            val named = when (entry.title) {
                null, original -> current
                "" -> current.copy(hideLabel = true)
                else -> current.copy(customLabel = entry.title, hideLabel = false)
            }
            val updated = entry.icon?.appliedTo(named, phone) ?: named
            if (updated != current) result[key] = updated
        }
        return result
    }

    companion object {
        const val APPS = "allapps"
        const val ICONS = "customicons"
        private const val CUSTOM_ICON = 1L
        private const val CUSTOM_TITLE = 2L
        private val DRAWABLE = Regex("""android\.resource://([\w.]+)/drawable/(\w+)""")

        fun read(contents: BackupContents): DrawerEdits? {
            val apps = contents.tables[APPS] ?: return null
            val pictures = contents.tables[ICONS].orEmpty().mapNotNull { row ->
                row.long("_id")?.let { it to row }
            }.toMap()
            // Some versions only fill in title for renamed apps, others cache
            // every label. A cached translation is not a rename.
            val language = contents.prefs["allapps_locale"]?.substringBefore('_')?.substringBefore('-')
            val useTitles = apps.any { it.text("title") == null } ||
                language.isNullOrBlank() || language == Locale.getDefault().language
            val edits = apps.mapNotNull { row ->
                val component = IntentText.component(row.text("componentName")) ?: return@mapNotNull null
                val flags = row.long("flags") ?: 0L
                val title = row.text("title")?.trim()?.takeIf {
                    flags and CUSTOM_TITLE != 0L || (useTitles && it.isNotEmpty())
                }
                val icon = icon(row, flags, pictures)
                if (title == null && icon == null) return@mapNotNull null
                Entry(component, BackupLayouts.userSerial(row.long("profileId")), title, icon)
            }
            return edits.takeIf { it.isNotEmpty() }?.let(::DrawerEdits)
        }

        private fun icon(row: Row, flags: Long, pictures: Map<Long, Row>): Icon? {
            val source = row.text("customIconSource")?.takeIf { it.isNotBlank() }
            // allapps.icon alone is an ordinary cached app icon.
            if (source == null && flags and CUSTOM_ICON == 0L) return null
            val id = source?.substringAfterLast("/customIcons/", "")?.toLongOrNull()
            val linked = id?.let(pictures::get)
            val picture = linked?.takeIf { it.blob("icon") != null } ?: row
            return Icon(linked?.text("source") ?: source, picture.blob("icon"), picture.blob("adaptivefg"))
        }
    }
}
