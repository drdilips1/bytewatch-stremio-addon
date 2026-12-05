package com.cinemora.app.core.data.metadata

/** Decides which of a person's TMDB credits belong on their page, and merges duplicates. */
object PersonFilter {
    /** TMDB TV genres that aren't the person's work: Talk, News, Reality. */
    private val NOT_WORK = setOf(10767, 10763, 10764)
    private val SELF = Regex("""^(self|himself|herself|themselves|narrator \(voice\)|host|guest)\b""", RegexOption.IGNORE_CASE)
    private val AWARDS = Regex("""award|oscars|filmfare|ceremony|academy awards|golden globe""", RegexOption.IGNORE_CASE)

    fun keep(mediaType: String?, genreIds: List<Int>, character: String?): Boolean {
        if (mediaType != "movie" && mediaType != "tv") return false
        if (mediaType == "tv" && genreIds.any { it in NOT_WORK }) return false
        if (character != null && SELF.containsMatchIn(character.trim()) && !character.contains("voice", true)) return false
        return true
    }

    fun isAwardShow(name: String) = AWARDS.containsMatchIn(name)

    /**
     * One entry per title and department (an actor-director keeps both), roles joined, newest first;
     * titles without a date (announced, unreleased) go first, like "upcoming".
     */
    fun merge(credits: List<PersonCredit>): List<PersonCredit> =
        credits.filterNot { isAwardShow(it.title.name) }
            .groupBy { it.title.id to it.department }
            .map { (_, same) -> same.first().copy(role = same.mapNotNull { it.role?.takeIf { r -> r.isNotBlank() } }.distinct().joinToString(" · ").ifEmpty { null }, popularity = same.maxOf { it.popularity }) }
            .sortedWith(compareByDescending<PersonCredit> { it.year ?: "9999" }.thenByDescending { it.popularity })
}
