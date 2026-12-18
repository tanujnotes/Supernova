package com.supernova.launcher.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BadgeCountingTest {

    // One plain, badge-worthy chat notification; tests vary it with copy().
    private val chat = BadgeCounting.Candidate(
        appKey = "0/com.chat",
        number = 0,
        isGroupSummary = false,
        canShowBadge = true,
        ongoing = false,
        defaultChannel = false,
        hasContent = true,
        groupKey = "g1"
    )

    @Test
    fun eachNotificationCountsOnce() {
        assertEquals(mapOf("0/com.chat" to 2), BadgeCounting.counts(listOf(chat, chat)))
    }

    @Test
    fun groupSummaryIsNotCountedOnTopOfItsChildren() {
        val group = listOf(chat.copy(isGroupSummary = true), chat, chat)
        assertEquals(mapOf("0/com.chat" to 2), BadgeCounting.counts(group))
    }

    @Test
    fun aSummaryPostedAloneStillCounts() {
        assertEquals(mapOf("0/com.chat" to 1), BadgeCounting.counts(listOf(chat.copy(isGroupSummary = true))))
        // Its children belong to another group: this summary is alone in its.
        val mixed = listOf(chat.copy(isGroupSummary = true, groupKey = "a"), chat.copy(groupKey = "b"))
        assertEquals(mapOf("0/com.chat" to 2), BadgeCounting.counts(mixed))
    }

    // Children that don't badge themselves (a progress bar, dots off for
    // their channel) still make the summary theirs, as in Launcher3.
    @Test
    fun aSummaryOfChildrenThatDontBadgeStaysUncounted() {
        val group = listOf(chat.copy(isGroupSummary = true), chat.copy(canShowBadge = false))
        assertEquals(emptyMap<String, Int>(), BadgeCounting.counts(group))
    }

    @Test
    fun theAppsOwnNumberIsTheCount() {
        val mail = chat.copy(appKey = "0/com.mail", number = 5)
        assertEquals(mapOf("0/com.mail" to 5), BadgeCounting.counts(listOf(mail)))
    }

    @Test
    fun appsAndChannelsThatDontBadgeAreLeftOut() {
        assertEquals(emptyMap<String, Int>(), BadgeCounting.counts(listOf(chat.copy(canShowBadge = false))))
    }

    @Test
    fun ongoingOnTheDefaultChannelAndEmptyNotificationsAreLeftOut() {
        val left = listOf(chat.copy(ongoing = true, defaultChannel = true), chat.copy(hasContent = false))
        assertTrue(BadgeCounting.badged(left).isEmpty())
        assertFalse(BadgeCounting.badged(listOf(chat)).isEmpty())
    }

    // A foreground service's notification on a channel of its own (a push
    // service, a stopwatch, music) badges, as in the reference (#344).
    @Test
    fun ongoingOnItsOwnChannelCounts() {
        assertEquals(mapOf("0/com.chat" to 1), BadgeCounting.counts(listOf(chat.copy(ongoing = true))))
        assertEquals(mapOf("0/com.chat" to 1), BadgeCounting.counts(listOf(chat.copy(defaultChannel = true))))
    }

    @Test
    fun appsAreCountedSeparately() {
        val apps = listOf(
            chat.copy(appKey = "0/com.a"),
            chat.copy(appKey = "10/com.a"),
            chat.copy(appKey = "0/com.b", number = 3)
        )
        assertEquals(mapOf("0/com.a" to 1, "10/com.a" to 1, "0/com.b" to 3), BadgeCounting.counts(apps))
    }

    private val ann = BadgeTarget("0/com.chat", "ann")
    private val bob = BadgeTarget("0/com.chat", "bob")
    private val app = BadgeTarget("0/com.chat")

    private fun state(candidates: List<BadgeCounting.Candidate>) = BadgeState(
        counts = BadgeCounting.counts(candidates),
        shortcutCounts = BadgeCounting.shortcutCounts(candidates)
    )

    // Each chat's shortcut shows its own messages, not the app's (#388).
    @Test
    fun aShortcutCountsOnlyTheNotificationsThatNameIt() {
        val badges = state(
            listOf(
                chat.copy(isGroupSummary = true),
                chat.copy(shortcutId = "ann", number = 4),
                chat.copy(shortcutId = "bob"),
                chat.copy(shortcutId = "bob", canShowBadge = false),
                chat,
                chat.copy(appKey = "10/com.chat", shortcutId = "ann")
            )
        )
        assertEquals(4, badges.count(ann))
        assertEquals(1, badges.count(bob))
        assertEquals(0, badges.count(BadgeTarget("0/com.chat", "cat")))
        assertEquals(6, badges.count(app))
        assertEquals(1, badges.count(BadgeTarget("10/com.chat", "ann")))
    }

    @Test
    fun aFolderCountsEachNotificationOnce() {
        val badges = state(listOf(chat.copy(shortcutId = "ann"), chat.copy(shortcutId = "bob"), chat))
        assertEquals(2, badges.sum(listOf(ann, bob)))
        assertEquals(1, badges.sum(listOf(ann, ann)))
        // Beside its app, whose count has the shortcut's already.
        assertEquals(3, badges.sum(listOf(ann, app, bob)))
        // Two launcher activities from one app share one notification count.
        assertEquals(3, badges.sum(listOf(app, app, ann)))
        assertEquals(0, badges.sum(emptyList()))
    }
}
