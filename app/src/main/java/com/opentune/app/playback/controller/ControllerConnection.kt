package com.opentune.app.playback.controller

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.opentune.app.playback.service.OpenTunePlaybackService
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/**
 * One Media3 [MediaController] to the playback service, created on demand and released on
 * request. Main thread only ([scope] runs on it). Concurrent [connect] calls share one attempt.
 * When the service goes away the controller is dropped; the next [connect] makes a new one
 * (which starts the service again).
 */
internal class ControllerConnection(
    private val context: Context,
    private val scope: CoroutineScope,
    private val playerListener: Player.Listener,
    private val onChanged: () -> Unit,
) {
    var status: ConnectionStatus = ConnectionStatus.DISCONNECTED
        private set

    /** The connected controller, or null. */
    var controller: MediaController? = null
        private set

    private var pending: Deferred<MediaController?>? = null

    /** The connected controller, connecting first if needed; null when the service can't be reached. */
    suspend fun connect(): MediaController? {
        controller?.takeIf { it.isConnected }?.let { return it }
        val attempt = pending?.takeIf { !it.isCompleted } ?: scope.async { build() }.also { pending = it }
        return attempt.await()
    }

    fun release() {
        pending?.cancel()
        pending = null
        controller?.release()
        dropController()
    }

    private suspend fun build(): MediaController? {
        setStatus(ConnectionStatus.CONNECTING)
        val token = SessionToken(context, ComponentName(context, OpenTunePlaybackService::class.java))
        val future = MediaController.Builder(context, token).setListener(Disconnects()).buildAsync()
        return try {
            future.await().also { built ->
                built.addListener(playerListener)
                controller = built
                setStatus(ConnectionStatus.CONNECTED)
            }
        } catch (e: CancellationException) {
            MediaController.releaseFuture(future)
            setStatus(ConnectionStatus.DISCONNECTED)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not connect to the playback service", e)
            setStatus(ConnectionStatus.DISCONNECTED)
            null
        } finally {
            pending = null
        }
    }

    private fun dropController() {
        controller?.removeListener(playerListener)
        controller = null
        setStatus(ConnectionStatus.DISCONNECTED)
    }

    private fun setStatus(new: ConnectionStatus) {
        status = new
        onChanged()
    }

    private inner class Disconnects : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (controller === this@ControllerConnection.controller) dropController()
        }
    }

    private companion object {
        const val TAG = "OpenTunePlayback"
    }
}
