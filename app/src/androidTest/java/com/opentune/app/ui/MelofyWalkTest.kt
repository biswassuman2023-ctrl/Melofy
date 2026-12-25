package com.opentune.app.ui

import android.content.pm.ActivityInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.BrowseFeed
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionCard
import com.opentune.app.domain.model.CollectionKind
import com.opentune.app.domain.model.CollectionPage
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.model.MoodGroup
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.Browsed
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.SearchHistoryRepository
import com.opentune.app.domain.repository.SearchedSongsRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.testing.FakeAccounts
import com.opentune.app.testing.FakeBrowse
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.glass.SpecimenCovers
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Holds the real app open on made-up songs and a made-up catalogue, so that its movements can be
 * driven and recorded from outside (`adb shell input`, `screenrecord`). It asserts nothing and asks
 * nothing of anyone. Skipped unless run by hand with `-e melofyWalk <seconds>` and, optionally,
 * `-e melofyTheme LIGHT`. There is no Compose test rule: under one, movements run on the test's clock.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MelofyWalkTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository
    @Inject lateinit var history: PlayHistoryRepository
    @Inject lateinit var favourites: FavouritesRepository
    @Inject lateinit var playlists: UserPlaylistRepository
    @Inject lateinit var database: OpenTuneDatabase
    @Inject lateinit var browse: FakeBrowse
    @Inject lateinit var accounts: FakeAccounts
    @Inject lateinit var searched: SearchedSongsRepository
    @Inject lateinit var words: SearchHistoryRepository

    @Test
    fun holdTheAppOpen() {
        val arguments = InstrumentationRegistry.getArguments()
        val seconds = arguments.getString("melofyWalk")?.toLongOrNull()
        assumeTrue(seconds != null)
        hilt.inject()
        val theme = arguments.getString("melofyTheme")?.let(ThemeChoice::valueOf) ?: ThemeChoice.DARK
        val covers = SpecimenCovers(InstrumentationRegistry.getInstrumentation().targetContext).songs
        runBlocking {
            appearance.update { it.copy(theme = theme) }
            covers.forEachIndexed { index, song ->
                val id = "s$index"
                database.songIdentityDao().insert(SongIdentityEntity(id, "test", "ref-$id"))
                val details = SongDetails(SongId(id), song.title, song.artist, artworkUrl = song.cover)
                repeat(if (index < 4) 6 - index else 1) { history.record(details) }
                if (index < 4) favourites.add(details)
            }
            covers.forEachIndexed { index, song ->
                searched.record(Song(SongId("s$index"), song.title, listOf(ArtistCredit(song.artist)), null, null, song.cover?.let(::Artwork), setOf(ProviderRef(ProviderId("test"), "ref-s$index"))))
            }
            listOf("low signal", "slow desert idris", "rain", "night bus home").forEach { words.record(it) }
            playlists.create("Walks", null)
            playlists.create("Rainy Sunday", null)
        }
        fillCatalogue(covers.mapNotNull { it.cover })
        accounts.state.value = AccountState.SignedIn(FakeAccounts.SAM, true)
        val songs = covers.mapIndexed { index, song -> UiFixtures.entry("s$index", song.title, song.artist, song.cover) }
        player.state.value = UiFixtures.playing(*songs.toTypedArray(), index = 1)
        val activity = ActivityScenario.launch(MainActivity::class.java)
        if (arguments.getString("melofyTurned") == "true") activity.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        Thread.sleep(checkNotNull(seconds) * 1_000)
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
        activity.close()
    }

    private fun fillCatalogue(covers: List<String>) {
        fun cover(index: Int) = Artwork(covers[index % covers.size])
        fun card(id: String, kind: CollectionKind, title: String, by: String, index: Int) =
            CollectionCard(CollectionRef(SOURCE, id), kind, title, by, cover(index))
        fun song(id: String, title: String, artist: String, index: Int) =
            Song(SongId("walk-$id"), title, listOf(ArtistCredit(artist)), null, null, cover(index), setOf(ProviderRef(SOURCE, id)))
        fun shelf(title: String, from: Int) = BrowseShelf(
            title,
            listOf("Quiet Hours", "Long Road", "First Coffee", "Window Seat", "Low Tide").mapIndexed { index, name ->
                card("VL$title$index", CollectionKind.PLAYLIST, name, "Low Signal, Idris, Anna Wren", from + index)
            },
        )
        val albums = listOf("Tide Tables" to "Low Signal", "Glasshouse" to "Idris", "Harbour Lights" to "Mara Vey", "North Window" to "Anna Wren", "Salt" to "Maren Vale")
            .mapIndexed { index, (title, by) -> card("MPREb_$index", if (index % 2 == 0) CollectionKind.ALBUM else CollectionKind.SINGLE, title, by, index) }
        browse.moodsState.value = Browsed.Ready(
            MOODS.map { (name, colour) -> MoodCategory(CollectionRef(SOURCE, "mood", name), name, MoodGroup.MOOD, colour) } +
                GENRES.map { (name, colour) -> MoodCategory(CollectionRef(SOURCE, "genre", name), name, MoodGroup.GENRE, colour) },
        )
        browse.feedState.value = Browsed.Ready(
            BrowseFeed(
                albums = albums,
                videos = listOf("Night Bus Home" to "Low Signal", "Hollow" to "Idris", "Rosewater" to "Mara Vey")
                    .mapIndexed { index, (title, by) -> song("v$index", title, by, index + 1) },
                mixes = listOf(shelf("Evening mixes", 0), shelf("For the road", 2)),
            ),
        )
        MOODS.forEach { (name, _) -> browse.moodPages[CollectionRef(SOURCE, "mood", name)] = listOf(shelf("Slow mornings", 1), shelf("After dark", 3)) }
        albums.forEachIndexed { index, album ->
            browse.collections[album.ref] = CollectionPage(
                album,
                listOf("First Light", "Undertow", "Harbour", "Paper Moons", "Low Water").mapIndexed { track, title -> song("a$index-$track", title, album.subtitle.orEmpty(), index) },
                "5 songs • 19 minutes",
            )
        }
    }

    private companion object {
        val SOURCE = ProviderId("test")
        val MOODS = listOf(
            "Chill" to 0xFF6A8CFFL, "Commute" to 0xFFFFB86AL, "Energise" to 0xFFFF6A5AL, "Feel good" to 0xFFFFD34DL,
            "Focus" to 0xFF5AD1C0L, "Gaming" to 0xFFB06AFFL, "Party" to 0xFFFF5AA8L, "Romance" to 0xFFE0506AL,
            "Sad" to 0xFF5A86B8L, "Sleep" to 0xFF7A6AFFL, "Workout" to 0xFF7BD85AL,
        )
        val GENRES = listOf(
            "Blues" to 0xFF4C7DFFL, "Classical" to 0xFFD8B26AL, "Folk" to 0xFF6AE08CL, "Hip-hop" to 0xFFFF8A4CL, "Indie" to 0xFFE06AC8L,
            "Jazz" to 0xFFE0C36AL, "Metal" to 0xFF9AA3B2L, "Pop" to 0xFFFF6AA0L, "Reggae" to 0xFF8CD84CL, "Soul" to 0xFFC86AFFL,
        )
    }
}
