package com.opentune.app.provider.resolver.matching

import kotlin.time.Duration

/**
 * Decides whether a provider's search result is the **same recording** as the requested song
 * (CLAUDE.md §8.5). Pure Kotlin: no network, no Android, no provider types.
 *
 * Hard rules come first and always win over the score:
 * 1. Both ISRCs known and different → [RejectionReason.ISRC_MISMATCH].
 * 2. Different version markers (title, explicit album phrases, [TrackDescriptor.live];
 *    [MatchConfig.equivalentMarkers] ignored) → [RejectionReason.VERSION_MISMATCH].
 * 3. Equal ISRCs: the same recording, provided both durations (when known) are within tolerance.
 * 4. Only one album name contains a bare "live" ("Live Killers") → [RejectionReason.UNCONFIRMED_LIVE_ALBUM].
 * 5. Otherwise: an artist in common, every artist named by a "feat." credit in one title credited
 *    on the other side too, core titles at least [MatchConfig.minTitleSimilarity] alike,
 *    and both durations known and within tolerance.
 *
 * A candidate that passes is scored (title, artist overlap, duration closeness, album) and accepted
 * only at [MatchConfig.acceptThreshold] or above.
 */
class TrackMatcher(private val config: MatchConfig = MatchConfig()) {

    fun evaluate(source: TrackDescriptor, candidate: TrackDescriptor): MatchDecision {
        val wanted = describe(source)
        val found = describe(candidate)
        if (wanted.isrc != null && found.isrc != null && wanted.isrc != found.isrc) {
            return MatchDecision.Rejected(RejectionReason.ISRC_MISMATCH)
        }
        if (wanted.markers != found.markers) return MatchDecision.Rejected(RejectionReason.VERSION_MISMATCH)

        val sameIsrc = wanted.isrc != null && wanted.isrc == found.isrc
        if (sameIsrc) {
            return durationRule(source.duration, candidate.duration, required = false)
                ?: MatchDecision.Accepted(confidence = 1.0, basis = MatchBasis.ISRC)
        }
        if (wanted.albumMentionsLive != found.albumMentionsLive) {
            return MatchDecision.Rejected(RejectionReason.UNCONFIRMED_LIVE_ALBUM)
        }
        if (wanted.title.isEmpty() || found.title.isEmpty() || wanted.artists.isEmpty() || found.artists.isEmpty()) {
            return MatchDecision.Rejected(RejectionReason.INSUFFICIENT_METADATA)
        }
        val common = wanted.artists intersect found.artists
        if (common.isEmpty()) return MatchDecision.Rejected(RejectionReason.ARTIST_MISMATCH)
        // "Song (feat. X)" is often its own recording; X must be credited on the other side too.
        if (!found.artists.containsAll(wanted.featured) || !wanted.artists.containsAll(found.featured)) {
            return MatchDecision.Rejected(RejectionReason.FEATURED_ARTIST_MISMATCH)
        }
        val titleSimilarity = TextNormalizer.similarity(wanted.title, found.title)
        if (titleSimilarity < config.minTitleSimilarity) return MatchDecision.Rejected(RejectionReason.TITLE_MISMATCH)
        val wantedLength = source.duration ?: return MatchDecision.Rejected(RejectionReason.DURATION_UNKNOWN)
        val foundLength = candidate.duration ?: return MatchDecision.Rejected(RejectionReason.DURATION_UNKNOWN)
        durationRule(wantedLength, foundLength, required = true)?.let { return it }

        val score = score(wanted, found, common.size, titleSimilarity, wantedLength, foundLength)
        return if (score >= config.acceptThreshold) {
            MatchDecision.Accepted(confidence = score, basis = MatchBasis.METADATA)
        } else {
            MatchDecision.Rejected(RejectionReason.LOW_CONFIDENCE, score)
        }
    }

    /**
     * Picks the one candidate of a single provider that is confidently the same recording.
     * Candidates with the same key are judged once (the first wins). An ISRC match always ranks
     * first, even when a metadata match has the same confidence. When the best two accepted
     * candidates are within [MatchConfig.ambiguityMargin] of each other, neither is trusted —
     * unless an equal ISRC shows the best one is the recording, or both carry the same ISRC.
     * Ties keep the order of [candidates] (the provider's own ranking).
     */
    fun <K> select(source: TrackDescriptor, candidates: List<MatchCandidate<K>>): MatchSelection<K> {
        val decisions = candidates.distinctBy { it.key }.map { it to evaluate(source, it.track) }
        val accepted = decisions
            .mapNotNull { (candidate, decision) -> (decision as? MatchDecision.Accepted)?.let { candidate to it } }
            .sortedWith(
                compareByDescending<Pair<MatchCandidate<K>, MatchDecision.Accepted>> { it.second.basis == MatchBasis.ISRC }
                    .thenByDescending { it.second.confidence },
            )
        val best = accepted.firstOrNull()
            ?: return MatchSelection.NoMatch(
                decisions.mapNotNull { (candidate, decision) ->
                    (decision as? MatchDecision.Rejected)?.let { candidate.key to it }
                }.toMap(),
            )
        // An ISRC match is the recording itself; a near score from another candidate can't outweigh it.
        val close = if (best.second.basis == MatchBasis.ISRC) {
            emptyList()
        } else {
            accepted.drop(1).filter { (_, decision) ->
                decision.confidence >= best.second.confidence - config.ambiguityMargin
            }
        }
        return if (close.isEmpty()) {
            MatchSelection.Selected(best.first.key, best.second.confidence, best.second.basis)
        } else {
            MatchSelection.Ambiguous(listOf(best.first.key) + close.map { it.first.key })
        }
    }

    /** Null when the durations are acceptable; otherwise the rejection. */
    private fun durationRule(wanted: Duration?, found: Duration?, required: Boolean): MatchDecision.Rejected? {
        if (wanted == null || found == null) {
            return if (required) MatchDecision.Rejected(RejectionReason.DURATION_UNKNOWN) else null
        }
        return if ((wanted - found).absoluteValue > config.toleranceFor(wanted)) {
            MatchDecision.Rejected(RejectionReason.DURATION_MISMATCH)
        } else {
            null
        }
    }

    private fun score(
        wanted: Described,
        found: Described,
        commonArtists: Int,
        titleSimilarity: Double,
        wantedLength: Duration,
        foundLength: Duration,
    ): Double {
        val weights = config.weights
        val artistOverlap = commonArtists.toDouble() / minOf(wanted.artists.size, found.artists.size)
        val tolerance = config.toleranceFor(wantedLength)
        val durationCloseness = 1.0 - (wantedLength - foundLength).absoluteValue / tolerance
        val album = when {
            wanted.album == null || found.album == null -> NEUTRAL_ALBUM
            TextNormalizer.similarity(wanted.album, found.album) >= config.minTitleSimilarity -> 1.0
            else -> 0.0
        }
        val total = weights.title * titleSimilarity + weights.artists * artistOverlap +
            weights.duration * durationCloseness + weights.album * album
        return (total.coerceIn(0.0, 1.0) * ROUNDING).let { kotlin.math.round(it) / ROUNDING }
    }

    private fun describe(track: TrackDescriptor): Described {
        val parsed = TitleParser.parse(track.title)
        return Described(
            title = parsed.core,
            artists = TextNormalizer.artistNames(track.artists + parsed.featuredArtists),
            featured = TextNormalizer.artistNames(parsed.featuredArtists),
            markers = (parsed.markers + TitleParser.albumMarkers(track.album) + structuredMarkers(track)) -
                config.equivalentMarkers,
            album = TitleParser.albumCore(track.album),
            albumMentionsLive = TitleParser.albumMentionsLive(track.album),
            isrc = Isrc.normalize(track.isrc),
        )
    }

    private fun structuredMarkers(track: TrackDescriptor): Set<VersionMarker> =
        if (track.live) setOf(VersionMarker.LIVE) else emptySet()

    private data class Described(
        val title: String,
        val artists: Set<String>,
        val featured: Set<String>,
        val markers: Set<VersionMarker>,
        val album: String?,
        val albumMentionsLive: Boolean,
        val isrc: String?,
    )

    companion object {
        /** Stored with saved matches (3E.3), so matches from an older matcher can be dropped. */
        const val VERSION = 1

        /** Album score when either side has no album: neither evidence for nor against. */
        private const val NEUTRAL_ALBUM = 0.5
        private const val ROUNDING = 10_000.0

    }
}
