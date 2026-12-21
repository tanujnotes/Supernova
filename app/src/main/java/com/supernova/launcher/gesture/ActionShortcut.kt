package com.supernova.launcher.gesture

// A launcher action placed on the home screen as a tappable icon (a
// launcher-action shortcut). Encoded into LauncherItem.intentUri so launchItem can route
// it back through runAction - which respects live state like the feed toggle
// or the accessibility requirement - instead of firing a raw intent.
//
// Encoding: "supernova://action/<ACTION>[?p=<payload>]". The payload backs
// JUMP_TO_PAGE (page index) and the launch-app/shortcut targets, matching the
// gesture payload conventions.
object ActionShortcut {

    const val PREFIX = "supernova://action/"

    fun encode(action: GestureAction, payload: String? = null): String =
        PREFIX + action.name + (payload?.takeIf { it.isNotEmpty() }?.let { "?p=$it" }.orEmpty())

    // Null when the uri is not one of ours, so callers can fall through to the
    // arbitrary-intent path.
    fun decode(intentUri: String?): GestureBinding? {
        if (intentUri == null || !intentUri.startsWith(PREFIX)) return null
        val rest = intentUri.removePrefix(PREFIX)
        val name = rest.substringBefore("?p=")
        val payload = if (rest.contains("?p=")) rest.substringAfter("?p=").ifEmpty { null } else null
        val action = GestureAction.fromName(name)
        if (action.needsPayload && payload == null) return null
        return GestureBinding(action, payload)
    }

    // Actions that make sense as a standalone home icon: no NONE, and nothing
    // that only means something bound to a specific gesture direction. Payload
    // actions (launch app/shortcut, jump to page) are offered as their own
    // pickable targets by the UI, not from this list.
    val choices: List<GestureAction> = listOf(
        GestureAction.OPEN_DRAWER,
        GestureAction.OPEN_SEARCH,
        GestureAction.EXPAND_NOTIFICATIONS,
        GestureAction.QUICK_SETTINGS,
        GestureAction.RECENTS,
        GestureAction.LOCK_SCREEN,
        GestureAction.OPEN_SETTINGS,
        GestureAction.DEFAULT_PAGE,
        GestureAction.TOGGLE_DOCK,
        GestureAction.TOGGLE_STATUS_BAR,
        GestureAction.DESKTOP_PREVIEWS,
        GestureAction.OPEN_FEED,
        GestureAction.ASSISTANT,
        GestureAction.VOICE_SEARCH,
        GestureAction.PRIVATE_SPACE
    )

    // The home-screen shortcut list and the icon-swipe picker: the same,
    // with Jump to page after Go to home page, where the reference lists it.
    // Its page is picked when it is added.
    val homeChoices: List<GestureAction> = choices.flatMap {
        if (it == GestureAction.DEFAULT_PAGE) listOf(it, GestureAction.JUMP_TO_PAGE) else listOf(it)
    }

    // What a picker lists on this phone: the private space action only
    // where there is a private space to open.
    fun offered(actions: List<GestureAction>, hasPrivateSpace: Boolean): List<GestureAction> =
        if (hasPrivateSpace) actions else actions - GestureAction.PRIVATE_SPACE

    // The "Super Launcher action" shortcut screen other apps list (KWGT, Tasker,
    // other launchers' shortcut pickers, #591): the home icons' own actions,
    // as the reference's list has them, Jump to page with its page.
    val external: List<GestureAction> = homeChoices

    // An action another app asks the launcher to run: only one of those, and
    // only Jump to page with a target, a page number. The launcher is open to
    // every app, so it runs nothing it did not offer: no app, intent or query.
    fun decodeExternal(uri: String?): GestureBinding? {
        val bound = decode(uri)?.takeIf { it.action in external } ?: return null
        val payload = bound.payload
        val fits = if (bound.action == GestureAction.JUMP_TO_PAGE) {
            payload != null && payload.length <= MAX_PAGE_DIGITS && payload.all { it in '0'..'9' }
        } else {
            payload == null
        }
        return bound.takeIf { fits }
    }

    private const val MAX_PAGE_DIGITS = 4
}
