package com.opentune.app.playback.source

import android.os.SystemClock
import com.opentune.app.core.network.NetworkMonitor
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.first

/** Decides the quality a song is opened in. Asked once per opened song, never in the middle of one. */
fun interface StreamQuality {
    suspend fun choose(): AudioQuality
}

/** The user's choice for the connection in use when the song is opened. */
class ChosenStreamQuality @Inject constructor(
    private val settings: PlaybackSettingsRepository,
    private val network: NetworkMonitor,
    private val automatic: AutomaticQuality,
) : StreamQuality {
    override suspend fun choose(): AudioQuality {
        val saved = settings.settings.first()
        val metered = network.isMetered()
        return when (if (metered) saved.mobileQuality else saved.wifiQuality) {
            QualityChoice.AUTOMATIC -> automatic.quality(metered)
            QualityChoice.LOW -> AudioQuality.LOW
            QualityChoice.MEDIUM -> AudioQuality.NORMAL
            QualityChoice.HIGH -> AudioQuality.HIGH
            QualityChoice.LOSSLESS -> AudioQuality.LOSSLESS
        }
    }
}

/**
 * The automatic quality: high, or medium where data is limited. [STALLS] stops to load within
 * [STALL_WINDOW] take the next songs one step down; every [CALM] without a stop brings one step
 * back. A change between limited and unlimited data starts afresh. It never picks lossless.
 */
@Singleton
class AutomaticQuality(private val now: () -> Duration) {

    @Inject
    constructor() : this({ SystemClock.elapsedRealtime().milliseconds })

    private val stalls = ArrayDeque<Duration>()
    private var stepsDown = 0
    private var calmSince = Duration.ZERO
    private var metered: Boolean? = null

    /** The music stopped because the connection didn't keep up. */
    @Synchronized
    fun onStall() {
        val time = now()
        calmSince = time
        stalls.addLast(time)
        while (time - stalls.first() > STALL_WINDOW) stalls.removeFirst()
        if (stalls.size >= STALLS) {
            stalls.clear()
            if (stepsDown < start().ordinal) stepsDown++
        }
    }

    @Synchronized
    fun quality(metered: Boolean): AudioQuality {
        if (metered != this.metered) {
            this.metered = metered
            stepsDown = 0
            stalls.clear()
        } else if (stepsDown > 0 && now() - calmSince >= CALM) {
            stepsDown--
            calmSince = now()
        }
        return AudioQuality.entries[start().ordinal - stepsDown]
    }

    private fun start(): AudioQuality = if (metered == true) AudioQuality.NORMAL else AudioQuality.HIGH

    companion object {
        const val STALLS = 2
        val STALL_WINDOW = 2.minutes
        val CALM = 10.minutes
    }
}
