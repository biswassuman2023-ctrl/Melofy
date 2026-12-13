package com.opentune.app.playback.output

import kotlinx.coroutines.flow.StateFlow

/**
 * Where Melofy's sound plays, and Android's own picker to change it. Melofy never routes sound
 * itself: Android does, and this only reads its choice.
 */
interface AudioOutput {
    /** Null where Android offers apps no picker (before Android 14), so the player shows no button. */
    val device: StateFlow<OutputDevice?>

    /** Reads Android's choice again. There is no signal for every change, so the app asks at sensible moments. */
    fun refresh()

    /** Opens Android's output picker; false if it couldn't be opened. */
    fun openPicker(): Boolean
}

/** A device sound can play on. [name] is the one Android gives, if it gives one worth showing. */
data class OutputDevice(val kind: OutputKind, val name: String? = null)

enum class OutputKind {
    /** The phone's own speaker or earpiece. */
    PHONE,
    HEADPHONES,
    BLUETOOTH,

    /** A USB, HDMI, hearing-aid or other device. */
    OTHER,
}
