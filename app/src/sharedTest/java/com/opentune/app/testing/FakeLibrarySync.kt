package com.opentune.app.testing

import com.opentune.app.domain.model.SyncExtras
import com.opentune.app.domain.model.SyncStatus
import com.opentune.app.domain.repository.LibrarySync
import kotlinx.coroutines.flow.MutableStateFlow

/** Shows the status a test gives it, and counts how often it was asked. */
class FakeLibrarySync : LibrarySync {
    override val status = MutableStateFlow(SyncStatus())
    var asked = 0

    override fun start() = Unit
    override fun syncNow() {
        asked++
    }

    override fun tryAgain() = syncNow()

    override fun keepSettings(on: Boolean) = keep { it.copy(settings = on) }
    override fun keepHistory(on: Boolean) = keep { it.copy(history = on) }

    private fun keep(change: (SyncExtras) -> SyncExtras) {
        status.value = status.value.copy(extras = change(status.value.extras ?: SyncExtras()))
    }
}
