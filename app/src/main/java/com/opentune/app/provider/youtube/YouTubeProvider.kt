package com.opentune.app.provider.youtube

import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef

/** Identity shared by YouTube's catalogue and playback providers. */
internal object YouTubeProvider {
    /** Persistence key: never change it. */
    val ID = ProviderId("youtube")
    const val DISPLAY_NAME = "YouTube Music"

    /** A song (video id) or another YouTube item (channel id, album browse id). */
    fun ref(externalId: String): ProviderRef = ProviderRef(ID, externalId)
}
