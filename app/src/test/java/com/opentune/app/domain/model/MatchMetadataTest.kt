package com.opentune.app.domain.model

import com.opentune.app.provider.api.CatalogSong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MatchMetadataTest {

    private val ref = ProviderRef(ProviderId("youtube"), "dQw4w9WgXcQ")

    private fun song(
        artists: List<String> = listOf("Shawn Mendes", "Camila Cabello"),
        album: String? = "Señorita",
        duration: Duration? = 191.seconds,
        isrc: String? = "USUM71911283",
    ) = Song(
        id = SongId("song-1"),
        title = "Señorita",
        artists = artists.map { ArtistCredit(it) },
        album = album?.let { AlbumCredit(it) },
        duration = duration,
        artwork = null,
        refs = setOf(ref),
        isrc = isrc,
    )

    @Test
    fun `a song's match metadata keeps every artist in order with album, duration and ISRC`() {
        assertEquals(
            MatchMetadata("Señorita", listOf("Shawn Mendes", "Camila Cabello"), "Señorita", 191.seconds, "USUM71911283"),
            song().matchMetadata(),
        )
    }

    @Test
    fun `missing optional fields stay missing`() {
        assertEquals(
            MatchMetadata("Señorita", listOf("Shawn Mendes", "Camila Cabello")),
            song(album = null, duration = null, isrc = null).matchMetadata(),
        )
    }

    @Test
    fun `blank names, blank albums and non-positive durations are left out`() {
        val metadata = song(artists = listOf(" ", "Camila Cabello"), album = " ", duration = Duration.ZERO, isrc = " ")
            .matchMetadata()
        assertEquals(MatchMetadata("Señorita", listOf("Camila Cabello")), metadata)
    }

    @Test
    fun `a song without any artist name has no match metadata`() {
        assertNull(song(artists = emptyList()).matchMetadata())
        assertNull(song(artists = listOf("", " ")).matchMetadata())
    }

    @Test
    fun `invalid metadata is refused`() {
        listOf(
            { MatchMetadata(" ", listOf("A")) },
            { MatchMetadata("T", emptyList()) },
            { MatchMetadata("T", listOf("A", " ")) },
            { MatchMetadata("T", listOf("A"), album = "") },
            { MatchMetadata("T", listOf("A"), duration = Duration.ZERO) },
            { MatchMetadata("T", listOf("A"), duration = (-1).seconds) },
            { MatchMetadata("T", listOf("A"), isrc = "") },
        ).forEachIndexed { index, build ->
            val failure = runCatching(build).exceptionOrNull()
            assertEquals("case $index", IllegalArgumentException::class, failure?.let { it::class })
        }
    }

    @Test
    fun `a catalogue song passes its ISRC to the song, and has none by default`() {
        val catalogSong = CatalogSong(ref, "Lemon", listOf(ArtistCredit("米津玄師")), null, 255.seconds, null)
        assertNull(catalogSong.toSong(SongId("s")).isrc)
        assertEquals("JPU901800082", catalogSong.copy(isrc = "JPU901800082").toSong(SongId("s")).isrc)
    }
}
