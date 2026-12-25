package com.opentune.app.data.preferences

import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.ThemeChoice
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsFileTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun damaged(name: String) = File(tmp.root, "$name.preferences_pb").apply { writeBytes(ByteArray(40) { -1 }) }

    @Test
    fun `a damaged file gives the defaults, and choices can be saved again`() = runTest(UnconfinedTestDispatcher()) {
        val file = damaged("appearance")
        val look = DataStoreAppearanceRepository(settingsFile(backgroundScope) { file })
        assertEquals(Appearance(), look.appearance.first())
        look.update { it.copy(theme = ThemeChoice.LIGHT) }
        assertEquals(ThemeChoice.LIGHT, look.appearance.first().theme)
    }

    @Test
    fun `history stays off after a damaged file until it is turned on`() = runTest(UnconfinedTestDispatcher()) {
        val file = damaged("history")
        val setting = DataStoreHistorySettingRepository(settingsFile(backgroundScope, ::historyOff) { file })
        assertEquals(false, setting.rememberPlays.first())
        setting.setRememberPlays(true)
        assertEquals(true, setting.rememberPlays.first())
    }

    @Test
    fun `lyrics stay off after a damaged file until they are turned on`() = runTest(UnconfinedTestDispatcher()) {
        val file = damaged("lyrics")
        val setting = DataStoreLyricsSettingRepository(settingsFile(backgroundScope, ::lyricsOff) { file })
        assertEquals(false, setting.showLyrics.first())
        setting.setShowLyrics(true)
        assertEquals(true, setting.showLyrics.first())
    }
}
