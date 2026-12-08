package com.opentune.app.provider.youtube

/**
 * Real YouTube Music responses captured by the Phase 3D.2 live probe and scrubbed (session
 * block removed, tracking tokens redacted). See CLAUDE.md §11.
 */
internal object YouTubeFixtures {
    const val SONGS_BOHEMIAN_RHAPSODY = "search_songs_bohemian_rhapsody.json"
    const val SONGS_CLAIR_DE_LUNE = "search_songs_clair_de_lune.json"
    const val SUGGESTIONS_BOHEM = "search_suggestions_bohem.json"

    fun read(name: String): String =
        requireNotNull(YouTubeFixtures::class.java.getResource("/youtube/$name")) { "Missing fixture $name" }
            .readText()
}
