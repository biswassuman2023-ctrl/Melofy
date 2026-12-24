package com.opentune.app.provider.youtube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/* Small readers for YouTube Music's JSON, shared by the search and browse mappers. */

internal fun JsonElement.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
internal fun JsonElement.array(key: String): JsonArray? = (this as? JsonObject)?.get(key) as? JsonArray
internal fun JsonElement.string(key: String): String? =
    ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content

internal fun JsonObject.runsText(): String? = array("runs")?.joinToString("") { it.text() }
internal fun JsonElement.text(): String = (this as? JsonObject)?.string("text").orEmpty()

/** Every object stored under [key] anywhere in the tree, in document order (not inside one found). */
internal fun JsonElement.findAll(key: String): List<JsonObject> {
    val found = mutableListOf<JsonObject>()
    fun walk(element: JsonElement) {
        when (element) {
            is JsonObject -> element.forEach { (name, value) ->
                if (name == key && value is JsonObject) found += value else walk(value)
            }
            is JsonArray -> element.forEach(::walk)
            else -> Unit
        }
    }
    walk(this)
    return found
}

/** Runs split where a lone " • " run stands between them. */
internal fun JsonArray.splitOnBullets(): List<List<JsonElement>> {
    val groups = mutableListOf(mutableListOf<JsonElement>())
    forEach { run -> if (run.text().trim() == BULLET) groups += mutableListOf<JsonElement>() else groups.last() += run }
    return groups.filter { it.isNotEmpty() }
}

/** The browse id a run or item links to, when it links to a page of [pageType]. */
internal fun JsonElement.browseIdFor(pageType: String): String? {
    val browse = obj("navigationEndpoint")?.obj("browseEndpoint") ?: return null
    return browse.string("browseId")?.takeIf { browse.pageType() == pageType && it.isNotBlank() }
}

internal fun JsonObject.pageType(): String? =
    obj("browseEndpointContextSupportedConfigs")?.obj("browseEndpointContextMusicConfig")?.string("pageType")

/** The widest picture under a `musicThumbnailRenderer` (or a `thumbnail` holding one). */
internal fun JsonElement.largestThumbnail(): String? =
    (obj("musicThumbnailRenderer") ?: obj("thumbnail")?.obj("musicThumbnailRenderer"))
        ?.obj("thumbnail")?.array("thumbnails")
        ?.mapNotNull { it as? JsonObject }
        ?.maxByOrNull { it.string("width")?.toIntOrNull() ?: 0 }
        ?.string("url")?.takeIf(String::isNotBlank)

internal const val PAGE_TYPE_ARTIST = "MUSIC_PAGE_TYPE_ARTIST"
internal const val PAGE_TYPE_ALBUM = "MUSIC_PAGE_TYPE_ALBUM"
internal const val PAGE_TYPE_PLAYLIST = "MUSIC_PAGE_TYPE_PLAYLIST"
internal const val BULLET = "•"
