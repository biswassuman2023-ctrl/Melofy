package com.opentune.app.provider.opensubsonic

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.playback.testing.TestWav
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.checkScreenAccessibility
import com.opentune.app.ui.enableScreenAccessibilityChecks
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.isSearchButton
import com.opentune.app.ui.isTab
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
    private val wav = TestWav.tone(durationMs = 20_000)

    @BindValue @JvmField val json: Json = networkJson()
    @BindValue @JvmField val http: HttpClient = createHttpClient(OkHttp.create { addInterceptor(::respond) }, networkJson())

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var realPlayer: MediaPlaybackController
    @Inject internal lateinit var runner: DownloadRunner
    @Inject lateinit var downloads: DownloadsRepository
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
        val theme = ThemeChoice.entries.firstOrNull { it.name == InstrumentationRegistry.getArguments().getString("melofyTheme") }
        runBlocking { appearance.update { it.copy(theme = theme ?: ThemeChoice.DARK) } }
        signIn()
        search()
        download()
        seeItInTheLibrary()
        playWithoutTheServer()
    }

    private fun signIn() {
        composeRule.onNode(isTab(string(R.string.destination_settings))).performClick()
        open(R.string.settings_sources)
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
        // Server, sources, settings. While the keyboard is still closing, Android may spend a press on it.
        composeRule.waitForIdle()
        repeat(3) { Espresso.pressBack() }
        composeRule.waitForIdle()
        if (!composeRule.onNode(isSearchButton(string(R.string.destination_search))).isDisplayed()) Espresso.pressBack()
    }

    private fun search() {
        composeRule.onNode(isSearchButton(string(R.string.destination_search))).performClick()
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
        assertEquals(DownloadRunner.Ended.DONE, runBlocking { runner.run() })
    }

    private fun seeItInTheLibrary() {
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.downloads_title)) and hasClickAction(), TIMEOUT)
        shoot("library-with-downloads")
        composeRule.onNode(hasText(string(R.string.downloads_title)) and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.downloads_title)), TIMEOUT)
        composeRule.waitUntilExactlyOneExists(hasText("Hollow") and hasClickAction(), TIMEOUT)
        shoot("downloads")
        check()
        Espresso.pressBack()
        composeRule.onNode(isTab(string(R.string.destination_home))).performClick()
        composeRule.onNode(isTab(string(R.string.destination_settings))).performClick()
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
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            scope.launch { realPlayer.state.collect { } }
            assertTrue(runBlocking { realPlayer.play(listOf(song), 0) } is AppResult.Success)
            assertTrue("state: ${realPlayer.state.value}", ServiceTestHarness.waitUntil(15_000) { realPlayer.state.value.isPlaying && realPlayer.state.value.position.inWholeMilliseconds > 500 })
            assertTrue("the song itself wasn't asked for: $asked", asked.none { "stream" in it.encodedPath })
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
        val song = """{"id":"7","title":"Hollow","artist":"Idris","album":"Rooms","duration":20,"suffix":"wav","contentType":"audio/wav","size":${wav.size},"bitRate":128}"""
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
        composeRule.onNode(hasText(string(part)) and hasClickAction()).performScrollTo().performClick()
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
