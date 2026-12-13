package com.opentune.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.opentune.app.domain.model.Appearance

/** What the app may draw and move, read through `OpenTuneTheme.effects`. */
@Immutable
data class EffectsPolicy(
    /** Draw panels as solid colour instead of glass. */
    val solidPanels: Boolean = false,
    /** Replace movement with short fades. */
    val lessMotion: Boolean = false,
)

/** What the phone reports about itself. */
@Immutable
data class DeviceEffects(
    /** Android 12 and later only: the phone can't blur, or has switched blur off. */
    val blurOff: Boolean = false,
    val batterySaver: Boolean = false,
    val lowMemory: Boolean = false,
    val animationsOff: Boolean = false,
)

/** The user's choices, plus whatever the phone asks for by itself. */
fun effectsPolicy(appearance: Appearance, device: DeviceEffects) = EffectsPolicy(
    solidPanels = appearance.solidPanels || device.blurOff || device.batterySaver || device.lowMemory,
    lessMotion = appearance.lessMotion || device.animationsOff,
)

internal val LocalEffectsPolicy = staticCompositionLocalOf { EffectsPolicy() }
