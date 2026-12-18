package com.opentune.app.data.discovery

import android.util.Log
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.CatalogStatus
import com.opentune.app.domain.model.Discovery
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.CatalogRepository
import com.opentune.app.domain.repository.CoverKeeper
import com.opentune.app.domain.repository.DiscoveryRepository
import com.opentune.app.domain.repository.SongIdentityRepository
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Songs to discover from the catalogue's own search: a few kinds of music are searched for (three
 * a day, [DiscoveryQueries]) and the songs found are kept in [DiscoveryFiles] with their covers'
 * addresses, so the next start, and a start with no connection, shows them at once. The catalogue
 * is asked again only when they are a day old, or on [retry]. Nothing is played or opened: songs
 * are only shown. Within one process the order stays the same; the next start draws another.
 */
@Singleton
class CatalogDiscoveryRepository @Inject constructor(
    private val catalog: CatalogRepository,
    private val identity: SongIdentityRepository,
    private val files: DiscoveryFiles,
    private val covers: CoverKeeper,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : DiscoveryRepository {

    private val state = MutableStateFlow<Discovery>(Discovery.Loading)
    private val started = AtomicBoolean(false)
    private val work = Mutex()
    private val seed = clock.millis()
    private val coversChecked = AtomicBoolean(false)
    private var running: Job? = null

    override val discovery: Flow<Discovery> = state.onSubscription {
        if (started.compareAndSet(false, true)) running = scope.launch { load(force = false) }
    }

    override fun retry() {
        if (running?.isActive == true) return
        running = scope.launch { load(force = true) }
    }

    private suspend fun load(force: Boolean) = work.withLock {
        val saved = withContext(io) { files.pool.readPool() }
        val shown = saved?.let { songsOf(it) }.orEmpty()
        if (shown.isNotEmpty()) {
            state.value = Discovery.Found(discoveryPicks(shown, seed))
            // Saved before their covers were kept, or the cache was cleared: those found again cost nothing.
            if (coversChecked.compareAndSet(false, true)) keepCovers(shown)
        }
        val age = saved?.let { Duration.ofMillis(clock.millis() - it.fetchedAt) }
        if (!force && shown.isNotEmpty() && age != null && !age.isNegative && age < FRESH_FOR) return@withLock
        if (shown.isEmpty()) state.value = Discovery.Loading
        when (val asked = ask()) {
            is Asked.Songs -> {
                state.value = Discovery.Found(discoveryPicks(asked.pool, seed))
                save(asked.pool)
                keepCovers(asked.pool)
            }
            is Asked.Nothing -> if (shown.isEmpty()) state.value = Discovery.Missing(asked.why)
        }
    }

    /** The day's searches, one after another, until enough songs are found. */
    private suspend fun ask(): Asked {
        val found = ArrayList<Song>()
        val gaps = ArrayList<DiscoveryGap>()
        val day = clock.millis() / DAY_MILLIS
        for (query in DiscoveryQueries.forDay(day)) {
            val search = try {
                catalog.search(query, setOf(SearchType.SONG)).last()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                gaps += DiscoveryGap.FAILED
                continue
            }
            when {
                search.status == CatalogStatus.NO_PROVIDERS -> return Asked.Nothing(DiscoveryGap.NO_SOURCE)
                search.failures.isNotEmpty() && !search.hasResults ->
                    gaps += if (search.failures.all { it.error == AppError.Network }) DiscoveryGap.OFFLINE else DiscoveryGap.FAILED
            }
            found += search.results.flatMap { it.results.songs }
            if (discoveryPool(found).size >= MOST_KEPT) break
            // A connection that is down for one search is down for the next: don't knock three times.
            if (gaps.lastOrNull() == DiscoveryGap.OFFLINE) break
        }
        val pool = discoveryPool(found).take(MOST_KEPT)
        return when {
            pool.isNotEmpty() -> Asked.Songs(pool)
            gaps.isEmpty() -> Asked.Nothing(DiscoveryGap.NOTHING_FOUND)
            gaps.all { it == DiscoveryGap.OFFLINE } -> Asked.Nothing(DiscoveryGap.OFFLINE)
            else -> Asked.Nothing(DiscoveryGap.FAILED)
        }
    }

    /** The saved songs under their Melofy ids (looked up, or given, as for a search). */
    private suspend fun songsOf(saved: SavedPool): List<Song> {
        val refs = saved.songs.mapNotNull { it.ref }
        val ids = try {
            identity.songIdsFor(refs)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            return emptyList()
        }
        return discoveryPool(saved.songs.mapNotNull { song -> song.ref?.let(ids::get)?.let { song.toSong(it) } }).take(MOST_KEPT)
    }

    private fun keepCovers(songs: List<Song>) = covers.keep(songs.mapNotNull { it.artwork?.url })

    private suspend fun save(pool: List<Song>) = withContext(io) {
        try {
            files.pool.writePool(SavedPool(fetchedAt = clock.millis(), songs = pool.mapNotNull { it.toSaved() }))
        } catch (failure: IOException) {
            Log.w(TAG, "Couldn't save the songs to discover: ${failure.javaClass.simpleName}")
        }
    }

    private sealed interface Asked {
        data class Songs(val pool: List<Song>) : Asked

        data class Nothing(val why: DiscoveryGap) : Asked
    }

    private companion object {
        const val TAG = "OpenTuneDiscovery"
        val FRESH_FOR: Duration = Duration.ofHours(24)
        const val DAY_MILLIS = 86_400_000L
    }
}
