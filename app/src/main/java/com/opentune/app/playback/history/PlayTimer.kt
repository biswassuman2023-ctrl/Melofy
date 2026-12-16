package com.opentune.app.playback.history

/**
 * Adds up how long the current song has really been heard and says once when that counts as a play:
 * after 30 seconds, or after half the song if that is shorter; 30 seconds when its length isn't
 * known. Times are in milliseconds from any clock that only runs forward.
 */
internal class PlayTimer {

    private var heard = 0L
    private var playingSince: Long? = null
    private var lengthMs: Long? = null
    private var counted = false

    /** Another song, or the same one again from its start (repeat). It is [playing] already or not. */
    fun newSong(now: Long, lengthMs: Long?, playing: Boolean) {
        heard = 0
        counted = false
        this.lengthMs = lengthMs
        playingSince = if (playing) now else null
    }

    fun playing(now: Long, playing: Boolean) {
        playingSince?.let { heard += now - it }
        playingSince = if (playing) now else null
    }

    /** The song's length as the player has learnt it; an unknown one never replaces a known one. */
    fun length(lengthMs: Long?) {
        if (lengthMs != null && lengthMs > 0) this.lengthMs = lengthMs
    }

    /** How long until the song counts if it keeps playing; null when it isn't playing or has counted. */
    fun remaining(now: Long): Long? {
        val since = playingSince ?: return null
        if (counted) return null
        return (needed() - heard - (now - since)).coerceAtLeast(0)
    }

    /** True exactly once per song: when it has been heard for long enough. */
    fun counts(now: Long): Boolean {
        if (counted) return false
        val total = heard + (playingSince?.let { now - it } ?: 0)
        counted = total >= needed()
        return counted
    }

    private fun needed(): Long = lengthMs?.let { minOf(FULL_PLAY_MS, it / 2) } ?: FULL_PLAY_MS

    companion object {
        const val FULL_PLAY_MS = 30_000L
    }
}
