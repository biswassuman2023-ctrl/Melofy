package com.opentune.app.domain.model

/** How the user wants Melofy to look. The defaults are what somebody new gets: dark, in the light of the playing song's cover. */
data class Appearance(
    val theme: ThemeChoice = ThemeChoice.DARK,
    /** Solid panels instead of glass. The app may also use them when the phone asks for it. */
    val solidPanels: Boolean = false,
    /** Short fades instead of movement. The app may also use them when the phone asks for it. */
    val lessMotion: Boolean = false,
    /** The light Settings and its mascot stand in. */
    val settingsColour: SettingsColour = SettingsColour.COVER,
)

enum class ThemeChoice { SYSTEM, DARK, LIGHT }

/** [COVER] follows the song that is playing. The names are saved: never rename one. */
enum class SettingsColour { BLUE, CYAN, GREEN, YELLOW, ORANGE, RED, PINK, PURPLE, COVER }
