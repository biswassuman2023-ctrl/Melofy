package com.opentune.app.testing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.BrowseFeed
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionCard
import com.opentune.app.domain.model.CollectionKind
import com.opentune.app.domain.model.CollectionPage
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.model.MoodGroup
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.BrowseRepository
import com.opentune.app.domain.repository.Browsed
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Browsing in memory: what a test puts in [feedState] and [moodsState] is shown, mood pages and
 * collections answer from [moodPages] and [collections] (else NotFound). It starts with no source,
 * so a test that doesn't set it sees Home and Explore as with no catalogue. Asks nothing of anyone.
 */
class FakeBrowse : BrowseRepository {
    val feedState = MutableStateFlow<Browsed<BrowseFeed>>(Browsed.Missing(DiscoveryGap.NO_SOURCE))
    val moodsState = MutableStateFlow<Browsed<List<MoodCategory>>>(Browsed.Missing(DiscoveryGap.NO_SOURCE))
    val moodPages = mutableMapOf<CollectionRef, List<BrowseShelf>>()
    val collections = mutableMapOf<CollectionRef, CollectionPage>()
    val asked = mutableListOf<String>()
    var retries = 0
        private set

    override val feed = feedState
    override val moods = moodsState

    override fun retry() {
        retries++
    }

    override suspend fun mood(ref: CollectionRef): AppResult<List<BrowseShelf>> {
        asked += "mood ${ref.id}"
        return moodPages[ref]?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.NotFound)
    }

    override suspend fun collection(ref: CollectionRef): AppResult<CollectionPage> {
        asked += "collection ${ref.id}"
        return collections[ref]?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.NotFound)
    }

    /** Fills every section with made-up names (no real catalogue data). */
    fun showEverything() {
        moodsState.value = Browsed.Ready(BrowseFixtures.moods)
        feedState.value = Browsed.Ready(BrowseFixtures.feed)
        moodPages[BrowseFixtures.moods.first().ref] = listOf(BrowseShelf("Slow mornings", BrowseFixtures.mixes))
        collections[BrowseFixtures.album.ref] = BrowseFixtures.albumPage
    }
}

/** Made-up catalogue items for tests and pictures. */
object BrowseFixtures {
    private val SOURCE = ProviderId("test")
    private fun ref(id: String, params: String? = null) = CollectionRef(SOURCE, id, params)
    private fun song(id: String, title: String, artist: String) =
        Song(SongId("browse-$id"), title, listOf(ArtistCredit(artist)), null, null, null, setOf(ProviderRef(SOURCE, id)))

    val moods = listOf(
        MoodCategory(ref("mood", "chill"), "Chill", MoodGroup.MOOD, 0xFF6A8CFFL),
        MoodCategory(ref("mood", "focus"), "Focus", MoodGroup.MOOD, 0xFFFFB86AL),
        MoodCategory(ref("mood", "sleep"), "Sleep", MoodGroup.MOOD, 0xFF8E6AFFL),
        MoodCategory(ref("mood", "party"), "Party", MoodGroup.MOOD, null),
        MoodCategory(ref("genre", "jazz"), "Jazz", MoodGroup.GENRE, 0xFFE0C36AL),
        MoodCategory(ref("genre", "folk"), "Folk", MoodGroup.GENRE, 0xFF6AE08CL),
        MoodCategory(ref("genre", "soul"), "Soul", MoodGroup.GENRE, null),
    )
    val album = CollectionCard(ref("MPREb_tide"), CollectionKind.ALBUM, "Tide Tables", "Low Signal", Artwork("https://example.invalid/tide.jpg"))
    val single = CollectionCard(ref("MPREb_glass"), CollectionKind.SINGLE, "Glasshouse", "Idris", null)
    val mixes = listOf(
        CollectionCard(ref("VLquiet"), CollectionKind.PLAYLIST, "Quiet Hours", "Low Signal, Idris", null),
        CollectionCard(ref("VLroad"), CollectionKind.PLAYLIST, "Long Road", "Mara Vey", null),
    )
    val video = song("vid1", "Night Bus Home (Official Video)", "Low Signal")
    val feed = BrowseFeed(
        albums = listOf(album, single),
        videos = listOf(video),
        mixes = listOf(BrowseShelf("Evening mixes", mixes)),
    )
    val albumSongs = listOf(song("t1", "First Light", "Low Signal"), song("t2", "Undertow", "Low Signal"), song("t3", "Harbour", "Low Signal"))
    val albumPage = CollectionPage(album, albumSongs, "3 songs • 11 minutes")
}
