package com.opentune.app.provider.opensubsonic

import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.data.di.NetworkModule
import com.opentune.app.data.offline.DownloadRunner
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.CatalogRepository
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.sound.PlaybackSound
import com.opentune.app.playback.sound.PlayingFormat
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.playback.testing.TestFlac
import com.opentune.app.playback.testing.TestWav
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.checkScreenAccessibility
import com.opentune.app.ui.enableScreenAccessibilityChecks
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.isSearchTab
import com.opentune.app.ui.isTab
import com.opentune.app.ui.openSettings
import com.opentune.app.ui.pauseScreenAccessibilityChecks
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The user's own server through the whole app: signing in, searching, downloading, and playing the
 * song in the real service once the server is gone. The server is the test's own and answers inside
 * the app; nothing reaches the network. With `-e melofyCapture true` it also saves pictures of the
 * new pages to `files/captures/`.
 */
@OptIn(ExperimentalTestApi::class)
@UninstallModules(NetworkModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class OwnServerInAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val asked = CopyOnWriteArrayList<HttpUrl>()
    @Volatile private var gone = false
    @Volatile private var suffix = "wav"
    private val wav = TestWav.tone(durationMs = 20_000)

    @BindValue @JvmField val json: Json = networkJson()
    @BindValue @JvmField val http: HttpClient = createHttpClient(OkHttp.create { addInterceptor(::respond) }, networkJson())

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var realPlayer: MediaPlaybackController
    @Inject internal lateinit var runner: DownloadRunner
    @Inject lateinit var downloads: DownloadsRepository
    @Inject lateinit var catalog: CatalogRepository
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var sound: PlaybackSound
    @Inject lateinit var appearance: AppearanceRepository

    private val device = InstrumentationRegistry.getInstrumentation()
    private val capturing get() = InstrumentationRegistry.getArguments().getString("melofyCapture") == "true"

    @Before
    fun setUp() {
        hilt.inject()
        player.state.value = UiFixtures.nothingQueued()
    }

    @Test
    fun aServersSongIsFoundDownloadedAndPlayedWithoutTheServer() {
        useTheme()
        signIn()
        search()
        download()
        seeItInTheLibrary()
        playWithoutTheServer()
    }

    private fun useTheme() {
        val theme = ThemeChoice.entries.firstOrNull { it.name == InstrumentationRegistry.getArguments().getString("melofyTheme") }
        runBlocking { appearance.update { it.copy(theme = theme ?: ThemeChoice.DARK) } }
    }

    /**
     * The whole of lossless, from Sound to the player: the server is one press away, an MP3 is asked
     * for until lossless is chosen, and then the file itself is read as FLAC by the real service.
     */
    @Test
    fun losslessIsFoundFromSoundAndTheRealPlayerHearsFlac() {
        useTheme()
        suffix = "flac"
        val flac = TestFlac.tone(durationMs = 8_000, sampleRate = 96_000, bits = 24)
        val opened = CopyOnWriteArrayList<String>()
        upstream.answers = { url ->
            opened += url
            if ("format=raw" in url) flac else wav
        }
        composeRule.openSettings(::string)
        open(R.string.settings_sound)
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.settings_sound)), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.server_connect_one)).performScrollTo()
        shoot("sound")
        connectFromHere()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.server_connected)), TIMEOUT)
        val song = runBlocking { catalog.search("hollow").last().results.flatMap { it.results.songs }.single() }
        listening {
            // The copy here is a WAV standing in for the MP3, which the phone can't make.
            hear(song) { it.codec == "PCM" && it.origin?.source?.isSentAsItIs == false }
            assertTrue("a copy is asked for: $opened", opened.isNotEmpty() && opened.all { "format=mp3" in it })
            composeRule.onNodeWithText(string(R.string.server_lossless_choose)).performScrollTo().performClick()
            composeRule.waitUntilExactlyOneExists(hasText(string(R.string.server_lossless_on)), TIMEOUT)
            shoot("server-lossless")
            check()
            opened.clear()
            if (!AndroidFlacDecoder().isThere()) {
                assertTrue("Android has one from 8.1 on", Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1)
                // It would play the file in silence, so a copy is asked for here too.
                hear(song) { it.origin?.quality == AudioQuality.LOSSLESS && it.origin?.source?.isSentAsItIs == false }
                assertTrue("a copy is asked for: $opened", opened.isNotEmpty() && opened.all { "format=mp3" in it })
                return@listening
            }
            hear(song) { it.codec == "FLAC" && it.lossless }
            assertTrue("the file itself is asked for: $opened", opened.isNotEmpty() && opened.all { "format=raw" in it })
            val heard = checkNotNull(sound.format.value)
            assertEquals(listOf("FLAC", 24, 96_000), listOf(heard.codec, heard.bitDepth, heard.sampleRate))
            assertEquals(true, heard.origin?.source?.isSentAsItIs)
            open(R.string.server_quality)
            composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.settings_sound)), TIMEOUT)
            seeTheBadge()
        }
    }

    /** The app shows a player of the test's; what is heard is the real service's. */
    private fun seeTheBadge() {
        player.state.value = realPlayer.state.value
        // Sound, settings.
        repeat(2) { Espresso.pressBack() }
        composeRule.waitUntilExactlyOneExists(isSearchTab(string(R.string.destination_search)), TIMEOUT)
        search()
        val badge = hasContentDescription("FLAC", substring = true)
        composeRule.waitUntilAtLeastOneExists(badge, TIMEOUT)
        shoot("search-flac")
        composeRule.onNode(hasContentDescription("Hollow, Idris", substring = true)).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.player_pane)), TIMEOUT)
        shoot("player-flac")
        composeRule.onNodeWithContentDescription(string(R.string.player_more)).performClick()
        composeRule.onNodeWithText(string(R.string.player_song_details)).performClick()
        composeRule.onNodeWithText(string(R.string.details_source)).assertExists()
        shoot("player-details")
    }

    private fun hear(song: Song, wanted: (PlayingFormat) -> Boolean) {
        runBlocking { realPlayer.clearQueue() }
        assertTrue(ServiceTestHarness.waitUntil(5_000) { sound.format.value == null })
        assertTrue(runBlocking { realPlayer.play(listOf(song), 0) } is AppResult.Success)
        val heard = ServiceTestHarness.waitUntil(15_000) { realPlayer.state.value.isPlaying && sound.format.value?.let(wanted) == true }
        assertTrue("heard ${sound.format.value}, state ${realPlayer.state.value}", heard)
    }

    private fun signIn() {
        composeRule.openSettings(::string)
        open(R.string.settings_sources)
        connectFromHere()
        // Server, sources, settings. While the keyboard is still closing, Android may spend a press on it.
        composeRule.waitForIdle()
        repeat(3) { Espresso.pressBack() }
        composeRule.waitForIdle()
        if (!composeRule.onNode(isSearchTab(string(R.string.destination_search))).isDisplayed()) Espresso.pressBack()
    }

    private fun connectFromHere() {
        open(R.string.server_connect_one)
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.server_title)), TIMEOUT)
        type(R.string.server_address, "music.test")
        type(R.string.server_username, "sam")
        type(R.string.server_password, "sesame")
        shoot("server-sign-in")
        composeRule.onNode(hasText(string(R.string.server_password)) and hasSetTextAction()).performImeAction()
        composeRule.waitUntilExactlyOneExists(hasText("https://music.test"), TIMEOUT)
        shoot("server-connected")
        assertTrue("the password is never sent", asked.none { "sesame" in it.toString() })
    }

    private fun search() {
        composeRule.onNode(isSearchTab(string(R.string.destination_search))).performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("hollow")
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.waitUntilExactlyOneExists(hasText("Hollow") and hasClickAction() and hasText("Idris"), TIMEOUT)
    }

    private fun download() {
        composeRule.onNodeWithContentDescription(string(R.string.search_more_for, "Hollow")).performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.song_menu_download)), TIMEOUT)
        shoot("song-menu-download")
        composeRule.onNodeWithText(string(R.string.song_menu_download)).performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.message_downloading, "Hollow")), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.message_view)).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.downloads_title)), TIMEOUT)
        assertEquals(DownloadRunner.Ended.DONE, runBlocking { runner.run() })
    }

    private fun seeItInTheLibrary() {
        Espresso.pressBack()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_library)), TIMEOUT)
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.downloads_title)) and hasClickAction(), TIMEOUT)
        shoot("library-with-downloads")
        composeRule.onNode(hasText(string(R.string.downloads_title)) and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.downloads_title)), TIMEOUT)
        composeRule.waitUntilExactlyOneExists(hasText("Hollow") and hasClickAction(), TIMEOUT)
        shoot("downloads")
        check()
        Espresso.pressBack()
        composeRule.onNode(isTab(string(R.string.destination_home))).performClick()
        composeRule.openSettings(::string)
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.settings_sound)) and hasClickAction(), TIMEOUT)
        shoot("settings")
        for ((part, name) in listOf(R.string.downloads_title to "settings-downloads", R.string.files_title to "settings-library", R.string.settings_sound to "settings-sound")) {
            open(part)
            composeRule.waitUntilExactlyOneExists(isScreen(string(part)), TIMEOUT)
            shoot(name)
            check()
            Espresso.pressBack()
        }
    }

    private fun playWithoutTheServer() {
        gone = true
        asked.clear()
        val song = runBlocking { downloads.downloads().first().getOrNull()!!.single().song }
        listening {
            assertTrue(runBlocking { realPlayer.play(listOf(song), 0) } is AppResult.Success)
            assertTrue("state: ${realPlayer.state.value}", ServiceTestHarness.waitUntil(15_000) { realPlayer.state.value.isPlaying && realPlayer.state.value.position.inWholeMilliseconds > 500 })
            assertTrue("the song itself wasn't asked for: $asked", asked.none { "stream" in it.encodedPath })
        }
    }

    /** With the real service connected, and gone again afterwards. */
    private fun listening(test: () -> Unit) {
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            scope.launch { realPlayer.state.collect { } }
            test()
        } finally {
            runBlocking { realPlayer.clearQueue() }
            scope.cancel()
            runBlocking { realPlayer.disconnectNow() }
            ServiceTestHarness.stopService(null)
        }
    }

    private fun check() {
        composeRule.enableScreenAccessibilityChecks()
        composeRule.checkScreenAccessibility()
        composeRule.pauseScreenAccessibilityChecks()
    }

    private fun respond(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        asked += url
        if (gone) throw IOException("the server is gone")
        val method = url.pathSegments.last().removeSuffix(".view")
        val song = """{"id":"7","title":"Hollow","artist":"Idris","album":"Rooms","duration":20,"suffix":"$suffix","contentType":"audio/$suffix","size":${wav.size},"bitRate":${if (suffix == "flac") 2304 else 128}}"""
        if (method == "stream" || method == "download") return answer(chain, wav, "audio/wav")
        val body = when (method) {
            "search3" -> ""","searchResult3":{"song":[$song]}"""
            "getSong" -> ""","song":$song"""
            else -> ""
        }
        return answer(chain, """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"test","openSubsonic":true$body}}""".toByteArray(), "application/json")
    }

    private fun answer(chain: Interceptor.Chain, body: ByteArray, type: String) = Response.Builder()
        .request(chain.request()).protocol(Protocol.HTTP_1_1).message("test").code(200)
        .header("Content-Type", type).header("Content-Length", "${body.size}")
        .body(body.toResponseBody(type.toMediaType())).build()

    private fun open(@StringRes part: Int) {
        composeRule.waitUntilExactlyOneExists(hasText(string(part)) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText(string(part)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun type(@StringRes field: Int, words: String) =
        composeRule.onNode(hasText(string(field)) and hasSetTextAction()).performTextInput(words)

    private fun shoot(name: String) {
        if (!capturing) return
        composeRule.waitForIdle()
        Thread.sleep(1_200)
        val image = generateSequence { device.uiAutomation.takeScreenshot() }.take(5).firstNotNullOf { it }
        val tag = InstrumentationRegistry.getArguments().getString("melofyTheme")?.lowercase() ?: "dark"
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "phase7-$tag-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun string(@StringRes id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
