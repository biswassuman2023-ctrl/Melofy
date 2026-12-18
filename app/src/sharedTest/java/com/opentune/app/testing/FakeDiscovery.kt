package com.opentune.app.testing

import com.opentune.app.domain.model.Discovery
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.repository.DiscoveryRepository
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Songs to discover as a test puts them in [state]. It starts with none ("no source"), so Home
 * looks as it did before discovery unless a test asks for it. Counts subscriptions and retries.
 */
class FakeDiscovery(initial: Discovery = Discovery.Missing(DiscoveryGap.NO_SOURCE)) : DiscoveryRepository {
    val state = MutableStateFlow(initial)
    var retries = 0
        private set

    override val discovery = state

    override fun retry() {
        retries++
    }
}
