package com.cinemora.app.core.data.sources

import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** One entry of an M3U / M3U8 playlist. */
data class PlaylistEntry(val name: String, val url: String, val group: String?, val logo: String?, val tvgId: String? = null)

/** A parsed playlist, with the TV guide address its header names (url-tvg / x-tvg-url), if any. */
data class Playlist(val entries: List<PlaylistEntry>, val guideUrl: String?)

/** A playlist the user added. Its address can include a login, so the list is kept encrypted. */
data class SavedPlaylist(val name: String, val url: String)

object M3u {
    private val attr = Regex("""([a-zA-Z0-9-]+)="([^"]*)"""")

    /** Reads #EXTINF entries (with tvg-logo and group-title); plain lists of links work too. */
    fun parse(text: String): List<PlaylistEntry> = parsePlaylist(text).entries

    fun parsePlaylist(text: String): Playlist {
        val out = ArrayList<PlaylistEntry>()
        var guide: String? = null
        var pendingName: String? = null
        var pendingAttrs: Map<String, String> = emptyMap()
        var pendingGroup: String? = null
        text.lineSequence().map { it.trim().removePrefix("﻿") }.forEach { line ->
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val a = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    guide = (a["url-tvg"] ?: a["x-tvg-url"])?.split(',')?.map { it.trim() }?.firstOrNull { it.startsWith("http", true) }
                }
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val head = line.substringBefore(',', line)
                    pendingAttrs = attr.findAll(head).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    pendingName = line.substringAfter(',', "").trim().ifEmpty { pendingAttrs["tvg-name"] }
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> pendingGroup = line.substringAfter(':').trim().ifEmpty { null }
                line.startsWith("#") -> Unit
                line.startsWith("http://", true) || line.startsWith("https://", true) || line.startsWith("rtsp://", true) -> {
                    val name = pendingName ?: line.substringAfterLast('/').substringBefore('?').substringBeforeLast('.').ifEmpty { line }
                    out += PlaylistEntry(
                        name = name, url = line,
                        group = pendingAttrs["group-title"]?.ifBlank { null } ?: pendingGroup,
                        logo = pendingAttrs["tvg-logo"]?.ifBlank { null },
                        tvgId = pendingAttrs["tvg-id"]?.ifBlank { null },
                    )
                    pendingName = null; pendingAttrs = emptyMap(); pendingGroup = null
                }
            }
        }
        return Playlist(out, guide)
    }
}

class PlaylistRepository(private val http: OkHttpClient, private val secrets: SecretStore) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _playlists = MutableStateFlow(load())
    val playlists: StateFlow<List<SavedPlaylist>> = _playlists

    private fun load(): List<SavedPlaylist> = secrets.get(KEY)?.let { raw ->
        runCatching {
            (json.parseToJsonElement(raw) as JsonArray).mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                SavedPlaylist((o["name"] as? JsonPrimitive)?.contentOrNull ?: "Playlist", (o["url"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null)
            }
        }.getOrNull()
    }.orEmpty()

    private fun save(list: List<SavedPlaylist>) {
        secrets.put(KEY, buildJsonArray { list.forEach { p -> add(buildJsonObject { put("name", p.name); put("url", p.url) }) } }.toString())
        _playlists.value = list
    }

    /** Checks the address gives a playlist, then keeps it. */
    suspend fun add(name: String, url: String): Int {
        val clean = url.trim()
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) throw IOException("Enter an http(s) address")
        val entries = fetch(clean)
        if (entries.isEmpty()) throw IOException("That address didn't return any playlist entries")
        val label = name.trim().ifEmpty { clean.substringAfter("://").substringBefore('/') }
        save(_playlists.value.filter { it.url != clean } + SavedPlaylist(label, clean))
        return entries.size
    }

    fun remove(url: String) = save(_playlists.value.filter { it.url != url })

    suspend fun fetch(url: String): List<PlaylistEntry> = fetchPlaylist(url).entries

    suspend fun fetchPlaylist(url: String): Playlist = withContext(Dispatchers.IO) {
        val text = try {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("The playlist server answered ${r.code}")
                r.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            // The address may hold a login: never repeat it in the message.
            throw IOException(e.message?.takeIf { it.startsWith("The playlist server") } ?: "Couldn't load the playlist. Check the address and your connection.")
        }
        M3u.parsePlaylist(text)
    }

    private companion object { const val KEY = "m3u_playlists" }
}
