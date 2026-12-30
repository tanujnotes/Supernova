package com.supernova.launcher.data.imports

import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.gesture.Gesture
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.gesture.GestureDefaults
import com.supernova.launcher.ui.BadgePosition
import com.supernova.launcher.ui.BadgeStyle
import com.supernova.launcher.ui.DrawerTransition
import com.supernova.launcher.ui.ScrollEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePrefsTest {
    private val phone = LayoutConverter.Phone(installed = { pkg, _ -> pkg != "missing" })
    private val pages = listOf(0, 2).map { page ->
        Row(
            mapOf(
                "_id" to page + 1, "itemType" to 0, "container" to -100, "screen" to page,
                "zOrder" to 0, "intent" to "#Intent;component=mail/.Main;end"
            )
        )
    }

    private fun convert(prefs: Map<String, String>, base: LauncherPrefs = LauncherPrefs()): LayoutConverter.Result {
        val source = BackupContents(mapOf("favorites" to pages), prefs)
        return LayoutConverter.convert(BackupLayouts.layout(source)!!, base, phone)
    }

    private fun action(name: String) = "Action\$#Intent;S.LAUNCHER_ACTION=$name;end"

    @Test
    fun anEmptyPageCanBeHomeAndTrailingPagesStay() {
        val prefs = PrefsXml.parse(
            """<map><int name="desktop_default_page" value="1"/><int name="desktop_page_count" value="4"/></map>"""
        )
        val layout = convert(prefs)
        assertEquals(4, layout.pageCount)
        assertEquals(listOf(0, 2), layout.items.map { it.page })
        assertEquals(1, layout.defaultPage)
        assertEquals(2, convert(mapOf("desktop_default_page" to "2")).defaultPage)
        assertEquals(0, convert(mapOf("desktop_default_page" to "999")).defaultPage)
    }

    @Test
    fun scrollAndPaddingSettingsAreIndependent() {
        val prefs = convert(
            mapOf(
                "desktop_infinite_scroll" to "true", "dock_infinite_scroll" to "false",
                "drawer_infinite_scroll" to "true", "scroll_effect" to "CUBE",
                "drawer_scroll_effect" to "CARDSTACK", "drawer_animation" to "ZOOM",
                "desktop_width_margin" to "NONE", "desktop_height_margin" to "MEDIUM",
                "dock_height_margin" to "MEDIUM", "dock_width_margin" to "SMALL"
            ),
            LauncherPrefs(dockInfiniteScroll = true, desktopPaddingH = 20)
        ).prefs
        assertTrue(prefs.infiniteScroll)
        assertFalse(prefs.dockInfiniteScroll)
        assertTrue(prefs.drawerInfiniteScroll)
        assertEquals(ScrollEffect.CUBE, prefs.scrollEffect)
        assertEquals(ScrollEffect.CARD_STACK, prefs.drawerPageEffect)
        assertEquals(DrawerTransition.ZOOM, prefs.drawerTransition)
        assertEquals(0, prefs.desktopPaddingH)
        assertEquals(10, prefs.desktopPaddingV)
        assertEquals(10, prefs.dockPaddingV)
        assertEquals(6, prefs.dockPaddingH)
    }

    @Test
    fun gesturesAndHomeCanOpenAppsShortcutsPagesAndIntents() {
        val prefs = convert(
            mapOf(
                "gesture_swipe_up" to action("APP_SEARCH"),
                "gesture_double_tap" to action("SCREEN_OFF"),
                "gesture_pinch" to action("SHOW_PREVIEWS"),
                "gesture_pinch_out" to action("SHOW_RECENT_APPS"),
                "gesture_rotate_cw" to "Mail\$#Intent;component=mail/.Main;end 12",
                "gesture_rotate_ccw" to "Work\$#Intent;package=maps;S.shortcut_id=work%20route;end 12",
                "gesture_two_finger_scroll_up" to action("EXPAND_STATUS_SETTINGS_BAR"),
                "gesture_two_finger_scroll_down" to "#Intent;S.LAUNCHER_ACTION=GOTO_SCREEN;i.PAGE_NUMBER=2;end",
                "gesture_double_tap_swipe_down" to
                    "Call\$tel:123#Intent;action=android.intent.action.DIAL;package=dial;end",
                "home_button_intent" to "Inbox\$#Intent;component=mail/.Main;end 12",
                "home_button_action_default_page_only" to "false"
            ),
            LauncherPrefs(gestureBindings = setOf("SWIPE_UP:LOCK_SCREEN", "SWIPE_LEFT:RECENTS"))
        ).prefs
        val bindings = GestureDefaults.decode(prefs.gestureBindings)
        assertEquals(1, prefs.gestureBindings.count { it.startsWith("SWIPE_UP:") })
        assertEquals(GestureAction.OPEN_SEARCH, bindings.getValue(Gesture.SWIPE_UP).action)
        assertEquals(GestureAction.RECENTS, bindings.getValue(Gesture.SWIPE_LEFT).action)
        assertEquals(GestureAction.LOCK_SCREEN, bindings.getValue(Gesture.DOUBLE_TAP).action)
        assertEquals(GestureAction.DESKTOP_PREVIEWS, bindings.getValue(Gesture.PINCH_IN).action)
        assertEquals(GestureAction.RECENTS, bindings.getValue(Gesture.PINCH_OUT).action)
        assertEquals(GestureAction.QUICK_SETTINGS, bindings.getValue(Gesture.TWO_FINGER_SWIPE_UP).action)
        assertEquals("2", bindings.getValue(Gesture.TWO_FINGER_SWIPE_DOWN).payload)
        assertEquals("mail/mail.Main@12", bindings.getValue(Gesture.TWO_FINGER_ROTATE_CW).payload)
        assertEquals(
            GestureBinding(GestureAction.LAUNCH_SHORTCUT, "maps|work route@12", "Work"),
            bindings[Gesture.TWO_FINGER_ROTATE_CCW]
        )
        val call = bindings.getValue(Gesture.DOUBLE_TAP_SWIPE_DOWN)
        assertEquals(GestureAction.LAUNCH_INTENT, call.action)
        assertTrue(call.payload!!.startsWith("intent:123#Intent;scheme=tel;"))
        assertEquals(
            GestureBinding(GestureAction.LAUNCH_APP, "mail/mail.Main@12", "Inbox"),
            GestureDefaults.decodeBinding(prefs.homeButtonAction)
        )
        assertFalse(prefs.homeButtonOnMainPage)
    }

    @Test
    fun explicitNoneClearsTheBinding() {
        val prefs = convert(mapOf("gesture_swipe_down" to "NONE", "home_button_intent" to action("NONE"))).prefs
        assertEquals(GestureAction.NONE, GestureDefaults.decode(prefs.gestureBindings)[Gesture.SWIPE_DOWN]?.action)
        assertEquals("NONE", prefs.homeButtonAction)
    }

    @Test
    fun numericBadgesKeepTheirAppearanceAndThePhonesAppFilter() {
        val apps = setOf("0/mail/mail.Main")
        val prefs = convert(
            mapOf(
                "unread_count" to "true", "unread_count_provider" to "NUMERIC",
                "unread_count_position" to "BOTTOM_LEFT",
                "unread_count_badge_style" to "#0:#dcffffff:#ff535353:12:3"
            ),
            LauncherPrefs(badgeApps = apps)
        ).prefs
        assertTrue(prefs.badges)
        assertTrue(prefs.badgeCounts)
        assertEquals(BadgeStyle.NUMERIC, BadgeStyle.effective(prefs))
        assertEquals(BadgePosition.BOTTOM_LEFT, prefs.badgePosition)
        assertFalse(prefs.badgeOutline)
        assertEquals("#DCFFFFFF", prefs.badgeColor)
        assertEquals("#FF535353", prefs.badgeTextColor)
        assertEquals(12f / 14f, prefs.badgeScale, 0.001f)
        assertEquals(50, prefs.badgeCornerRadius)
        assertEquals(apps, prefs.badgeApps)
    }

    @Test
    fun switchingAwayFromNumbersUpdatesTheLegacyFlagWithoutEnablingBadges() {
        val base = LauncherPrefs(badges = true, badgeCounts = true)
        val prefs = convert(mapOf("unread_count" to "false", "unread_count_provider" to "COUNTLESS"), base).prefs
        assertFalse(prefs.badges)
        assertFalse(prefs.badgeCounts)
        assertEquals(BadgeStyle.DYNAMIC, BadgeStyle.effective(prefs))
        val dots = convert(mapOf("unread_count_provider" to "DOTS"), base).prefs
        assertEquals(BadgeStyle.DOTS, BadgeStyle.effective(dots))
        assertTrue(dots.badges)
    }

    @Test
    fun missingOrUnsupportedSettingsKeepExistingChoices() {
        val base = LauncherPrefs(
            drawerTransition = DrawerTransition.FADE, scrollEffect = ScrollEffect.FLIP,
            desktopPaddingV = 18, dockPaddingH = 6, infiniteScroll = true,
            gestureBindings = setOf("SWIPE_UP:RECENTS", "PINCH_IN:OPEN_SEARCH", "FUTURE:ACTION"),
            homeButtonAction = "QUICK_SETTINGS", badges = true, badgeStyle = "DOTS", badgeColor = "#FF332211"
        )
        val prefs = convert(
            mapOf(
                "drawer_animation" to "CIRCLE_CARD", "scroll_effect" to "UNKNOWN",
                "desktop_height_margin" to "broken", "dock_width_margin" to "AUTO",
                "gesture_swipe_up" to "#Intent;component=missing/.Main;end",
                "gesture_pinch" to action("NOT_SUPPORTED"), "home_button_intent" to "#Intent;component=mail/.Main",
                "unread_count_provider" to "UNKNOWN", "unread_count_badge_style" to "bad:bad:bad:0:4"
            ), base
        ).prefs
        assertEquals(convert(emptyMap(), base).prefs, prefs)
    }
}
