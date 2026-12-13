package com.opentune.app.ui.light

import com.opentune.app.ui.theme.Motion
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformLatest

/**
 * The light of whichever cover is current, following this flow of cover addresses. The first cover
 * is loaded at once; later ones wait a moment, so skipping quickly doesn't flash colours.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<String?>.coverLights(source: CoverLightSource): Flow<CoverLight?> = flow {
    var first = true
    emitAll(
        distinctUntilChanged().transformLatest { url ->
            if (!first) delay(Motion.SONG_CHANGE_WAIT.milliseconds)
            first = false
            emit(url?.let { source.load(it) })
        },
    )
}
