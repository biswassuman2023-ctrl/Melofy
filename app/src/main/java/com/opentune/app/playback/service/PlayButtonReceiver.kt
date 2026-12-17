package com.opentune.app.playback.service

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import com.opentune.app.domain.repository.PlaybackQueueRepository
import com.opentune.app.playback.state.QueueRestorer
import com.opentune.app.playback.state.QueueValidation
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Play on a headset, a car or a watch while Melofy isn't running (Phase 7): Android hands it to the
 * last app that played, and Media3 starts the playback service, which goes on with the saved queue.
 *
 * Android ends an app that starts such a service and then plays nothing, so it is only started when
 * there is a queue to go on with. That answer is needed at once, hence the short blocking read.
 */
@OptIn(UnstableApi::class)
class PlayButtonReceiver : MediaButtonReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Saved {
        fun queue(): PlaybackQueueRepository
    }

    public override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean {
        val queue = EntryPointAccessors.fromApplication(context.applicationContext, Saved::class.java).queue()
        val saved = runBlocking { withTimeoutOrNull(LONGEST_READ_MILLIS) { QueueRestorer(queue, Dispatchers.IO).load() } }
        return (saved is QueueValidation.Restorable).also { if (!it) Log.i(TAG, "Play pressed with nothing to go on with") }
    }

    private companion object {
        const val TAG = "OpenTunePlayback"
        const val LONGEST_READ_MILLIS = 2_000L
    }
}
