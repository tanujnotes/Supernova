package com.supernova.launcher.search

// Romaji as hiragana, in both common systems ("shi" and "si" are し).
internal object Romaji {

    // Every way to read the text: "shinyou" may be しんよう or しにょう, and a
    // last syllable still being typed ("kam") any kana it can become. Text
    // that isn't Latin stays, so "しゃs" from a keyboard midway reads too.
    // Empty when some part isn't romaji.
    fun toKana(text: String): List<String> {
        // From the end back: the readings of the text from each position on.
        val readings = Array(text.length + 1) { emptyList<String>() }
        readings[text.length] = listOf("")
        for (at in text.indices.reversed()) {
            val whole = syllablesAt(text, at).flatMap { (length, kana) -> readings[at + length].map { kana + it } }
            readings[at] = (whole + unfinished(text.substring(at))).distinct().take(MAX_READINGS)
        }
        return readings[0]
    }

    // Length in the text, and kana, of what may stand at `at`.
    private fun syllablesAt(text: String, at: Int): List<Pair<Int, String>> {
        val c = text[at]
        if (c !in 'a'..'z' && c != '-') return listOf(1 to c.toString())
        val found = (1..MAX_SYLLABLE).mapNotNull { length ->
            SYLLABLES[text.substring(at, minOf(at + length, text.length))]
                ?.takeIf { at + length <= text.length }?.let { length to it }
        }
        val next = text.getOrNull(at + 1)
        return when {
            c == 'n' && (next == null || next !in VOWELS) -> found + (1 to "ん")
            c !in VOWELS && (next == c || c == 't' && next == 'c') -> found + (1 to "っ")
            else -> found
        }
    }

    private fun unfinished(rest: String): List<String> =
        if (rest.length >= MAX_SYLLABLE || rest in SYLLABLES) {
            emptyList()
        } else {
            // A lone consonant may be the first of a doubled one, too.
            val doubled = if (rest.length == 1 && rest[0] in "kstpcgzdbjfh") listOf("っ") else emptyList()
            SYLLABLES.filterKeys { it.startsWith(rest) }.values.map { it.take(1) } + doubled
        }

    private const val VOWELS = "aiueo"
    private const val MAX_SYLLABLE = 3
    private const val MAX_READINGS = 16

    private val SYLLABLES: Map<String, String> = """
        a:あ i:い u:う e:え o:お ka:か ki:き ku:く ke:け ko:こ sa:さ si:し shi:し su:す se:せ so:そ
        ta:た ti:ち chi:ち tu:つ tsu:つ te:て to:と na:な ni:に nu:ぬ ne:ね no:の nn:ん n':ん
        ha:は hi:ひ hu:ふ fu:ふ he:へ ho:ほ ma:ま mi:み mu:む me:め mo:も ya:や yu:ゆ yo:よ
        ra:ら ri:り ru:る re:れ ro:ろ wa:わ wo:を ga:が gi:ぎ gu:ぐ ge:げ go:ご
        za:ざ zi:じ ji:じ zu:ず ze:ぜ zo:ぞ da:だ di:ぢ du:づ de:で do:ど
        ba:ば bi:び bu:ぶ be:べ bo:ぼ pa:ぱ pi:ぴ pu:ぷ pe:ぺ po:ぽ
        kya:きゃ kyu:きゅ kyo:きょ sya:しゃ syu:しゅ syo:しょ sha:しゃ shu:しゅ sho:しょ she:しぇ
        tya:ちゃ tyu:ちゅ tyo:ちょ cha:ちゃ chu:ちゅ cho:ちょ che:ちぇ nya:にゃ nyu:にゅ nyo:にょ
        hya:ひゃ hyu:ひゅ hyo:ひょ mya:みゃ myu:みゅ myo:みょ rya:りゃ ryu:りゅ ryo:りょ
        gya:ぎゃ gyu:ぎゅ gyo:ぎょ zya:じゃ zyu:じゅ zyo:じょ ja:じゃ ju:じゅ jo:じょ je:じぇ
        bya:びゃ byu:びゅ byo:びょ pya:ぴゃ pyu:ぴゅ pyo:ぴょ fa:ふぁ fi:ふぃ fe:ふぇ fo:ふぉ
        va:ゔぁ vi:ゔぃ vu:ゔ ve:ゔぇ vo:ゔぉ wi:うぃ we:うぇ thi:てぃ dhi:でぃ
        jya:じゃ jyu:じゅ jyo:じょ tsa:つぁ tsi:つぃ tse:つぇ tso:つぉ fyu:ふゅ thu:てゅ dhu:でゅ
        xa:ぁ xi:ぃ xu:ぅ xe:ぇ xo:ぉ xya:ゃ xyu:ゅ xyo:ょ xtu:っ -:ー
    """.trim().split(Regex("\\s+")).associate { it.substringBefore(':') to it.substringAfter(':') }
}
