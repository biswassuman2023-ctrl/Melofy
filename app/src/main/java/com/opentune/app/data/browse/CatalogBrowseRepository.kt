package com.opentune.app.data.browse

import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.BrowseFeed
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionPage
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.BrowseRepository
import com.opentune.app.domain.repository.Browsed
import com.opentune.app.domain.repository.SongIdentityRepository
import com.opentune.app.provider.api.BrowseCapability
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.provider.registry.ProviderRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * Browses the first enabled catalogue that can ([BrowseCapability], today YouTube). Answers are kept
 * in memory for the life of the process: a mood or an album opened twice is asked for once.
 */
@Singleton
class CatalogBrowseRepository @Inject constructor(
    private val registry: ProviderRegistry,
    private val identity: SongIdentityRepository,
    @param:ApplicationScope private val scope: CoroutineScope,
) : BrowseRepository {

    private val feedState = MutableStateFlow<Browsed<BrowseFeed>>(Browsed.Loading)
    private val moodsState = MutableStateFlow<Browsed<List<MoodCategory>>>(Browsed.Loading)
    private val feedStarted = AtomicBoolean(false)
    private val moodsStarted = AtomicBoolean(false)
    private var feedJob: Job? = null
    private var moodsJob: Job? = null
    private val moodPages = ConcurrentHashMap<CollectionRef, List<BrowseShelf>>()
    private val collections = ConcurrentHashMap<CollectionRef, CollectionPage>()

    override val feed: Flow<Browsed<BrowseFeed>> = feedState.onSubscription {
        if (feedStarted.compareAndSet(false, true)) feedJob = scope.launch { loadFeed() }
    }

    override val moods: Flow<Browsed<List<MoodCategory>>> = moodsState.onSubscription {
        if (moodsStarted.compareAndSet(false, true)) moodsJob = scope.launch { loadMoods() }
    }

    override fun retry() {
        if (feedStarted.get() && feedState.value is Browsed.Missing && feedJob?.isActive != true) {
            feedState.value = Browsed.Loading
            feedJob = scope.launch { loadFeed() }
        }
        if (moodsStarted.get() && moodsState.value is Browsed.Missing && moodsJob?.isActive != true) {
            moodsState.value = Browsed.Loading
            moodsJob = scope.launch { loadMoods() }
        }
    }

    override suspend fun mood(ref: CollectionRef): AppResult<List<BrowseShelf>> {
        moodPages[ref]?.let { return AppResult.Success(it) }
        val source = sourceFor(ref) ?: return AppResult.Failure(AppError.NotFound)
        return asked { source.mood(ref) }.also { if (it is AppResult.Success) moodPages[ref] = it.value }
    }

    override suspend fun collection(ref: CollectionRef): AppResult<CollectionPage> {
        collections[ref]?.let { return AppResult.Success(it) }
        val source = sourceFor(ref) ?: return AppResult.Failure(AppError.NotFound)
        return when (val page = asked { source.collection(ref) }) {
            is AppResult.Failure -> page
            is AppResult.Success -> {
                val songs = withIds(page.value.songs)
                if (songs.isEmpty()) return AppResult.Failure(AppError.NotFound)
                val opened = CollectionPage(page.value.card, songs, page.value.detail)
                collections[ref] = opened
                AppResult.Success(opened)
            }
        }
    }

    private suspend fun loadFeed() {
        val source = firstSource() ?: return run { feedState.value = Browsed.Missing(DiscoveryGap.NO_SOURCE) }
        val (releases, featured) = coroutineScope {
            val releases = async { asked { source.releases() } }
            val featured = async { asked { source.featured() } }
            releases.await() to featured.await()
        }
        if (releases is AppResult.Failure && featured is AppResult.Failure) {
            feedState.value = Browsed.Missing(gapOf(releases.error, featured.error))
            return
        }
        val found = (releases as? AppResult.Success)?.value
        val feed = BrowseFeed(
            albums = found?.albums.orEmpty(),
            videos = withIds(found?.videos.orEmpty()),
            mixes = (featured as? AppResult.Success)?.value.orEmpty(),
        )
        feedState.value = if (feed.albums.isEmpty() && feed.videos.isEmpty() && feed.mixes.isEmpty()) {
            Browsed.Missing(DiscoveryGap.NOTHING_FOUND)
        } else {
            Browsed.Ready(feed)
        }
    }

    private suspend fun loadMoods() {
        val source = firstSource() ?: return run { moodsState.value = Browsed.Missing(DiscoveryGap.NO_SOURCE) }
        moodsState.value = when (val moods = asked { source.moods() }) {
            is AppResult.Failure -> Browsed.Missing(gapOf(moods.error))
            is AppResult.Success ->
                if (moods.value.isEmpty()) Browsed.Missing(DiscoveryGap.NOTHING_FOUND) else Browsed.Ready(moods.value)
        }
    }

    private suspend fun withIds(songs: List<CatalogSong>): List<Song> {
        if (songs.isEmpty()) return emptyList()
        val ids = identity.songIdsFor(songs.map { it.ref })
        return songs.map { it.toSong(ids.getValue(it.ref)) }
    }

    private suspend fun firstSource(): BrowseCapability? = registry.enabledProvidersWith<BrowseCapability>().firstOrNull()

    /** The enabled source a ref belongs to; none when that source is turned off. */
    private suspend fun sourceFor(ref: CollectionRef): BrowseCapability? =
        registry.enabledProvidersWith<BrowseCapability>().firstOrNull { (it as? CatalogProvider)?.id == ref.providerId }

    /** One request, given at most [TIMEOUT]; running out counts as a network failure. */
    private suspend fun <T> asked(call: suspend () -> AppResult<T>): AppResult<T> =
        withTimeoutOrNull(TIMEOUT) { call() } ?: AppResult.Failure(AppError.Network)

    private fun gapOf(vararg errors: AppError): DiscoveryGap =
        if (errors.all { it == AppError.Network }) DiscoveryGap.OFFLINE else DiscoveryGap.FAILED

    private companion object {
        val TIMEOUT = 15.seconds
    }
}
