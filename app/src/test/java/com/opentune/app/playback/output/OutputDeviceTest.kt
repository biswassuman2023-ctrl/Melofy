package com.opentune.app.playback.output

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class OutputDeviceTest {

    @Test
    fun `a bluetooth device keeps its own name`() {
        assertEquals(OutputDevice(OutputKind.BLUETOOTH, "Pixel Buds"), outputDevice(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, " Pixel Buds "))
        assertEquals(OutputDevice(OutputKind.BLUETOOTH, "Pixel Buds"), outputDevice(AudioDeviceInfo.TYPE_BLE_HEADSET, "Pixel Buds"))
    }

    @Test
    fun `a bluetooth device without a name is just bluetooth`() {
        assertEquals(OutputDevice(OutputKind.BLUETOOTH), outputDevice(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "  "))
        assertEquals(OutputDevice(OutputKind.BLUETOOTH), outputDevice(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, null))
    }

    @Test
    fun `the phone and wired headphones are named by what they are, not by the phone's model`() {
        assertEquals(OutputDevice(OutputKind.PHONE), outputDevice(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "Pixel 9"))
        assertEquals(OutputDevice(OutputKind.HEADPHONES), outputDevice(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "Pixel 9"))
        assertEquals(OutputDevice(OutputKind.HEADPHONES), outputDevice(AudioDeviceInfo.TYPE_USB_HEADSET, "USB-C"))
    }

    @Test
    fun `anything else keeps its name`() {
        assertEquals(OutputDevice(OutputKind.OTHER, "TV"), outputDevice(AudioDeviceInfo.TYPE_HDMI, "TV"))
    }
}
