package com.opentune.app.playback.output

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Asks Android where music plays ([AudioManager.getAudioDevicesForAttributes], Android 13+) and
 * opens its output picker ([MediaRouter2.showSystemOutputSwitcher], Android 14+). Below Android 14
 * apps have no picker to open, so there is no device to show either. No permission is needed.
 */
@Singleton
class SystemAudioOutput @Inject constructor(@param:ApplicationContext private val context: Context) : AudioOutput {

    private val shown = MutableStateFlow<OutputDevice?>(null)
    override val device: StateFlow<OutputDevice?> = shown.asStateFlow()

    private val audio: AudioManager? = context.getSystemService(AudioManager::class.java)

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && audio != null) {
            // Called at once with the devices already there, then whenever one comes or goes.
            audio.registerAudioDeviceCallback(Changes(), Handler(Looper.getMainLooper()))
            refresh()
        }
    }

    override fun refresh() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            shown.value = audio?.let(::currentDevice) ?: OutputDevice(OutputKind.PHONE)
        }
    }

    override fun openPicker(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return try {
            MediaRouter2.getInstance(context).showSystemOutputSwitcher()
        } catch (e: RuntimeException) {
            Log.w(TAG, "The output picker couldn't be opened (${e.javaClass.simpleName})")
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun currentDevice(audio: AudioManager): OutputDevice {
        val music = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val first = audio.getAudioDevicesForAttributes(music).firstOrNull() ?: return OutputDevice(OutputKind.PHONE)
        return outputDevice(first.type, first.productName?.toString())
    }

    private inner class Changes : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh()

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh()
    }

    private companion object {
        const val TAG = "OpenTunePlayback"
    }
}

/**
 * The device for one of Android's [AudioDeviceInfo] types. Only a Bluetooth or other external
 * device keeps its own name: for the phone and wired headphones Android gives the phone's model.
 * Only used from Android 14, so the newer types are all known there.
 */
@SuppressLint("InlinedApi")
internal fun outputDevice(type: Int, productName: String?): OutputDevice {
    val name = productName?.trim()?.takeIf { it.isNotEmpty() }
    return when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
        -> OutputDevice(OutputKind.PHONE)

        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        -> OutputDevice(OutputKind.HEADPHONES)

        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST,
        AudioDeviceInfo.TYPE_HEARING_AID,
        -> OutputDevice(OutputKind.BLUETOOTH, name)

        else -> OutputDevice(OutputKind.OTHER, name)
    }
}
