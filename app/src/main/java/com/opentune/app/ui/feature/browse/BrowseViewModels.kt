package com.opentune.app.ui.feature.browse

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.BrowseFeed
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionPage
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.repository.BrowseRepository
import com.opentune.app.domain.repository.Browsed
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverLightSource
import com.opentune.app.ui.light.coverLights
import com.opentune.app.ui.navigation.CollectionRoute
import com.opentune.app.ui.navigation.MoodRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Home's and Explore's sections from the catalogue: new releases, videos, mixes, and the moods. */
@HiltViewModel
class BrowseViewModel @Inject constructor(private val browse: BrowseRepository, covers: CoverLightSource) : ViewModel() {
    val feed: StateFlow<Browsed<BrowseFeed>> =
        browse.feed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Browsed.Loading)
    val moods: StateFlow<Browsed<List<MoodCategory>>> =
        browse.moods.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Browsed.Loading)

    /** The light of the release Explore leads with. Loaded only while Explore collects it. */
    val lead: StateFlow<CoverLight?> = browse.feed
        .map { feed -> (feed as? Browsed.Ready)?.value?.let(::leadRelease)?.artwork?.url }
        .coverLights(covers)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val moodPictures = MoodPictures(browse)

    /** A cover for each mood, as they come. Asked for only while Home or Explore collects it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pictures: StateFlow<Map<CollectionRef, String>> = browse.moods
        .flatMapLatest { moods -> moodPictures.of((moods as? Browsed.Ready)?.value.orEmpty()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun retry() = browse.retry()
}

/** What a page of the catalogue shows: loading, its content, or why it has none. */
sealed interface PageState<out T> {
    data object Loading : PageState<Nothing>
    data class Ready<T>(val value: T) : PageState<T>

    /** [offline]: the connection failed, rather than the page. */
    data class Failed(val offline: Boolean, val gone: Boolean = false) : PageState<Nothing>
}

/** Asks [load] once, and again on [retry] after a failure. */
abstract class PageViewModel<T>(private val load: suspend () -> AppResult<T>) : ViewModel() {
    private val state = MutableStateFlow<PageState<T>>(PageState.Loading)
    val page: StateFlow<PageState<T>> = state.asStateFlow()

    init {
        fetch()
    }

    fun retry() {
        if (state.value is PageState.Failed) fetch()
    }

    private fun fetch() {
        state.value = PageState.Loading
        viewModelScope.launch {
            state.value = when (val result = load()) {
                is AppResult.Success -> PageState.Ready(result.value)
                is AppResult.Failure -> PageState.Failed(offline = result.error == AppError.Network, gone = result.error == AppError.NotFound)
            }
        }
    }
}

/** One mood's or genre's shelves of playlists. */
@HiltViewModel
class MoodViewModel @Inject constructor(saved: SavedStateHandle, browse: BrowseRepository) :
    PageViewModel<List<BrowseShelf>>(load = { browse.mood(saved.toRoute<MoodRoute>().ref()) }) {
    val title: String = saved.toRoute<MoodRoute>().title
}

/** An album or playlist and its songs. */
@HiltViewModel
class CollectionViewModel @Inject constructor(saved: SavedStateHandle, browse: BrowseRepository) :
    PageViewModel<CollectionPage>(load = { browse.collection(saved.toRoute<CollectionRoute>().ref()) }) {
    val title: String = saved.toRoute<CollectionRoute>().title
}

internal fun MoodRoute.ref() = CollectionRef(ProviderId(providerId), id, params)
internal fun CollectionRoute.ref() = CollectionRef(ProviderId(providerId), id, params)
internal fun MoodCategory.route() = MoodRoute(ref.providerId.value, ref.id, ref.params, title)
internal fun com.opentune.app.domain.model.CollectionCard.route() = CollectionRoute(ref.providerId.value, ref.id, ref.params, title)
