package com.opentune.app.provider.resolver.matching

/** A sign that a track is a particular version of a song, not (necessarily) the original recording. */
enum class VersionMarker {
    LIVE, REMIX, COVER, INSTRUMENTAL, KARAOKE, ACOUSTIC, SPED_UP, SLOWED, NIGHTCORE, EIGHT_D,
    EDIT, EXTENDED, DEMO, ACAPELLA, ORCHESTRAL, RE_RECORDED, ALTERNATE, MONO, CENSORED,

    /** Usually the same recording, newly mastered. Equivalent by default ([MatchConfig.equivalentMarkers]). */
    REMASTER,
}

/** A title split into the song's own name, artists credited in it, and its version markers. */
data class ParsedTitle(
    val core: String,
    val featuredArtists: List<String>,
    val markers: Set<VersionMarker>,
)

/**
 * Reads version information out of titles and album names.
 *
 * Bracketed parts — `(…)`, `[…]`, `{…}` — and parts after a spaced dash (`Song - Live`) are each
 * classified: a featured-artist credit (`feat. X`, `ft. X`, `featuring X`, `with X`), one or more
 * version markers, a neutral decoration (`Official Video`, `Lyrics`, `Original Mix`, `From "Film"`)
 * or unknown. Unknown parts stay in the core title, so `(I Can't Get No) Satisfaction` keeps its
 * words. Markers that are almost never part of a real song name (karaoke, nightcore, sped up,
 * slowed, 8D) are also found outside brackets.
 */
object TitleParser {

    private val BRACKETED = Regex("[(\\[{]([^()\\[\\]{}]*)[)\\]}]")
    private val DASH = Regex("\\s+[-–—]\\s+")
    private val FEATURE = Regex("^(?:feat|ft|featuring)\\b\\.?\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val WITH = Regex("^with\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val TRAILING_FEATURE = Regex("^(.+?)\\s+(?:feat\\.?|ft\\.?|featuring)\\s+(.+)$", RegexOption.IGNORE_CASE)

    private val NEUTRAL = listOf(
        Regex("^(?:official )?(?:music |lyric |lyrics |audio |hd |4k )?(?:video|audio|visualizer|visualiser)(?: clip)?(?: hd| 4k)?$"),
        Regex("^(?:official|lyrics?|hd|hq|4k|mv|explicit|explicit version|bonus track)$"),
        Regex("^original(?: mix| version)?$"),
        Regex("^album version$"),
        Regex("^(?:single|ep)$"),
        Regex("^from\\b.*"),
        Regex("^prod(?:uced)?(?: by)?\\b.*"),
    )

    private val MARKERS: List<Pair<Regex, VersionMarker>> = listOf(
        Regex("\\blive\\b|\\ben vivo\\b|\\bao vivo\\b|\\ben directo\\b") to VersionMarker.LIVE,
        Regex("\\bremix(?:ed|es)?\\b|\\brmx\\b|\\bmix\\b|\\bbootleg\\b|\\bflip\\b|\\bvip\\b") to VersionMarker.REMIX,
        Regex("\\bcover\\b|\\btribute\\b") to VersionMarker.COVER,
        Regex("\\binstrumental\\b|\\bbacking track\\b|\\bminus one\\b") to VersionMarker.INSTRUMENTAL,
        Regex("\\bkaraoke\\b|\\bin the style of\\b|\\bsing ?along\\b") to VersionMarker.KARAOKE,
        Regex("\\bacoustic\\b|\\bunplugged\\b|\\bstripped\\b") to VersionMarker.ACOUSTIC,
        Regex("\\bsped up\\b|\\bspeed up\\b|\\bspeedup\\b") to VersionMarker.SPED_UP,
        Regex("\\bslowed\\b|\\breverb\\b") to VersionMarker.SLOWED,
        Regex("\\bnightcore\\b") to VersionMarker.NIGHTCORE,
        Regex("\\b8d\\b") to VersionMarker.EIGHT_D,
        Regex("\\bedit\\b|\\bsingle version\\b|\\bradio version\\b|\\bshort version\\b") to VersionMarker.EDIT,
        Regex("\\bextended\\b") to VersionMarker.EXTENDED,
        Regex("\\bdemo\\b") to VersionMarker.DEMO,
        Regex("\\ba ?cappella\\b|\\bacapella\\b|\\bvocals? only\\b") to VersionMarker.ACAPELLA,
        Regex("\\borchestral\\b|\\bsymphonic\\b") to VersionMarker.ORCHESTRAL,
        Regex("\\bre ?record(?:ed|ing)?\\b|\\btaylors version\\b") to VersionMarker.RE_RECORDED,
        Regex("\\bmono\\b") to VersionMarker.MONO,
        Regex("\\bclean\\b|\\bcensored\\b") to VersionMarker.CENSORED,
        Regex("\\bremaster(?:ed)?\\b|\\bremastering\\b") to VersionMarker.REMASTER,
    )

    private val LIVE_WORD = Regex("\\blive\\b")

    /** A generic "version" or "take" counts only when nothing more specific was found. */
    private val ALTERNATE = Regex("\\balternate\\b|\\balternative\\b|\\balt\\b|\\btake \\d+\\b|\\bversion\\b")

    /** Markers found anywhere in a title, brackets or not. */
    private val ANYWHERE = setOf(
        VersionMarker.KARAOKE, VersionMarker.NIGHTCORE, VersionMarker.SPED_UP,
        VersionMarker.SLOWED, VersionMarker.EIGHT_D,
    )

    /** Album phrases that mark every track on the album (a live album, a karaoke album, …). */
    private val ALBUM_MARKERS: List<Pair<Regex, VersionMarker>> = listOf(
        // Only explicit live phrases. A bare "live" ("Live Killers", "Live Through This") is not
        // enough: see [albumMentionsLive].
        Regex(
            "\\blive (?:at|in|from|on)\\b|\\blive$|\\blive (?:19|20)\\d\\d\\b|\\b(?:19|20)\\d\\d live\\b" +
                "|\\bin concert\\b|\\ben vivo\\b|\\bao vivo\\b|\\ben directo\\b",
        ) to VersionMarker.LIVE,
        Regex("\\bunplugged\\b") to VersionMarker.ACOUSTIC,
        Regex("\\bkaraoke\\b") to VersionMarker.KARAOKE,
        Regex("\\binstrumentals?\\b") to VersionMarker.INSTRUMENTAL,
        Regex("\\bremix(?:es)?\\b") to VersionMarker.REMIX,
        Regex("\\bcovers\\b|\\btribute to\\b") to VersionMarker.COVER,
    )

    fun parse(title: String): ParsedTitle {
        val featured = mutableListOf<String>()
        val markers = mutableSetOf<VersionMarker>()
        val kept = StringBuilder()

        val withoutBrackets = BRACKETED.replace(title) { match ->
            if (!classify(match.groupValues[1], featured, markers)) kept.append(' ').append(match.groupValues[1])
            " "
        }
        val parts = withoutBrackets.split(DASH)
        val base = StringBuilder(parts.first())
        parts.drop(1).forEach { part -> if (!classify(part, featured, markers)) base.append(' ').append(part) }
        base.append(kept)

        var core = base.toString().trim()
        TRAILING_FEATURE.find(core)?.let { match ->
            core = match.groupValues[1]
            featured += match.groupValues[2]
        }
        val normalizedCore = TextNormalizer.text(core)
        MARKERS.filter { (regex, marker) -> marker in ANYWHERE && regex.containsMatchIn(normalizedCore) }
            .forEach { (_, marker) -> markers += marker }
        return ParsedTitle(normalizedCore, featured, markers)
    }

    /**
     * Markers implied by an album name: explicit phrases only, e.g. LIVE for "Live at Wembley '86",
     * "Greatest Hits Live", "Live 2003" or "Hits (Live)", never for "Live Through This".
     */
    fun albumMarkers(album: String?): Set<VersionMarker> {
        val text = album?.let(TextNormalizer::text).orEmpty()
        if (text.isEmpty()) return emptySet()
        val phrases = ALBUM_MARKERS.filter { (regex, _) -> regex.containsMatchIn(text) }.map { it.second }
        // A bracketed or dashed "(Live)" segment is as explicit as a title's.
        val segments = album?.let { parse(it).markers }.orEmpty() intersect setOf(VersionMarker.LIVE)
        return (phrases + segments).toSet()
    }

    /**
     * True when the album name contains the word "live" without an explicit live phrase
     * ("Live Killers", "Live Through This"). It may or may not be a live album, so the matcher
     * accepts such a track only when the other side confirms the album.
     */
    fun albumMentionsLive(album: String?): Boolean {
        val text = album?.let(TextNormalizer::text).orEmpty()
        return LIVE_WORD.containsMatchIn(text) && VersionMarker.LIVE !in albumMarkers(album)
    }

    /** The album name without version decorations, for the album bonus. */
    fun albumCore(album: String?): String? = album?.let { parse(it).core }?.takeIf { it.isNotEmpty() }

    /** True when [segment] was understood (credit, markers or decoration) and must leave the core. */
    private fun classify(segment: String, featured: MutableList<String>, markers: MutableSet<VersionMarker>): Boolean {
        val trimmed = segment.trim()
        FEATURE.find(trimmed)?.let { featured += it.groupValues[1]; return true }
        val text = TextNormalizer.text(trimmed)
        if (text.isEmpty()) return true
        if (NEUTRAL.any { it.matches(text) }) return true
        val found = MARKERS.filter { (regex, _) -> regex.containsMatchIn(text) }.map { it.second }
        if (found.isNotEmpty()) {
            markers += found
            return true
        }
        if (ALTERNATE.containsMatchIn(text)) {
            markers += VersionMarker.ALTERNATE
            return true
        }
        WITH.find(trimmed)?.let { featured += it.groupValues[1]; return true }
        return false
    }
}
