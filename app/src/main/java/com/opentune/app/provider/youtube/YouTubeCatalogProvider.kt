package com.opentune.app.provider.youtube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.models.YouTubeClient
import com.opentune.app.core.common.dispatcher.DefaultDispatcher
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.SearchType
import com.opentune.app.core.common.result.AppError
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.provider.api.BrowseCapability
import com.opentune.app.provider.api.CatalogCollection
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogReleases
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.LinkReading
import com.opentune.app.provider.api.LinkedPage
import com.opentune.app.provider.api.PlaylistLinkCapability
import com.opentune.app.provider.api.SearchSuggestionsCapability
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * YouTube Music catalogue through InnerTubeX's public `InnerTube` API (signed out, no PO token;
 * see CLAUDE.md principle 1). Phase 3D.3 supports songs and search suggestions; artist, album and
 * playlist results stay empty until they are added. Registration happens in Phase 3D.6.
 */
class YouTubeCatalogProvider @Inject constructor(
    private val innerTube: InnerTube,
    @param:DefaultDispatcher private val parseDispatcher: CoroutineDispatcher,
) : CatalogProvider, SearchSuggestionsCapability, BrowseCapability, PlaylistLinkCapability {

    override val id = YouTubeProvider.ID
    override val displayName = YouTubeProvider.DISPLAY_NAME

    private val json = youTubeJson()

    override suspend fun checkHealth(): ProviderHealth = innerTube.checkYouTubeHealth()

    override suspend fun search(
        query: String,
        types: Set<SearchType>,
        limit: Int,
    ): AppResult<CatalogSearchPage> {
        val trimmed = query.trim()
        if (SearchType.SONG !in types || trimmed.isEmpty() || limit <= 0) {
            return AppResult.Success(CatalogSearchPage())
        }
        return youTubeApiCall {
            val body = innerTube.search(YouTubeClient.WEB_REMIX, query = trimmed, params = SONGS_FILTER)
                .successBody(operation = "search")
            withContext(parseDispatcher) {
                CatalogSearchPage(songs = YouTubeSearchMapper.songs(json.parseToJsonElement(body), limit))
            }
        }
    }

    override suspend fun searchSuggestions(query: String): AppResult<List<String>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return AppResult.Success(emptyList())
        return youTubeApiCall {
            val body = innerTube.getSearchSuggestions(YouTubeClient.WEB_REMIX, trimmed)
                .successBody(operation = "search suggestions")
            withContext(parseDispatcher) { YouTubeSearchMapper.suggestions(json.parseToJsonElement(body)) }
        }
    }

    override suspend fun releases(): AppResult<CatalogReleases> =
        browsed(NEW_RELEASES, null, "new releases") { YouTubeBrowseMapper.releases(it) }

    override suspend fun featured(): AppResult<List<BrowseShelf>> =
        browsed(HOME, null, "home") { YouTubeBrowseMapper.shelves(it) }

    override suspend fun moods(): AppResult<List<MoodCategory>> =
        browsed(MOODS, null, "moods") { YouTubeBrowseMapper.moods(it) }

    override suspend fun mood(ref: CollectionRef): AppResult<List<BrowseShelf>> {
        if (ref.providerId != id) return AppResult.Failure(AppError.NotFound)
        return browsed(ref.id, ref.params, "mood") { YouTubeBrowseMapper.shelves(it) }
    }

    override suspend fun collection(ref: CollectionRef): AppResult<CatalogCollection> {
        if (ref.providerId != id || !COLLECTION_ID.matches(ref.id)) return AppResult.Failure(AppError.NotFound)
        return when (val page = browsed(ref.id, ref.params, "collection") { YouTubeBrowseMapper.collection(it, ref) }) {
            is AppResult.Failure -> page
            is AppResult.Success -> page.value?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.NotFound)
        }
    }

    override fun readLink(text: String): LinkReading = YouTubePlaylistLinks.read(text)

    override suspend fun playlistPage(playlistId: String, next: String?): AppResult<LinkedPage> {
        if (!YouTubePlaylistLinks.PLAYLIST.matches(playlistId)) return AppResult.Failure(AppError.NotFound)
        val page = if (next == null) {
            browsed("VL$playlistId", null, "playlist") { YouTubePlaylistMapper.firstPage(it) }
        } else {
            browsed(null, null, "playlist page", next) { YouTubePlaylistMapper.nextPage(it) }
        }
        return when (page) {
            is AppResult.Failure -> page
            is AppResult.Success -> page.value?.let { AppResult.Success(it) }
                ?: AppResult.Failure(if (next == null) AppError.NotFound else AppError.Unexpected("Not a page of a playlist"))
        }
    }

    /** One signed-out browse request (CLAUDE.md principle 1), read off the main thread. */
    private suspend fun <T> browsed(browseId: String?, params: String?, operation: String, next: String? = null, read: (kotlinx.serialization.json.JsonElement) -> T): AppResult<T> =
        youTubeApiCall {
            val body = innerTube.browse(YouTubeClient.WEB_REMIX, browseId = browseId, params = params, continuation = next, setLogin = false)
                .successBody(operation = operation)
            withContext(parseDispatcher) { read(json.parseToJsonElement(body)) }
        }

    /** InnerTubeX normally throws for non-2xx itself; this keeps that true if it ever doesn't. */
    private suspend fun HttpResponse.successBody(operation: String): String {
        if (!status.isSuccess()) throw InnerTubeHttpException(operation, status)
        return bodyAsText()
    }

    internal companion object {
        /** YouTube Music's "Songs" search filter, as its web client sends it. */
        const val SONGS_FILTER = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="

        const val HOME = "FEmusic_home"
        const val NEW_RELEASES = "FEmusic_new_releases"
        const val MOODS = "FEmusic_moods_and_genres"

        /** An album (`MPREb_…`) or a playlist (`VL…`): nothing else is opened as a collection. */
        val COLLECTION_ID = Regex("""(MPREb_|VL)[A-Za-z0-9_-]+""")
    }
}
