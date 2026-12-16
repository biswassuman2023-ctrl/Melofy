package com.opentune.app.ui.feature.library

import androidx.compose.runtime.Immutable
import com.opentune.app.core.common.result.AppResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** Something read from the library. */
@Immutable
sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>

    /** It couldn't be read; the screen offers Try again. */
    data object Failed : Loaded<Nothing>

    data class Ready<T>(val value: T) : Loaded<T>
}

internal fun <T> Flow<AppResult<T>>.asLoaded(): Flow<Loaded<T>> = map { result ->
    when (result) {
        is AppResult.Success -> Loaded.Ready(result.value)
        is AppResult.Failure -> Loaded.Failed
    }
}

/**
 * [read] as the screens show it: loading until the check for a restored library has ended
 * ([checked]; it may be about to fill the library), and read again whenever [attempt] changes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> loading(checked: Flow<Boolean>, attempt: Flow<Int>, read: () -> Flow<AppResult<T>>): Flow<Loaded<T>> =
    combine(checked, attempt, ::Pair).distinctUntilChanged().flatMapLatest { (ready, _) ->
        if (ready) read().asLoaded().onStart { emit(Loaded.Loading) } else flowOf(Loaded.Loading)
    }
