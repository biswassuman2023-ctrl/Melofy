package com.opentune.app.provider.resolver.matching

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The matcher's tunable numbers (Phase 3E, decisions D3 and D8: provisional, tuned against the
 * labelled corpus in `app/src/test/resources/matching/corpus.json`). Hard rejections never depend
 * on [acceptThreshold]: a candidate that breaks a rule is rejected whatever it would have scored.
 */
data class MatchConfig(
    /** Minimum score for a candidate that passed every rule. Provisional. */
    val acceptThreshold: Double = 0.85,
    /** Two accepted candidates of one provider closer than this are ambiguous (both rejected). */
    val ambiguityMargin: Double = 0.05,
    /** Core titles less similar than this are different songs. */
    val minTitleSimilarity: Double = 0.90,
    /** Durations may differ by the larger of these two. */
    val durationTolerance: Duration = 3.seconds,
    val durationToleranceRatio: Double = 0.02,
    /** Markers treated as the same recording on both sides (D8: remasters, provisionally). */
    val equivalentMarkers: Set<VersionMarker> = setOf(VersionMarker.REMASTER),
    val weights: ScoreWeights = ScoreWeights(),
) {
    init {
        require(acceptThreshold in 0.0..1.0) { "acceptThreshold must be within 0..1" }
        require(ambiguityMargin in 0.0..1.0) { "ambiguityMargin must be within 0..1" }
        require(minTitleSimilarity in 0.0..1.0) { "minTitleSimilarity must be within 0..1" }
        require(durationTolerance.isPositive()) { "durationTolerance must be positive" }
        require(durationToleranceRatio >= 0.0) { "durationToleranceRatio must not be negative" }
    }

    /** The allowed duration difference for a song of [length]. */
    fun toleranceFor(length: Duration): Duration = maxOf(durationTolerance, length * durationToleranceRatio)
}

/** How much each signal counts in the score of a candidate that passed every rule. Must sum to 1. */
data class ScoreWeights(
    val title: Double = 0.40,
    val artists: Double = 0.35,
    val duration: Double = 0.20,
    val album: Double = 0.05,
) {
    init {
        require(listOf(title, artists, duration, album).all { it >= 0.0 }) { "Weights must not be negative" }
        require(kotlin.math.abs(title + artists + duration + album - 1.0) < 1e-9) { "Weights must sum to 1" }
    }
}
