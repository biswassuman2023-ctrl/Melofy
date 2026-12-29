package com.opentune.app.testing

import com.opentune.app.domain.model.UpdateState
import com.opentune.app.domain.repository.AppUpdateRepository
import kotlinx.coroutines.flow.MutableStateFlow

/** Updates as a test puts them in [state]. It starts with none and contacts nothing. */
class FakeAppUpdates : AppUpdateRepository {
    override val state = MutableStateFlow(UpdateState())
    override val looksByItself = MutableStateFlow(true)

    /** What the next [check] answers. */
    var tells = false
    val checks = mutableListOf<Boolean>()
    var downloads = 0
    var installs = 0
    var laters = 0
    var allowed = true

    override fun mayInstall() = allowed

    override suspend fun setLooksByItself(enabled: Boolean) {
        looksByItself.value = enabled
    }

    override suspend fun check(asked: Boolean): Boolean {
        checks += asked
        return tells
    }

    override suspend fun later() {
        laters++
    }

    override fun download() {
        downloads++
    }

    override suspend fun install() {
        installs++
    }
}
