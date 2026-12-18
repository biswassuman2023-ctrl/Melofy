package com.opentune.app.domain.repository

import com.opentune.app.domain.model.Discovery
import kotlinx.coroutines.flow.Flow

/** Songs to discover, for a Home with little of the user's own to show. */
interface DiscoveryRepository {
    /**
     * Collecting it the first time in a process starts the work: songs saved on the phone come at
     * once, and the catalogue is asked again only when they are old or missing.
     */
    val discovery: Flow<Discovery>

    /** Asks the catalogue again after it failed. */
    fun retry()
}

/** Keeps covers on the phone before they are shown, so they can be shown with no connection. */
fun interface CoverKeeper {
    /** Fetches each cover not already kept, in the background; failures are ignored. */
    fun keep(urls: List<String>)
}
