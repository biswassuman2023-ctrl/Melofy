package com.opentune.app.domain.model

/**
 * Stable identifier of a music provider, e.g. "jamendo". It is used as a persistence key
 * (settings, identity mapping), so it must never change once a provider ships.
 */
@JvmInline
value class ProviderId(val value: String) {
    init {
        require(value.matches(PATTERN)) { "ProviderId must match ${PATTERN.pattern}: '$value'" }
    }

    override fun toString(): String = value

    private companion object {
        val PATTERN = Regex("[a-z0-9]+(-[a-z0-9]+)*")
    }
}

/**
 * Identifies an item at one provider: "provider [providerId] calls this [externalId]".
 * Catalogue items can carry several refs once cross-provider matching exists.
 */
data class ProviderRef(
    val providerId: ProviderId,
    val externalId: String,
) {
    init {
        require(externalId.isNotBlank()) { "externalId must not be blank" }
    }
}
