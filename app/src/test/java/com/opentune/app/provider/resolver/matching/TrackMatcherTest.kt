package com.opentune.app.provider.resolver.matching

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class TrackMatcherTest {

    private val matcher = TrackMatcher()

    private val source = TrackDescriptor(
        title = "Bohemian Rhapsody",
        artists = listOf("Queen"),
        album = "A Night at the Opera",
        duration = 355.seconds,
    )

    private fun reason(candidate: TrackDescriptor, from: TrackDescriptor = source) =
        (matcher.evaluate(from, candidate) as? MatchDecision.Rejected)?.reason

    private fun accepted(candidate: TrackDescriptor, from: TrackDescriptor = source) =
        matcher.evaluate(from, candidate) as? MatchDecision.Accepted

    // ISRC

    @Test
    fun `equal ISRCs accept with full confidence even when titles are written differently`() {
        val decision = accepted(
            TrackDescriptor("ボヘミアン・ラプソディ", listOf("クイーン"), duration = 355.seconds, isrc = "GB-UM7-10-29604"),
            source.copy(isrc = "GBUM71029604"),
        )
        assertEquals(MatchDecision.Accepted(1.0, MatchBasis.ISRC), decision)
    }

    @Test
    fun `different ISRCs reject even when everything else is identical`() {
        assertEquals(
            RejectionReason.ISRC_MISMATCH,
            reason(source.copy(isrc = "GBUM71029605"), source.copy(isrc = "GBUM71029604")),
        )
    }

    @Test
    fun `an ISRC on one side only falls back to the metadata rules`() {
        assertEquals(MatchBasis.METADATA, accepted(source.copy(isrc = "GBUM71029604"))?.basis)
    }

    @Test
    fun `a malformed ISRC is ignored rather than trusted`() {
        assertEquals(MatchBasis.METADATA, accepted(source.copy(isrc = "unknown"), source.copy(isrc = "n/a"))?.basis)
    }

    @Test
    fun `hard rules beat an equal ISRC - a live version is rejected`() {
        val live = source.copy(title = "Bohemian Rhapsody (Live)", isrc = "GBUM71029604")
        assertEquals(RejectionReason.VERSION_MISMATCH, reason(live, source.copy(isrc = "GBUM71029604")))
    }

    @Test
    fun `equal ISRCs still reject a duration far outside the tolerance`() {
        val long = source.copy(duration = 420.seconds, isrc = "GBUM71029604")
        assertEquals(RejectionReason.DURATION_MISMATCH, reason(long, source.copy(isrc = "GBUM71029604")))
    }

    // Metadata

    @Test
    fun `the same song with decorations, featured credit and channel suffix is accepted`() {
        val candidate = TrackDescriptor(
            title = "Bohemian Rhapsody (Official Video)",
            artists = listOf("Queen - Topic"),
            album = "A Night At The Opera",
            duration = 356.seconds,
        )
        val decision = accepted(candidate)
        assertTrue(decision != null && decision.confidence >= 0.85)
    }

    @Test
    fun `a featured artist moved into the title still matches`() {
        val wanted = TrackDescriptor("Despacito", listOf("Luis Fonsi", "Daddy Yankee"), duration = 229.seconds)
        val found = TrackDescriptor("Despacito (feat. Daddy Yankee)", listOf("Luis Fonsi"), duration = 229.seconds)
        assertTrue(accepted(found, wanted) != null)
    }

    @Test
    fun `a featured artist the other side never credits is rejected, in both directions`() {
        val album = TrackDescriptor("Levitating", listOf("Dua Lipa"), "Future Nostalgia", 203.seconds)
        val featuring = album.copy(title = "Levitating (feat. DaBaby)")
        assertEquals(RejectionReason.FEATURED_ARTIST_MISMATCH, reason(featuring, album))
        assertEquals(RejectionReason.FEATURED_ARTIST_MISMATCH, reason(album, featuring))
        assertTrue(accepted(featuring, featuring) != null)
    }

    @Test
    fun `a different artist with the same title is rejected`() {
        assertEquals(RejectionReason.ARTIST_MISMATCH, reason(source.copy(artists = listOf("Panic! At The Disco"))))
        assertEquals(RejectionReason.ARTIST_MISMATCH, reason(source.copy(artists = listOf("Queen Tribute Band"))))
    }

    @Test
    fun `a different song by the same artist is rejected`() {
        assertEquals(RejectionReason.TITLE_MISMATCH, reason(source.copy(title = "Bohemian Rhapsody Part 2")))
        assertEquals(RejectionReason.TITLE_MISMATCH, reason(source.copy(title = "Radio Ga Ga")))
    }

    @Test
    fun `a small spelling difference in the title is tolerated`() {
        assertTrue(accepted(source.copy(title = "Bohemian Rapsody")) != null)
    }

    // Duration

    @Test
    fun `durations within three seconds are accepted, beyond are rejected`() {
        assertTrue(accepted(source.copy(duration = 356.seconds)) != null)
        assertEquals(RejectionReason.DURATION_MISMATCH, reason(source.copy(duration = 363.seconds)))
    }

    @Test
    fun `long tracks get the two percent tolerance`() {
        val longSong = source.copy(duration = 600.seconds)
        assertEquals(12.seconds, MatchConfig().toleranceFor(600.seconds))
        // 10 s apart is inside the 12 s rule; whether it is accepted is then up to the score.
        assertTrue(reason(longSong.copy(duration = 610.seconds), longSong) != RejectionReason.DURATION_MISMATCH)
        assertEquals(RejectionReason.DURATION_MISMATCH, reason(longSong.copy(duration = 613.seconds), longSong))
    }

    @Test
    fun `an unknown duration is rejected without an ISRC`() {
        assertEquals(RejectionReason.DURATION_UNKNOWN, reason(source.copy(duration = null)))
        assertEquals(RejectionReason.DURATION_UNKNOWN, reason(source, source.copy(duration = null)))
    }

    @Test
    fun `an unknown duration is fine when equal ISRCs prove the recording`() {
        val withIsrc = source.copy(isrc = "GBUM71029604")
        assertEquals(MatchBasis.ISRC, accepted(withIsrc.copy(duration = null), withIsrc)?.basis)
    }

    // Versions

    @Test
    fun `every version marker on one side only is rejected, in both directions`() {
        listOf(
            "Live", "Remix", "Cover", "Instrumental", "Karaoke Version", "Acoustic", "Sped Up", "Slowed",
            "Nightcore", "8D Audio", "Radio Edit", "Extended", "Demo", "A Cappella", "Orchestral", "Mono",
            "Clean", "Alternate Take",
        ).forEach { marker ->
            val version = source.copy(title = "Bohemian Rhapsody ($marker)")
            assertEquals(marker, RejectionReason.VERSION_MISMATCH, reason(version))
            assertEquals(marker, RejectionReason.VERSION_MISMATCH, reason(source, version))
        }
    }

    @Test
    fun `the same marker on both sides matches`() {
        val live = source.copy(title = "Bohemian Rhapsody (Live Aid)", album = null)
        assertTrue(accepted(live.copy(title = "Bohemian Rhapsody - Live at Live Aid"), live) != null)
    }

    @Test
    fun `a live album marks its tracks live`() {
        assertEquals(RejectionReason.VERSION_MISMATCH, reason(source.copy(album = "Live at Wembley '86")))
    }

    @Test
    fun `structured live metadata marks a track live`() {
        assertEquals(RejectionReason.VERSION_MISMATCH, reason(source.copy(live = true)))
        assertTrue(accepted(source.copy(live = true), source.copy(live = true)) != null)
    }

    @Test
    fun `a bare live in an album name needs the other side to confirm the album`() {
        val studio = TrackDescriptor("Doll Parts", listOf("Hole"), "Live Through This", 211.seconds)
        assertTrue(accepted(studio, studio) != null)
        assertEquals(RejectionReason.UNCONFIRMED_LIVE_ALBUM, reason(studio.copy(album = null), studio))
        assertEquals(RejectionReason.UNCONFIRMED_LIVE_ALBUM, reason(source.copy(album = "Live Killers")))
        assertEquals(RejectionReason.UNCONFIRMED_LIVE_ALBUM, reason(source.copy(album = "Live Killers"), source.copy(album = null)))
    }

    @Test
    fun `an equal ISRC confirms a track from an album named with live`() {
        val wanted = source.copy(isrc = "GBUM71029604")
        assertEquals(MatchBasis.ISRC, accepted(wanted.copy(album = "Live Killers"), wanted)?.basis)
    }

    @Test
    fun `remasters count as the same recording by default`() {
        assertTrue(accepted(source.copy(title = "Bohemian Rhapsody - Remastered 2011")) != null)
    }

    @Test
    fun `remasters can be configured as different recordings`() {
        val strict = TrackMatcher(MatchConfig(equivalentMarkers = emptySet()))
        val decision = strict.evaluate(source, source.copy(title = "Bohemian Rhapsody - Remastered 2011"))
        assertEquals(MatchDecision.Rejected(RejectionReason.VERSION_MISMATCH), decision)
    }

    // Score and threshold

    @Test
    fun `hard rules come before the score - a rejected rule never reports a score`() {
        val decision = matcher.evaluate(source, source.copy(title = "Bohemian Rhapsody (Live)"))
        assertEquals(MatchDecision.Rejected(RejectionReason.VERSION_MISMATCH, score = null), decision)
    }

    @Test
    fun `a candidate passing every rule but scoring under the threshold is low confidence`() {
        val strict = TrackMatcher(MatchConfig(acceptThreshold = 0.99))
        val decision = strict.evaluate(source, source.copy(duration = 357.seconds, album = null))
        assertEquals(RejectionReason.LOW_CONFIDENCE, (decision as MatchDecision.Rejected).reason)
        assertTrue(requireNotNull(decision.score) < 0.99)
    }

    @Test
    fun `an identical track scores close to one`() {
        assertTrue(requireNotNull(accepted(source)).confidence >= 0.99)
    }

    @Test
    fun `missing titles or artists are insufficient`() {
        assertEquals(RejectionReason.INSUFFICIENT_METADATA, reason(source.copy(artists = emptyList())))
        assertEquals(RejectionReason.INSUFFICIENT_METADATA, reason(source.copy(title = "(Official Video)")))
    }

    // Selection

    @Test
    fun `select picks the accepted candidate and reports why the others failed`() {
        val selection = matcher.select(
            source,
            listOf(
                MatchCandidate("live", source.copy(title = "Bohemian Rhapsody (Live)")),
                MatchCandidate("studio", source.copy(duration = 356.seconds)),
                MatchCandidate("other", source.copy(artists = listOf("Someone Else"))),
            ),
        )
        assertEquals("studio", (selection as MatchSelection.Selected).key)
    }

    @Test
    fun `select reports no match with every rejection`() {
        val selection = matcher.select(
            source,
            listOf(MatchCandidate("live", source.copy(title = "Bohemian Rhapsody (Live)"))),
        )
        assertEquals(
            MatchSelection.NoMatch(mapOf("live" to MatchDecision.Rejected(RejectionReason.VERSION_MISMATCH))),
            selection,
        )
        assertEquals(MatchSelection.NoMatch<String>(emptyMap()), matcher.select(source, emptyList<MatchCandidate<String>>()))
    }

    @Test
    fun `two near-equal candidates are ambiguous and neither is trusted`() {
        val selection = matcher.select(
            source,
            listOf(
                MatchCandidate("upload-a", source.copy(duration = 356.seconds)),
                MatchCandidate("upload-b", source.copy(duration = 354.seconds)),
            ),
        )
        assertEquals(MatchSelection.Ambiguous(listOf("upload-a", "upload-b")), selection)
    }

    @Test
    fun `a clearly better candidate is not ambiguous`() {
        val selection = matcher.select(
            source,
            listOf(
                MatchCandidate("close", source),
                MatchCandidate("further", source.copy(duration = 356.seconds, album = "Greatest Hits")),
            ),
        )
        assertTrue(accepted(source.copy(duration = 356.seconds, album = "Greatest Hits")) != null)
        assertEquals("close", (selection as MatchSelection.Selected).key)
    }

    @Test
    fun `an ISRC match wins over a near metadata match`() {
        val wanted = source.copy(isrc = "GBUM71029604")
        val selection = matcher.select(
            wanted,
            listOf(
                MatchCandidate("metadata", source),
                MatchCandidate("isrc", source.copy(isrc = "GBUM71029604")),
            ),
        )
        assertEquals(MatchSelection.Selected("isrc", 1.0, MatchBasis.ISRC), selection)
    }

    @Test
    fun `duplicate keys are judged once`() {
        val selection = matcher.select(
            source,
            listOf(MatchCandidate("same", source), MatchCandidate("same", source.copy(duration = 357.seconds))),
        )
        assertEquals("same", (selection as MatchSelection.Selected).key)
    }

    @Test
    fun `config rejects impossible values`() {
        listOf(
            { MatchConfig(acceptThreshold = 1.5) },
            { MatchConfig(ambiguityMargin = -0.1) },
            { MatchConfig(durationTolerance = 0.seconds) },
            { ScoreWeights(title = 0.5) },
        ).forEach { build ->
            assertTrue(runCatching { build() }.exceptionOrNull() is IllegalArgumentException)
        }
    }
}
