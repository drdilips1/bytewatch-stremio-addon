package com.cinemora.app.core.model

enum class TitleType(val key: String, val label: String) {
    Movie("movie", "Movies"),
    Series("series", "Series");

    companion object {
        fun from(key: String): TitleType = entries.firstOrNull { it.key == key } ?: Movie
    }
}

/** A movie or series as shown in lists. Metadata only: it says nothing about whether it is playable. */
data class Title(
    val id: String,
    val type: TitleType,
    val name: String,
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val year: String? = null,
    val rating: Double? = null,
    val genres: List<String> = emptyList(),
    val overview: String? = null,
)

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val name: String,
    val overview: String?,
    val thumbnail: String?,
    val released: String?,
)

data class TitleDetails(
    val title: Title,
    val runtime: String?,
    val cast: List<String>,
    val directors: List<String>,
    val writers: List<String>,
    val episodes: List<Episode>,
    val trailerYoutubeId: String?,
) {
    /** Season numbers in viewing order, specials (season 0) last. */
    val seasons: List<Int>
        get() = episodes.map { it.season }.distinct().sortedWith(compareBy({ it == 0 }, { it }))
}
