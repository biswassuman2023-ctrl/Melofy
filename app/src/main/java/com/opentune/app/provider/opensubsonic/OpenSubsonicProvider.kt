package com.opentune.app.provider.opensubsonic

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.map
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.OWN_SERVER
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.provider.api.AccountCapability
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.LibraryBrowseCapability
import com.opentune.app.provider.api.LosslessPlaybackCapability
import com.opentune.app.provider.api.OfflineCapability
import com.opentune.app.provider.api.OfflineSource
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.StreamInfo
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The user's own music server, spoken to in OpenSubsonic (Navidrome, Gonic, LMS and others). It is
 * optional: without a sign-in Melofy behaves as if it weren't there ([AccountCapability]). Its
 * files are the user's, so it may give them whole: lossless ones as they are, and any of them to
 * keep on the phone ([OfflineCapability]).
 */
@Singleton
internal class OpenSubsonicProvider @Inject constructor(
    private val accounts: ServerAccounts,
    private val client: SubsonicClient,
    library: SubsonicLibrary,
    private val flac: FlacDecoder,
) : CatalogProvider,
    PlaybackProvider,
    AccountCapability,
    LosslessPlaybackCapability,
    OfflineCapability,
    LibraryBrowseCapability by library {

    override val id = ID
    override val displayName = "My music server"
    override val connected: Flow<Boolean> = accounts.account.map { it != null }.distinctUntilChanged()

    override suspend fun checkHealth(): ProviderHealth {
        val account = accounts.current() ?: return ProviderHealth.Unknown
        return when (val answer = client.ask(account, "ping")) {
            is AppResult.Success -> ProviderHealth.Available
            is AppResult.Failure ->
                if (answer.error == AppError.Network) ProviderHealth.Unavailable("Can't be reached") else ProviderHealth.Degraded("Refused")
        }
    }

    override suspend fun search(query: String, types: Set<SearchType>, limit: Int): AppResult<CatalogSearchPage> {
        val account = accounts.current()
        if (account == null || query.isBlank() || SearchType.SONG !in types) return AppResult.Success(CatalogSearchPage())
        return client.ask(account, "search3", "query" to query, "songCount" to "$limit", "artistCount" to "0", "albumCount" to "0")
            .map { answer -> CatalogSearchPage(songs = answer.found?.song.orEmpty().mapNotNull { it.toCatalogSong(id, account) }) }
    }

    override fun canPlay(ref: ProviderRef): Boolean = ref.providerId == id && '/' in ref.externalId

    override suspend fun resolve(ref: ProviderRef, quality: AudioQuality): AppResult<StreamInfo> = open(ref) { account, song, songId ->
        val version = song.versionFor(quality, flac.isThere())
        StreamInfo(
            uri = client.address(account, "stream", "id" to songId, *version.asking),
            mimeType = version.mimeType,
            sourceFormat = song.sourceFormat(version),
        )
    }

    /** The file as it is, or, when Android can't play its format, the best copy the server can make. */
    override suspend fun offline(ref: ProviderRef): AppResult<OfflineSource> = open(ref) { account, song, songId ->
        val version = song.versionFor(AudioQuality.LOSSLESS, flac.isThere())
        OfflineSource(
            uri = client.address(account, "stream", "id" to songId, *version.asking),
            extension = version.extension,
            size = song.size?.takeIf { it > 0 && version.isOriginal },
            resumable = version.isOriginal,
        )
    }

    private suspend fun <T> open(ref: ProviderRef, make: (ServerAccount, SubsonicSong, String) -> T): AppResult<T> {
        val account = accounts.current()
        val songId = ref.externalId.substringAfter('/')
        // A song of another server, or of one that is no longer connected.
        if (account == null || !canPlay(ref) || ref.externalId.substringBefore('/') != account.key) return AppResult.Failure(AppError.NotFound)
        return when (val answer = client.ask(account, "getSong", "id" to songId)) {
            is AppResult.Failure -> answer
            is AppResult.Success -> answer.value.song?.let { AppResult.Success(make(account, it, songId)) } ?: AppResult.Failure(AppError.NotFound)
        }
    }

    companion object {
        val ID = OWN_SERVER
    }
}
