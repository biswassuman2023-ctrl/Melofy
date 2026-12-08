package com.opentune.app.provider.youtube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.models.YouTubeClient
import com.opentune.app.core.common.dispatcher.DefaultDispatcher
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.SearchType
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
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
) : CatalogProvider, SearchSuggestionsCapability {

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

    /** InnerTubeX normally throws for non-2xx itself; this keeps that true if it ever doesn't. */
    private suspend fun HttpResponse.successBody(operation: String): String {
        if (!status.isSuccess()) throw InnerTubeHttpException(operation, status)
        return bodyAsText()
    }

    internal companion object {
        /** YouTube Music's "Songs" search filter, as its web client sends it. */
        const val SONGS_FILTER = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
    }
}
