package com.opentune.app.ui.feature.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.opentune.app.R
import com.opentune.app.domain.model.AppIcon
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.MusicSource
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.model.SourceUse

/** Settings: only what really changes something. Null parts haven't been read yet and aren't shown. */
@Immutable
data class SettingsUiState(
    val appearance: Appearance? = null,
    val sources: List<MusicSource> = emptyList(),
    /** How many recent searches there are to clear. */
    val recentSearches: Int? = null,
    /** Whether plays are remembered. */
    val rememberPlays: Boolean? = null,
    /** How many songs Recently played holds; null when that can't be read. */
    val recentlyPlayed: Int? = null,
    val lyrics: LyricsSettings? = null,
    /** The user's own music server, if one is connected. */
    val server: MusicServer? = null,
    /** Whether songs can be kept on the phone, or some are. */
    val downloads: Boolean = false,
    /** What songs are asked for on Wi-Fi, which the first page says. */
    val wifiQuality: QualityChoice? = null,
    val appIcon: AppIcon = AppIcon.NIGHT,
) {
    /** The parts with something in them, once everything has been read: none appears late or leads nowhere. */
    val sections: List<SettingsSection>
        get() = if (appearance == null) emptyList() else SettingsSection.entries.filter(::hasSomething)

    private fun hasSomething(section: SettingsSection): Boolean = when (section) {
        SettingsSection.DOWNLOADS -> downloads
        SettingsSection.LYRICS -> !lyrics?.sources.isNullOrEmpty()
        else -> true
    }
}

/** Where a part stands on the first page. */
enum class SettingsGroup { ACCOUNT, LEADING, MUSIC, APP }

/** The parts of Settings, in order. A new part needs an entry here and its page in `SettingsSectionContent`. */
enum class SettingsSection(@param:StringRes val title: Int, @param:StringRes val detail: Int, @param:DrawableRes val icon: Int, val group: SettingsGroup) {
    ACCOUNT(R.string.account_heading, R.string.settings_account_detail, R.drawable.ic_person, SettingsGroup.ACCOUNT),
    SOUND(R.string.settings_sound, R.string.settings_sound_detail, R.drawable.ic_sound, SettingsGroup.LEADING),
    APPEARANCE(R.string.settings_look, R.string.settings_look_detail, R.drawable.ic_look, SettingsGroup.LEADING),
    SOURCES(R.string.settings_sources, R.string.settings_sources_detail, R.drawable.ic_sources, SettingsGroup.MUSIC),
    LIBRARY(R.string.files_title, R.string.files_detail, R.drawable.ic_library_copy, SettingsGroup.MUSIC),
    DOWNLOADS(R.string.downloads_title, R.string.settings_downloads_detail, R.drawable.ic_download, SettingsGroup.MUSIC),
    LYRICS(R.string.lyrics_pane, R.string.settings_lyrics_detail, R.drawable.ic_lyrics, SettingsGroup.MUSIC),
    HISTORY(R.string.settings_history, R.string.settings_history_detail, R.drawable.ic_history, SettingsGroup.APP),
    ABOUT(R.string.settings_about, R.string.settings_about_detail, R.drawable.ic_info, SettingsGroup.APP),
}

/** What the first page says under a part's name: how it is set, where that is short, else what it is for. */
@Composable
internal fun SettingsUiState.now(section: SettingsSection): String {
    val playing = sources.filter { it.playing?.enabled == true }
    return when {
        section == SettingsSection.SOUND && wifiQuality != null -> stringResource(R.string.settings_sound_now, stringResource(wifiQuality.label))
        section == SettingsSection.APPEARANCE && appearance != null -> stringResource(R.string.settings_look_now, stringResource(appearance.theme.label))
        section == SettingsSection.SOURCES && playing.isNotEmpty() -> playing.joinToString { it.name }
        section == SettingsSection.LYRICS && lyrics?.show == false -> stringResource(R.string.settings_off)
        else -> stringResource(section.detail)
    }
}

/** What a source's switch says under its name. */
enum class UseStatus {
    WORKING,
    TROUBLE,
    NOT_CHECKED,

    /** Off, and another source still does this. */
    OFF,

    /** Off, and nothing else does this: search finds nothing, or songs don't play. */
    OFF_NOTHING_LEFT,
}

/** [all] is every source's same use (search, or playing), this one's included. */
fun SourceUse.status(all: List<SourceUse>): UseStatus = when {
    !enabled -> if (all.any { it.enabled }) UseStatus.OFF else UseStatus.OFF_NOTHING_LEFT
    else -> when (health) {
        ProviderHealth.Available -> UseStatus.WORKING
        is ProviderHealth.Degraded, is ProviderHealth.Unavailable -> UseStatus.TROUBLE
        ProviderHealth.Unknown -> UseStatus.NOT_CHECKED
    }
}
