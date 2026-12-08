package com.opentune.app.testing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.Artist
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.CatalogSong

fun catalogSong(provider: String, externalId: String, title: String = "Song $externalId") = CatalogSong(
    ref = ProviderRef(ProviderId(provider), externalId),
    title = title,
    artists = listOf(ArtistCredit("Artist")),
    album = null,
    duration = null,
    artwork = null,
)

fun artist(provider: String, externalId: String) = Artist(
    name = "Artist $externalId",
    artwork = null,
    refs = setOf(ProviderRef(ProviderId(provider), externalId)),
)

fun pageOf(vararg songs: CatalogSong, artists: List<Artist> = emptyList()) =
    AppResult.Success(CatalogSearchPage(songs = songs.toList(), artists = artists))

fun failure(error: AppError = AppError.Network): AppResult<CatalogSearchPage> = AppResult.Failure(error)
