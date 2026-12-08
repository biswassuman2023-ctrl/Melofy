package com.opentune.app.provider.resolver

import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.provider.api.StreamInfo
import java.time.Clock
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

/**
 * In-memory cache of resolved streams, so replaying or seeking back doesn't ask the provider
 * again. Entries expire before the stream does ([SAFETY_MARGIN]); streams with no known expiry
 * are kept for [DEFAULT_LIFETIME]. Nothing is written to disk: stream URLs are temporary.
 */
@Singleton
class StreamCache @Inject constructor(
    private val clock: Clock,
) {
    private data class Key(val ref: ProviderRef, val quality: AudioQuality)
    private data class Entry(val stream: StreamInfo, val validUntil: Instant)

    private val entries = ConcurrentHashMap<Key, Entry>()

    /** The cached stream, or null if there is none or it is about to expire. */
    fun get(ref: ProviderRef, quality: AudioQuality): StreamInfo? {
        val key = Key(ref, quality)
        val entry = entries[key] ?: return null
        if (!clock.instant().isBefore(entry.validUntil)) {
            entries.remove(key, entry)
            return null
        }
        return entry.stream
    }

    /** Caches [stream] unless it expires too soon to be useful. */
    fun put(ref: ProviderRef, quality: AudioQuality, stream: StreamInfo) {
        val now = clock.instant()
        val expiresAt = stream.expiresAt ?: now.plus(DEFAULT_LIFETIME.toJavaDuration())
        val validUntil = expiresAt.minus(SAFETY_MARGIN.toJavaDuration())
        if (!now.isBefore(validUntil)) return
        entries[Key(ref, quality)] = Entry(stream, validUntil)
        trimTo(MAX_ENTRIES, now)
    }

    /** Forgets every cached stream for [ref], e.g. after the player was refused (HTTP 403/410). */
    fun invalidate(ref: ProviderRef) {
        entries.keys.removeAll { it.ref == ref }
    }

    fun clear() = entries.clear()

    private fun trimTo(max: Int, now: Instant) {
        if (entries.size <= max) return
        entries.entries.removeAll { !now.isBefore(it.value.validUntil) }
        while (entries.size > max) {
            val oldest = entries.entries.minByOrNull { it.value.validUntil } ?: return
            entries.remove(oldest.key, oldest.value)
        }
    }

    companion object {
        val SAFETY_MARGIN = 60.seconds
        val DEFAULT_LIFETIME = 30.minutes
        const val MAX_ENTRIES = 200
    }
}
