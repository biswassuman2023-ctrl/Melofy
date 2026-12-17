package com.opentune.app.domain.model

/**
 * Preferred stream quality, from smallest to best. Each provider picks its closest available format.
 * [LOSSLESS] only ever reaches a provider that really offers it; others are asked for [HIGH].
 */
enum class AudioQuality { LOW, NORMAL, HIGH, LOSSLESS }
