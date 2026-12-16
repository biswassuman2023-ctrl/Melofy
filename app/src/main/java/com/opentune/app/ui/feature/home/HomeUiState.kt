package com.opentune.app.ui.feature.home

import androidx.compose.runtime.Immutable
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.playback.controller.QueueEntry
import com.opentune.app.playback.controller.RepeatMode
import java.time.DayOfWeek
import java.time.ZonedDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Home: a greeting, and what the queue holds. Nothing here is invented: it is the player's, and the play history's. */
@Immutable
data class HomeUiState(
    val greeting: Greeting,
    val stage: HomeStage = HomeStage.Loading,
    /** The last few songs played; none when nothing has been, or it can't be read. */
    val recent: List<Song> = emptyList(),
)

/** "Thursday night": the day and the part of it, from the phone's clock. */
@Immutable
data class Greeting(val day: DayOfWeek, val part: DayPart)

enum class DayPart { MORNING, AFTERNOON, EVENING, NIGHT }

/**
 * Morning 5 to 12, afternoon to 17, evening to 21, then night. The small hours still belong to the
 * night before: at 2 on Friday morning it is "Thursday night".
 */
fun greetingAt(time: ZonedDateTime): Greeting {
    val hour = time.hour
    return when {
        hour < MORNING_FROM -> Greeting(time.dayOfWeek.minus(1), DayPart.NIGHT)
        hour < AFTERNOON_FROM -> Greeting(time.dayOfWeek, DayPart.MORNING)
        hour < EVENING_FROM -> Greeting(time.dayOfWeek, DayPart.AFTERNOON)
        hour < NIGHT_FROM -> Greeting(time.dayOfWeek, DayPart.EVENING)
        else -> Greeting(time.dayOfWeek, DayPart.NIGHT)
    }
}

private const val MORNING_FROM = 5
private const val AFTERNOON_FROM = 12
private const val EVENING_FROM = 17
private const val NIGHT_FROM = 21

@Immutable
sealed interface HomeStage {
    /** Playback hasn't answered yet: a cover-shaped space for at most half a second after it does. */
    data object Loading : HomeStage

    /** Nothing is queued. */
    data object Empty : HomeStage

    /** The song in the queue now, how it stands, and what follows it (null when nothing does). */
    data class Listening(val song: HomeSong, val now: NowState, val next: HomeNext?) : HomeStage
}

@Immutable
data class HomeSong(val id: SongId, val title: String, val artist: String?, val coverUrl: String?)

/** What Home says above the song's name. */
@Immutable
sealed interface NowState {
    data object Playing : NowState

    data object Finding : NowState

    /** A problem stopped it here; Play tries again. */
    data object Stopped : NowState

    /** Paused [at] that point; zero when it hasn't started. */
    data class Paused(val at: Duration) : NowState
}

/** What comes after the song. While shuffled Melofy doesn't know the order, so it claims none. */
@Immutable
sealed interface HomeNext {
    /** Up to three covers, in the order they come. */
    val covers: List<HomeSong>

    /** [covers] first is the next song; [more] songs follow it. */
    data class InOrder(override val covers: List<HomeSong>, val more: Int) : HomeNext

    /** [songs] in the queue, in an order only playback knows. */
    data class Shuffled(override val covers: List<HomeSong>, val songs: Int) : HomeNext
}

/** Home's view of playback, once it has answered; null while it hasn't. */
fun PlaybackState.toHomeStage(): HomeStage? {
    if (connection != ConnectionStatus.CONNECTED) return null
    val current = currentEntry ?: return HomeStage.Empty
    val index = currentIndex ?: 0
    return HomeStage.Listening(current.toHomeSong(), nowState(), next(index))
}

private fun PlaybackState.nowState(): NowState = when {
    problem != null && problem.stoppedPlayback && problem.songId == currentEntry?.songId && status == PlayerStatus.IDLE ->
        NowState.Stopped
    playWhenReady && status == PlayerStatus.BUFFERING -> NowState.Finding
    playWhenReady && status == PlayerStatus.READY -> NowState.Playing
    else -> NowState.Paused(if (status == PlayerStatus.ENDED) Duration.ZERO else position.inWholeSeconds.seconds)
}

private fun PlaybackState.next(index: Int): HomeNext? {
    if (shuffleEnabled) {
        val others = queue.filterIndexed { at, _ -> at != index }
        return if (others.isEmpty()) null else HomeNext.Shuffled(others.take(COVERS).map { it.toHomeSong() }, queue.size)
    }
    val after = queue.drop(index + 1).ifEmpty { if (repeatMode == RepeatMode.ALL) queue.take(index) else emptyList() }
    return if (after.isEmpty()) null else HomeNext.InOrder(after.take(COVERS).map { it.toHomeSong() }, after.size - 1)
}

private fun QueueEntry.toHomeSong() = HomeSong(songId, title, artistLine, artworkUrl)

private const val COVERS = 3
