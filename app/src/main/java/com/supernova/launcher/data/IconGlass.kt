package com.supernova.launcher.data

// A Glass setting's stored style (iconGlass, folderGlass, a search bar's
// glass): OFF, or CLEAR with the setting's Frost and Tint beside it. FROSTED
// and SMOKED are the styles from before Frost and Tint, read as those two
// (PaneGlass). A launcher can't read the wallpaper on Android 13+ without
// all-files access, so nothing behind an icon or a bar is blurred.
@kotlinx.serialization.Serializable(with = IconGlass.Names::class)
enum class IconGlass {
    OFF, FROSTED, CLEAR, SMOKED;

    // Its name in the store and in a backup, read back leniently.
    object Names : SettingEnumSerializer<IconGlass>("IconGlass", entries, OFF)

    companion object {
        fun fromName(name: String): IconGlass = Names.parse(name)
    }
}
