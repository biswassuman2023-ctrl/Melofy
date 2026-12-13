package com.opentune.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.opentune.app.ui.light.CoverColours
import com.opentune.app.ui.light.Oklch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenTuneColorsTest {

    @Test
    fun `text is readable on every background for any cover in both themes`() = forEveryLook { look, colors ->
        colors.backgrounds().forEach { (name, background) ->
            assertContrast(TEXT_CONTRAST, colors.text, background, "text on $name, $look")
            assertContrast(TEXT_CONTRAST, colors.textSecondary, background, "secondary text on $name, $look")
            assertContrast(TEXT_CONTRAST, colors.error, background, "error on $name, $look")
            assertContrast(TEXT_CONTRAST, colors.warning, background, "warning on $name, $look")
        }
        assertContrast(TEXT_CONTRAST, colors.onAction, colors.action, "play button, $look")
    }

    @Test
    fun `coloured light and the play button stand out on every background`() = forEveryLook { look, colors ->
        colors.backgrounds().forEach { (name, background) ->
            assertContrast(GRAPHIC_CONTRAST, colors.light, background, "light on $name, $look")
            assertContrast(GRAPHIC_CONTRAST, colors.action, background, "play button on $name, $look")
        }
    }

    @Test
    fun `solid panels have an edge that can be seen`() = forEveryLook { look, colors ->
        assertContrast(GRAPHIC_CONTRAST, colors.solidEdge, colors.solid, "edge of a solid panel, $look")
    }

    @Test
    fun `material components are readable in both themes`() = forEveryLook { look, colors ->
        val material = colors.toMaterialColors()
        listOf(
            material.onSurface to material.surface,
            material.onSurfaceVariant to material.surfaceContainer,
            material.onSecondaryContainer to material.secondaryContainer,
            material.onPrimary to material.primary,
            material.inverseOnSurface to material.inverseSurface,
        ).forEach { (text, background) -> assertContrast(TEXT_CONTRAST, text, background, "material, $look") }
    }

    @Test
    fun `without a cover nothing is coloured`() {
        listOf(true, false).forEach { dark ->
            openTuneColors(dark).toMaterialColors().slots().forEach { color ->
                // Error text is the one exception, and it isn't in the list.
                assertTrue("$color", Oklch.from(color.copy(alpha = 1f)).chroma < 0.04f)
            }
        }
    }

    @Test
    fun `a grey cover gives a grey app and a vivid one stays within bounds`() {
        val grey = openTuneColors(isDark = true, cover = CoverColours(hue = 30f, chroma = 0.02f))
        assertEquals(0f, Oklch.from(grey.field).chroma, 0.001f)
        assertEquals(0f, Oklch.from(grey.rimB).chroma, 0.001f)

        val vivid = openTuneColors(isDark = true, cover = CoverColours(hue = 30f, chroma = 0.3f))
        assertEquals(0.055f, Oklch.from(vivid.field).chroma, 0.003f)
        // A hue a screen can show at this strength; others come out paler.
        val green = openTuneColors(isDark = true, cover = CoverColours(hue = 140f, chroma = 0.3f))
        assertEquals(0.11f, Oklch.from(green.light).chroma, 0.003f)
    }

    private fun OpenTuneColors.backgrounds() =
        mapOf("field" to field, "deep field" to fieldDeep, "solid" to solid)

    private fun ColorScheme.slots() = listOf(
        primary, onPrimary, primaryContainer, onPrimaryContainer, inversePrimary,
        secondary, onSecondary, secondaryContainer, onSecondaryContainer,
        tertiary, onTertiary, tertiaryContainer, onTertiaryContainer,
        background, onBackground, surface, onSurface, surfaceVariant, onSurfaceVariant, surfaceTint,
        inverseSurface, inverseOnSurface, onError, errorContainer, outline, outlineVariant, scrim,
        surfaceBright, surfaceDim, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest,
        surfaceContainerLow, surfaceContainerLowest, primaryFixed, primaryFixedDim, onPrimaryFixed,
        onPrimaryFixedVariant, secondaryFixed, secondaryFixedDim, onSecondaryFixed,
        onSecondaryFixedVariant, tertiaryFixed, tertiaryFixedDim, onTertiaryFixed, onTertiaryFixedVariant,
    )
}
