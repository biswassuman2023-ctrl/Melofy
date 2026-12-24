package com.opentune.app.provider.youtube

import com.opentune.app.domain.model.LinkProblem
import com.opentune.app.provider.api.LinkReading
import java.net.URI
import java.net.URISyntaxException

/**
 * Finds the playlist id in a YouTube or YouTube Music link. Only the id is taken from a link: the
 * address itself is never opened, so nothing in it can send Melofy anywhere else.
 */
internal object YouTubePlaylistLinks {

    fun read(text: String): LinkReading {
        val words = text.trim().take(LONGEST)
        val address = ADDRESS.find(words)?.value ?: words.takeIf { BARE.containsMatchIn(it) }?.let { "https://$it" }
            ?: return refused(LinkProblem.NOT_A_LINK)
        val uri = try {
            URI(address.trimEnd('.', ',', ')', '"', '\''))
        } catch (_: URISyntaxException) {
            return refused(LinkProblem.NOT_A_LINK)
        }
        // "https://music.youtube.com@elsewhere.example" has another host, and userInfo gives it away.
        if (uri.userInfo != null || uri.host?.lowercase() !in HOSTS) return refused(LinkProblem.OTHER_SITE)
        val path = uri.path.orEmpty().trimEnd('/')
        val id = when {
            path.startsWith("/browse/") -> path.removePrefix("/browse/").removePrefix("VL")
            path == "/playlist" || path == "/watch" || uri.host.equals(SHORT_HOST, ignoreCase = true) -> uri.listId()
            else -> null
        }
        return when {
            id == null -> refused(LinkProblem.NOT_A_PLAYLIST)
            PLAYLIST.matches(id) -> LinkReading.Playlist(id)
            id in PERSONAL -> refused(LinkProblem.PERSONAL)
            id.startsWith("RD") -> refused(LinkProblem.MIX)
            else -> refused(LinkProblem.NOT_A_PLAYLIST)
        }
    }

    private fun URI.listId(): String? =
        rawQuery?.split('&')?.firstOrNull { it.startsWith("list=") }?.removePrefix("list=")?.takeIf(String::isNotEmpty)

    private fun refused(problem: LinkProblem) = LinkReading.Refused(problem)

    private const val LONGEST = 4_000
    private const val SHORT_HOST = "youtu.be"
    private val HOSTS = setOf("music.youtube.com", "www.youtube.com", "m.youtube.com", "youtube.com", SHORT_HOST)
    private val ADDRESS = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    /** An address typed without its "https://". */
    private val BARE = Regex("""^[\w.-]+\.[a-z]{2,}/\S*$""", RegexOption.IGNORE_CASE)

    /** A listener's playlist, an album as a playlist, or one of YouTube Music's own. */
    val PLAYLIST = Regex("""(PL|OLAK5uy_|RDCLAK5uy_)[A-Za-z0-9_-]{10,64}""")

    /** Liked music, liked videos, Watch later. */
    private val PERSONAL = setOf("LM", "LL", "WL")
}
