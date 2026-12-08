package com.opentune.app.domain.repository

/**
 * User choices about **playback** providers (enabled state, priority). Same shape as
 * [ProviderSettingsRepository], but stored separately: turning a provider off for playback
 * never changes its catalogue setting, and the reverse.
 */
interface PlaybackProviderSettingsRepository : ProviderSettingsRepository
