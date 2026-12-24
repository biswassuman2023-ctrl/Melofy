package com.opentune.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.LibrarySync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** What the whole app needs before its first screen. */
@HiltViewModel
class AppViewModel @Inject constructor(appearanceRepository: AppearanceRepository, private val sync: LibrarySync) : ViewModel() {

    /** How the app looks; null until the saved choice has been read. */
    val appearance: StateFlow<Appearance?> =
        appearanceRepository.appearance.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** While Melofy is on screen: news from the user's other phones, now and every two minutes. */
    suspend fun keepLibraryFresh() {
        while (true) {
            sync.syncNow()
            delay(REFRESH_EVERY)
        }
    }

    private companion object {
        val REFRESH_EVERY = 2.minutes
    }
}
