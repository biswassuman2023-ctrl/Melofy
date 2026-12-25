package com.opentune.app.provider.opensubsonic

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.di.NetworkModule
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.MusicServerRepository
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.sound.PlaybackSound
import com.opentune.app.playback.source.StreamOrigin
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness
import com.opentune.app.playback.testing.TestWav
import com.opentune.app.playback.testing.streamAt
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.TestImageModule
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.checkScreenAccessibility
import com.opentune.app.ui.enableScreenAccessibilityChecks
import com.opentune.app.ui.glass.SpecimenCovers
import com.opentune.app.ui.isScreen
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
import kotlin.time.Duration.Companion.seconds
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Looks through a server with 130 albums in the real app, and hears a song from it in place of its own source. Nothing leaves the phone. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@UninstallModules(NetworkModule::class)
@RunWith(AndroidJUnit4::class)
class ServerLibraryInAppTest {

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
    @Inject lateinit var servers: MusicServerRepository
    @Inject lateinit var upstream: FakeHttpUpstream
    @Inject lateinit var ownSource: ScriptedPlaybackProvider
    @Inject lateinit var sound: PlaybackSound
    @Inject lateinit var appearance: AppearanceRepository

    private val device = InstrumentationRegistry.getInstrumentation()
    private val arguments get() = InstrumentationRegistry.getArguments()

    @Before
    fun setUp() {
        hilt.inject()
        player.state.value = UiFixtures.nothingQueued()
        val theme = ThemeChoice.entries.firstOrNull { it.name == arguments.getString("melofyTheme") } ?: ThemeChoice.DARK
        runBlocking { appearance.update { it.copy(theme = theme) } }
        val covers = SpecimenCovers(device.targetContext).songs.mapNotNull { it.cover }
        TestImageModule.standIn = { url -> ServerCover.parse(url)?.id?.removePrefix("c")?.toIntOrNull()?.let { covers[it % covers.size] } }
        assertNull(runBlocking { servers.connect("music.test", "sam", "sesame") })
    }

    @After
    fun tearDown() {
        TestImageModule.standIn = { null }
    }

    @Test
    fun theServerIsLookedThroughFromTheLibrary() {
        openIt()
        appears("Album 1")
        shoot("server-albums")
        check()
        // The next hundred comes as the end is reached; one album has no name, artist or cover.
        scrollTo("Album 125")
        assertEquals(listOf("0", "100"), asked("getAlbumList2").map { it.queryParameter("offset") })
        scrollTo(string(R.string.server_unknown_album))
        shoot("server-no-details")

        composeRule.onNode(hasText(string(R.string.server_view_artists)) and hasClickAction()).let { tab ->
            page().performScrollToNode(hasText(string(R.string.server_view_artists)))
            tab.performClick()
        }
        appears("Abel")
        shoot("server-artists")
        check()
        composeRule.onNode(hasText("Abel") and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen("Abel"), TIMEOUT)
        appears("Album 1")
        shoot("server-artist")
        check()
        composeRule.onNode(tile("Album 1")).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen("Album 1"), TIMEOUT)
        appears("Hollow")
        shoot("server-album")
        check()
        composeRule.onNode(hasText("Hollow") and hasClickAction()).performClick()
        composeRule.waitUntil(TIMEOUT) { player.commands.any { it.startsWith("play ") } }
        repeat(2) { Espresso.pressBack() }
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.server_title)), TIMEOUT)
        composeRule.onNode(hasText(string(R.string.server_view_songs)) and hasClickAction()).performClick()
        appears("Hollow")
        shoot("server-songs")
        assertTrue("nothing is played or fetched by looking", asked.none { "stream" in it.encodedPath || "download" in it.encodedPath })
    }

    @Test
    fun aServerThatIsAwayIsSaidSoAndTriedAgain() {
        gone = true
        openIt()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.server_away_title)), TIMEOUT)
        shoot("server-away")
        check()
        gone = false
        composeRule.onNodeWithText(string(R.string.search_try_again)).performClick()
        appears("Album 1")
        runBlocking { servers.disconnect() }
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.server_none_title)), TIMEOUT)
        shoot("server-none")
    }

    /** The song comes from another source; the server has the same recording, and a live one it must not take. */
    @Test
    fun theServersCopyIsHeardWhenItIsPreferredAndTheOwnSourceOtherwise() {
        upstream.answers = { wav }
        ownSource.onResolve = { ref, _ -> streamAt("https://cdn.test/${ref.externalId}") }
        composeRule.openSettings(::string)
        press(R.string.settings_sources)
        composeRule.waitUntilExactlyOneExists(hasText("music.test", substring = true) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText("music.test", substring = true) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.server_connected)), TIMEOUT)
        val song = song("own-1", "Hollow")
        listening {
            hear(song) { it.from == "Scripted" && !it.onOwnServer }
            assertTrue("off by default, and then the server isn't asked", asked("search3").isEmpty())
            press(R.string.server_prefer)
            composeRule.waitUntilExactlyOneExists(hasText(string(R.string.server_prefer_on)), TIMEOUT)
            shoot("server-prefer")
            check()
            hear(song) { it.onOwnServer }
            seeWhereItPlaysFrom()
            // Only a live version of this one is on the server.
            hear(song("own-2", "Undertow")) { it.from == "Scripted" && !it.onOwnServer }
            gone = true
            hear(song("own-3", "Slow Desert")) { it.from == "Scripted" }
        }
    }

    private fun seeWhereItPlaysFrom() {
        player.state.value = realPlayer.state.value
        // The server's page, sources, settings.
        repeat(3) { Espresso.pressBack() }
        composeRule.waitUntilExactlyOneExists(isTab(string(R.string.destination_library)), TIMEOUT)
        composeRule.onNode(hasContentDescription("Hollow, Idris", substring = true) and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.player_pane)), TIMEOUT)
        composeRule.waitUntilAtLeastOneExists(hasText(string(R.string.song_on_own_server)), TIMEOUT)
        shoot("player-from-server")
        composeRule.onNodeWithContentDescription(string(R.string.player_more)).performClick()
        composeRule.onNodeWithText(string(R.string.player_song_details)).performClick()
        composeRule.onNodeWithText(string(R.string.details_from)).performScrollTo()
        shoot("player-from-server-details")
    }

    private fun song(id: String, title: String) =
        Song(SongId(id), title, listOf(ArtistCredit("Idris")), null, 20.seconds, null, setOf(ownSource.ref(id)))

    private fun hear(song: Song, wanted: (StreamOrigin) -> Boolean) {
        runBlocking { realPlayer.clearQueue() }
        assertTrue(ServiceTestHarness.waitUntil(5_000) { sound.format.value == null })
        assertTrue(runBlocking { realPlayer.play(listOf(song), 0) } is AppResult.Success)
        val heard = ServiceTestHarness.waitUntil(15_000) { realPlayer.state.value.isPlaying && sound.format.value?.origin?.let(wanted) == true }
        assertTrue("heard ${sound.format.value}, asked $asked", heard)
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

    private fun openIt() {
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("music.test") and hasClickAction(), TIMEOUT)
        shoot("library-with-server")
        composeRule.onNode(hasText("music.test") and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.server_title)), TIMEOUT)
    }

    private fun page() = composeRule.onNode(hasScrollToNodeAction())
    private fun tile(title: String) = (hasText(title) or hasContentDescription(title, substring = true)) and hasClickAction()
    private fun appears(title: String) = composeRule.waitUntilAtLeastOneExists(tile(title), TIMEOUT)

    /** As far down as it takes, with what is loaded on the way. */
    private fun scrollTo(title: String) = composeRule.waitUntil(TIMEOUT) {
        runCatching { page().performScrollToNode(tile(title)) }.isSuccess
    }

    private fun press(@StringRes part: Int) {
        composeRule.waitUntilExactlyOneExists(hasText(string(part)) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText(string(part)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun check() {
        composeRule.enableScreenAccessibilityChecks()
        composeRule.checkScreenAccessibility()
        composeRule.pauseScreenAccessibilityChecks()
    }

    private fun asked(method: String) = asked.filter { method in it.encodedPath }

    private fun respond(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        asked += url
        if (gone) throw IOException("the server is gone")
        val hollow = """{"id":"7","title":"Hollow","artist":"Idris","album":"Rooms","duration":20,"suffix":"wav","contentType":"audio/wav","size":${wav.size},"coverArt":"c1"}"""
        val live = """{"id":"8","title":"Undertow (Live)","artist":"Idris","duration":20}"""
        val body = when (url.pathSegments.last().removeSuffix(".view")) {
            "getAlbumList2" -> {
                val from = url.queryParameter("offset")!!.toInt()
                ""","albumList2":{"album":[${(from + 1..minOf(from + 100, 130)).joinToString(",", transform = ::album)}]}"""
            }
            "getArtists" -> ""","artists":{"index":[{"name":"A","artist":[{"id":"1","name":"Abel","albumCount":3,"coverArt":"c2"},{"id":"2"}]},{"name":"I","artist":[{"id":"3","name":"Idris","albumCount":1}]}]}"""
            "getArtist" -> ""","artist":{"id":"1","name":"Abel","album":[${(1..3).joinToString(",", transform = ::album)}]}"""
            "getAlbum" -> ""","album":{"id":"al-1","name":"Album 1","artist":"Abel","year":2019,"coverArt":"c1","song":[$hollow,$live]}"""
            "search3" -> ""","searchResult3":{"song":[$hollow,$live]}"""
            "getSong" -> ""","song":$hollow"""
            "getMusicFolders" -> ""","musicFolders":{"musicFolder":[{"id":0,"name":"Music"},{"id":1,"name":"Concerts"}]}"""
            else -> ""
        }
        return answer(chain, """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"test","openSubsonic":true$body}}""".toByteArray(), "application/json")
    }

    private fun album(number: Int) =
        if (number == 128) """{"id":"al-128"}""" else """{"id":"al-$number","name":"Album $number","artist":"Abel","coverArt":"c$number","songCount":2}"""

    private fun answer(chain: Interceptor.Chain, body: ByteArray, type: String) = Response.Builder()
        .request(chain.request()).protocol(Protocol.HTTP_1_1).message("test").code(200)
        .header("Content-Type", type).header("Content-Length", "${body.size}")
        .body(body.toResponseBody(type.toMediaType())).build()

    private fun shoot(name: String) {
        if (arguments.getString("melofyCapture") != "true") return
        composeRule.waitForIdle()
        Thread.sleep(1_200)
        val image = generateSequence { device.uiAutomation.takeScreenshot() }.take(5).firstNotNullOf { it }
        val tag = arguments.getString("melofyTheme")?.lowercase() ?: "dark"
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "stage6-$tag-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun string(@StringRes id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
