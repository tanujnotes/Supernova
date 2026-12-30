package com.supernova.launcher.data.imports

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.Pref

// How icons look in one place (the home pages, the dock, the drawer, an open
// folder) as a backup states it: their size and whether their names show.
internal data class ForeignCells(
    val scale: Float? = null,
    val labels: Boolean? = null,
    // The size follows the home pages' icons.
    val matchDesktop: Boolean? = null
)

// Icon sizes and labels everywhere, and the icon pack (#597). Null where the
// backup says nothing, which keeps the setting Super Launcher has.
internal data class ForeignIconLook(
    val desktop: ForeignCells? = null,
    val dock: ForeignCells? = null,
    val drawer: ForeignCells? = null,
    val folder: ForeignCells? = null,
    // The icon pack's package; "" for the apps' own icons.
    val iconPack: String? = null,
    val normalize: Boolean? = null
)

// Each place kept as one preference, "scale:labels:size:n:shadow:font:
// oneLine:matchDesktop", the scale a fraction; the icon pack as one too,
// "name:KIND:package:...", the kind BUILTIN for the apps' own icons.
internal object IconLookPrefs {

    private const val SCALE_FIELD = 0
    private const val LABELS_FIELD = 1
    private const val MATCH_FIELD = 7
    private const val KIND_FIELD = 1
    private const val PACKAGE_FIELD = 2
    private const val OWN_ICONS = "BUILTIN"
    // A scale above this is a percentage.
    private const val MAX_FRACTION = 4f
    private const val PERCENT = 100f

    fun read(prefs: Map<String, String>): ForeignIconLook? {
        val look = ForeignIconLook(
            desktop = cells(prefs["desktop_cellspecs"]),
            dock = cells(prefs["dock_cellspecs"]),
            drawer = cells(prefs["drawer_cellspecs"]),
            folder = cells(prefs["folder_cellspecs"]),
            iconPack = prefs["theme_icon_pack"]?.let(::pack) ?: prefs["icon_theme"]?.let(::pack),
            normalize = StoredFields.bool(prefs["icon_normalization"])
        )
        return look.takeIf { it != ForeignIconLook() }
    }

    private fun cells(text: String?): ForeignCells? = text?.let(StoredFields::split)?.let { fields ->
        ForeignCells(
            scale = StoredFields.float(fields.getOrNull(SCALE_FIELD))
                ?.let { if (it > MAX_FRACTION) it / PERCENT else it }?.takeIf { it > 0f },
            labels = StoredFields.bool(fields.getOrNull(LABELS_FIELD)),
            matchDesktop = StoredFields.bool(fields.getOrNull(MATCH_FIELD))
        )
    }

    private fun pack(text: String): String? {
        val fields = StoredFields.split(text)
        return when {
            text.isBlank() || fields.getOrNull(KIND_FIELD) == OWN_ICONS -> ""
            else -> fields.getOrNull(PACKAGE_FIELD)?.trim()?.takeIf { it.isNotEmpty() }
        }
    }
}

// The look without an icon pack this phone doesn't have ([hasPack] false),
// which leaves the icons as they are.
internal fun ForeignIconLook.withPacks(hasPack: (String) -> Boolean): ForeignIconLook =
    if (iconPack.isNullOrEmpty() || hasPack(iconPack)) this else copy(iconPack = null)

private fun ForeignCells?.scaleOr(current: Float, home: Float): Float =
    if (this?.matchDesktop == true) home else this?.scale?.let(Pref.iconScale::clamped) ?: current

// The settings with the backup's icon sizes, labels and icon pack in place.
internal fun ForeignIconLook.appliedTo(prefs: LauncherPrefs): LauncherPrefs {
    val home = desktop?.scale?.let(Pref.iconScale::clamped) ?: prefs.iconScale
    return prefs.copy(
        iconScale = home,
        showLabels = desktop?.labels ?: prefs.showLabels,
        dockIconScale = dock.scaleOr(prefs.dockIconScale, home),
        dockMatchDesktop = dock?.matchDesktop ?: prefs.dockMatchDesktop,
        dockLabels = dock?.labels ?: prefs.dockLabels,
        drawerIconScale = drawer.scaleOr(prefs.drawerIconScale, home),
        drawerMatchDesktop = drawer?.matchDesktop ?: prefs.drawerMatchDesktop,
        drawerLabels = drawer?.labels ?: prefs.drawerLabels,
        folderIconScale = folder.scaleOr(prefs.folderIconScale, home),
        folderMatchDesktop = folder?.matchDesktop ?: prefs.folderMatchDesktop,
        folderLabels = folder?.labels ?: prefs.folderLabels,
        iconNormalization = normalize ?: prefs.iconNormalization,
        iconPack = iconPack ?: prefs.iconPack
    )
}
