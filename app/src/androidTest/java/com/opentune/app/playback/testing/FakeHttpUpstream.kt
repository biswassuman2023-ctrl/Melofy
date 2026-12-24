package com.opentune.app.playback.testing

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Stands in for the HTTP data source: serves [content] by URL, honours position and length,
 * answers [statusByUrl] URLs with that HTTP error, and records every open and close.
 */
@OptIn(UnstableApi::class)
class FakeHttpUpstream : DataSource.Factory {
    val content = ConcurrentHashMap<String, ByteArray>()
    /** For addresses that aren't known beforehand, such as signed ones. */
    @Volatile var answers: (String) -> ByteArray? = { null }
    val statusByUrl = ConcurrentHashMap<String, Int>()
    val openedSpecs = CopyOnWriteArrayList<DataSpec>()
    val closeCount = AtomicInteger()
    val openSources = AtomicInteger()

    /** Called on every open, failed open, end of data and close (3H diagnostics; test URLs only). */
    @Volatile var listener: ((String) -> Unit)? = null

    private fun note(text: String) = listener?.invoke(text)

    override fun createDataSource(): DataSource = Source()

    private inner class Source : BaseDataSource(/* isNetwork = */ true) {
        private var spec: DataSpec? = null
        private var bytes = ByteArray(0)
        private var readPosition = 0
        private var end = 0

        override fun open(dataSpec: DataSpec): Long {
            openedSpecs += dataSpec
            note("open ${dataSpec.uri.lastPathSegment} at ${dataSpec.position}")
            transferInitializing(dataSpec)
            val url = dataSpec.uri.toString()
            statusByUrl[url]?.let { note("open failed: HTTP $it"); throw httpError(it, dataSpec) }
            bytes = content[url] ?: answers(url) ?: run { note("open failed: no content"); throw httpError(404, dataSpec) }
            readPosition = dataSpec.position.toInt()
            end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) bytes.size
            else minOf(bytes.size, readPosition + dataSpec.length.toInt())
            spec = dataSpec
            openSources.incrementAndGet()
            transferStarted(dataSpec)
            note("opened ${dataSpec.uri.lastPathSegment}: ${end - readPosition} bytes")
            return (end - readPosition).toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (readPosition >= end) {
                note("end of data ${spec?.uri?.lastPathSegment}")
                return C.RESULT_END_OF_INPUT
            }
            val count = minOf(length, end - readPosition)
            System.arraycopy(bytes, readPosition, buffer, offset, count)
            readPosition += count
            bytesTransferred(count)
            return count
        }

        override fun getUri(): Uri? = spec?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            if (spec != null) mapOf("Content-Type" to listOf("audio/wav")) else emptyMap()

        override fun close() {
            note("close ${spec?.uri?.lastPathSegment}")
            closeCount.incrementAndGet()
            if (spec != null) {
                spec = null
                openSources.decrementAndGet()
                transferEnded()
            }
        }
    }

    private fun httpError(status: Int, spec: DataSpec) =
        InvalidResponseCodeException(status, "HTTP $status", null, emptyMap(), spec, ByteArray(0))
}
