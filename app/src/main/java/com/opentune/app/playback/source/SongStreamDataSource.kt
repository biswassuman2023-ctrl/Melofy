package com.opentune.app.playback.source

import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.TransferListener
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.OWN_SERVER
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.repository.OfflineSongs
import com.opentune.app.provider.resolver.PlaybackResolver
import com.opentune.app.provider.resolver.ResolvePurpose
import com.opentune.app.provider.resolver.StreamRequest
import com.opentune.app.provider.resolver.StreamResolution
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.runBlocking

/**
 * Opens a [SongUri] by asking [PlaybackResolver] for a stream ([SongUri.toStreamRequest]: the
 * song's refs and match metadata), then reading it through an upstream (HTTP) data source. The
 * player calls [open] on its loading thread, so resolving blocks there.
 *
 * - Position, length, flags and key of the player's [DataSpec] are kept, so seeking and reopening
 *   work as with a plain URL. The provider's headers are added to the request (they win on clashes).
 * - If the upstream refuses with HTTP 403, 404 or 410, the cached stream for that ref is dropped and
 *   the song is resolved and opened **once** more ([ResolvePurpose.REFRESH]: its own refs and saved
 *   matches, never a new fallback search). If that also fails, the original error is thrown (the
 *   second one is attached as suppressed). It never loops.
 * - When the player cancels a load it interrupts the loading thread. That cancels the resolver
 *   coroutine (and the provider call) and surfaces as [InterruptedIOException], never as
 *   [StreamUnavailableException].
 * - The quality is asked for once, when the song is first opened ([StreamQuality]), so a changed
 *   setting or connection never mixes two files within one song.
 * - A source the user prefers (`PreferredSource`: their own server) is asked first, once per song; whatever
 *   goes wrong there before anything was heard, the song plays from its own source as always.
 * - A song that is on the phone ([OfflineSongs]) is read from its file; nothing is resolved.
 * - [getUri] reports the song URI, not the stream URL, so signed URLs stay out of player events.
 */
@OptIn(UnstableApi::class)
class SongStreamDataSource(
    private val resolver: PlaybackResolver,
    private val upstreamFactory: DataSource.Factory,
    private val streamQuality: StreamQuality = StreamQuality { AudioQuality.HIGH },
    private val sizes: StreamSizes = StreamSizes(),
    offline: OfflineSongs = OfflineSongs.None,
) : DataSource {

    private val offlineFile = OfflineFile(offline)

    private val transferListeners = mutableListOf<TransferListener>()
    private var upstream: DataSource? = null
    private var openedFile: DataSource? = null
    private var openUri: Uri? = null

    /** Chosen at the first [open] and then kept: the player reopens this one song to seek, always in the same file. */
    private var quality: AudioQuality? = null

    /** Where this song has been opened from: the preferred source, or its own. */
    private var preferredRef: ProviderRef? = null
    private var playsOwn = false

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners += transferListener
        upstream?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val songUri = SongUri.parse(dataSpec.uri.toString())
            ?: throw InvalidSongUriException(dataSpec.uri.toString())
        val request = songUri.toStreamRequest()
        val length = offlineFile.of(request.songId)?.let { openFile(it, dataSpec, request) } ?: openStream(dataSpec, request)
        openUri = dataSpec.uri
        if (length != C.LENGTH_UNSET.toLong() && dataSpec.length == C.LENGTH_UNSET.toLong()) {
            sizes.opened(request.songId, dataSpec.position + length)
        }
        return length
    }

    private fun openStream(dataSpec: DataSpec, request: StreamRequest): Long =
        openPreferred(dataSpec, request) ?: openOwn(dataSpec, request).also { playsOwn = true }

    /**
     * The song from the source the user prefers, or null to play it as always. Which one it is gets
     * settled when the song first opens: a seek must land in the same file.
     */
    private fun openPreferred(dataSpec: DataSpec, request: StreamRequest): Long? {
        if (playsOwn) return null
        val before = preferredRef
        val resolved = if (before == null) {
            blocking { resolver.preferred.find(request, chosenQuality()) } ?: return null
        } else {
            blocking { resolver.preferred.again(before, chosenQuality()) }.orThrow()
        }
        return try {
            openUpstream(dataSpec, request, resolved).also { preferredRef = resolved.ref }
        } catch (failed: IOException) {
            if (failed.isCancelled()) throw failed
            giveUpPreferred(request, resolved.ref, failed, before != null)
        }
    }

    private fun giveUpPreferred(request: StreamRequest, ref: ProviderRef, failure: IOException, midway: Boolean): Long? {
        closeUpstreamQuietly(failure)
        resolver.preferred.failed(request.songId, ref, away = failure !is InvalidResponseCodeException)
        if (midway) throw failure
        return null
    }

    private fun openOwn(dataSpec: DataSpec, request: StreamRequest): Long {
        val resolved = resolve(request, ResolvePurpose.PLAY)
        return try {
            openUpstream(dataSpec, request, resolved)
        } catch (original: InvalidResponseCodeException) {
            if (original.responseCode !in REFRESHABLE_STATUS_CODES) throw original
            refreshAndOpen(dataSpec, request, resolved.ref, original)
        }
    }

    private fun openFile(file: File, dataSpec: DataSpec, request: StreamRequest): Long {
        val source = FileDataSource().also { openedFile = it }
        transferListeners.forEach(source::addTransferListener)
        return source.open(dataSpec.buildUpon().setUri(file.toUri()).build()).also { tellOrigin(request, StreamOrigin(isOnPhone = true)) }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        checkNotNull((openedFile ?: upstream)?.takeIf { openUri != null }) { "read() before open()" }
            .read(buffer, offset, length)

    override fun getUri(): Uri? = openUri

    override fun getResponseHeaders(): Map<String, List<String>> =
        if (openUri != null && openedFile == null) upstream?.responseHeaders.orEmpty() else emptyMap()

    override fun close() {
        openUri = null
        val file = openedFile
        openedFile = null
        if (file != null) file.close() else upstream?.close()
    }

    private fun refreshAndOpen(
        dataSpec: DataSpec,
        request: StreamRequest,
        failedRef: ProviderRef,
        original: InvalidResponseCodeException,
    ): Long {
        closeUpstreamQuietly(original)
        resolver.invalidate(failedRef)
        return try {
            openUpstream(dataSpec, request, resolve(request, ResolvePurpose.REFRESH))
        } catch (interrupted: InterruptedIOException) {
            throw interrupted
        } catch (second: IOException) {
            closeUpstreamQuietly(original)
            original.addSuppressed(second)
            throw original
        }
    }

    private fun openUpstream(dataSpec: DataSpec, request: StreamRequest, resolved: StreamResolution.Resolved): Long {
        val stream = resolved.stream
        val spec = dataSpec.buildUpon()
            .setUri(stream.uri.toUri())
            .setHttpRequestHeaders(dataSpec.httpRequestHeaders + stream.headers)
            .build()
        return upstream().open(spec).also { tellOrigin(request, StreamOrigin(quality, stream.sourceFormat, from = resolver.nameOf(resolved.ref), onOwnServer = resolved.ref.providerId == OWN_SERVER)) }
    }

    /** Once for each song opened; a seek reopens the same file. */
    private fun tellOrigin(request: StreamRequest, origin: StreamOrigin) {
        if (sizes.originOf(request.songId) != origin) sizes.came(request.songId, origin)
    }

    private fun resolve(request: StreamRequest, purpose: ResolvePurpose): StreamResolution.Resolved =
        blocking { resolver.resolve(request, chosenQuality(), purpose) }.orThrow()

    private suspend fun chosenQuality() = quality ?: streamQuality.choose().also { quality = it }

    private fun StreamResolution.orThrow() = when (this) {
        is StreamResolution.Resolved -> this
        is StreamResolution.Unavailable -> throw StreamUnavailableException(failure)
    }

    private fun <T> blocking(work: suspend () -> T): T =
        try {
            runBlocking { work() }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Stream resolution interrupted").apply { initCause(interrupted) }
        } catch (cancelled: CancellationException) {
            throw InterruptedIOException("Stream resolution cancelled").apply { initCause(cancelled) }
        }

    private fun upstream(): DataSource = upstream ?: upstreamFactory.createDataSource().also { created ->
        transferListeners.forEach(created::addTransferListener)
        upstream = created
    }

    private fun closeUpstreamQuietly(original: IOException) {
        try {
            upstream?.close()
        } catch (closeError: IOException) {
            original.addSuppressed(closeError)
        }
    }

    /** Creates [SongStreamDataSource]s that share one resolver and one upstream factory. */
    class Factory @Inject constructor(
        private val resolver: PlaybackResolver,
        @param:StreamUpstream private val upstreamFactory: DataSource.Factory,
        private val streamQuality: StreamQuality = StreamQuality { AudioQuality.HIGH },
        private val sizes: StreamSizes = StreamSizes(),
        private val offline: OfflineSongs = OfflineSongs.None,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = SongStreamDataSource(resolver, upstreamFactory, streamQuality, sizes, offline)
    }

    companion object {
        /** HTTP statuses that may mean an expired or revoked stream URL, worth one fresh resolve. */
        val REFRESHABLE_STATUS_CODES = setOf(403, 404, 410)
    }
}

/** Whether the player gave this load up. A slow server's timeout looks alike, but isn't that. */
private fun IOException.isCancelled(): Boolean =
    generateSequence<Throwable>(this) { it.cause }.any { it is InterruptedIOException && it !is SocketTimeoutException }
