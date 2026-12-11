package com.supernova.launcher.data

// The Glass settings kept as prefs, as PaneGlass reads and edits them: the
// open folder's window (folderGlass, its Frost, Tint and Background blur)
// and the icons (iconGlass, its Frost and Tint). The search bars keep theirs
// in their configs (DesktopSearchBarConfig.glassStored).
object GlassPrefs {

    // The open folder's window, or null while its glass is off.
    fun folder(prefs: LauncherPrefs): PaneGlass? = PaneGlass.of(folderStored(prefs))

    fun folderStored(prefs: LauncherPrefs) =
        PaneGlass.Stored(prefs.folderGlass, prefs.folderGlassFrost, prefs.folderGlassTint)

    // The window's Background blur in percent: none while its glass is off.
    fun folderBlur(prefs: LauncherPrefs): Int = if (folder(prefs) == null) 0 else prefs.folderGlassBlur

    fun folderWrites(stored: PaneGlass.Stored): List<PrefWrite<*>> = listOf(
        PrefWrite(Pref.folderGlass, stored.style),
        PrefWrite(Pref.folderGlassFrost, stored.frost),
        PrefWrite(Pref.folderGlassTint, stored.tint)
    )

    // A change to the window's glass from its settings. Switching it on
    // starts it blurred at half, or fully frosted on a phone that can't
    // blur behind a window (blurs: WindowBlur.isSupported).
    fun folderEditWrites(prefs: LauncherPrefs, stored: PaneGlass.Stored, blurs: Boolean): List<PrefWrite<*>> {
        val turnedOn = prefs.folderGlass == IconGlass.OFF && stored.style != IconGlass.OFF
        return when {
            !turnedOn -> folderWrites(stored)
            blurs -> folderWrites(stored) + PrefWrite(Pref.folderGlassBlur, FOLDER_ON_BLUR)
            else -> folderWrites(stored.copy(frost = PaneGlass.FROST_MAX))
        }
    }

    // The icons' glass, or null while it is off.
    fun icons(prefs: LauncherPrefs): PaneGlass? = PaneGlass.of(iconStored(prefs))

    fun iconStored(prefs: LauncherPrefs) = PaneGlass.Stored(prefs.iconGlass, prefs.iconGlassFrost, prefs.iconGlassTint)

    fun iconWrites(stored: PaneGlass.Stored): List<PrefWrite<*>> = listOf(
        PrefWrite(Pref.iconGlass, stored.style),
        PrefWrite(Pref.iconGlassFrost, stored.frost),
        PrefWrite(Pref.iconGlassTint, stored.tint)
    )

    // Background blur, in percent, as the window's glass is switched on.
    private const val FOLDER_ON_BLUR = 50
}
