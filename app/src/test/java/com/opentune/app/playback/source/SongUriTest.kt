package com.opentune.app.playback.source

import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.provider.resolver.StreamRequest
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongUriTest {

    private fun ref(provider: String, id: String) = ProviderRef(ProviderId(provider), id)

    @Test
    fun `round trips song id and refs in order`() {
        val uri = SongUri(SongId("3f2b-uuid"), listOf(ref("youtube", "dQw4w9WgXcQ"), ref("audius", "42")))

        val text = uri.toUriString()

        assertEquals("opentune://song/3f2b-uuid?ref=youtube/dQw4w9WgXcQ&ref=audius/42", text)
        assertEquals(uri, SongUri.parse(text))
    }

    @Test
    fun `round trips ids with reserved and non-ASCII characters`() {
        val external = "a/b?c=d&e+f g%20#h ü 音"
        val uri = SongUri(SongId("id with/slash&?"), listOf(ref("internet-archive", external)))

        val text = uri.toUriString()
        val parsed = SongUri.parse(text)

        assertTrue("only one '?' expected in $text", text.count { it == '?' } == 1)
        assertEquals(uri, parsed)
        assertEquals(external, parsed?.refs?.single()?.externalId)
    }

    @Test
    fun `parse rejects malformed uris`() {
        listOf(
            "",
            "https://example.com/a.mp3",
            "opentune://song/",
            "opentune://song/id",
            "opentune://song/id?",
            "opentune://song/id?ref=",
            "opentune://song/id?ref=youtube",
            "opentune://song/id?ref=youtube/",
            "opentune://song/id?ref=/abc",
            "opentune://song/id?ref=Bad_Provider/abc",
            "opentune://song/id?other=youtube/abc",
            "opentune://song/id?ref=youtube/abc&",
            "opentune://song/a/b?ref=youtube/abc",
            "opentune://song/%20?ref=youtube/abc",
            "opentune://song/id?ref=youtube/%20",
            "opentune://song/id?ref=youtube/%zz",
        ).forEach { assertNull("expected null for '$it'", SongUri.parse(it)) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `requires at least one ref`() {
        SongUri(SongId("id"), emptyList())
    }

    // Match metadata (3E.2)

    private val song = SongId("3f2b-uuid")
    private val refs = listOf(ref("youtube", "dQw4w9WgXcQ"))
    private val base = "opentune://song/3f2b-uuid?ref=youtube/dQw4w9WgXcQ"
    private val full = MatchMetadata(
        title = "Señorita",
        artists = listOf("Shawn Mendes", "Camila Cabello"),
        album = "Shawn Mendes (Deluxe)",
        duration = 190_799.milliseconds,
        isrc = "USUM71911283",
    )

    private fun roundTrip(match: MatchMetadata?): SongUri? = SongUri.parse(SongUri(song, refs, match).toUriString())

    @Test
    fun `a uri without match metadata keeps the old format and parses with no metadata`() {
        assertEquals(base, SongUri(song, refs).toUriString())
        assertNull(SongUri.parse(base)?.match)
        assertEquals(SongUri(song, refs), SongUri.parse(base))
    }

    @Test
    fun `round trips full match metadata with every artist in order`() {
        val text = SongUri(song, refs, full).toUriString()

        assertEquals(
            "$base&t=Se%C3%B1orita&a=Shawn%20Mendes&a=Camila%20Cabello&al=Shawn%20Mendes%20%28Deluxe%29" +
                "&d=190799&isrc=USUM71911283",
            text,
        )
        assertEquals(full, SongUri.parse(text)?.match)
    }

    @Test
    fun `round trips unicode and reserved characters in every field`() {
        val tricky = MatchMetadata(
            title = "紅蓮華 & \"Мумий\" + 100% / #1? a=b",
            artists = listOf("LiSA", "Beyoncé", "Guns N' Roses", "AC/DC", "🎵 emoji 𝄞"),
            album = "Hits; vol. 2 – ‘live’ \\ tabs\tand\nnewlines",
            duration = 1.milliseconds,
            isrc = "JP-U90-18-00082",
        )

        val text = SongUri(song, refs, tricky).toUriString()

        assertEquals("only one '?' expected in $text", 1, text.count { it == '?' })
        assertTrue("no raw space or '#' in $text", text.none { it == ' ' || it == '#' || it == '\n' })
        assertEquals(tricky, SongUri.parse(text)?.match)
    }

    @Test
    fun `missing optional fields round trip as missing`() {
        val minimal = MatchMetadata("Song 2", listOf("Blur"))
        assertEquals("$base&t=Song%202&a=Blur", SongUri(song, refs, minimal).toUriString())
        assertEquals(minimal, roundTrip(minimal)?.match)
        assertEquals(minimal.copy(duration = 122.seconds), roundTrip(minimal.copy(duration = 122.seconds))?.match)
    }

    @Test
    fun `parameters may come in any order`() {
        val parsed = SongUri.parse("opentune://song/id?d=1000&a=B&t=T&ref=youtube/x&a=C&ref=audius/7")
        assertEquals(listOf(ref("youtube", "x"), ref("audius", "7")), parsed?.refs)
        assertEquals(MatchMetadata("T", listOf("B", "C"), duration = 1.seconds), parsed?.match)
    }

    @Test
    fun `malformed match metadata is dropped but the song and its refs still parse`() {
        listOf(
            "&t=A&t=B&a=X", // two titles
            "&t=T&a=X&al=A&al=B", // two albums
            "&t=T&a=X&d=1&d=2", // two durations
            "&t=T&a=X&isrc=A&isrc=B", // two ISRCs
            "&a=X", // no title
            "&t=T", // no artist
            "&t=&a=X", // empty title
            "&t=%20&a=X", // blank title
            "&t=T&a=", // empty artist
            "&t=T&a=X&a=%20", // blank artist
            "&t=T&a=X&al=", // empty album
            "&t=T&a=X&isrc=", // empty ISRC
            "&t=%zz&a=X", // bad percent-encoding
            "&t=T&a=X&d=", // empty duration
            "&t=T&a=X&d=abc", // not a number
            "&t=T&a=X&d=-5", // negative
            "&t=T&a=X&d=0", // zero
            "&t=T&a=X&d=1.5", // fraction
            "&t=T&a=X&d=%D9%A1%D9%A2", // non-ASCII digits
            "&t=T&a=X&d=99999999999999999999", // overflow
            "&t=T&a=X&d=86400001", // over 24 hours
        ).forEach { suffix ->
            val parsed = SongUri.parse(base + suffix)
            assertEquals("refs kept for '$suffix'", refs, parsed?.refs)
            assertNull("metadata dropped for '$suffix'", parsed?.match)
        }
    }

    @Test
    fun `unknown parameters and broken refs still make the whole uri invalid`() {
        assertNull(SongUri.parse("$base&t=T&a=X&x=1"))
        assertNull(SongUri.parse("$base&t=T&a=X&"))
        assertNull(SongUri.parse("$base&t=T&a=X&ref=youtube"))
        assertNull(SongUri.parse("opentune://song/id?t=T&a=X"))
    }

    @Test
    fun `the stream request carries the song, refs and metadata`() {
        val uri = SongUri(song, refs, full)
        assertEquals(StreamRequest(song, refs, full), uri.toStreamRequest())
        assertEquals(StreamRequest(song, refs, null), SongUri(song, refs).toStreamRequest())
    }

    // Size limits

    private fun matchPart(uri: SongUri) = uri.toUriString().removePrefix(SongUri(uri.songId, uri.refs).toUriString())

    @Test
    fun `of keeps metadata that fits unchanged`() {
        assertEquals(full, SongUri.of(song, refs, full).match)
        assertNull(SongUri.of(song, refs, null).match)
    }

    @Test
    fun `of drops whole values that do not fit, never cutting them`() {
        val longAlbum = "Ä".repeat(400) // 6 encoded characters each
        val match = full.copy(album = longAlbum)

        val fitted = SongUri.of(song, refs, match)

        assertEquals(full.copy(album = null), fitted.match)
        assertTrue(matchPart(fitted).length <= SongUri.MAX_MATCH_LENGTH)
    }

    @Test
    fun `of keeps the leading artists that fit, in order`() {
        val artists = (1..200).map { "Artist number $it" }
        val fitted = SongUri.of(song, refs, MatchMetadata("Title", artists, duration = 200.seconds)).match

        val kept = fitted?.artists.orEmpty()
        assertTrue("some but not all artists kept: ${kept.size}", kept.size in 2 until artists.size)
        assertEquals(artists.take(kept.size), kept)
        assertEquals(200.seconds, fitted?.duration)
        assertTrue(matchPart(SongUri.of(song, refs, fitted)).length <= SongUri.MAX_MATCH_LENGTH)
    }

    @Test
    fun `of drops all metadata when the title and first artist alone do not fit`() {
        val cjkTitle = "紅".repeat(120) // 9 encoded characters each: 1,080 > 1,024
        assertNull(SongUri.of(song, refs, MatchMetadata(cjkTitle, listOf("LiSA"))).match)
        assertNull(SongUri.of(song, refs, MatchMetadata("T", listOf("x".repeat(2_000)))).match)
        val fits = "紅".repeat(100)
        assertEquals(fits, SongUri.of(song, refs, MatchMetadata(fits, listOf("LiSA"))).match?.title)
    }

    @Test
    fun `of drops a duration beyond the limit but keeps the rest`() {
        val fitted = SongUri.of(song, refs, full.copy(duration = 25.hours)).match
        assertEquals(full.copy(duration = null), fitted)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `the constructor refuses metadata over the limit`() {
        SongUri(song, refs, MatchMetadata("T", listOf("x".repeat(SongUri.MAX_MATCH_LENGTH))))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `the constructor refuses refs that leave no room for metadata`() {
        SongUri(song, (1..400).map { ref("youtube", "video-id-$it") })
    }

    @Test
    fun `every uri built stays within the limit and parses back`() {
        val worst = SongUri.of(
            song,
            (1..300).map { ref("youtube", "vid-$it") },
            MatchMetadata("音".repeat(50), (1..100).map { "演奏者 $it" }, "アルバム".repeat(30), 3.seconds, "JPU901800082"),
        )
        val text = worst.toUriString()
        assertTrue("length ${text.length}", text.length <= SongUri.MAX_URI_LENGTH)
        assertEquals(worst, SongUri.parse(text))
    }

    @Test
    fun `parse refuses an over-long uri and ignores an over-long match part`() {
        assertNull(SongUri.parse(base + "&t=T&a=" + "x".repeat(SongUri.MAX_URI_LENGTH)))
        val tooMuchMetadata = SongUri.parse(base + "&t=T&a=" + "x".repeat(SongUri.MAX_MATCH_LENGTH))
        assertEquals(refs, tooMuchMetadata?.refs)
        assertNull(tooMuchMetadata?.match)
    }
}
