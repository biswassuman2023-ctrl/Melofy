package com.opentune.app.provider.api

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ProviderRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Optional: a provider that only exists for the user once they have signed in. Until then the
 * registries leave it out everywhere: it is neither asked nor shown.
 */
interface AccountCapability {
    /** Reads only what is saved on the phone; never contacts the provider. */
    val connected: Flow<Boolean>
}

internal suspend fun Any.isConnected(): Boolean = (this as? AccountCapability)?.connected?.first() ?: true

/**
 * Optional: this provider may give whole songs to keep on the phone. Implement it only for a source
 * whose music the user has the right to copy, such as their own server. YouTube must never have it.
 */
interface OfflineCapability {
    /** Where to fetch [ref] from, asked just before fetching. `NotFound` when it isn't there. */
    suspend fun offline(ref: ProviderRef): AppResult<OfflineSource>
}

data class OfflineSource(
    val uri: String,
    /** Without a dot. */
    val extension: String,
    /** In bytes, when the source knows it. */
    val size: Long? = null,
    /** Whether an interrupted file can be continued: it is the same one every time. */
    val resumable: Boolean = true,
) {
    /** Its address can hold a signature. */
    override fun toString() = "OfflineSource($extension, $size)"
}
