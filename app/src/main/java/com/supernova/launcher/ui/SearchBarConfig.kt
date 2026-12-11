package com.supernova.launcher.ui

import com.supernova.launcher.data.IconGlass
import com.supernova.launcher.data.PaneGlass
import com.supernova.launcher.runLogged
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Where the desktop search bar sits. PERSISTENT is the bottom bar that stays
// when the dock is off; TOP is pinned under the status bar on every page.
// WIDGET is declared ahead of its consumer (the workspace-widget placement
// arrives in a later phase) so configs written then decode now; settings
// never offers it yet.
enum class SearchBarPlacement {
    NONE, DOCK_ABOVE, DOCK_BELOW, PERSISTENT, TOP, WIDGET;

    companion object {
        fun fromName(name: String): SearchBarPlacement =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: NONE
    }
}

// The buttons at a search bar's right end (SearchBarButtons), on the home
// bar in the order its config's chips list names them and in the drawer
// field in drawerActionButtons order. An App drawer chip was removed; a
// config still naming it decodes without it.
enum class SearchBarChip {
    VOICE, ASSISTANT, DATE, PLAY_STORE, SETTINGS;

    companion object {
        fun fromName(name: String): SearchBarChip? =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

@Serializable
data class DesktopSearchBarConfig(
    // SearchBarPlacement name; tolerated free-form, unknown decodes as NONE.
    val placement: String = "NONE",
    // Pill corner radius in dp (0..28; 28 on the 56dp bar = full pill).
    val radius: Int = 28,
    // Background opacity 0..1.
    val alpha: Float = 1f,
    // Outline-only rendering: transparent fill, text-colored stroke.
    val wireframe: Boolean = false,
    val shadow: Boolean = false,
    // SearchBarChip names; unknown entries are ignored.
    val chips: List<String> = emptyList(),
    // The left icon used to be a choice; it is always the magnifier now.
    // This and logoMonochrome stay so older configs and backups decode.
    val logo: String = "SEARCH",
    val logoMonochrome: Boolean = true,
    // The "Search" text beside the magnifier. The fresh bar has none.
    val hint: Boolean = true,
    // IconGlass name: the pill as glass, OFF or CLEAR with glassFrost and
    // glassTint beside it (an old FROSTED or SMOKED reads as those two). It
    // takes the place of wireframe and shadow.
    val glass: String = "OFF",
    // How frosted, 0 (clear) to 100 (frosted).
    val glassFrost: Int = 0,
    // The colour over the glass as ARGB hex, its opacity in it; "" = none.
    val glassTint: String = ""
) {
    // Its Glass setting, as PaneGlass reads and edits it.
    val glassStored: PaneGlass.Stored get() = PaneGlass.Stored(IconGlass.fromName(glass), glassFrost, glassTint)

    // The pill's glass, or null while it is off.
    val pane: PaneGlass? get() = PaneGlass.of(glassStored)

    fun withGlass(stored: PaneGlass.Stored) =
        copy(glass = stored.style.name, glassFrost = stored.frost, glassTint = stored.tint)

    // These field defaults are what a config that leaves a field out has
    // always meant, so a bar set up before a field existed keeps its look. A
    // fresh install starts on FRESH instead.
    companion object {
        // Half the bar's height: rounder than this is the same pill.
        const val MAX_RADIUS = 28

        // The bar as a fresh install shows it: under the dock, with a
        // shadow, Voice search on the right and no text.
        val FRESH = DesktopSearchBarConfig(
            placement = SearchBarPlacement.DOCK_BELOW.name,
            shadow = true,
            chips = listOf(SearchBarChip.VOICE.name),
            hint = false
        )
    }
}

@Serializable
data class DrawerSearchBarConfig(
    // Whether the drawer's search field is shown at all. Kept alongside
    // placement for compat; HIDDEN placement and enabled=false mean the same.
    val enabled: Boolean = true,
    // Tapping the drawer field opens the global overlay instead of focusing
    // the local filter.
    val globalOnTap: Boolean = false,
    // DrawerBarPlacement name; "" derives from enabled (TOP or HIDDEN).
    val placement: String = "",
    // Box corner radius in dp; null keeps the stock outlined-box radius.
    // 28 on the 56dp field is a full pill, which is the default look.
    val radius: Int? = 28,
    // Solid filled box instead of the stock outline.
    val filled: Boolean = true,
    // Formerly the start icon's choice and tint; the field always shows the
    // magnifier now. Kept so older configs and backups decode.
    val logo: String = "SEARCH",
    val logoMonochrome: Boolean = true,
    // The "Search" text in the empty field, as the home bar's hint.
    val hint: Boolean = true,
    // IconGlass name: the field as glass, as the home bar's, with its own
    // Frost and Tint. It takes the place of the filled box and the outline.
    val glass: String = "OFF",
    val glassFrost: Int = 0,
    val glassTint: String = ""
) {
    val glassStored: PaneGlass.Stored get() = PaneGlass.Stored(IconGlass.fromName(glass), glassFrost, glassTint)

    val pane: PaneGlass? get() = PaneGlass.of(glassStored)

    fun withGlass(stored: PaneGlass.Stored) =
        copy(glass = stored.style.name, glassFrost = stored.frost, glassTint = stored.tint)

    companion object {
        // Half the field's height: rounder than this is the same pill.
        const val MAX_RADIUS = 28
    }
}

// Where the drawer's search field sits (C7).
enum class DrawerBarPlacement {
    TOP, BOTTOM, HIDDEN;

    companion object {
        fun fromConfig(config: DrawerSearchBarConfig): DrawerBarPlacement {
            entries.firstOrNull { it.name.equals(config.placement, ignoreCase = true) }?.let { return it }
            return if (config.enabled) TOP else HIDDEN
        }
    }
}

// The whole search-bar document behind the searchBarConfig pref. "" decodes to
// the defaults: no desktop bar, and a drawer field that is visible, locally
// filtering, and drawn as a filled pill.
@Serializable
data class SearchBarConfig(
    val desktop: DesktopSearchBarConfig = DesktopSearchBarConfig(),
    val drawer: DrawerSearchBarConfig = DrawerSearchBarConfig()
) {

    fun encode(): String = if (this == DEFAULT) "" else json.encodeToString(serializer(), this)

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

        val DEFAULT = SearchBarConfig()

        fun decode(raw: String): SearchBarConfig =
            if (raw.isBlank()) DEFAULT
            else runLogged("read search bar settings") {
                json.decodeFromString(serializer(), raw)
            }.getOrDefault(DEFAULT)
    }
}
