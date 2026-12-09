package com.opentune.app.testing

import com.opentune.app.provider.api.FallbackPlaybackCapability
import com.opentune.app.provider.api.PlaybackProvider

/** A [FakePlaybackProvider] that opted in to cross-provider fallback ([FallbackPlaybackCapability]). */
class FakeFallbackPlaybackProvider(val base: FakePlaybackProvider) :
    PlaybackProvider by base, FallbackPlaybackCapability {
    constructor(id: String) : this(FakePlaybackProvider(id))
}
