package com.opentune.app.domain.model

/** Catalogue operations a provider can support. SEARCH is mandatory for every provider. */
enum class CatalogCapability { SEARCH, SEARCH_SUGGESTIONS }

/** What the app shows and decides on for a provider. */
data class ProviderInfo(
    val id: ProviderId,
    val displayName: String,
    val capabilities: Set<CatalogCapability>,
)

/** Last known health of a provider. */
sealed interface ProviderHealth {
    /** Not checked yet. */
    data object Unknown : ProviderHealth

    data object Available : ProviderHealth

    /** Reachable but failing some requests. [reason] is for logs, not display. */
    data class Degraded(val reason: String) : ProviderHealth

    data class Unavailable(val reason: String) : ProviderHealth
}

/** User-controlled provider configuration. Lower [priority] is asked and shown first. */
data class ProviderSetting(
    val enabled: Boolean,
    val priority: Int,
)
