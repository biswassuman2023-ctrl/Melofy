package com.opentune.app.playback.session

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.SessionCommands
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.opentune.app.playback.source.SongUri

/**
 * Decides what each controller may do ([ControllerAccessPolicy]) and accepts only song items.
 *
 * - Full access: all player commands. Transport only: [TRANSPORT_COMMANDS], no session commands.
 *   Media3 enforces this per controller: Media3 controllers get `ERROR_PERMISSION_DENIED`, platform
 *   controllers are ignored. The notification controller's commands also decide which actions the
 *   platform session (System UI, Bluetooth) offers.
 * - Items are checked again when added (defence in depth): the caller must have full access and
 *   every item must carry a valid [SongUri] whose song id is its media id. Anything else fails.
 */
@OptIn(UnstableApi::class)
class OpenTuneSessionCallback(
    private val policy: ControllerAccessPolicy,
) : MediaSession.Callback {

    override fun onConnect(session: MediaSession, controller: ControllerInfo): ConnectionResult {
        val builder = ConnectionResult.AcceptedResultBuilder(session, controller)
        return when (accessFor(session, controller)) {
            ControllerAccess.FULL -> builder
                .setAvailablePlayerCommands(ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                .setAvailableSessionCommands(SessionCommands.EMPTY)
            ControllerAccess.TRANSPORT_ONLY -> builder
                .setAvailablePlayerCommands(TRANSPORT_COMMANDS)
                .setAvailableSessionCommands(SessionCommands.EMPTY)
        }.build()
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = when {
        accessFor(mediaSession, controller) != ControllerAccess.FULL ->
            Futures.immediateFailedFuture(SecurityException("Controller may not change media items: $controller"))
        !mediaItems.all { it.isSongItem() } ->
            Futures.immediateFailedFuture(UnsupportedOperationException("Only song items can be played"))
        else -> Futures.immediateFuture(mediaItems)
    }

    private fun accessFor(session: MediaSession, controller: ControllerInfo): ControllerAccess =
        policy.accessFor(
            ControllerIdentity(
                isPlatformController = controller.controllerVersion == ControllerInfo.LEGACY_CONTROLLER_VERSION,
                uid = controller.uid,
                packageName = controller.packageName,
                isPackageNameVerified = controller.isPackageNameVerified,
                isMediaNotificationController = session.isMediaNotificationController(controller),
            ),
        )

    private fun MediaItem.isSongItem(): Boolean {
        val uri = localConfiguration?.uri?.toString() ?: return false
        return SongUri.parse(uri)?.songId?.value == mediaId
    }

    companion object {
        /** Play, pause, stop, seek and skip, and reading what is playing. */
        val TRANSPORT_COMMANDS: Player.Commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_GET_TIMELINE,
            )
            .build()
    }
}
