package com.opentune.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.compositeOver

/**
 * Melofy's colours in Material's slots, for the Material components the app uses. Nothing is left on
 * a Material default, so Material's purple can't appear anywhere.
 */
internal fun OpenTuneColors.toMaterialColors(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    val selected = hairline.compositeOver(solid)
    return base.copy(
        primary = action,
        onPrimary = onAction,
        primaryContainer = selected,
        onPrimaryContainer = text,
        inversePrimary = light,
        secondary = text,
        onSecondary = field,
        secondaryContainer = selected,
        onSecondaryContainer = text,
        tertiary = light,
        onTertiary = onAction,
        tertiaryContainer = selected,
        onTertiaryContainer = text,
        background = field,
        onBackground = text,
        surface = field,
        onSurface = text,
        surfaceVariant = solid,
        onSurfaceVariant = textSecondary,
        surfaceTint = solid,
        inverseSurface = action,
        inverseOnSurface = onAction,
        error = error,
        onError = field,
        errorContainer = selected,
        onErrorContainer = error,
        outline = solidEdge,
        outlineVariant = hairline,
        scrim = shade,
        surfaceBright = solid,
        surfaceDim = fieldDeep,
        surfaceContainer = solid,
        surfaceContainerHigh = solid,
        surfaceContainerHighest = solid,
        surfaceContainerLow = solid,
        surfaceContainerLowest = field,
        primaryFixed = action,
        primaryFixedDim = action,
        onPrimaryFixed = onAction,
        onPrimaryFixedVariant = onAction,
        secondaryFixed = selected,
        secondaryFixedDim = selected,
        onSecondaryFixed = text,
        onSecondaryFixedVariant = textSecondary,
        tertiaryFixed = selected,
        tertiaryFixedDim = selected,
        onTertiaryFixed = text,
        onTertiaryFixedVariant = textSecondary,
    )
}
