package com.supernova.launcher.search

import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale

// Contacts, app labels and settings share the same accent folding. Avoid
// normalization on the common ASCII path while filtering on every keystroke.
internal fun String.searchKey(): String {
    if (all { it <= '\u007f' }) return lowercase()
    // Recompose syllables (e.g. Korean) before the typo length check.
    return Normalizer.normalize(ContactRanking.fold(this), Normalizer.Form.NFC).lowercase()
}

// A typo can highlight the first letters too. Only a real prefix supplies
// an inline completion or a top hit, ending at the original label offset.
internal fun SearchResult.App.prefixEnd(query: String): Int? {
    val range = highlight.singleOrNull()?.takeIf { it.first == 0 } ?: return null
    // Matching trims whitespace, but completion starts after any typed spaces.
    val end = range.last + 1 + (query.length - query.trimEnd().length)
    return end.takeIf { it <= app.label.length && app.label.substring(0, it).searchKey() == query.searchKey() }
}

// Label matching shared by the drawer filter, the search window and card
// search. It is forgiving in three ways beyond a plain prefix, and the
// bolding shows each: a query may start at any
// word ("cal" finds Google Calendar), may run across word starts ("pla"
// finds Pro Launcher as P + La, "ym" YouTube Music), and may be one typo
// off ("pla" finds Olauncher). Tiers rank the results; ranges say which
// letters to embolden.
object AppMatcher {

    // Lower tier = better. Ranges are char indices into the label.
    class Match(val tier: Int, val ranges: List<IntRange>)

    const val TIER_PREFIX = 0
    const val TIER_WORD_PREFIX = 1
    const val TIER_SUBSTRING = 2
    const val TIER_READING = 3
    const val TIER_APPROXIMATE = 6
    // A run across word starts.
    const val TIER_LOOSE = 7
    // One typo off a word start.
    const val TIER_TYPO = 8

    fun matches(label: String, query: String): Boolean = match(label, query) != null

    // A filtered list (drawer, Select apps): typo matches only when nothing
    // matches better, so "calc" lists Calculator without Calendar.
    fun <T> filter(items: List<T>, query: String, label: (T) -> String): List<T> =
        filterAny(items, query) { listOf(label(it)) }

    // The same, for items with more than one name (a shortcut screen and its
    // app): an item ranks by its best-matching name.
    fun <T> filterAny(items: List<T>, query: String, labels: (T) -> List<String>): List<T> {
        val found = items.mapNotNull { item ->
            labels(item).mapNotNull { match(it, query)?.tier }.minOrNull()?.let { item to it }
        }
        val exact = found.filter { it.second < TIER_TYPO }
        return (exact.ifEmpty { found }).map { it.first }
    }

    fun match(label: String, query: String): Match? {
        val q = query.trim().searchKey()
        if (q.isEmpty()) return null
        val l = label.searchKey()
        fun result(tier: Int, ranges: List<IntRange>) = Match(tier, originalRanges(label, l, ranges))

        if (l.startsWith(q)) return result(TIER_PREFIX, listOf(0 until q.length))
        val starts = wordStarts(l)
        for (s in starts) {
            if (s > 0 && l.startsWith(q, s)) return result(TIER_WORD_PREFIX, listOf(s until s + q.length))
        }
        val at = l.indexOf(q)
        if (at >= 0) return result(TIER_SUBSTRING, listOf(at until at + q.length))
        JapaneseSearch.match(l, q)?.let { return result(it.tier, it.ranges) }
        runsFrom(l, starts, 0, q, 0)?.let { return result(TIER_LOOSE, it) }
        if (q.length >= TYPO_MIN_CHARS) oneTypo(l, starts, q)?.let { return result(TIER_TYPO, listOf(it)) }
        return null
    }

    // Folding a decomposed accent removes a code unit. Map the match
    // back to whole characters in the label, including their accents.
    private fun originalRanges(label: String, key: String, ranges: List<IntRange>): List<IntRange> {
        if (key.length == label.length) return ranges
        val offsets = IntArray(key.length + 1)
        val chars = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(label) }
        var target = 0
        var start = chars.first()
        var end = chars.next()
        while (end != BreakIterator.DONE) {
            val length = label.substring(start, end).searchKey().length
            repeat(length) { offsets[target++] = start }
            start = end
            end = chars.next()
        }
        offsets[target] = label.length
        return ranges.map { range ->
            var limit = range.last + 1
            while (limit < target && offsets[limit] == offsets[range.last]) limit++
            offsets[range.first] until offsets[limit]
        }
    }

    private fun isSeparator(c: Char): Boolean = c == ' ' || c == '-' || c == '_' || c == '.' || c == '&' || c == '+' || c == '/'

    internal fun wordStarts(l: String): List<Int> {
        val starts = ArrayList<Int>(4)
        for (i in l.indices) {
            if (!isSeparator(l[i]) && (i == 0 || isSeparator(l[i - 1]))) starts.add(i)
        }
        return starts
    }

    // Each query letter is spent either continuing the current run or at the
    // start of a later word. Runs are tried longest first and backtrack, so
    // "pla" still finds "Plx Launcher" as P + La.
    private fun runsFrom(l: String, starts: List<Int>, from: Int, q: String, qi: Int): List<IntRange>? {
        if (qi == q.length) return emptyList()
        for (k in from until starts.size) {
            val s = starts[k]
            if (l[s] != q[qi]) continue
            var max = 0
            while (s + max < l.length && qi + max < q.length &&
                l[s + max] == q[qi + max] && (max == 0 || !isSeparator(l[s + max]))
            ) {
                max++
            }
            for (len in max downTo 1) {
                val rest = runsFrom(l, starts, k + 1, q, qi + len) ?: continue
                return listOf(s until s + len) + rest
            }
        }
        return null
    }

    // One edit against a word-start prefix: a wrong letter, two letters
    // swapped, one letter too many, or one letter missing.
    private fun oneTypo(l: String, starts: List<Int>, q: String): IntRange? {
        for (s in starts) {
            val n = q.length
            if (l.length - s >= n) {
                var mismatches = 0
                for (i in 0 until n) if (l[s + i] != q[i]) mismatches++
                if (mismatches == 1) return s until s + n
                for (i in 0 until n - 1) {
                    if (q[i] == l[s + i + 1] && q[i + 1] == l[s + i] &&
                        l.regionMatches(s, q, 0, i) && l.regionMatches(s + i + 2, q, i + 2, n - i - 2)
                    ) {
                        return s until s + n
                    }
                }
            }
            // Query has a letter too many - only once what is left is still
            // three letters, or "pla" would find every "La..." word.
            if (n > TYPO_MIN_CHARS) {
                for (i in 0 until n) {
                    if (l.regionMatches(s, q, 0, i) && l.regionMatches(s + i, q, i + 1, n - i - 1)) {
                        return s until s + n - 1
                    }
                }
            }
            // Label has a letter the query skipped.
            if (l.length - s >= n + 1) {
                for (i in 1 until n) {
                    if (l.regionMatches(s, q, 0, i) && l.regionMatches(s + i + 1, q, i, n - i)) {
                        return s until s + n + 1
                    }
                }
            }
        }
        return null
    }

    private const val TYPO_MIN_CHARS = 3
}
