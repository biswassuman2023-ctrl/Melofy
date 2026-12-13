package com.opentune.app.ui.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import com.opentune.app.core.common.dispatcher.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** The typeface's licence, read from the copy that ships inside Melofy (`assets/licences`). */
@HiltViewModel
class LicenceViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    /** The licence's text; null when it can't be read. */
    val text: Flow<String?> = flow {
        emit(
            try {
                context.assets.open(MONA_SANS_LICENCE).bufferedReader().use { it.readText() }
            } catch (_: IOException) {
                null
            },
        )
    }.flowOn(io)

    private companion object {
        const val MONA_SANS_LICENCE = "licences/mona_sans_ofl.txt"
    }
}
