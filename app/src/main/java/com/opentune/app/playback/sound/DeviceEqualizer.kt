package com.opentune.app.playback.sound

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.util.Log
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/** The phone's own equaliser. Melofy has none itself. */
interface DeviceEqualizer {
    /** Opens its screen for Melofy's sound, started for a result as Android asks; null if the phone has none. */
    fun panel(): Intent?

    /** Tells it which sound is Melofy's, so it can work on it. */
    fun open(audioSession: Int)

    fun close(audioSession: Int)
}

/**
 * Android's own way to reach an equaliser app: [AudioEffect]'s panel and its open and close
 * messages. They carry Melofy's package name and the sound's session number, nothing about the song.
 */
@Singleton
class SystemDeviceEqualizer @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : DeviceEqualizer {

    @Volatile
    private var session: Int? = null

    override fun panel(): Intent? {
        val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).describe(session)
        return intent.takeIf { it.resolveActivity(context.packageManager) != null }
    }

    override fun open(audioSession: Int) {
        session = audioSession
        tell(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, audioSession)
    }

    override fun close(audioSession: Int) {
        if (session == audioSession) session = null
        tell(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, audioSession)
    }

    /** By name to each equaliser app, because since Android 8 one that isn't running hears nothing else. */
    private fun tell(action: String, audioSession: Int) {
        try {
            context.packageManager
                .queryBroadcastReceivers(Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION), 0)
                .mapNotNull { it.activityInfo?.packageName }
                .distinct()
                .forEach { context.sendBroadcast(Intent(action).describe(audioSession).setPackage(it)) }
        } catch (error: RuntimeException) {
            // An equaliser is an extra: it must never stop the music.
            Log.w(TAG, "The phone's equaliser could not be told (${error::class.simpleName})")
        }
    }

    private fun Intent.describe(audioSession: Int?): Intent = apply {
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        audioSession?.let { putExtra(AudioEffect.EXTRA_AUDIO_SESSION, it) }
    }

    private companion object {
        const val TAG = "OpenTunePlayback"
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DeviceEqualizerModule {
    @Binds
    abstract fun bindDeviceEqualizer(impl: SystemDeviceEqualizer): DeviceEqualizer
}
