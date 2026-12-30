package com.supernova.launcher.data.imports

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.gesture.Gesture
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.gesture.GestureDefaults
import com.supernova.launcher.ui.DrawerTransition
import com.supernova.launcher.ui.ScrollEffect

// Settings from the reference launcher's preferences. Keep only recognized
// values so a partial backup leaves the phone's other settings alone.
internal class HomePrefs(prefs: Map<String, String>) {
    private val gestures = GESTURES.mapNotNull { (key, gesture) ->
        prefs[key]?.let { gesture to it }
    }.toMap()
    private val home = prefs["home_button_intent"]
    private val mainPageOnly = StoredFields.bool(prefs["home_button_action_default_page_only"])
    private val desktopH = MARGINS[prefs["desktop_width_margin"]]
    private val desktopV = MARGINS[prefs["desktop_height_margin"]]
    private val dockH = MARGINS[prefs["dock_width_margin"]]
    private val dockV = MARGINS[prefs["dock_height_margin"]]
    private val desktopLoop = StoredFields.bool(prefs["desktop_infinite_scroll"])
    private val dockLoop = StoredFields.bool(prefs["dock_infinite_scroll"])
    private val drawerLoop = StoredFields.bool(prefs["drawer_infinite_scroll"])
    private val desktopEffect = effect(prefs["scroll_effect"])
    private val drawerEffect = effect(prefs["drawer_scroll_effect"])
    private val transition = when (val name = prefs["drawer_animation"]) {
        "SLIDE" -> DrawerTransition.SLIDE_UP
        else -> DrawerTransition.entries.find { it.name == name }
    }
    val badges = BadgePrefs(prefs)

    fun appliedTo(base: LauncherPrefs, resolve: (ForeignSwipe) -> GestureBinding?): LauncherPrefs {
        return badges.appliedTo(base).copy(
            gestureBindings = mergedBindings(base, resolve),
            homeButtonAction = home?.let { binding(it, resolve) }?.let(GestureDefaults::encodeBinding)
                ?: base.homeButtonAction,
            homeButtonOnMainPage = mainPageOnly ?: base.homeButtonOnMainPage,
            desktopPaddingH = desktopH ?: base.desktopPaddingH,
            desktopPaddingV = desktopV ?: base.desktopPaddingV,
            dockPaddingH = dockH ?: base.dockPaddingH,
            dockPaddingV = dockV ?: base.dockPaddingV,
            infiniteScroll = desktopLoop ?: base.infiniteScroll,
            dockInfiniteScroll = dockLoop ?: base.dockInfiniteScroll,
            drawerInfiniteScroll = drawerLoop ?: base.drawerInfiniteScroll,
            scrollEffect = desktopEffect ?: base.scrollEffect,
            drawerPageEffect = drawerEffect ?: base.drawerPageEffect,
            drawerTransition = transition ?: base.drawerTransition
        )
    }

    private fun mergedBindings(base: LauncherPrefs, resolve: (ForeignSwipe) -> GestureBinding?): Set<String> {
        val bindings = gestures.mapNotNull { (gesture, action) ->
            binding(action, resolve)?.let { gesture to GestureDefaults.encode(gesture, it) }
        }.toMap()
        val kept = base.gestureBindings.filterNot { Gesture.fromName(it.substringBefore(':')) in bindings }
        return kept.toSet() + bindings.values
    }

    // An explicit None clears a binding. Unreadable or unavailable targets
    // leave the old one intact.
    private fun binding(raw: String, resolve: (ForeignSwipe) -> GestureBinding?): GestureBinding? {
        val target = ForeignSwipe.parse(raw)
        return if (raw == "NONE" || target?.intent?.extras?.get("LAUNCHER_ACTION") == "NONE") {
            GestureBinding(GestureAction.NONE)
        } else {
            target?.let(resolve)
        }
    }

    private fun effect(name: String?): ScrollEffect? = name?.replace("_", "")?.let { value ->
        ScrollEffect.entries.find { it.name.replace("_", "") == value }
    }

    private companion object {
        // Approximate each named inset in dp, in steps the padding sliders can show.
        val MARGINS = mapOf(
            "NONE" to 0, "XSMALL" to 2, "SMALL" to 6, "MEDIUM" to 10,
            "XMEDIUM" to 14, "LARGE" to 18, "XLARGE" to 24, "XXLARGE" to 32
        )

        val GESTURES = mapOf(
            "gesture_swipe_up" to Gesture.SWIPE_UP,
            "gesture_swipe_down" to Gesture.SWIPE_DOWN,
            "gesture_swipe_left" to Gesture.SWIPE_LEFT,
            "gesture_swipe_right" to Gesture.SWIPE_RIGHT,
            "gesture_double_tap" to Gesture.DOUBLE_TAP,
            "gesture_double_tap_swipe_up" to Gesture.DOUBLE_TAP_SWIPE_UP,
            "gesture_double_tap_swipe_down" to Gesture.DOUBLE_TAP_SWIPE_DOWN,
            "gesture_pinch" to Gesture.PINCH_IN,
            "gesture_pinch_out" to Gesture.PINCH_OUT,
            "gesture_two_finger_scroll_up" to Gesture.TWO_FINGER_SWIPE_UP,
            "gesture_two_finger_scroll_down" to Gesture.TWO_FINGER_SWIPE_DOWN,
            "gesture_rotate_cw" to Gesture.TWO_FINGER_ROTATE_CW,
            "gesture_rotate_ccw" to Gesture.TWO_FINGER_ROTATE_CCW
        )
    }
}
