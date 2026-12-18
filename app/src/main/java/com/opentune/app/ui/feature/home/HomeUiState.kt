package com.opentune.app.ui.feature.home

import androidx.compose.runtime.Immutable
import com.opentune.app.domain.model.Discovery
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.FavouriteSong
import com.opentune.app.domain.model.PlayedSong
import com.opentune.app.domain.model.Song
import java.time.ZonedDateTime

/**
 * Home: a greeting, the songs played most, and the ones played last. With too little of the user's
 * own, songs to discover from the catalogue fill in. Nothing here is invented: every song is one the
 * user has played or starred, or one a catalogue returned.
 */
@Immutable
data class HomeUiState(
    val greeting: DayPart,
    val stage: HomeStage = HomeStage.Loading,
)

/** What is kept on this phone, for the "Your Melofy" panel. */
@Immutable
data class YourMelofy(val favourites: Int, val playlists: Int, val downloads: Int)

/** "Good morning", "Good afternoon" or "Good evening", from the phone's clock. */
enum class DayPart { MORNING, AFTERNOON, EVENING }

/** Morning from 5:00 to 11:59, afternoon from 12:00 to 16:59, evening from 17:00 to 4:59. */
fun dayPartAt(time: ZonedDateTime): DayPart = when (time.hour) {
    in MORNING_FROM until AFTERNOON_FROM -> DayPart.MORNING
    in AFTERNOON_FROM until EVENING_FROM -> DayPart.AFTERNOON
    else -> DayPart.EVENING
}

private const val MORNING_FROM = 5
private const val AFTERNOON_FROM = 12
private const val EVENING_FROM = 17

@Immutable
sealed interface HomeStage {
    /** The library hasn't answered yet. */
    data object Loading : HomeStage

    /** Nothing has been played or starred, and there are no songs to discover, because of [why]. */
    data class Empty(val why: DiscoveryGap? = null) : HomeStage

    /** What has been played can't be read. */
    data object Failed : HomeStage

    /**
     * [featured] for the carousel and [recent] below it (one of them not empty), then [discover],
     * more songs to discover, when the carousel itself is of songs to discover.
     */
    data class Ready(val featured: List<FeaturedSong>, val recent: List<Song>, val discover: List<Song> = emptyList()) : HomeStage
}

/** A song in the carousel, and why it is there. */
@Immutable
data class FeaturedSong(val song: Song, val reason: FeaturedReason)

@Immutable
sealed interface FeaturedReason {
    data class Played(val times: Int) : FeaturedReason

    data object Favourite : FeaturedReason

    /** From the catalogue, for someone who has played and saved too little. */
    data object Discover : FeaturedReason
}

/**
 * The carousel: the songs played most (at least [MIN_PLAYS] times, most plays first, then the most
 * recent), up to [MAX_FEATURED]. While fewer than [FILL_TO] are found, the newest favourites not
 * already there fill the gaps.
 */
fun featuredFrom(history: List<PlayedSong>, favourites: List<FavouriteSong>): List<FeaturedSong> {
    val played = history
        .filter { it.playCount >= MIN_PLAYS }
        .sortedWith(compareByDescending<PlayedSong> { it.playCount }.thenByDescending { it.lastPlayedAt })
        .distinctBy { it.song.id }
        .take(MAX_FEATURED)
        .map { FeaturedSong(it.song, FeaturedReason.Played(it.playCount)) }
    if (played.size >= FILL_TO) return played
    val taken = played.mapTo(HashSet()) { it.song.id }
    val starred = favourites
        .sortedByDescending { it.addedAt }
        .filter { taken.add(it.song.id) }
        .take(FILL_TO - played.size)
        .map { FeaturedSong(it.song, FeaturedReason.Favourite) }
    return played + starred
}

/** The last songs played, newest first, leaving out those in the carousel. */
fun recentFrom(history: List<PlayedSong>, featured: List<FeaturedSong>): List<Song> {
    val shown = featured.mapTo(HashSet()) { it.song.id }
    return history
        .sortedByDescending { it.lastPlayedAt }
        .map { it.song }
        .filter { shown.add(it.id) }
        .take(MAX_RECENT)
}

/**
 * Home's stage from what the library holds; a history that can't be read is [HomeStage.Failed].
 * With fewer than [FILL_TO] songs of the user's own for the carousel, [discovery] fills in: up to
 * [FILL_TO] when some are their own, and the whole carousel and up to [MAX_DISCOVER] more below it
 * when none are. A null [discovery] wasn't asked for.
 */
fun homeStage(history: List<PlayedSong>?, favourites: List<FavouriteSong>, discovery: Discovery? = null): HomeStage {
    if (history == null) return HomeStage.Failed
    val own = featuredFrom(history, favourites)
    val recent = recentFrom(history, own)
    val shown = (own.map { it.song } + recent).mapTo(HashSet()) { it.id }
    val fresh = (discovery as? Discovery.Found)?.songs.orEmpty().filter { it.id !in shown }
    return when {
        own.size >= FILL_TO || fresh.isEmpty() -> when {
            own.isNotEmpty() || recent.isNotEmpty() -> HomeStage.Ready(own, recent)
            discovery == Discovery.Loading -> HomeStage.Loading
            else -> HomeStage.Empty((discovery as? Discovery.Missing)?.why)
        }
        own.isNotEmpty() -> HomeStage.Ready(own + fresh.take(FILL_TO - own.size).map { FeaturedSong(it, FeaturedReason.Discover) }, recent)
        else -> {
            val cards = discoverCards(fresh.size)
            HomeStage.Ready(fresh.take(cards).map { FeaturedSong(it, FeaturedReason.Discover) }, recent, fresh.drop(cards).take(MAX_DISCOVER))
        }
    }
}

/**
 * How many of [found] songs to discover go in the carousel: all of up to three, else enough to
 * leave [MAX_DISCOVER] for the list below, but never fewer than three or more than [MAX_FEATURED].
 */
internal fun discoverCards(found: Int): Int = if (found <= FILL_TO) found else (found - MAX_DISCOVER).coerceIn(FILL_TO, MAX_FEATURED)

/** Whether Home needs songs to discover: fewer than [FILL_TO] of the user's own for the carousel. */
fun needsDiscovery(history: List<PlayedSong>?, favourites: List<FavouriteSong>): Boolean =
    history != null && featuredFrom(history, favourites).size < FILL_TO

internal const val MIN_PLAYS = 2
internal const val MAX_FEATURED = 8
internal const val FILL_TO = 3
internal const val MAX_RECENT = 6
internal const val MAX_DISCOVER = 6
