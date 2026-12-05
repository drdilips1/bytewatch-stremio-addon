package com.cinemora.app.core.data.metadata

import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleDetails
import com.cinemora.app.core.model.TitleType

/** A list of titles a provider can produce. */
sealed interface Feed {
    val type: TitleType
    data class Popular(override val type: TitleType) : Feed
    data class TopRated(override val type: TitleType, val genre: String? = null) : Feed
    data class Genre(override val type: TitleType, val genre: String) : Feed
    data class Year(override val type: TitleType, val year: Int) : Feed
}

/**
 * Where artwork and descriptions come from. Metadata never implies a playable stream: playback comes
 * from source adapters (later phases), matched to titles by id.
 */
interface MetadataProvider {
    val name: String
    val genres: List<String>
    suspend fun feed(feed: Feed, skip: Int = 0): List<Title>
    suspend fun search(type: TitleType, query: String): List<Title>
    suspend fun details(type: TitleType, id: String): TitleDetails
}
