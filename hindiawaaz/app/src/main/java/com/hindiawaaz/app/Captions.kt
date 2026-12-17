package com.hindiawaaz.app

/**
 * SRT captions for a saved audio file: one cue per piece as it was written (exact times), long pieces split
 * into shorter cues (timed by length), at most two lines of about 42 characters each, as video players expect.
 */
object Captions {
    class Cue(val startMs: Long, val endMs: Long, val text: String)

    private const val LINE = 42

    /** Cues for [text] spoken from [startMs] to [endMs]: split when longer than two caption lines. */
    fun cues(text: String, startMs: Long, endMs: Long): List<Cue> {
        val t = text.replace(Regex("""\s+"""), " ").trim()
        if (t.isEmpty() || endMs <= startMs) return emptyList()
        val chunks = split(t, LINE * 2)
        val total = chunks.sumOf { it.length }.coerceAtLeast(1)
        var at = startMs
        return chunks.mapIndexed { i, c ->
            val end = if (i == chunks.lastIndex) endMs else at + (endMs - startMs) * c.length / total
            Cue(at, end, wrap(c)).also { at = end }
        }
    }

    /**
     * Text cut into even pieces of at most about [max] characters: at a clause break (comma…) near each even point,
     * else the nearest space. Cutting at the last space before [max] left one-word captions ("idea.") that flashed
     * for a third of a second.
     */
    private fun split(t: String, max: Int): List<String> {
        val n = (t.length + max - 1) / max
        if (n <= 1) return listOf(t)
        val out = ArrayList<String>()
        var rest = t
        for (k in n downTo 2) {
            val target = rest.length / k.toDouble()
            val clauses = Regex("""[,;:\u2014\u2013\u0964]\s""").findAll(rest).map { it.range.first + 1 }.filter { kotlin.math.abs(it - target) <= 14 }
            val spaces = rest.indices.filter { rest[it] == ' ' }
            val cut = clauses.minByOrNull { kotlin.math.abs(it - target) } ?: spaces.minByOrNull { kotlin.math.abs(it - target) } ?: break
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }

    /** Two lines when longer than one, broken at the space nearest the middle. */
    private fun wrap(c: String): String {
        if (c.length <= LINE) return c
        val mid = c.length / 2
        val spaces = c.indices.filter { c[it] == ' ' }
        val at = spaces.minByOrNull { kotlin.math.abs(it - mid) } ?: return c
        return c.substring(0, at) + "\n" + c.substring(at + 1)
    }

    private fun time(ms: Long) = "%02d:%02d:%02d,%03d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)

    /** The SRT file's text. */
    fun srt(cues: List<Cue>): String = buildString {
        cues.forEachIndexed { i, c ->
            append(i + 1).append('\n')
            append(time(c.startMs)).append(" --> ").append(time(c.endMs)).append('\n')
            append(c.text).append("\n\n")
        }
    }
}
