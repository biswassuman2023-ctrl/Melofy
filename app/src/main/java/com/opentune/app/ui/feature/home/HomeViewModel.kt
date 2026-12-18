package com.opentune.app.ui.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.FavouriteSong
import com.opentune.app.domain.model.PlayedSong
import com.opentune.app.domain.repository.DiscoveryRepository
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverLightSource
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/**
 * Home: the greeting from the phone's clock, the songs played most and the ones played last, from
 * the library on this phone, and songs to discover only while the user has too few of their own
 * ([needsDiscovery]): a returning listener's Home asks no catalogue. Playing them goes through the
 * activity's library actions.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val clock: Clock,
    history: PlayHistoryRepository,
    favourites: FavouritesRepository,
    playlists: UserPlaylistRepository,
    downloads: DownloadsRepository,
    private val covers: CoverLightSource,
    private val discovery: DiscoveryRepository,
) : ViewModel() {

    /** The phone's own time zone; tests set another. */
    internal var zone: ZoneId = ZoneId.systemDefault()

    private val retries = MutableStateFlow(0)

    val ui: StateFlow<HomeUiState> =
        combine(greetings(), stages(history, favourites)) { greeting, stage -> HomeUiState(greeting, stage) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), HomeUiState(greetingNow()))

    /** What the "Your Melofy" panel counts; null until all three have been read. */
    val yourMelofy: StateFlow<YourMelofy?> = combine(
        favourites.favourites().map { it.getOrNull()?.size },
        playlists.playlists().map { it.getOrNull()?.size },
        downloads.downloads().map { result -> result.getOrNull()?.count { it.state == DownloadState.DONE } },
    ) { starred, lists, kept -> if (starred == null || lists == null || kept == null) null else YourMelofy(starred, lists, kept) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), null)

    private val shownCover = MutableStateFlow<String?>(null)

    /** The light of the carousel's card in view, for its own glow. The last stays until the next is loaded. */
    val cardLight: StateFlow<CoverLight?> = shownCover
        .mapLatest { url -> url?.let { covers.load(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), null)

    /** The carousel's card in view shows [url]. */
    fun onCardShown(url: String?) {
        shownCover.value = url
    }

    /** Reads the history again after it couldn't be read, and asks for songs to discover again. */
    fun retry() {
        retries.value++
        discovery.retry()
    }

    private fun greetingNow() = dayPartAt(clock.instant().atZone(zone))

    /** Checked once a minute, so "afternoon" becomes "evening" while Home is open. */
    private fun greetings(): Flow<DayPart> = flow {
        while (true) {
            emit(greetingNow())
            delay(1.minutes)
        }
    }.distinctUntilChanged()

    private fun stages(history: PlayHistoryRepository, favourites: FavouritesRepository): Flow<HomeStage> =
        retries.flatMapLatest {
            combine(
                history.recentlyPlayed().map { it.getOrNull() },
                favourites.favourites().map { it.getOrNull().orEmpty() },
            ) { played: List<PlayedSong>?, starred: List<FavouriteSong> -> played to starred }
        }.flatMapLatest { (played, starred) ->
            if (needsDiscovery(played, starred)) {
                discovery.discovery.map { homeStage(played, starred, it) }
            } else {
                flowOf(homeStage(played, starred))
            }
        }.distinctUntilChanged()

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}
