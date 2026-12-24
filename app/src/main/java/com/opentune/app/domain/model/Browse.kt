package com.opentune.app.domain.model

/**
 * A page of a provider's catalogue that can be opened: an album or single, a playlist or mix, or a
 * mood or genre. [id] and [params] are the provider's own, passed back to it unchanged.
 */
data class CollectionRef(
    val providerId: ProviderId,
    val id: String,
    val params: String? = null,
) {
    init {
        require(id.isNotBlank()) { "Collection id must not be blank" }
    }
}

/** What a collection is, as its source labels it. */
enum class CollectionKind { ALBUM, SINGLE, EP, PLAYLIST }

/** An album, single or playlist as a card shows it: its name, who made it, and its cover. */
data class CollectionCard(
    val ref: CollectionRef,
    val kind: CollectionKind,
    val title: String,
    /** The artist of an album, or the names a playlist lists; null when the source gives none. */
    val subtitle: String?,
    val artwork: Artwork?,
) {
    init {
        require(title.isNotBlank()) { "Collection title must not be blank" }
    }
}

/** A mood ("Chill") or a genre ("Jazz") offered by the source, with the colour it gives it. */
data class MoodCategory(
    val ref: CollectionRef,
    val title: String,
    val group: MoodGroup,
    /** The source's own colour for it, as ARGB; null when it gives none. */
    val colour: Long?,
)

enum class MoodGroup { MOOD, GENRE }

/** A row of a source's page: its collections (playlists, albums) under one heading. */
data class BrowseShelf(
    val title: String,
    val collections: List<CollectionCard>,
)

/** What the source offers to browse: new albums and singles, new music videos, and its featured mixes. */
data class BrowseFeed(
    val albums: List<CollectionCard> = emptyList(),
    /** Music videos, as songs: Melofy plays their sound only. */
    val videos: List<Song> = emptyList(),
    val mixes: List<BrowseShelf> = emptyList(),
)

/** An opened collection: its card, its songs in order, and a line such as "12 songs • 41 minutes". */
data class CollectionPage(
    val card: CollectionCard,
    val songs: List<Song>,
    val detail: String?,
)
