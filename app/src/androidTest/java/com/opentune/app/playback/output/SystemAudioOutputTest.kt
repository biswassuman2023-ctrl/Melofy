package com.opentune.app.playback.output

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The real output reader on this Android version. Android's picker is never opened here. */
@RunWith(AndroidJUnit4::class)
class SystemAudioOutputTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun beforeAndroid14ThereIsNoDeviceAndNoPicker() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val output = SystemAudioOutput(instrumentation.targetContext)
        instrumentation.runOnMainSync { output.refresh() }
        assertNull(output.device.value)
        assertFalse(output.openPicker())
    }

    @Test
    fun fromAndroid14ItNamesTheDeviceAndroidPlaysMediaOn() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val output = SystemAudioOutput(instrumentation.targetContext)
        instrumentation.runOnMainSync { output.refresh() }
        val device = output.device.value
        assertNotNull("no device on Android ${Build.VERSION.SDK_INT}", device)
        // An emulator plays through its built-in speaker.
        assertEquals(OutputKind.PHONE, device?.kind)
    }
}
