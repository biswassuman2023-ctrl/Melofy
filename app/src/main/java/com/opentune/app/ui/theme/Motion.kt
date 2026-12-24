package com.opentune.app.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/** How things move. Durations are in milliseconds. */
object Motion {
    const val SHEET_OPEN = 340
    const val SHEET_CLOSE = 220
    const val TAB_FADE = 160
    const val PRESS = 100

    /** How long both screens are kept while one takes the other's place; the movement itself is shorter. */
    const val SCREENS_HELD = 700

    /** The dock leaving for a page without it, and coming back. */
    const val DOCK_LEAVE = 240
    const val DOCK_RETURN = 340

    /** The search icon becoming a back arrow. */
    const val FIELD_ICON = 120

    /** The dock's song changing, and how long a song may take to start before the dock says so. */
    const val DOCK_SONG = 220
    const val DOCK_WAIT = 400

    /** How far a pressed control shrinks. */
    const val PRESS_SCALE = 0.97f

    /** The app's colour following a new song, after waiting out quick skips. */
    const val SONG_CHANGE = 520
    const val SONG_CHANGE_WAIT = 250

    /** Queue rows: a row sliding out or making room, and the gap a removed row leaves closing. */
    const val QUEUE_SLIDE = 180
    const val QUEUE_GAP = 220

    /** The lyrics gliding to the next line, and a line coming to full strength. */
    const val LYRIC_GLIDE = 400
    const val LYRIC_LIGHT = 200

    /** How much a queue song grows while it is being moved. */
    const val LIFT_SCALE = 1.03f

    /** What replaces every movement when the user wants less of it. */
    const val LESS_MOTION_FADE = 200

    private const val PLAYER_STIFFNESS = 320f

    /** Opening and closing the player: no bounce, and it can be caught mid-way. */
    fun <T> player(effects: EffectsPolicy): FiniteAnimationSpec<T> =
        if (effects.lessMotion) snap() else spring(Spring.DampingRatioNoBouncy, PLAYER_STIFFNESS)

    /** A fade of [millis], or the short one when the user wants less motion. */
    fun <T> fade(millis: Int, effects: EffectsPolicy): FiniteAnimationSpec<T> =
        tween(if (effects.lessMotion) minOf(millis, LESS_MOTION_FADE) else millis)
}
