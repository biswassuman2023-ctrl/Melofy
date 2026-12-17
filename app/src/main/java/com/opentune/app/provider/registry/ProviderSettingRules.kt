package com.opentune.app.provider.registry

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.provider.api.AccountCapability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

// Rules shared by the catalogue and playback registries, so both order and default providers alike.

/** Used for a provider with nothing saved: enabled, middle priority. */
internal val DEFAULT_PROVIDER_SETTING = ProviderSetting(enabled = true, priority = 100)

internal fun Map<ProviderId, ProviderSetting>.settingFor(id: ProviderId): ProviderSetting =
    this[id] ?: DEFAULT_PROVIDER_SETTING

/** Lower priority value first; ties ordered by id so the order is always stable. */
internal fun <T> Collection<T>.inPriorityOrder(
    saved: Map<ProviderId, ProviderSetting>,
    idOf: (T) -> ProviderId,
): List<T> = sortedWith(compareBy<T> { saved.settingFor(idOf(it)).priority }.thenBy { idOf(it).value })

/** The providers that need a sign-in and haven't one, now and after each change. */
internal fun Collection<Any>.missingSignIn(): Flow<Set<Any>> {
    val needing = filterIsInstance<AccountCapability>()
    if (needing.isEmpty()) return flowOf(emptySet())
    return combine(needing.map { provider -> provider.connected.map { provider to it } }) { all ->
        all.filterNot { it.second }.map { it.first }.toSet()
    }
}

/** Runs a provider's health check; a provider that throws counts as unavailable. */
internal suspend fun safeHealth(check: suspend () -> ProviderHealth): ProviderHealth =
    when (val result = appResultOf { check() }) {
        is AppResult.Success -> result.value
        is AppResult.Failure -> ProviderHealth.Unavailable(result.error.toString())
    }
