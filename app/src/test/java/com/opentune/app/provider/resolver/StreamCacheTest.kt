package com.opentune.app.provider.resolver

import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.testing.MutableClock
import com.opentune.app.testing.ref
import com.opentune.app.testing.streamFor
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamCacheTest {

    private val clock = MutableClock()
    private val cache = StreamCache(clock)
    private val song = ref("alpha", "1")
    private val other = ref("alpha", "2")

    @Test
    fun `cached stream is returned until shortly before it expires`() {
        val stream = streamFor(song, expiresAt = clock.now.plus(10.minutes.toJavaDuration()))
        cache.put(song, AudioQuality.HIGH, stream)

        clock.advance(10.minutes - StreamCache.SAFETY_MARGIN - 1.seconds)
        assertEquals(stream, cache.get(song, AudioQuality.HIGH))

        clock.advance(1.seconds)
        assertNull(cache.get(song, AudioQuality.HIGH))
    }

    @Test
    fun `stream without a known expiry is kept for the default lifetime`() {
        cache.put(song, AudioQuality.HIGH, streamFor(song))

        clock.advance(StreamCache.DEFAULT_LIFETIME - StreamCache.SAFETY_MARGIN - 1.seconds)
        assertEquals(streamFor(song), cache.get(song, AudioQuality.HIGH))

        clock.advance(1.seconds)
        assertNull(cache.get(song, AudioQuality.HIGH))
    }

    @Test
    fun `stream expiring within the safety margin is not cached`() {
        cache.put(song, AudioQuality.HIGH, streamFor(song, expiresAt = clock.now.plus(30.seconds.toJavaDuration())))

        assertNull(cache.get(song, AudioQuality.HIGH))
    }

    @Test
    fun `quality is part of the key`() {
        cache.put(song, AudioQuality.HIGH, streamFor(song))

        assertNull(cache.get(song, AudioQuality.LOW))
    }

    @Test
    fun `invalidate forgets every quality of one ref only`() {
        cache.put(song, AudioQuality.HIGH, streamFor(song))
        cache.put(song, AudioQuality.LOW, streamFor(song))
        cache.put(other, AudioQuality.HIGH, streamFor(other))

        cache.invalidate(song)

        assertNull(cache.get(song, AudioQuality.HIGH))
        assertNull(cache.get(song, AudioQuality.LOW))
        assertEquals(streamFor(other), cache.get(other, AudioQuality.HIGH))
    }

    @Test
    fun `clear forgets everything`() {
        cache.put(song, AudioQuality.HIGH, streamFor(song))

        cache.clear()

        assertNull(cache.get(song, AudioQuality.HIGH))
    }

    @Test
    fun `cache size is bounded by dropping the entries that expire soonest`() {
        repeat(StreamCache.MAX_ENTRIES) { index ->
            val r = ref("alpha", "bulk-$index")
            cache.put(r, AudioQuality.HIGH, streamFor(r, expiresAt = clock.now.plus((60 + index).minutes.toJavaDuration())))
        }
        val soonest = ref("alpha", "bulk-0")
        val newest = ref("alpha", "new")

        cache.put(newest, AudioQuality.HIGH, streamFor(newest, expiresAt = clock.now.plus(500.minutes.toJavaDuration())))

        assertNull(cache.get(soonest, AudioQuality.HIGH))
        assertEquals(streamFor(newest, clock.now.plus(500.minutes.toJavaDuration())), cache.get(newest, AudioQuality.HIGH))
    }
}
