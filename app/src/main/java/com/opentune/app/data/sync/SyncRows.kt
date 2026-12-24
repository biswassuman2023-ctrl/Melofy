package com.opentune.app.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A song as the cloud keeps it. [key] is "source/its id there", the same on every phone. */
@Serializable
internal data class CloudSong(
    val key: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val artwork: String? = null,
    val duration: Long? = null,
    val isrc: String? = null,
)

/** One change on its way to the cloud (`push_library` in `supabase/migrations`). */
@Serializable
internal data class CloudChange(
    val kind: String,
    val seq: Long,
    val at: Long,
    val base: Long,
    val first: Boolean = false,
    val id: String? = null,
    val name: String? = null,
    val created: Long? = null,
    val deleted: Boolean? = null,
    val on: Boolean? = null,
    val added: Long? = null,
    val rank: String? = null,
    val song: CloudSong? = null,
)

/** One row from the cloud, as it stands there. */
@Serializable
internal data class CloudRow(
    val kind: String,
    val rev: Long,
    val at: Long,
    val id: String = "",
    val name: String? = null,
    val created: Long? = null,
    val deleted: Boolean = false,
    val on: Boolean = false,
    val added: Long? = null,
    val rank: String? = null,
    val song: CloudSong? = null,
)

@Serializable
internal data class CloudPage(
    val rows: List<CloudRow>,
    /** The number of the account's newest change. */
    val head: Long,
    val next: Long,
    val more: Boolean,
)

@Serializable
internal data class CloudAnswer(
    /** What stood against a change that was sent, and now holds here too. */
    @SerialName("lost") val lost: List<CloudRow> = emptyList(),
)

/** A song that was played: by this phone when sent, by all others together when fetched. */
@Serializable
internal data class CloudPlays(val song: CloudSong, val plays: Int, val last: Long)

/** What was taken out of the history, up to when. An empty [key]: all of it. */
@Serializable
internal data class CloudForgotten(val key: String, val at: Long)

@Serializable
internal data class CloudHistory(
    val head: Long,
    /** This phone hadn't heard of something taken out, so its plays weren't taken. */
    val behind: Boolean = false,
    val forgotten: List<CloudForgotten> = emptyList(),
    val rows: List<CloudPlays> = emptyList(),
)

/** A choice on its way to the cloud. [base] is the stamp of the one it replaces, 0 when it knew of none. */
@Serializable
internal data class CloudChoice(val name: String, val value: String, val at: Long, val base: Long)

@Serializable
internal data class CloudSetting(val name: String, val value: String, val stamp: Long)

@Serializable
internal data class CloudSettings(val settings: List<CloudSetting> = emptyList())

internal const val FAVOURITE = "favourite"
internal const val PLAYLIST = "playlist"
internal const val TRACK = "track"
internal const val PLACE = "place"
internal const val ORDER = "order"

internal val syncJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}
