package com.opentune.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.repository.AppearanceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** What the whole app needs before its first screen. */
@HiltViewModel
class AppViewModel @Inject constructor(appearanceRepository: AppearanceRepository) : ViewModel() {

    /** How the app looks; null until the saved choice has been read. */
    val appearance: StateFlow<Appearance?> =
        appearanceRepository.appearance.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
