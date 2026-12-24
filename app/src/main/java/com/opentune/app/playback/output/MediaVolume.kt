package com.opentune.app.playback.output

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf

/**
 * The phone's media volume, the one its volume keys change, as a fraction from 0 to 1. Melofy
 * changes nothing else about the sound: this is the same setting, only within reach on the player.
 */
interface MediaVolume {
    /** The level now and after every change, by the keys or anyone else; null where it can't be changed. */
    val level: Flow<Float?>

    /** Sets the level, to the nearest step the phone has. */
    fun set(fraction: Float)
}

/** Android's media volume, watched only while someone collects [level]. */
@Singleton
class SystemMediaVolume @Inject constructor(@param:ApplicationContext private val context: Context) : MediaVolume {

    private val audio: AudioManager? get() = context.getSystemService(AudioManager::class.java)

    override val level: Flow<Float?> = callbackFlow {
        fun read() = trySend(current())
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                read()
            }
        }
        // Volumes are kept in the system settings: every change, from the keys too, is noticed there.
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        read()
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.distinctUntilChanged()

    override fun set(fraction: Float) {
        val audio = audio ?: return
        if (audio.isVolumeFixed) return
        val most = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (fraction.coerceIn(0f, 1f) * most).roundToInt(), 0)
    }

    private fun current(): Float? {
        val audio = audio ?: return null
        if (audio.isVolumeFixed) return null
        val most = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: return null
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / most
    }
}

/** No volume to show: for previews and tests that don't need one. */
object NoMediaVolume : MediaVolume {
    override val level: Flow<Float?> = flowOf(null)

    override fun set(fraction: Float) = Unit
}
