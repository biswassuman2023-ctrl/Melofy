package com.opentune.app.ui.theme

import androidx.compose.material3.Typography

/**
 * The same styles in Material's slots, for the Material components the app uses. In a file of
 * its own: beside the function that makes the styles, it could be built while they were still being made.
 */
internal val MaterialTypography = Typography(
    displayLarge = OpenTuneType.Hero,
    displayMedium = OpenTuneType.Hero,
    displaySmall = OpenTuneType.Hero,
    headlineLarge = OpenTuneType.Hero,
    headlineMedium = OpenTuneType.Title,
    headlineSmall = OpenTuneType.Title,
    titleLarge = OpenTuneType.Section,
    titleMedium = OpenTuneType.Song,
    titleSmall = OpenTuneType.Song,
    bodyLarge = OpenTuneType.Body,
    bodyMedium = OpenTuneType.Artist,
    bodySmall = OpenTuneType.Artist,
    labelLarge = OpenTuneType.Label,
    labelMedium = OpenTuneType.Label,
    labelSmall = OpenTuneType.Label,
)
