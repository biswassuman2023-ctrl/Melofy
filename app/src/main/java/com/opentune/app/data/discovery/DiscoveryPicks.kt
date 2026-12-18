package com.opentune.app.data.discovery

import com.opentune.app.domain.model.Song
import com.opentune.app.provider.resolver.matching.TextNormalizer
import com.opentune.app.provider.resolver.matching.TitleParser
import com.opentune.app.provider.resolver.matching.VersionMarker
import kotlin.random.Random

/**
 * What the catalogue is asked for Home: names of styles of music, never song or artist names, and
 * never "hits", "top", "best" or "songs", which bring back compilations and uploads named after
 * those words (seen live, 2026-12-18). The songs themselves are whatever the catalogue returns.
 * Three a day, a different three each day.
 */
internal object DiscoveryQueries {
    val ALL = listOf(
        "indie pop",
        "soul",
        "classic rock",
        "jazz",
        "hip hop",
        "r&b",
        "bossa nova",
        "synthpop",
        "reggae",
        "blues",
        "classic funk",
        "indie folk",
        "k-pop",
        "latin pop",
        "bollywood",
        "afrobeats",
        "city pop",
        "disco",
    )

    /** The three for [day] (days since 1970): neighbouring days share none. */
    fun forDay(day: Long, count: Int = PER_DAY): List<String> {
        val start = Math.floorMod(day * count, ALL.size.toLong()).toInt()
        return List(count) { ALL[(start + it) % ALL.size] }
    }

    const val PER_DAY = 3
}

/**
 * The songs worth offering from what the catalogue returned: each with a cover, one recording
 * each (the same title by the same artist counts once), no karaoke, nightcore, sped-up, slowed or
 * 8D versions, and nothing [notASong] rejects. Artists with no real name (blank, or "null" as
 * sent) are left out, and a song with none left is dropped. Order is kept.
 */
internal fun discoveryPool(found: List<Song>): List<Song> {
    val seen = HashSet<String>()
    return found.mapNotNull(::withNamedArtists).filter { song ->
        if (song.artwork == null || notASong(song) != null) return@filter false
        val title = TitleParser.parse(song.title)
        if (title.markers.any { it in Unwanted }) return@filter false
        val artist = TextNormalizer.artistNames(song.artists.map { it.name }).minOrNull().orEmpty()
        seen.add(TextNormalizer.text(title.core) + "|" + artist) && seen.add("id:" + song.id.value)
    }
}

/**
 * Up to [count] songs from [pool] in an order drawn with [seed]: one song per artist first, then
 * a second from each, and so on, so the first cards are all by different people. The same seed
 * gives the same order.
 */
internal fun discoveryPicks(pool: List<Song>, seed: Long, count: Int = MOST_PICKED): List<Song> {
    val random = Random(seed)
    val byArtist = pool.shuffled(random).groupBy { song -> song.artists.firstOrNull()?.name?.let(TextNormalizer::text).orEmpty() }
    val queues = byArtist.values.shuffled(random).map { ArrayDeque(it) }
    val picked = ArrayList<Song>(count)
    while (picked.size < count && queues.any { it.isNotEmpty() }) {
        for (queue in queues) {
            if (picked.size == count) break
            queue.removeFirstOrNull()?.let(picked::add)
        }
    }
    return picked
}

/** [song] with only its artists that have a name, or null when none has. */
private fun withNamedArtists(song: Song): Song? {
    val named = song.artists.filter { artist -> artist.name.isNotBlank() && !artist.name.trim().equals("null", ignoreCase = true) }
    return when {
        named.isEmpty() -> null
        named.size == song.artists.size -> song
        else -> song.copy(artists = named)
    }
}

private val Unwanted = setOf(VersionMarker.KARAOKE, VersionMarker.NIGHTCORE, VersionMarker.SPED_UP, VersionMarker.SLOWED, VersionMarker.EIGHT_D)

/** Enough for the carousel (8) and the list under it (6). */
internal const val MOST_PICKED = 14

/** The most songs kept on the phone at once: searching stops once there are this many, and no more are saved. */
internal const val MOST_KEPT = 30

/** Why an upload is not one song: a compilation, a mix or a playlist, by the signs [notASong] reads. */
internal enum class NotASong {
    /** Longer than [LONGEST] minutes: a whole album, a mix or hours of music. */
    TOO_LONG,

    /** A title or channel that names itself a collection: "Top 100", "||", "Full Album", "Mashup", "Nonstop". */
    COLLECTION_NAME,

    /** A channel named with three or more of [LIST_WORDS], as uploads made to be found are ("Top Hits 2023, Best Songs Of 2023, 2023 Playlist"). */
    LIST_CHANNEL,

    /** Three or more of [LIST_WORDS] in the title, or two with one in the channel name, or two with a long track or an album named the same way. */
    LIST_TITLE,
}

/**
 * Null for something that looks like one song, else why not. Conservative: a single word a real
 * song can carry ("Hits Different", "1999", "Radio Ga Ga", "Top of the World") never rejects on
 * its own; only a collection's own name, an implausible length, or several of these words
 * together do.
 */
internal fun notASong(song: Song): NotASong? {
    val minutes = song.duration?.inWholeSeconds?.div(60.0)
    if (minutes != null && minutes > LONGEST) return NotASong.TOO_LONG
    val title = song.title.lowercase()
    val channel = song.artists.joinToString(", ") { it.name }.lowercase()
    val album = song.album?.title?.lowercase().orEmpty()
    if (COLLECTION.any { it.containsMatchIn(title) || it.containsMatchIn(channel) }) return NotASong.COLLECTION_NAME
    val inChannel = listWords(channel)
    if (inChannel >= 3) return NotASong.LIST_CHANNEL
    val inTitle = listWords(title)
    return when {
        inTitle >= 3 -> NotASong.LIST_TITLE
        inTitle >= 2 && (inChannel >= 1 || listWords(album) >= 3 || (minutes != null && minutes > LONG_FOR_A_SONG)) -> NotASong.LIST_TITLE
        else -> null
    }
}

/** How many different words that name lists of music [text] holds. */
private fun listWords(text: String): Int = LIST_WORDS.count { it.containsMatchIn(text) }

/** Words that name lists of music; any one of them is common in real song titles. */
private val LIST_WORDS = listOf(
    "top", "hits?", "songs", "playlists?", "mix", "best", "viral", "trending", "popular", "radio",
    "music", "instrumentals?", "classics", "oldies", "latest", "todays?", "(?:19|20)\\d\\d",
).map { Regex("\\b$it\\b") }

/** Names a collection gives itself, which a single song's title doesn't. */
private val COLLECTION = listOf(
    "\\btop \\d+\\b", "\\|\\|", "\\bfull (?:album|mix)\\b", "\\balbum complet", "\\bnon-?stop\\b",
    "\\bmash-?up\\b", "\\bmegamix\\b", "\\bmedley\\b", "\\bcompilation\\b", "\\bdj set\\b",
    "\\bcontinuous mix\\b", "\\b\\d+\\s*(?:hours?|hrs?)\\b",
).map(::Regex)

/** Minutes: no single song offered on Home is longer. */
private const val LONGEST = 15

/** Minutes: long for a song, though some are; a sign only with others. */
private const val LONG_FOR_A_SONG = 8
