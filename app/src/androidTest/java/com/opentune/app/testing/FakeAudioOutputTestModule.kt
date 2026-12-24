package com.opentune.app.testing

import android.os.Build
import com.opentune.app.playback.di.AudioOutputModule
import com.opentune.app.playback.output.AudioOutput
import com.opentune.app.playback.output.MediaVolume
import com.opentune.app.playback.output.OutputDevice
import com.opentune.app.playback.output.OutputKind
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/**
 * The phone's own speaker from Android 14, where Melofy has an output button, nothing before it (as
 * `SystemAudioOutput`); a picker that is only counted: tests never open Android's.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AudioOutputModule::class])
object FakeAudioOutputTestModule {

    @Provides
    @Singleton
    fun fakeOutput(): FakeAudioOutput =
        FakeAudioOutput(OutputDevice(OutputKind.PHONE).takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE })

    @Provides
    fun output(fake: FakeAudioOutput): AudioOutput = fake

    @Provides
    @Singleton
    fun fakeVolume(): FakeMediaVolume = FakeMediaVolume()

    @Provides
    fun volume(fake: FakeMediaVolume): MediaVolume = fake
}
