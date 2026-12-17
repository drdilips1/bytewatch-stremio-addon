package com.hindiawaaz.app

import java.text.Normalizer

/**
 * Hindi text made ready for the voice engine (Jugnu Pocket TTS Lite), which was tested on the phone's engine
 * (sherpa-onnx 1.13.8) before this app was made:
 *  - its vocabulary has no precomposed nukta letters (क़ ख़ ग़ ज़ ड़ ढ़ फ़ य़), no । or ॥, and no digits it can say:
 *    "1985" made 21 seconds of babble. Nukta letters are split into letter + nukta, । and ॥ become ".",
 *    and numbers are written out in Hindi words.
 *  - it reads one sentence well but drops later ones in a longer piece, so a script is read sentence by sentence.
 */
object HindiText {
    /**
     * One sentence of the script: [shown] as written (for captions), [paragraphEnd] when a line break follows,
     * [start] where it begins in the script (to start playing there, and to highlight it while it plays).
     */
    data class Sentence(val shown: String, val paragraphEnd: Boolean, val start: Int = 0)

    /** Longest piece read in one go; longer sentences are split at a comma near the middle. */
    private const val MAX_CHARS = 220

    private val ONES = listOf(
        "शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ",
        "दस", "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह", "सत्रह", "अठारह", "उन्नीस",
        "बीस", "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस",
        "तीस", "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस",
        "चालीस", "इकतालीस", "बयालीस", "तैंतालीस", "चवालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास",
        "पचास", "इक्यावन", "बावन", "तिरपन", "चौवन", "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ",
        "साठ", "इकसठ", "बासठ", "तिरसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ", "उनहत्तर",
        "सत्तर", "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छिहत्तर", "सतहत्तर", "अठहत्तर", "उन्यासी",
        "अस्सी", "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सत्तासी", "अट्ठासी", "नवासी",
        "नब्बे", "इक्यानबे", "बानबे", "तिरानबे", "चौरानबे", "पंचानबे", "छियानबे", "सत्तानबे", "अट्ठानबे", "निन्यानबे",
    )

    /** [n] in Hindi words, Indian style (सौ, हज़ार, लाख, करोड़). 1100–1999 the way years and prices are said: "उन्नीस सौ पचासी". */
    fun words(n: Long): String {
        require(n >= 0)
        if (n < 100) return ONES[n.toInt()]
        if (n in 1100..1999) return join(ONES[(n / 100).toInt()] + " सौ", n % 100)
        val units = listOf(10_000_000L to "करोड़", 100_000L to "लाख", 1_000L to "हज़ार", 100L to "सौ")
        for ((size, name) in units) {
            if (n >= size) return join(words(n / size) + " " + name, n % size)
        }
        error("unreachable")
    }

    private fun join(head: String, rest: Long) = if (rest == 0L) head else head + " " + words(rest)

    private fun digitByDigit(s: String) = s.filter { it.isDigit() }.map { ONES[it - '0'] }.joinToString(" ")

    private val TIME = Regex("""(?<!\d)(\d{1,2}):(\d{2})(?!\d)""")
    private val RANGE = Regex("""(?<=\d)\s*[-–]\s*(?=\d)""")
    private val SLASH = Regex("""(?<=\d)/(?=\d)""")
    private val NUMBER = Regex("""(₹\s?|रु\.?\s?|Rs\.?\s?)?(\d[\d,]*)(\.\d+)?(\s?%)?""")

    /** Every number in [text] written out in Hindi words (prices, percentages, times, decimals, years, ranges). */
    fun numbersToWords(text: String): String {
        var s = devanagariDigits(text)
        s = TIME.replace(s) { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (h > 24 || min > 59) m.value
            else if (min == 0) "${words(h.toLong())} बजे" else "${words(h.toLong())} बजकर ${words(min.toLong())} मिनट"
        }
        s = RANGE.replace(s, " से ")
        s = SLASH.replace(s, " ")
        return NUMBER.replace(s) { m ->
            val money = m.groupValues[1].isNotEmpty()
            val whole = m.groupValues[2]
            val digits = whole.replace(",", "")
            val decimals = m.groupValues[3]
            val pct = m.groupValues[4].isNotEmpty()
            // A trailing comma ("5, 6 और 7") belongs to the sentence, not the number.
            val trailing = if (whole.endsWith(",")) "," else ""
            val spoken = when {
                digits.isEmpty() -> return@replace m.value
                // Phone numbers, PIN codes with a leading zero, long codes: digit by digit.
                digits.length > 9 || (digits.length > 1 && digits.startsWith("0")) -> digitByDigit(digits)
                else -> words(digits.toLong())
            }
            buildString {
                append(spoken)
                if (decimals.isNotEmpty()) append(" दशमलव ").append(digitByDigit(decimals))
                if (pct) append(" प्रतिशत")
                if (money) append(" रुपये")
                append(trailing)
            }
        }
    }

    /** Devanagari digits (०–९) as 0–9. */
    private fun devanagariDigits(s: String) = buildString(s.length) {
        for (c in s) append(if (c in '\u0966'..'\u096F') '0' + (c - '\u0966') else c)
    }

    /**
     * Characters the engine has no tokens for, replaced by ones it has: precomposed nukta letters split
     * (NFD does exactly that for U+0958–U+095F), । and ॥ as ".", typographic quotes and dashes plain.
     */
    fun normalize(text: String): String {
        var s = Normalizer.normalize(text, Normalizer.Form.NFC)
        s = buildString(s.length) {
            for (c in s) {
                when (c) {
                    in '\u0958'..'\u095F' -> append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD))
                    '\u0964', '\u0965' -> append('.')
                    '\u201C', '\u201D', '\u201E', '"', '\u00AB', '\u00BB' -> {}
                    '\u2018', '\u2019' -> append('\'')
                    '\u2014', '\u2013' -> append(", ")
                    '&' -> append(" और ")
                    ';' -> append(',')
                    else -> append(c)
                }
            }
        }
        // "।।" or ". ." left by double dandas, and spaces before punctuation.
        s = s.replace(Regex("""\.(\s*\.)+"""), ".").replace(Regex("""\s+([.,?!])"""), "$1")
        return s.replace(Regex("""\s+"""), " ").trim()
    }

    /** One sentence as the engine should get it: numbers in words, characters it knows, a sentence mark at the end. */
    fun forEngine(sentence: String): String {
        var s = Urdu.initialSh(Urdu.addNukta(normalize(numbersToWords(sentence))))
        if (s.isEmpty()) return s
        if (s.last() !in ".?!") s = s.trimEnd(',', ':') + "."
        // The engine makers pad very short lines at the front: the model does poorly on very few tokens.
        if (s.split(' ').size < 5) s = " ".repeat(8) + s
        return s
    }

    private val SENTENCE_END = Regex("""(?<=[.?!\u0964\u0965])["'\u201D\u2019)]*\s+""")

    /** The script cut into sentences, in order; long ones split at a comma near the middle. */
    fun sentences(script: String): List<Sentence> {
        val out = ArrayList<Sentence>()
        val lines = script.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        var at = 0
        for (line in lines) {
            val parts = SENTENCE_END.split(line).map { it.trim() }.filter { it.any(Char::isLetterOrDigit) }
            val pieces = parts.flatMap { splitLong(it) }
            pieces.forEachIndexed { i, p ->
                val found = script.indexOf(p, at)
                val start = if (found >= 0) found else at
                at = if (found >= 0) found + p.length else at
                out += Sentence(p, paragraphEnd = i == pieces.lastIndex, start = start)
            }
        }
        return out
    }

    private fun splitLong(s: String): List<String> {
        if (s.length <= MAX_CHARS) return listOf(s)
        val mid = s.length / 2
        val commas = Regex(""",\s""").findAll(s).map { it.range.first + 1 }.toList()
        val spaces = s.indices.filter { s[it] == ' ' }
        val cut = commas.minByOrNull { kotlin.math.abs(it - mid) }?.takeIf { kotlin.math.abs(it - mid) < s.length / 4 }
            ?: spaces.minByOrNull { kotlin.math.abs(it - mid) } ?: return listOf(s)
        return splitLong(s.substring(0, cut).trim()) + splitLong(s.substring(cut).trim())
    }

    /** About how long [script] takes to read, in seconds (the engine says about 16 characters a second). */
    /** The sentence the cursor at [offset] is in (or the next one after it); 0 when before the first. */
    fun sentenceAt(sentences: List<Sentence>, offset: Int): Int {
        val i = sentences.indexOfLast { it.start <= offset }
        if (i < 0) return 0
        // In the gap after a sentence's end: the next one.
        val s = sentences[i]
        return if (offset > s.start + s.shown.length && i < sentences.lastIndex) i + 1 else i
    }

    /** A word of a sentence: where it is in the script, and where (in samples) it starts being spoken. */
    data class Word(val start: Int, val end: Int, val at: Int)

    private val WORD_RE = Regex("""\S+""")

    /**
     * When each word of [s] is spoken within its audio [speech] (24 kHz): the engine gives no word timings, so the
     * voiced part of the audio is shared out by how long each word is when said (numbers as their words), with a
     * comma's pause after words that end one.
     */
    fun wordTimes(s: Sentence, speech: FloatArray, rate: Int): List<Word> {
        val words = WORD_RE.findAll(s.shown).toList()
        if (words.isEmpty() || speech.isEmpty()) return emptyList()
        val frame = rate / 100
        val n = speech.size / frame
        var first = 0
        var last = speech.size
        if (n > 4) {
            val rms = FloatArray(n) { f ->
                var e = 0.0
                for (i in f * frame until (f + 1) * frame) e += speech[i] * speech[i]
                kotlin.math.sqrt(e / frame).toFloat()
            }
            val loud = rms.sorted()[(n * 0.9).toInt()]
            first = (rms.indexOfFirst { it > loud * 0.1f }.coerceAtLeast(0)) * frame
            last = ((rms.indexOfLast { it > loud * 0.1f } + 1).coerceAtLeast(1)) * frame
        }
        val weights = words.map { m ->
            val spoken = normalize(numbersToWords(m.value)).count { it.isLetter() || it in '\u0900'..'\u097F' }.coerceAtLeast(1)
            spoken + (if (m.value.last() in ",;:\u2014") 4 else 0) + 1.0
        }
        val total = weights.sum()
        var acc = 0.0
        return words.mapIndexed { i, m ->
            val at = first + ((last - first) * acc / total).toInt()
            acc += weights[i]
            Word(s.start + m.range.first, s.start + m.range.last + 1, at)
        }
    }

    fun estimateSeconds(script: String) = sentences(script).sumOf { it.shown.length / 16.0 + 0.5 }
}
