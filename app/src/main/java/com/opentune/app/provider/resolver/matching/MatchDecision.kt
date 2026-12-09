package com.opentune.app.provider.resolver.matching

/** Why a candidate is not accepted as the same recording. */
enum class RejectionReason {
    /** Both sides have an ISRC and they differ. */
    ISRC_MISMATCH,

    /** The two sides carry different version markers (live, remix, cover, …). */
    VERSION_MISMATCH,

    /**
     * One side's album name contains "live" without an explicit live phrase ("Live Killers") and
     * the other side's album doesn't, so it can't be confirmed that both are the studio recording.
     */
    UNCONFIRMED_LIVE_ALBUM,

    /** No artist name in common. */
    ARTIST_MISMATCH,

    /** A "feat." credit in one title names an artist the other side does not credit. */
    FEATURED_ARTIST_MISMATCH,

    /** The core titles are too different. */
    TITLE_MISMATCH,

    /** A side has no duration and no ISRC confirms the match. */
    DURATION_UNKNOWN,

    /** The durations differ by more than the tolerance. */
    DURATION_MISMATCH,

    /** A side lacks a title or artists to compare. */
    INSUFFICIENT_METADATA,

    /** Every rule passed, but the score is below the threshold. */
    LOW_CONFIDENCE,
}

/** What the match was based on. */
enum class MatchBasis {
    /** Equal ISRCs: the same recording by its industry code. */
    ISRC,

    /** Title, artists, duration and album agree. */
    METADATA,
}

/** The matcher's verdict on one candidate. */
sealed interface MatchDecision {
    data class Accepted(val confidence: Double, val basis: MatchBasis) : MatchDecision

    /** [score] is set only for [RejectionReason.LOW_CONFIDENCE]: rules come before scores. */
    data class Rejected(val reason: RejectionReason, val score: Double? = null) : MatchDecision
}

/** A provider search result to judge, identified by [key] (for example its `ProviderRef`). */
data class MatchCandidate<K>(val key: K, val track: TrackDescriptor)

/** The matcher's choice among one provider's candidates. */
sealed interface MatchSelection<K> {
    data class Selected<K>(val key: K, val confidence: Double, val basis: MatchBasis) : MatchSelection<K>

    /** Several different candidates fit about equally well, so none is trusted. */
    data class Ambiguous<K>(val keys: List<K>) : MatchSelection<K>

    /** Nothing was accepted; [rejections] says why, per candidate (empty when there were none). */
    data class NoMatch<K>(val rejections: Map<K, MatchDecision.Rejected>) : MatchSelection<K>
}
