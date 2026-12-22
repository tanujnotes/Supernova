package com.supernova.launcher.gesture

enum class Gesture {
    SWIPE_UP,
    SWIPE_DOWN,
    DOUBLE_TAP,
    PINCH_IN,
    PINCH_OUT,
    TWO_FINGER_SWIPE_UP,
    TWO_FINGER_SWIPE_DOWN,
    // Fire only when the workspace can't scroll further that way (edge page,
    // infinite scroll off) so page swipes keep working.
    SWIPE_LEFT,
    SWIPE_RIGHT,
    // A second tap that turns into a swipe within the double-tap window.
    DOUBLE_TAP_SWIPE_UP,
    DOUBLE_TAP_SWIPE_DOWN,
    // Two pointers rotating around their midpoint without pinching.
    TWO_FINGER_ROTATE_CW,
    TWO_FINGER_ROTATE_CCW;

    companion object {
        fun fromName(name: String): Gesture? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

enum class GestureAction {
    NONE,
    OPEN_DRAWER,
    EXPAND_NOTIFICATIONS,
    OPEN_SETTINGS,
    LOCK_SCREEN,
    DEFAULT_PAGE,
    OPEN_SEARCH,
    RECENTS,
    QUICK_SETTINGS,
    ASSISTANT,
    LAUNCH_APP,
    LAUNCH_SHORTCUT,
    // An app inside the folder whose icon was swiped, by position in the
    // folder's own order. Payload = 0-based index; with none, the first.
    // Only offered on a placed folder's swipe rows, where the folder is the
    // icon the finger is on, so a home gesture has nothing to open.
    LAUNCH_FOLDER_ITEM,
    TOGGLE_STATUS_BAR,
    TOGGLE_DOCK,
    // Payload = 0-based page index.
    JUMP_TO_PAGE,
    DESKTOP_PREVIEWS,
    // Opens the feed page pane (phase 7); a toast points to Settings while
    // the feed master toggle is off.
    OPEN_FEED,
    // Fire-and-forget voice search / voice assistant.
    VOICE_SEARCH,

    // The private space's apps in a folder card over the home screen,
    // unlocking the space first when it is locked (#75).
    PRIVATE_SPACE,

    // An intent an app's own shortcut screen made (the Shortcuts tab: a
    // direct dial, a Maps route). Payload = the intent's URI.
    LAUNCH_INTENT,

    // Re-runs a saved query in the search overlay. The payload is the query
    // itself, so this only ever comes from a pinned recent search - never from
    // the gesture pickers, which have no query to offer.
    SEARCH_QUERY;

    // Actions that mean nothing without a target.
    val needsPayload: Boolean
        get() = this == LAUNCH_APP || this == LAUNCH_SHORTCUT || this == JUMP_TO_PAGE ||
            this == SEARCH_QUERY || this == LAUNCH_INTENT

    companion object {
        fun fromName(name: String): GestureAction =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: NONE
    }
}

// The home-button re-press action. Stored in the homeButtonAction pref as a
// gesture's binding is, without the gesture: a GestureAction name, with the
// target of an app or shortcut to open after it (#394); "" derives from the legacy homeSearch boolean so
// pre-phase-4 configurations keep behaving identically.
object HomeButtonAction {

    // The launcher actions its picker offers: all of the gestures' own, the
    // first four leading as before (#504), as the reference launcher's list
    // does. Lock screen, recents and quick settings prompt for the
    // accessibility service as a gesture does (#586, #592). A Home press
    // that closes recents or the shade doesn't run the action again: the
    // launcher was stopped or had lost focus, so it isn't a press on home.
    // Nothing, the apps and their shortcuts are the picker's own.
    val choices: List<GestureAction> = run {
        val first = listOf(
            GestureAction.OPEN_SEARCH,
            GestureAction.OPEN_DRAWER,
            GestureAction.EXPAND_NOTIFICATIONS,
            GestureAction.DEFAULT_PAGE
        )
        first + GestureDefaults.pickerActions.filterNot { it in first }
    }

    fun effective(homeButtonAction: String, homeSearch: Boolean): GestureBinding =
        if (homeButtonAction.isEmpty()) {
            GestureBinding(if (homeSearch) GestureAction.OPEN_SEARCH else GestureAction.NONE)
        } else {
            GestureDefaults.decodeBinding(homeButtonAction)
        }
}

// A bound action plus its target, if any. Payload is "pkg/cls@userSerial" for
// LAUNCH_APP, or "pkg|shortcutId@userSerial" for LAUNCH_SHORTCUT.
data class GestureBinding(
    val action: GestureAction,
    val payload: String? = null,
    val label: String? = null
)

object GestureDefaults {
    val bindings: Map<Gesture, GestureBinding> = mapOf(
        Gesture.SWIPE_UP to GestureBinding(GestureAction.OPEN_DRAWER),
        Gesture.SWIPE_DOWN to GestureBinding(GestureAction.EXPAND_NOTIFICATIONS),
        Gesture.DOUBLE_TAP to GestureBinding(GestureAction.NONE),
        Gesture.PINCH_IN to GestureBinding(GestureAction.NONE),
        Gesture.PINCH_OUT to GestureBinding(GestureAction.NONE),
        Gesture.TWO_FINGER_SWIPE_UP to GestureBinding(GestureAction.NONE),
        Gesture.TWO_FINGER_SWIPE_DOWN to GestureBinding(GestureAction.NONE),
        Gesture.SWIPE_LEFT to GestureBinding(GestureAction.NONE),
        Gesture.SWIPE_RIGHT to GestureBinding(GestureAction.NONE),
        Gesture.DOUBLE_TAP_SWIPE_UP to GestureBinding(GestureAction.NONE),
        Gesture.DOUBLE_TAP_SWIPE_DOWN to GestureBinding(GestureAction.NONE),
        Gesture.TWO_FINGER_ROTATE_CW to GestureBinding(GestureAction.NONE),
        Gesture.TWO_FINGER_ROTATE_CCW to GestureBinding(GestureAction.NONE)
    )

    // Persisted as "GESTURE:ACTION" or "GESTURE:ACTION:payload:label" so the
    // whole map lives in one preference entry. Two-segment entries written
    // before payloads existed still decode; a payload-needing action without
    // one degrades to NONE.
    fun decode(stored: Set<String>): Map<Gesture, GestureBinding> {
        val parsed = stored.mapNotNull { entry ->
            val parts = entry.split(':', limit = 2)
            if (parts.size < 2) return@mapNotNull null
            val gesture = Gesture.fromName(parts[0]) ?: return@mapNotNull null
            gesture to decodeBinding(parts[1])
        }.toMap()
        return bindings + parsed
    }

    // The "ACTION" or "ACTION:payload:label" part alone.
    fun decodeBinding(stored: String): GestureBinding {
        val parts = stored.split(':', limit = 3)
        val action = GestureAction.fromName(parts[0])
        val payload = parts.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let(::decodeField)
        val label = parts.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let(::decodeField)
        return if (action.needsPayload && payload == null) {
            GestureBinding(GestureAction.NONE)
        } else {
            GestureBinding(action, payload, label)
        }
    }

    // The launcher actions a gesture's picker offers. Launching an app, a
    // shortcut or an intent come from the picker's other tabs, a folder item
    // only from the folder's own swipe rows, and a saved search only ever
    // from a pinned search - listed here, it showed up as a second
    // "Open search" that saved as Nothing.
    val pickerActions: List<GestureAction> = GestureAction.entries.filterNot {
        it == GestureAction.NONE || it == GestureAction.LAUNCH_APP || it == GestureAction.LAUNCH_SHORTCUT ||
            it == GestureAction.LAUNCH_INTENT || it == GestureAction.LAUNCH_FOLDER_ITEM ||
            it == GestureAction.SEARCH_QUERY
    }

    // Whether a swipe up on the home screen pulls the drawer in, the gesture
    // the Open App Drawer options (the swipe indicator, the haptic tick)
    // belong to.
    fun swipeUpOpensDrawer(stored: Set<String>): Boolean =
        decode(stored)[Gesture.SWIPE_UP]?.action == GestureAction.OPEN_DRAWER

    fun encode(gesture: Gesture, binding: GestureBinding): String = "${gesture.name}:${encodeBinding(binding)}"

    fun encodeBinding(binding: GestureBinding): String = buildString {
        append(binding.action.name)
        if (binding.payload != null) {
            append(':')
            append(encodeField(binding.payload))
            append(':')
            append(encodeField(binding.label.orEmpty()))
        }
    }

    // ':' separates the fields, and an intent URI or a shortcut id can hold
    // one, which cut the payload short on the way back. Such a field is
    // written escaped behind a '~' marker; every other field is written as
    // it is, so older builds still read it, and entries written before the
    // marker read back exactly as stored (a literal "%3A" stays "%3A").
    private const val ESCAPED = '~'

    private fun encodeField(value: String): String =
        if (value.any { it == ':' || it == '%' } || value.startsWith(ESCAPED)) {
            ESCAPED + value.replace("%", "%25").replace(":", "%3A")
        } else {
            value
        }

    private fun decodeField(value: String): String =
        if (value.startsWith(ESCAPED)) value.substring(1).replace("%3A", ":").replace("%25", "%") else value
}
