package com.opentune.app.provider.youtube

import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.StreamResolveException.Reason
import com.opentune.app.domain.model.AudioQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Gives up a playback session that has gone bad. InnerTubeX makes its anonymous session once and
 * keeps it for as long as the app runs, so when YouTube stopped answering it with anything
 * playable, every song failed until the user force-stopped Melofy. This does that part of a restart:
 *
 * - A song that is refused is tried once more, in a new session ([open]).
 * - Two other failures in a row (no answer, or one so slow that the caller gave up) make the next
 *   song start in a new session.
 *
 * At most one session is given up every [SHORTEST_LIFE], because a song can simply be gone.
 * **When YouTube asks to sign in, nothing is renewed:** that is its check for robots or age, and
 * Melofy doesn't work around those (CLAUDE.md principle 1).
 */
class RenewingStreamExtractor(
    first: YouTubeStreamExtractor,
    private val time: TimeSource = TimeSource.Monotonic,
    private val onRenewed: (why: String) -> Unit = {},
    private val open: () -> YouTubeStreamExtractor,
) : YouTubeStreamExtractor {
    private val changing = Mutex()

    @Volatile
    private var session = first
    private var renewedAt: TimeMark? = null

    @Volatile
    private var failuresInARow = 0

    override suspend fun prewarm() = session.prewarm()

    override suspend fun extract(videoId: String, quality: AudioQuality): YouTubeAudioStream? {
        if (failuresInARow >= FAILURES_TO_RENEW) renew(session, "$failuresInARow failures in a row")
        val used = session
        val started = time.markNow()
        val stream = try {
            used.extract(videoId, quality)
        } catch (e: CancellationException) {
            // Skipping a song says nothing; waiting this long for one does.
            if (started.elapsedNow() >= TOO_SLOW) failuresInARow++
            throw e
        } catch (e: Exception) {
            if (e.isRefusal() && renew(used, "a song was refused")) return again(videoId, quality)
            if (e !is StreamResolveException || e.reason == Reason.NETWORK || e.reason == Reason.UNKNOWN) failuresInARow++
            throw e
        }
        if (stream.whyUnplayable() != null && renew(used, "nothing playable was offered")) return again(videoId, quality)
        failuresInARow = 0
        return stream
    }

    private suspend fun again(videoId: String, quality: AudioQuality): YouTubeAudioStream? =
        session.extract(videoId, quality).also { failuresInARow = 0 }

    /** Whether there is a newer session than [old] to try: one just opened here, or by another song. */
    private suspend fun renew(old: YouTubeStreamExtractor, why: String): Boolean = changing.withLock {
        if (session !== old) return true
        if (renewedAt?.let { it.elapsedNow() < SHORTEST_LIFE } == true) return false
        session = open()
        renewedAt = time.markNow()
        failuresInARow = 0
        onRenewed(why)
        true
    }

    /** YouTube answered, and offered nothing to play, without asking for a sign-in. */
    private fun Exception.isRefusal(): Boolean =
        this is StreamResolveException && (reason == Reason.NO_PLAYABLE_STREAM || reason == Reason.UNAVAILABLE) &&
            diagnostics?.attempts.orEmpty().none { ASKS_TO_SIGN_IN in it.outcome }

    private companion object {
        const val FAILURES_TO_RENEW = 2
        const val ASKS_TO_SIGN_IN = "LOGIN_REQUIRED"
        val SHORTEST_LIFE = 2.minutes

        /** Just under the 10 s the resolver gives a provider. */
        val TOO_SLOW = 9.seconds
    }
}
