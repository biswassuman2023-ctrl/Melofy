package com.opentune.app.testing

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.PlaybackWarmUpCapability
import kotlin.time.Duration
import kotlinx.coroutines.delay

/** A [FakePlaybackProvider] that also implements [PlaybackWarmUpCapability]. */
class FakeWarmingPlaybackProvider(
    val base: FakePlaybackProvider,
    var warmUpResult: AppResult<Unit> = AppResult.Success(Unit),
    var warmUpDelay: Duration = Duration.ZERO,
    var warmUpThrows: Exception? = null,
) : PlaybackProvider by base, PlaybackWarmUpCapability {
    var warmUpCalls = 0
        private set

    constructor(id: String) : this(FakePlaybackProvider(id))

    override suspend fun warmUp(): AppResult<Unit> {
        warmUpCalls++
        delay(warmUpDelay)
        warmUpThrows?.let { throw it }
        return warmUpResult
    }
}
