package com.supernova.launcher.search

// Japanese names, found in either kana, by the reading of their kanji
// ("しゃしん" is 写真) and by romaji ("shashin").
internal object JapaneseSearch {
    private const val MIN_APPROXIMATE = 3
    private const val MAX_QUERY = 64
    private const val MAX_STEPS = 256

    // Input is already accent folded. Keep ordinary labels out of the
    // dictionary and avoid building a second offset map on the ASCII path.
    fun match(label: String, query: String): AppMatcher.Match? {
        val empty = query.isEmpty() || label.isEmpty()
        if (empty || !(relevant(label) || relevant(query))) return null
        val folded = KanaFold.fold(label)
        val text = folded.text
        val key = KanaFold.fold(query).text
        val starts = AppMatcher.wordStarts(text)
        val direct = starts.firstOrNull { text.startsWith(key, it) } ?: text.indexOf(key)
        val found = when {
            direct >= 0 -> hit(direct, direct + key.length, starts, false)
            key.length > MAX_QUERY || !relevant(text) -> null
            else -> bySound(text, starts, spoken(key))
        }
        return found?.let { AppMatcher.Match(it.tier, it.ranges.map(folded::original)) }
    }

    private fun relevant(text: String) = text.any {
        it in 'ぁ'..'ヿ' || it in '一'..'鿿' || it in '！'..'ﾟ' || it == '　'
    }

    private fun hit(at: Int, end: Int, starts: List<Int>, spoken: Boolean): AppMatcher.Match {
        val tier = when {
            at == 0 -> AppMatcher.TIER_PREFIX
            at in starts -> AppMatcher.TIER_WORD_PREFIX
            else -> AppMatcher.TIER_SUBSTRING
        }
        return AppMatcher.Match(if (spoken) AppMatcher.TIER_READING + tier else tier, listOf(at until end))
    }

    private fun bySound(text: String, starts: List<Int>, readings: List<String>): AppMatcher.Match? {
        if (readings.isEmpty()) return null
        val readers = readings.map { Reader(text, it) }
        val prefix = starts.firstNotNullOfOrNull { at ->
            readers.firstNotNullOfOrNull { it.read(at, 0) }?.let { hit(at, it, starts, true) }
        }
        val longer = readers.filter { it.spoken.length > 1 }
        val exact = prefix ?: text.indices.firstNotNullOfOrNull { at ->
            longer.firstNotNullOfOrNull { it.read(at, 0) }?.let { hit(at, it, starts, true) }
        }
        // A missing long mark (e.g. メッセージ typed as messeji) is weaker
        // than any exact reading. Keep the full original span for highlighting.
        return exact ?: if ('ー' in text) approximate(text, readings) else null
    }

    private fun approximate(text: String, readings: List<String>): AppMatcher.Match? {
        val short = text.replace("ー", "")
        val reading = readings.firstOrNull { it.length >= MIN_APPROXIMATE && it in short } ?: return null
        val start = short.indexOf(reading)
        val indices = text.indices.filter { text[it] != 'ー' }
        return AppMatcher.Match(AppMatcher.TIER_APPROXIMATE, listOf(indices[start]..indices[start + reading.lastIndex]))
    }

    // A list asks about the same query for every label, so the last one is kept.
    @Volatile
    private var lastSpoken: Pair<String, List<String>> = "" to emptyList()

    private fun spoken(query: String): List<String> {
        val last = lastSpoken
        return if (last.first == query) last.second else readingsOf(query).also { lastSpoken = query to it }
    }

    private fun readingsOf(query: String): List<String> = when {
        query.any { it in 'a'..'z' } -> Romaji.toKana(query)
        query.any { it in HIRAGANA } -> listOf(query)
        else -> emptyList()
    }

    private class Reader(private val label: String, val spoken: String) {
        private var remaining = MAX_STEPS

        fun read(at: Int, from: Int): Int? = when {
            from == spoken.length -> at
            at == label.length || remaining-- <= 0 -> null
            else -> asWritten(at, from) ?: KanjiReadings.at(label, at).firstNotNullOfOrNull { (written, reading) ->
                if (says(reading, at, from)) {
                    read(at + written.length, minOf(from + reading.length, spoken.length))
                } else {
                    null
                }
            }
        }

        private fun asWritten(at: Int, from: Int): Int? =
            if (label[at] == spoken[from]) read(at + 1, from + 1) else null

        private fun says(reading: String, at: Int, from: Int): Boolean =
            (0 until minOf(reading.length, spoken.length - from)).all { i ->
                val said = spoken[from + i]
                said == reading[i] || when (i) {
                    // 紙 is かみ, but がみ in 壁紙.
                    0 -> at > 0 && label[at - 1] in KanjiReadings && UNVOICED[said] == reading[i]
                    // 学 is がく, but がっ in 学校.
                    reading.lastIndex -> said == 'っ' && reading[i] in CLIPPED
                    else -> false
                }
            }
    }

    // With the long vowel mark, which stands outside the kana proper.
    private val HIRAGANA = (('ぁ'..'ゖ') + 'ー').toSet()
    private const val CLIPPED = "つくちき"
    private const val VOICED = "がぎぐげござじずぜぞだぢづでどばびぶべぼぱぴぷぺぽ"
    private const val PLAIN = "かきくけこさしすせそたちつてとはひふへほはひふへほ"
    private val UNVOICED: Map<Char, Char> = VOICED.zip(PLAIN).toMap()
}
