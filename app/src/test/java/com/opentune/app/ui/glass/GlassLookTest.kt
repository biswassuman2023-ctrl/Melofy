package com.opentune.app.ui.glass

import com.opentune.app.ui.theme.EffectsPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassLookTest {
    private val still = StillBackdrop { _, _ -> }

    @Test
    fun `every kind of glass turns solid when asked`() = GlassKind.entries.forEach { kind ->
        assertEquals(GlassLook.SOLID, glassLook(kind, still, EffectsPolicy(solidPanels = true), ANDROID_17))
    }

    @Test
    fun `frost shows a cover's light on every version of Android`() =
        listOf(ANDROID_8, ANDROID_11, ANDROID_12, ANDROID_17).forEach { version ->
            assertEquals(GlassLook.STILL, glassLook(GlassKind.FROST, still, EffectsPolicy(), version))
        }

    @Test
    fun `frost with nothing known behind it is a strong tint`() {
        assertEquals(GlassLook.TINTED, glassLook(GlassKind.FROST, null, EffectsPolicy(), ANDROID_17))
    }

    @Test
    fun `clear glass is never blurred`() =
        listOf(GlassKind.LENS, GlassKind.ROD, GlassKind.SLAB).forEach { kind ->
            assertEquals(GlassLook.CLEAR, glassLook(kind, still, EffectsPolicy(), ANDROID_17))
        }

    private companion object {
        const val ANDROID_8 = 26
        const val ANDROID_11 = 30
        const val ANDROID_12 = 31
        const val ANDROID_17 = 37
    }
}
