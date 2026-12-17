package com.opentune.app.provider.resolver

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import com.opentune.app.domain.model.LyricsRequest
import com.opentune.app.domain.model.SongId
import com.opentune.app.provider.lyrics.LrcLibProvider
import com.opentune.app.provider.lyrics.LyricsHttp
import com.opentune.app.provider.resolver.matching.TextNormalizer
import com.opentune.app.provider.resolver.matching.TitleParser
import com.opentune.app.provider.resolver.matching.VersionMarker
import io.ktor.client.engine.okhttp.OkHttp
import java.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The song matcher on Android's own pattern engine, which differs from the desktop's and from one
 * Android version to the next: Android 8 refused one of its patterns, which no desktop test can see.
 */
@RunWith(AndroidJUnit4::class)
class MatchingOnDeviceTest {

    @Test
    fun accentsGoFromLatinLettersOnly() {
        assertEquals("beyonce", TextNormalizer.text("Beyoncé"))
        assertEquals("sigur ros", TextNormalizer.text("Sigur Rós"))
        assertEquals("мумий", TextNormalizer.text("Мумий"))
        assertEquals("が", TextNormalizer.text("が"))
    }

    @Test
    fun versionsAreRead() {
        val title = TitleParser.parse("Café (feat. Ada Lind) [Official Video] - Live")
        assertEquals("cafe", title.core)
        assertEquals(setOf(VersionMarker.LIVE), title.markers)
    }

    @Test
    fun lyricsFoundByNameAreMatched() {
        val record = """[{"trackName":"Café","artistName":"Ada Lind","duration":200.0,"syncedLyrics":"[00:01.00]One"}]"""
        val client = createHttpClient(
            OkHttp.create {
                addInterceptor { chain ->
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("test")
                        .header("Content-Type", "application/json")
                        .body(record.toResponseBody("application/json".toMediaType())).build()
                }
            },
            networkJson(),
        )
        val lrcLib = LrcLibProvider(LyricsHttp(client, "test", Clock.systemUTC()))
        val request = LyricsRequest(SongId("a"), "Cafe (Official Video)", "Ada Lind", duration = 200.seconds)
        val found = runBlocking { lrcLib.find(request, emptySet()) }
        assertTrue("$found", found is AppResult.Success)
    }
}
