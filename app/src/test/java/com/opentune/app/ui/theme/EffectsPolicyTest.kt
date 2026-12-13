package com.opentune.app.ui.theme

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import com.opentune.app.domain.model.Appearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectsPolicyTest {

    private val glassAndMotion = EffectsPolicy(solidPanels = false, lessMotion = false)

    @Test
    fun `a capable phone with default settings gets glass and motion`() {
        assertEquals(glassAndMotion, effectsPolicy(Appearance(), DeviceEffects()))
    }

    @Test
    fun `panels are solid when the user or the phone asks for it`() {
        val solid = glassAndMotion.copy(solidPanels = true)
        assertEquals(solid, effectsPolicy(Appearance(solidPanels = true), DeviceEffects()))
        assertEquals(solid, effectsPolicy(Appearance(), DeviceEffects(blurOff = true)))
        assertEquals(solid, effectsPolicy(Appearance(), DeviceEffects(batterySaver = true)))
        assertEquals(solid, effectsPolicy(Appearance(), DeviceEffects(lowMemory = true)))
    }

    @Test
    fun `motion is reduced when the user or the phone asks for it`() {
        val still = glassAndMotion.copy(lessMotion = true)
        assertEquals(still, effectsPolicy(Appearance(lessMotion = true), DeviceEffects()))
        assertEquals(still, effectsPolicy(Appearance(), DeviceEffects(animationsOff = true)))
    }

    @Test
    fun `the player springs without bouncing, or not at all`() {
        val spring = Motion.player<Float>(glassAndMotion) as SpringSpec
        assertEquals(1f, spring.dampingRatio)
        assertEquals(320f, spring.stiffness)
        assertTrue(Motion.player<Float>(EffectsPolicy(lessMotion = true)) is SnapSpec)
    }

    @Test
    fun `long fades are cut short with less motion`() {
        val still = EffectsPolicy(lessMotion = true)
        assertEquals(520, (Motion.fade<Float>(Motion.SONG_CHANGE, glassAndMotion) as TweenSpec).durationMillis)
        assertEquals(200, (Motion.fade<Float>(Motion.SONG_CHANGE, still) as TweenSpec).durationMillis)
        assertEquals(160, (Motion.fade<Float>(Motion.TAB_FADE, still) as TweenSpec).durationMillis)
    }
}
