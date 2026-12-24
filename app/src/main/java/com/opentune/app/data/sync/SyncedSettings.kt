package com.opentune.app.data.sync

import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.LibraryViewRepository
import com.opentune.app.domain.repository.LyricsSettingRepository
import com.opentune.app.domain.repository.LyricsSourcesRepository
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * The settings that are about the person and not about the phone, by the names the cloud knows them
 * by. The list is written out on purpose: a new setting stays on its phone until it is added here.
 *
 * Left on each phone: solid panels and 32-bit output (what the phone can do), downloads on mobile
 * data (its data plan), which music sources are used and the music server with its sign-in and its
 * "prefer" switch (what is set up there), and "Remember what I play" (a promise about that phone).
 */
internal class SyncedSettings @Inject constructor(
    private val appearance: AppearanceRepository,
    private val playback: PlaybackSettingsRepository,
    private val lyrics: LyricsSettingRepository,
    private val lyricsSources: LyricsSourcesRepository,
    private val view: LibraryViewRepository,
) {
    /** Now, and after each change. */
    val values: Flow<Map<String, String>> =
        combine(appearance.appearance, playback.settings, lyrics.showLyrics, lyricsSources.sources, view.favouritesSort) { look, sound, lyrics, sources, sort ->
            mapOf(
                THEME to look.theme.name,
                LESS_MOTION to look.lessMotion.toString(),
                WIFI to sound.wifiQuality.name,
                MOBILE to sound.mobileQuality.name,
                SKIP_SILENCE to sound.skipSilence.toString(),
                LYRICS to lyrics.toString(),
                SORT to sort.name,
            ) + sources.associate { LYRICS_SOURCE + it.id.value to it.use.enabled.toString() }
        }

    /** Takes [value] over. One that this version doesn't know changes nothing. */
    suspend fun set(name: String, value: String) {
        when (name) {
            THEME -> ThemeChoice.entries.named(value)?.let { new -> appearance.update { it.copy(theme = new) } }
            LESS_MOTION -> value.toBooleanStrictOrNull()?.let { new -> appearance.update { it.copy(lessMotion = new) } }
            WIFI -> QualityChoice.entries.named(value)?.let { new -> playback.update { it.copy(wifiQuality = new) } }
            MOBILE -> QualityChoice.entries.named(value)?.let { new -> playback.update { it.copy(mobileQuality = new) } }
            // Android can't do it in 32-bit output, so turning it on ends that here, as in Settings.
            SKIP_SILENCE -> value.toBooleanStrictOrNull()?.let { new -> playback.update { it.withSkipSilence(new) } }
            LYRICS -> value.toBooleanStrictOrNull()?.let { lyrics.setShowLyrics(it) }
            SORT -> FavouritesSort.entries.named(value)?.let { view.setFavouritesSort(it) }
            else -> if (name.startsWith(LYRICS_SOURCE)) {
                val source = lyricsSources.sources.first().firstOrNull { LYRICS_SOURCE + it.id.value == name } ?: return
                value.toBooleanStrictOrNull()?.let { lyricsSources.setEnabled(source.id, it) }
            }
        }
    }

    private fun <T : Enum<T>> List<T>.named(value: String): T? = firstOrNull { it.name == value }

    private companion object {
        const val THEME = "theme"
        const val LESS_MOTION = "less_motion"
        const val WIFI = "wifi_quality"
        const val MOBILE = "mobile_quality"
        const val SKIP_SILENCE = "skip_silence"
        const val LYRICS = "show_lyrics"
        const val SORT = "favourites_sort"
        const val LYRICS_SOURCE = "lyrics_source_"
    }
}
