package com.opentune.app.testing

import com.opentune.app.playback.output.AudioOutput
import com.opentune.app.playback.output.OutputDevice
import kotlinx.coroutines.flow.MutableStateFlow

/** Shows what a test puts in [device], and counts what is asked of it. */
class FakeAudioOutput(device: OutputDevice? = null) : AudioOutput {
    override val device = MutableStateFlow(device)

    /** What [openPicker] answers. */
    var pickerOpens = true
    var pickersOpened = 0
        private set
    var refreshes = 0
        private set

    override fun refresh() {
        refreshes++
    }

    override fun openPicker(): Boolean {
        pickersOpened++
        return pickerOpens
    }
}

/** A media volume a test sets and reads; null is a phone whose volume can't be changed. */
class FakeMediaVolume(level: Float? = 0.5f) : com.opentune.app.playback.output.MediaVolume {
    override val level = MutableStateFlow(level)

    /** Every level asked for, in order. */
    val asked = mutableListOf<Float>()

    override fun set(fraction: Float) {
        asked += fraction
        if (level.value != null) level.value = fraction.coerceIn(0f, 1f)
    }
}
