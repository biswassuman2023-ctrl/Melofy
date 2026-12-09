package com.opentune.app.provider.resolver.matching

import com.opentune.app.provider.resolver.matching.VersionMarker.ACOUSTIC
import com.opentune.app.provider.resolver.matching.VersionMarker.ALTERNATE
import com.opentune.app.provider.resolver.matching.VersionMarker.COVER
import com.opentune.app.provider.resolver.matching.VersionMarker.EDIT
import com.opentune.app.provider.resolver.matching.VersionMarker.EXTENDED
import com.opentune.app.provider.resolver.matching.VersionMarker.INSTRUMENTAL
import com.opentune.app.provider.resolver.matching.VersionMarker.KARAOKE
import com.opentune.app.provider.resolver.matching.VersionMarker.LIVE
import com.opentune.app.provider.resolver.matching.VersionMarker.NIGHTCORE
import com.opentune.app.provider.resolver.matching.VersionMarker.REMASTER
import com.opentune.app.provider.resolver.matching.VersionMarker.REMIX
import com.opentune.app.provider.resolver.matching.VersionMarker.RE_RECORDED
import com.opentune.app.provider.resolver.matching.VersionMarker.SLOWED
import com.opentune.app.provider.resolver.matching.VersionMarker.SPED_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleParserTest {

    private fun markers(title: String) = TitleParser.parse(title).markers

    private fun core(title: String) = TitleParser.parse(title).core

    @Test
    fun `plain titles have no markers`() {
        assertEquals(ParsedTitle("bohemian rhapsody", emptyList(), emptySet()), TitleParser.parse("Bohemian Rhapsody"))
    }

    @Test
    fun `neutral decorations are dropped from the core`() {
        listOf(
            "Blinding Lights (Official Video)",
            "Blinding Lights [Official Audio]",
            "Blinding Lights (Lyrics)",
            "Blinding Lights (Official Music Video)",
            "Blinding Lights (Visualizer)",
            "Blinding Lights - Official Lyric Video",
            "Blinding Lights (Explicit)",
            "Blinding Lights - Single",
        ).forEach { title ->
            assertEquals(title, "blinding lights", core(title))
            assertEquals(title, emptySet<VersionMarker>(), markers(title))
        }
    }

    @Test
    fun `featured artists are taken out of the title`() {
        val bracketed = TitleParser.parse("Despacito (feat. Justin Bieber)")
        assertEquals("despacito", bracketed.core)
        assertEquals(listOf("Justin Bieber"), bracketed.featuredArtists)
        val trailing = TitleParser.parse("Despacito ft. Daddy Yankee")
        assertEquals("despacito", trailing.core)
        assertEquals(listOf("Daddy Yankee"), trailing.featuredArtists)
        assertEquals(listOf("Ed Sheeran"), TitleParser.parse("River (with Ed Sheeran)").featuredArtists)
    }

    @Test
    fun `version markers are read from brackets and dash suffixes`() {
        assertEquals(setOf(LIVE), markers("Bohemian Rhapsody (Live Aid 1985)"))
        assertEquals(setOf(LIVE), markers("Bohemian Rhapsody - Live at Wembley '86"))
        assertEquals(setOf(REMIX), markers("Blinding Lights (Chromatics Remix)"))
        assertEquals(setOf(COVER, ACOUSTIC), markers("Shape of You (Acoustic Guitar Cover)"))
        assertEquals(setOf(INSTRUMENTAL), markers("Clocks [Instrumental]"))
        assertEquals(setOf(ACOUSTIC), markers("Wonderwall (Acoustic)"))
        assertEquals(setOf(EDIT), markers("Hey Ya! (Radio Edit)"))
        assertEquals(setOf(EXTENDED, REMIX), markers("Strobe (Extended Mix)"))
        assertEquals(setOf(RE_RECORDED), markers("Love Story (Taylor's Version)"))
    }

    @Test
    fun `strong markers are found outside brackets too`() {
        assertEquals(setOf(KARAOKE), markers("Bohemian Rhapsody Karaoke"))
        assertEquals(setOf(NIGHTCORE), markers("Nightcore Shape of You"))
        assertEquals(setOf(SPED_UP), markers("Blinding Lights sped up"))
        assertEquals(setOf(SLOWED), markers("Blinding Lights slowed + reverb"))
    }

    @Test
    fun `remasters are marked so the config can treat them as equivalent`() {
        assertEquals(setOf(REMASTER), markers("Bohemian Rhapsody - Remastered 2011"))
        assertEquals(setOf(REMASTER), markers("Hey Jude (2015 Remaster)"))
        assertEquals("bohemian rhapsody", core("Bohemian Rhapsody - Remastered 2011"))
    }

    @Test
    fun `original mix and album version are neutral`() {
        assertEquals(emptySet<VersionMarker>(), markers("Strobe (Original Mix)"))
        assertEquals(emptySet<VersionMarker>(), markers("Yellow - Album Version"))
    }

    @Test
    fun `a generic version is alternate only when nothing specific is named`() {
        assertEquals(setOf(ALTERNATE), markers("Yesterday (Take 2)"))
        assertEquals(setOf(ALTERNATE), markers("Creep (Piano Version)"))
        assertEquals(setOf(ACOUSTIC), markers("Creep (Acoustic Version)"))
    }

    @Test
    fun `unknown brackets stay part of the song's name`() {
        assertEquals("satisfaction i cant get no", core("(I Can't Get No) Satisfaction"))
        assertEquals(emptySet<VersionMarker>(), markers("(I Can't Get No) Satisfaction"))
    }

    @Test
    fun `real words that contain marker words are not markers`() {
        assertEquals(emptySet<VersionMarker>(), markers("Live Forever"))
        assertEquals(emptySet<VersionMarker>(), markers("Alive"))
        assertEquals(emptySet<VersionMarker>(), markers("Remember the Name"))
    }

    @Test
    fun `album names mark live, unplugged, karaoke and remix albums`() {
        assertEquals(setOf(LIVE), TitleParser.albumMarkers("Live at Wembley '86"))
        assertEquals(setOf(LIVE), TitleParser.albumMarkers("Greatest Hits Live"))
        assertEquals(setOf(ACOUSTIC), TitleParser.albumMarkers("MTV Unplugged in New York"))
        assertEquals(setOf(KARAOKE), TitleParser.albumMarkers("Karaoke Hits Vol. 3"))
        assertEquals(setOf(REMIX), TitleParser.albumMarkers("The Remixes"))
        assertEquals(setOf(LIVE), TitleParser.albumMarkers("Live 2003"))
        assertEquals(setOf(LIVE), TitleParser.albumMarkers("Greatest Hits (Live)"))
        assertEquals(setOf(LIVE), TitleParser.albumMarkers("Wembley 1986 - Live"))
        assertEquals(setOf(LIVE), TitleParser.albumMarkers("Live in Concert"))
        // A bare "live" is not an explicit live phrase.
        assertEquals(emptySet<VersionMarker>(), TitleParser.albumMarkers("Live Through This"))
        assertEquals(emptySet<VersionMarker>(), TitleParser.albumMarkers("Live Killers"))
        assertEquals(emptySet<VersionMarker>(), TitleParser.albumMarkers("Alive"))
        assertEquals(emptySet<VersionMarker>(), TitleParser.albumMarkers("A Night at the Opera"))
        assertEquals(emptySet<VersionMarker>(), TitleParser.albumMarkers(null))
    }

    @Test
    fun `an album mentioning live without an explicit phrase is only flagged`() {
        assertTrue(TitleParser.albumMentionsLive("Live Through This"))
        assertTrue(TitleParser.albumMentionsLive("Live Killers"))
        assertFalse(TitleParser.albumMentionsLive("Live at Wembley '86"))
        assertFalse(TitleParser.albumMentionsLive("Alive"))
        assertFalse(TitleParser.albumMentionsLive(null))
    }
}
