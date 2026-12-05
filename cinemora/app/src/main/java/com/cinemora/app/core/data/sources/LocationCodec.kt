package com.cinemora.app.core.data.sources

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Saved folders (WebDAV, SMB) as a small JSON list of string maps; the whole text is stored encrypted. */
object LocationCodec {
    fun encode(list: List<Map<String, String>>): String = buildJsonArray {
        list.forEach { m -> add(buildJsonObject { m.forEach { (k, v) -> put(k, v) } }) }
    }.toString()

    fun decode(text: String): List<Map<String, String>> = runCatching {
        (Json.parseToJsonElement(text) as? JsonArray).orEmpty().mapNotNull { e ->
            (e as? JsonObject)?.mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull.orEmpty() }
        }
    }.getOrDefault(emptyList())
}
