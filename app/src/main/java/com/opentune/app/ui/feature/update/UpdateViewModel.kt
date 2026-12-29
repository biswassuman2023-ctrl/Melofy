package com.opentune.app.ui.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.domain.model.UpdateStage
import com.opentune.app.domain.model.UpdateState
import com.opentune.app.domain.repository.AppUpdateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Belongs to the activity: the card about a newer Melofy can come up over any screen. */
@HiltViewModel
class UpdateViewModel @Inject constructor(private val updates: AppUpdateRepository) : ViewModel() {

    val state: StateFlow<UpdateState> = updates.state

    /** Null until it has been read. */
    val looksByItself: StateFlow<Boolean?> = updates.looksByItself.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val open = MutableStateFlow(false)

    /** Whether the card should be on screen. */
    val isOpen: StateFlow<Boolean> = open.asStateFlow()

    /** The user pressed Update and hasn't been asked by Android yet. */
    private var wantsInstall = false

    /** Android is asking whether Melofy may install apps at all; once it may, it goes on. */
    private var asksForLeave = false

    init {
        // Fetched, or gone wrong, while the card was put away: it comes back to say so.
        viewModelScope.launch {
            var fetching = false
            state.collect {
                val now = it.stage is UpdateStage.Downloading
                if (fetching && !now) open.value = true
                fetching = now
            }
        }
    }

    /** While Melofy is in front: looks soon after it opens, not in the middle of that, and now and then after. */
    suspend fun keepLooking() {
        delay(AFTER_OPENING)
        while (true) {
            if (updates.check(asked = false)) open.value = true
            delay(NOW_AND_THEN)
        }
    }

    /** About's row: shows what is known, or looks now. */
    fun lookNow() {
        if (state.value.update != null) {
            open.value = true
            return
        }
        viewModelScope.launch { if (updates.check(asked = true)) open.value = true }
    }

    fun setLooksByItself(enabled: Boolean) {
        viewModelScope.launch { updates.setLooksByItself(enabled) }
    }

    fun download() {
        wantsInstall = true
        updates.download()
    }

    /** True once after [download]: Android may be asked without another press. */
    fun takeInstallWish(): Boolean = wantsInstall.also { wantsInstall = false }

    fun install() {
        asksForLeave = !updates.mayInstall()
        viewModelScope.launch { updates.install() }
    }

    /** Melofy is in front again. On some Android versions giving leave doesn't lead back to the installer. */
    fun cameBack() {
        val asked = asksForLeave
        asksForLeave = false
        if (asked && updates.mayInstall()) install()
    }

    /** Puts the card away. A download goes on; anything else isn't offered again for some days. */
    fun dismiss() {
        open.value = false
        wantsInstall = false
        asksForLeave = false
        if (state.value.stage !is UpdateStage.Downloading) viewModelScope.launch { updates.later() }
    }

    private companion object {
        val AFTER_OPENING = 3.seconds
        val NOW_AND_THEN = 1.hours
    }
}
