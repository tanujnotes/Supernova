package com.supernova.launcher.notification

// What a badge counts for: an app ("$userHash/$packageName"), or one of its
// shortcuts.
data class BadgeTarget(val appKey: String, val shortcutId: String? = null)

// Which notifications count toward an app's badge, and how much each adds.
// Launcher3's rules:
// - a notification the app (or the user, per channel) set not to badge
//   doesn't count;
// - a group summary doesn't count while its group has children, badged or
//   not: they are the messages, and counting both showed a chat's two
//   messages as 3 (a summary posted alone, with no children, still counts);
// - neither does an ongoing notification on the "miscellaneous" channel
//   (an app from before channels: its foreground service, a sync), nor a
//   notification with no title and no text. An ongoing notification on a
//   channel of its own (music, a running stopwatch, a push service) counts:
//   the app made that channel and left its badge on (#344);
// - one notification counts as its own number when the app set one (a
//   "5 new messages" summary line is 5), and as 1 otherwise.
//
// A pinned app shortcut (a chat, a mailbox) badges only for the notifications
// that name it, as in Launcher3: its app's whole count on each of five chats
// said nothing about any of them (#388).
object BadgeCounting {

    // The parts of a StatusBarNotification (and its Ranking) the rules read,
    // so they can be tested without the framework.
    data class Candidate(
        val appKey: String,
        val number: Int,
        val isGroupSummary: Boolean,
        val canShowBadge: Boolean,
        val ongoing: Boolean,
        // On NotificationChannel.DEFAULT_CHANNEL_ID, "miscellaneous".
        val defaultChannel: Boolean,
        val hasContent: Boolean,
        // StatusBarNotification.groupKey: which summary a child belongs to.
        val groupKey: String = "",
        // The app shortcut the notification is about (its conversation).
        val shortcutId: String? = null
    )

    // The candidates that count, in their order.
    fun badged(candidates: List<Candidate>): List<Candidate> {
        val groupsWithChildren = candidates.filterNot { it.isGroupSummary }.mapTo(HashSet()) { it.groupKey }
        return candidates.filter { eligible(it) && (!it.isGroupSummary || it.groupKey !in groupsWithChildren) }
    }

    fun counts(candidates: List<Candidate>): Map<String, Int> {
        val counts = HashMap<String, Int>()
        for (candidate in badged(candidates)) {
            counts[candidate.appKey] = (counts[candidate.appKey] ?: 0) + candidate.number.coerceAtLeast(1)
        }
        return counts
    }

    // The same counts by the shortcut each notification names.
    fun shortcutCounts(candidates: List<Candidate>): Map<BadgeTarget, Int> {
        val counts = HashMap<BadgeTarget, Int>()
        for (candidate in badged(candidates)) {
            val id = candidate.shortcutId ?: continue
            counts.merge(BadgeTarget(candidate.appKey, id), candidate.number.coerceAtLeast(1), Int::plus)
        }
        return counts
    }

    // Everything but the summary rule, which needs the whole group.
    private fun eligible(candidate: Candidate): Boolean =
        candidate.canShowBadge &&
            !(candidate.ongoing && candidate.defaultChannel) &&
            candidate.hasContent
}
