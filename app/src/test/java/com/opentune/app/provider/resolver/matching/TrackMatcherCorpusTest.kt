package com.opentune.app.provider.resolver.matching

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

/**
 * Runs [TrackMatcher] over the labelled corpus in `src/test/resources/matching/corpus.json`.
 * The corpus is hand-written: it checks the policy, not any provider's real data.
 */
class TrackMatcherCorpusTest {

    private val corpus: List<CorpusCase> = loadCorpus()
    private val matcher = TrackMatcher()

    @Test
    fun `corpus is well formed`() {
        assertTrue("corpus too small: ${corpus.size}", corpus.size >= 80)
        assertEquals("duplicate ids", corpus.size, corpus.map { it.id }.toSet().size)
        corpus.forEach { case ->
            assertTrue("${case.id}: expect must be accept or reject", case.expect in setOf(ACCEPT, REJECT))
            assertTrue(
                "${case.id}: a different recording can never be expected to match",
                case.same || case.expect == REJECT,
            )
        }
    }

    @Test
    fun `no different recording is ever accepted`() {
        val falseAccepts = corpus.filter { !it.same && matcher.evaluate(it.source(), it.candidate()) is MatchDecision.Accepted }
        assertTrue("false accepts: ${falseAccepts.map { it.id }}", falseAccepts.isEmpty())
    }

    @Test
    fun `every case gets its labelled decision and reason`() {
        val wrong = corpus.mapNotNull { case ->
            val decision = matcher.evaluate(case.source(), case.candidate())
            val outcome = if (decision is MatchDecision.Accepted) ACCEPT else REJECT
            val reason = (decision as? MatchDecision.Rejected)?.reason?.name
            when {
                outcome != case.expect -> "${case.id}: expected ${case.expect}, got $decision"
                case.reason != null && case.reason != reason -> "${case.id}: expected ${case.reason}, got $reason"
                else -> null
            }
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun `threshold sweep keeps zero false accepts at the default`() {
        val report = StringBuilder("threshold  trueAccepts  falseAccepts  missed (of ${corpus.count { it.same }} same)\n")
        var falseAtDefault = -1
        for (step in 70..95 step 5) {
            val threshold = step / 100.0
            val sweep = TrackMatcher(MatchConfig(acceptThreshold = threshold))
            val accepted = corpus.filter { sweep.evaluate(it.source(), it.candidate()) is MatchDecision.Accepted }
            val trueAccepts = accepted.count { it.same }
            val falseAccepts = accepted.count { !it.same }
            val missed = corpus.count { it.same } - trueAccepts
            report.append("%.2f       %-12d %-13d %d\n".format(threshold, trueAccepts, falseAccepts, missed))
            if (step == 85) falseAtDefault = falseAccepts
        }
        val misses = corpus.filter { it.same && matcher.evaluate(it.source(), it.candidate()) !is MatchDecision.Accepted }
        report.append("misses at 0.85: ${misses.map { it.id }}")
        println(report)
        assertEquals(0, falseAtDefault)
    }

    private fun loadCorpus(): List<CorpusCase> {
        val text = checkNotNull(javaClass.classLoader?.getResource("matching/corpus.json")) { "corpus missing" }.readText()
        return Json { ignoreUnknownKeys = true }.decodeFromString<CorpusFile>(text).cases
    }

    @Serializable
    private data class CorpusFile(val cases: List<CorpusCase>)

    @Serializable
    private data class CorpusCase(
        val id: String,
        val group: String,
        val same: Boolean,
        val expect: String,
        val reason: String? = null,
        val note: String? = null,
        @SerialName("s") val sourceTrack: CorpusTrack,
        @SerialName("c") val candidateTrack: CorpusTrack,
    ) {
        fun source() = sourceTrack.toDescriptor()
        fun candidate() = candidateTrack.toDescriptor()
    }

    @Serializable
    private data class CorpusTrack(
        @SerialName("t") val title: String,
        @SerialName("a") val artists: List<String>,
        @SerialName("al") val album: String? = null,
        @SerialName("d") val durationSeconds: Int? = null,
        val isrc: String? = null,
        val live: Boolean = false,
    ) {
        fun toDescriptor() = TrackDescriptor(title, artists, album, durationSeconds?.seconds, isrc, live)
    }

    private companion object {
        const val ACCEPT = "accept"
        const val REJECT = "reject"
    }
}
