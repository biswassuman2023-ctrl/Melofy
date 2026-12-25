package com.opentune.app.data.offline

import android.util.Log
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.network.NetworkMonitor
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.DownloadEntity
import com.opentune.app.domain.model.DownloadProblem
import com.opentune.app.domain.model.DownloadProgress
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.provider.api.OfflineCapability
import com.opentune.app.provider.api.OfflineSource
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.utils.io.readAvailable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Fetches the waiting downloads, one after another. An interrupted file is continued where that is
 * possible, and a file counts as done only when all of it has arrived. Only the song's own source is
 * asked, and only if it allows keeping songs ([OfflineCapability]).
 */
@Singleton
class DownloadRunner @Inject constructor(
    database: OpenTuneDatabase,
    private val registry: PlaybackProviderRegistry,
    private val files: DownloadFiles,
    private val http: HttpClient,
    private val network: NetworkMonitor,
    private val settings: PlaybackSettingsRepository,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    enum class Ended {
        /** Nothing is left that could be fetched. */
        DONE,

        /** The connection failed or isn't one that may be used: try again later. */
        LATER,
    }

    private val dao = database.downloadDao()
    private val gate = Mutex()
    private var running = false
    private val fetching = MutableStateFlow<DownloadProgress?>(null)

    /** What is being fetched now. */
    val progress: StateFlow<DownloadProgress?> = fetching.asStateFlow()

    /** Held while a finished file gets its name and while files nobody wants are deleted. */
    internal val filesLock = Mutex()

    /** Songs the connection gave out on, again and again. They are asked for last, so none holds up the others. */
    private val stuck = HashSet<String>()

    /** Whether a download added before this call will be fetched without anyone starting [run]. */
    suspend fun isRunning(): Boolean = gate.withLock { running }

    suspend fun run(): Ended {
        gate.withLock {
            if (running) return Ended.DONE
            running = true
        }
        val tried = HashSet<String>()
        var failedInARow = 0
        try {
            while (true) {
                // Under the lock, so a download added meanwhile is either seen here or starts a new run.
                val (next, source) = gate.withLock { next(tried).also { if (it == null) running = false } }
                    ?: return if (tried.isEmpty()) Ended.DONE else Ended.LATER
                if (network.isMetered() && !settings.settings.first().downloadOnMobile) return Ended.LATER
                if (fetch(next, source)) {
                    failedInARow = 0
                    stuck -= next.songId
                } else {
                    tried += next.songId
                    stuck += next.songId
                    // One song may have trouble of its own; two different ones mean the connection.
                    if (++failedInARow >= SONGS_TO_GIVE_UP) return Ended.LATER
                }
            }
        } finally {
            fetching.value = null
            running = false
        }
    }

    /** The first one whose source is there to ask; the others wait until it is connected again. */
    private suspend fun next(without: Set<String>): Pair<DownloadEntity, OfflineCapability>? {
        val waiting = dao.waiting().filter { it.songId !in without }.sortedBy { it.songId in stuck }.ifEmpty { return null }
        val sources = registry.enabledProviders().mapNotNull { provider -> (provider as? OfflineCapability)?.let { provider.id.value to it } }.toMap()
        return waiting.firstNotNullOfOrNull { row -> sources[row.providerId]?.let { row to it } }
    }

    /** False when the connection let it down, again and again. */
    private suspend fun fetch(row: DownloadEntity, source: OfflineCapability): Boolean {
        fetching.value = DownloadProgress(SongId(row.songId), null)
        for (wait in TRIES) {
            delay(wait)
            when (val result = tryOnce(row, source)) {
                Fetched.Done, Fetched.NotWanted -> return true
                Fetched.NoConnection -> Unit
                is Fetched.Failed -> {
                    Log.w(TAG, "A download failed (${result.problem})")
                    dao.fail(row.songId, result.problem.name)
                    files.part(row.songId).delete()
                    return true
                }
            }
        }
        return false
    }

    private sealed interface Fetched {
        data object Done : Fetched

        /** It was removed meanwhile. */
        data object NotWanted : Fetched
        data object NoConnection : Fetched
        data class Failed(val problem: DownloadProblem) : Fetched
    }

    private suspend fun isWanted(songId: String) = dao.find(songId)?.state == DownloadState.WAITING.name

    private suspend fun tryOnce(row: DownloadEntity, source: OfflineCapability): Fetched {
        if (!isWanted(row.songId)) return Fetched.NotWanted
        val offline = when (val found = source.offline(ProviderRef(ProviderId(row.providerId), row.externalId))) {
            is AppResult.Success -> found.value
            is AppResult.Failure -> return when (found.error) {
                AppError.Network -> Fetched.NoConnection
                AppError.NotFound -> Fetched.Failed(DownloadProblem.NOT_THERE)
                is AppError.Unexpected -> Fetched.Failed(DownloadProblem.REFUSED)
            }
        }
        val part = files.part(row.songId)
        if (!offline.resumable) part.delete()
        if (files.room() - (offline.size ?: 0) + part.length() < SPARE_BYTES) return Fetched.Failed(DownloadProblem.NO_SPACE)
        return try {
            withContext(io) { copy(offline, part, row) }
        } catch (e: ResponseException) {
            refused(e.response.status, part)
        } catch (_: IOException) {
            if (files.room() < SPARE_BYTES / 2) Fetched.Failed(DownloadProblem.NO_SPACE) else Fetched.NoConnection
        }
    }

    private fun refused(status: HttpStatusCode, part: File): Fetched = when {
        // The part is longer than the file is now: begin again.
        status == HttpStatusCode.RequestedRangeNotSatisfiable -> Fetched.NoConnection.also { part.delete() }
        status == HttpStatusCode.NotFound || status == HttpStatusCode.Gone -> Fetched.Failed(DownloadProblem.NOT_THERE)
        status == HttpStatusCode.TooManyRequests || status.value in 500..599 -> Fetched.NoConnection
        else -> Fetched.Failed(DownloadProblem.REFUSED)
    }

    private suspend fun copy(offline: OfflineSource, part: File, row: DownloadEntity): Fetched {
        var breaks = 0
        while (true) {
            val before = part.length()
            try {
                fetchInto(part, offline, row)?.let { return it }
                if (part.length() <= before) throw IOException("Nothing came")
            } catch (e: IOException) {
                // The address is still the same, so a broken piece can go on where it stopped.
                if (offline.piece == null || ++breaks > MOST_BREAKS) throw e
                delay(BREAK)
            }
        }
    }

    /** Asks for the next piece, or for all that is missing. Null when there is more to ask for. */
    private suspend fun fetchInto(part: File, offline: OfflineSource, row: DownloadEntity): Fetched? = http.prepareGet(offline.uri) {
        timeout {
            requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            socketTimeoutMillis = SILENCE.inWholeMilliseconds
        }
        offline.headers.forEach { (name, value) -> header(name, value) }
        header(HttpHeaders.AcceptEncoding, "identity")
        val at = part.length()
        val end = offline.piece?.let { at + it - 1 }
        if (at > 0 || end != null) header(HttpHeaders.Range, "bytes=$at-${end ?: ""}")
    }.execute { response ->
        if (!response.isMusic()) return@execute Fetched.Failed(DownloadProblem.REFUSED)
        val from = if (response.continues(part.length())) part.length() else 0L
        val whole = response.wholeSize() ?: response.contentLength()?.let { from + it } ?: offline.size
        if (!receive(response, part, from, whole, row.songId)) return@execute Fetched.NotWanted
        if (offline.piece != null && response.status == HttpStatusCode.PartialContent && whole != null && part.length() < whole) return@execute null
        if (part.length() == 0L || (whole != null && part.length() != whole)) throw IOException("The file isn't all there")
        finish(offline, part, row.songId)
    }

    /** A server that refuses says so in text, with a status that claims success. */
    private fun HttpResponse.isMusic(): Boolean = contentType()?.let { type -> type.contentType != "text" && type.contentSubtype !in setOf("json", "xml") } ?: true

    /** "bytes 0-99/500" says 500. */
    private fun HttpResponse.wholeSize(): Long? =
        if (status == HttpStatusCode.PartialContent) headers[HttpHeaders.ContentRange]?.substringAfter('/')?.toLongOrNull() else null

    private fun HttpResponse.continues(at: Long): Boolean =
        at > 0 && status == HttpStatusCode.PartialContent && headers[HttpHeaders.ContentRange]?.startsWith("bytes $at-") == true

    /** False when the song was removed meanwhile. */
    private suspend fun receive(response: HttpResponse, part: File, from: Long, whole: Long?, songId: String): Boolean {
        val channel = response.bodyAsChannel()
        val buffer = ByteArray(BUFFER)
        FileOutputStream(part, from > 0).use { out ->
            var written = from
            var told = TimeSource.Monotonic.markNow()
            fetching.value = progress(songId, written, whole)
            while (true) {
                val read = channel.readAvailable(buffer, 0, buffer.size)
                if (read == -1) break
                out.write(buffer, 0, read)
                written += read
                // By time, not by size: a slow source would seem to stand still.
                if (told.elapsedNow() >= TELL_EVERY) {
                    told = TimeSource.Monotonic.markNow()
                    fetching.value = progress(songId, written, whole)
                    if (!isWanted(songId)) return false
                }
            }
            out.fd.sync()
        }
        return true
    }

    private fun progress(songId: String, bytes: Long, size: Long?) =
        DownloadProgress(SongId(songId), size?.takeIf { it > 0 }?.let { (bytes.toFloat() / it).coerceIn(0f, 1f) }, bytes, size)

    private suspend fun finish(offline: OfflineSource, part: File, songId: String): Fetched = filesLock.withLock {
        val name = files.name(songId, offline.extension)
        val file = files.finished(name)
        if (!part.renameTo(file)) throw IOException("The file couldn't be renamed")
        if (dao.finish(songId, name, file.length()) > 0) return@withLock Fetched.Done
        file.delete()
        Fetched.NotWanted
    }

    private companion object {
        const val TAG = "MelofyDownloads"
        const val BUFFER = 64 * 1024
        val TELL_EVERY = 250.milliseconds

        /** Left free for everything else on the phone. */
        const val SPARE_BYTES = 200L * 1024 * 1024

        /** How often the pieces of one song may break off before it is begun again. */
        const val MOST_BREAKS = 3
        val BREAK = 1.seconds
        val SILENCE = 30.seconds
        const val SONGS_TO_GIVE_UP = 2
        val TRIES = listOf(0.seconds, 2.seconds, 8.seconds)
    }
}
