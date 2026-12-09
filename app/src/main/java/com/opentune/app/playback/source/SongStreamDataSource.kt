package com.opentune.app.playback.source

import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.TransferListener
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.provider.api.StreamInfo
import com.opentune.app.provider.resolver.PlaybackResolver
import com.opentune.app.provider.resolver.ResolvePurpose
import com.opentune.app.provider.resolver.StreamRequest
import com.opentune.app.provider.resolver.StreamResolution
import java.io.IOException
import java.io.InterruptedIOException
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
 * - [getUri] reports the song URI, not the stream URL, so signed URLs stay out of player events.
 */
@OptIn(UnstableApi::class)
class SongStreamDataSource(
    private val resolver: PlaybackResolver,
    private val upstreamFactory: DataSource.Factory,
    private val quality: AudioQuality = AudioQuality.HIGH,
) : DataSource {

    private val transferListeners = mutableListOf<TransferListener>()
    private var upstream: DataSource? = null
    private var openUri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners += transferListener
        upstream?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val songUri = SongUri.parse(dataSpec.uri.toString())
            ?: throw InvalidSongUriException(dataSpec.uri.toString())
        val request = songUri.toStreamRequest()
        val resolved = resolve(request, ResolvePurpose.PLAY)
        val length = try {
            openUpstream(dataSpec, resolved.stream)
        } catch (original: InvalidResponseCodeException) {
            if (original.responseCode !in REFRESHABLE_STATUS_CODES) throw original
            refreshAndOpen(dataSpec, request, resolved.ref, original)
        }
        openUri = dataSpec.uri
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        checkNotNull(upstream?.takeIf { openUri != null }) { "read() before open()" }
            .read(buffer, offset, length)

    override fun getUri(): Uri? = openUri

    override fun getResponseHeaders(): Map<String, List<String>> =
        if (openUri != null) upstream?.responseHeaders.orEmpty() else emptyMap()

    override fun close() {
        openUri = null
        upstream?.close()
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
            openUpstream(dataSpec, resolve(request, ResolvePurpose.REFRESH).stream)
        } catch (interrupted: InterruptedIOException) {
            throw interrupted
        } catch (second: IOException) {
            closeUpstreamQuietly(original)
            original.addSuppressed(second)
            throw original
        }
    }

    private fun openUpstream(dataSpec: DataSpec, stream: StreamInfo): Long {
        val spec = dataSpec.buildUpon()
            .setUri(stream.uri.toUri())
            .setHttpRequestHeaders(dataSpec.httpRequestHeaders + stream.headers)
            .build()
        return upstream().open(spec)
    }

    private fun resolve(request: StreamRequest, purpose: ResolvePurpose): StreamResolution.Resolved {
        val resolution = try {
            runBlocking { resolver.resolve(request, quality, purpose) }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Stream resolution interrupted").apply { initCause(interrupted) }
        } catch (cancelled: CancellationException) {
            throw InterruptedIOException("Stream resolution cancelled").apply { initCause(cancelled) }
        }
        return when (resolution) {
            is StreamResolution.Resolved -> resolution
            is StreamResolution.Unavailable -> throw StreamUnavailableException(resolution.failure)
        }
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
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = SongStreamDataSource(resolver, upstreamFactory)
    }

    companion object {
        /** HTTP statuses that may mean an expired or revoked stream URL, worth one fresh resolve. */
        val REFRESHABLE_STATUS_CODES = setOf(403, 404, 410)
    }
}
