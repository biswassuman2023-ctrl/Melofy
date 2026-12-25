package com.opentune.app.ui.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.opentune.app.R
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.MusicSource

/** Each music source by its name, then the user's own server. Nothing here contacts one. */
@Composable
internal fun SourcesSection(sources: List<MusicSource>, server: MusicServer?, actions: SettingsActions) {
    sources.forEachIndexed { index, source -> SourceSection(source, sources, actions, first = index == 0) }
    SectionTitle(stringResource(R.string.server_section), first = sources.isEmpty())
    LinkRow(
        title = stringResource(if (server == null) R.string.server_connect_one else R.string.server_title),
        detail = server?.address ?: stringResource(R.string.server_connect_one_detail),
        onClick = actions.onServer,
        divided = false,
        chevron = true,
    )
}

/** A source's two switches, kept apart because Melofy stores search and playing apart. */
@Composable
private fun SourceSection(source: MusicSource, all: List<MusicSource>, actions: SettingsActions, first: Boolean) {
    SectionTitle(source.name, first)
    var divided = false
    source.search?.let { use ->
        SettingSwitch(
            title = stringResource(R.string.settings_use_for_search),
            detail = statusText(use.status(all.mapNotNull { it.search }), search = true),
            checked = use.enabled,
            onChange = { actions.onUseForSearch(source.id, it) },
            divided = divided,
        )
        divided = true
    }
    source.playing?.let { use ->
        SettingSwitch(
            title = stringResource(R.string.settings_use_for_playing),
            detail = statusText(use.status(all.mapNotNull { it.playing }), search = false),
            checked = use.enabled,
            onChange = { actions.onUseForPlaying(source.id, it) },
            divided = divided,
        )
    }
}

@Composable
private fun statusText(status: UseStatus, search: Boolean): String = stringResource(
    when (status) {
        UseStatus.WORKING -> R.string.settings_working
        UseStatus.TROUBLE -> R.string.settings_trouble
        UseStatus.NOT_CHECKED -> R.string.settings_not_checked
        UseStatus.OFF -> R.string.settings_off
        UseStatus.OFF_NOTHING_LEFT -> if (search) R.string.settings_search_stops else R.string.settings_playing_stops
    },
)
