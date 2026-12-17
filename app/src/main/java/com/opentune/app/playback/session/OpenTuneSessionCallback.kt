package com.opentune.app.playback.session

import android.os.Bundle
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.playback.library.LibraryAnswers
import com.opentune.app.playback.source.SongUri

/**
 * Decides what each controller may do ([ControllerAccessPolicy]) and accepts only song items.
 *
 * - Full access: all player commands and the id-based queue edits ([QueueEditCommands]).
 *   Car: transport, the saved library ([LibraryAnswers]) and playing from it by id.
 *   Transport only: [TRANSPORT_COMMANDS], no session commands.
 *   Media3 enforces this per controller: Media3 controllers get `ERROR_PERMISSION_DENIED`, platform
 *   controllers are ignored. The notification controller's commands also decide which actions the
 *   platform session (System UI, Bluetooth) offers.
 * - Songs set or added by a controller wait for the startup queue restore ([SessionQueueGate]).
 * - Items are checked again when added (defence in depth): the caller must have full access and
 *   every item must carry a valid [SongUri] whose song id is its media id. Anything else fails.
 */
@OptIn(UnstableApi::class)
class OpenTuneSessionCallback(
    private val policy: ControllerAccessPolicy,
    private val queueGate: SessionQueueGate = SessionQueueGate.None,
    private val library: LibraryAnswers? = null,
    private val ownsPackage: (uid: Int, packageName: String) -> Boolean = { _, _ -> false },
) : MediaLibrarySession.Callback {

    override fun onConnect(session: MediaSession, controller: ControllerInfo): ConnectionResult {
        val builder = ConnectionResult.AcceptedResultBuilder(session, controller)
        return when (accessFor(session, controller)) {
            ControllerAccess.FULL -> builder
                .setAvailablePlayerCommands(ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                .setAvailableSessionCommands(if (library == null) QueueEditCommands.available else QueueEditCommands.available + LIBRARY_COMMANDS)
            ControllerAccess.CAR -> builder
                .setAvailablePlayerCommands(CAR_COMMANDS)
                .setAvailableSessionCommands(SessionCommands.EMPTY + LIBRARY_COMMANDS)
            ControllerAccess.TRANSPORT_ONLY -> builder
                // The platform session offers what the notification may do. With "set an item" in it,
                // cars are offered playing by id and by voice; each request is still judged by its sender.
                .setAvailablePlayerCommands(if (session.isMediaNotificationController(controller)) CAR_COMMANDS else TRANSPORT_COMMANDS)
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
        // 3G: wait for the startup restore, so an add lands after the restored songs and a
        // replace replaces them (never the other way round). Nothing blocks while waiting.
        else -> Futures.transform(queueGate.restored, { mediaItems }, MoreExecutors.directExecutor())
    }

    /**
     * Songs to play instead of the queue. From a car, or without an address, it is an id of the saved
     * library or something said, and the library says which songs that is. Everything else goes
     * through [onAddMediaItems].
     */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> {
        val access = accessFor(mediaSession, controller)
        val chosen = mediaItems.singleOrNull()?.takeIf { it.localConfiguration == null }
        return when {
            access == ControllerAccess.TRANSPORT_ONLY ->
                Futures.immediateFailedFuture(SecurityException("Controller may not change media items: $controller"))
            library != null && chosen != null -> library.songsFor(chosen, queueGate.restored)
            else -> super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }
    }

    override fun onGetLibraryRoot(session: MediaLibrarySession, browser: ControllerInfo, params: LibraryParams?) =
        library.ifMayRead(session, browser) { root() }

    override fun onGetItem(session: MediaLibrarySession, browser: ControllerInfo, mediaId: String) =
        library.ifMayRead(session, browser) { item(mediaId) }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ) = library.ifMayRead(session, browser) { children(session, parentId, page, pageSize) }

    override fun onSearch(session: MediaLibrarySession, browser: ControllerInfo, query: String, params: LibraryParams?) =
        library.ifMayRead(session, browser) { search(query) { session.notifySearchResultChanged(browser, query, it, params) } }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ) = library.ifMayRead(session, browser) { found(query, page, pageSize) }

    private fun <T : Any> LibraryAnswers?.ifMayRead(
        session: MediaSession,
        browser: ControllerInfo,
        answer: LibraryAnswers.() -> ListenableFuture<LibraryResult<T>>,
    ): ListenableFuture<LibraryResult<T>> = when {
        this == null -> Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_NOT_SUPPORTED))
        accessFor(session, browser) == ControllerAccess.TRANSPORT_ONLY ->
            Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        else -> answer()
    }

    /**
     * The id-based queue edits (CLAUDE.md §3.3), applied to the player's own playlist ([applyQueueEdit]).
     * A song that isn't queued gives `ERROR_BAD_VALUE` and changes nothing. Added items get the same
     * checks as in [onAddMediaItems].
     *
     * Media3 runs custom commands at once but queues a controller's player commands until its next
     * main-thread message, so an edit could overtake a `play(songs)` sent before it. It therefore
     * waits for the startup restore and then one message, which runs after both. The answer waits
     * one more message, so the controller already shows the edited queue when it arrives.
     */
    override fun onCustomCommand(
        session: MediaSession,
        controller: ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        if (accessFor(session, controller) != ControllerAccess.FULL) return answer(SessionError.ERROR_PERMISSION_DENIED)
        val edit = QueueEditCommands.parse(customCommand, args) ?: return answer(SessionError.ERROR_NOT_SUPPORTED)
        if (edit is QueueEdit.Add && !edit.items.all { it.isSongItem() }) return answer(SessionError.ERROR_NOT_SUPPORTED)
        val player = session.player
        val handler = Handler(player.applicationLooper)
        val result = SettableFuture.create<SessionResult>()
        val apply = Runnable {
            val code = when (val applied = appResultOf { player.applyQueueEdit(edit) }) {
                is AppResult.Success -> if (applied.value) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE
                is AppResult.Failure -> SessionError.ERROR_UNKNOWN
            }
            handler.post { result.set(SessionResult(code)) }
        }
        queueGate.restored.addListener({ handler.post(apply) }, MoreExecutors.directExecutor())
        return result
    }

    private fun answer(code: Int): ListenableFuture<SessionResult> = Futures.immediateFuture(SessionResult(code))

    /**
     * Play pressed on an empty player (3G): the saved queue. Media3 plays it only when
     * [isForPlayback] (an explicit Play); otherwise it only reads it. Automatic restoring at service
     * start never plays (`QueuePersistence`).
     */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaItemsWithStartPosition> = queueGate.resumption(isForPlayback)

    private fun accessFor(session: MediaSession, controller: ControllerInfo): ControllerAccess =
        policy.accessFor(
            ControllerIdentity(
                isPlatformController = controller.controllerVersion == ControllerInfo.LEGACY_CONTROLLER_VERSION,
                uid = controller.uid,
                packageName = controller.packageName,
                isPackageNameVerified = controller.isPackageNameVerified,
                isMediaNotificationController = session.isMediaNotificationController(controller),
                isCar = session.isAutoCompanionController(controller) || session.isAutomotiveController(controller),
                isPackageOfUid = ownsPackage(controller.uid, controller.packageName),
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

        /** The above, and playing something from the saved library. */
        val CAR_COMMANDS: Player.Commands = TRANSPORT_COMMANDS.buildUpon().add(Player.COMMAND_SET_MEDIA_ITEM).build()

        val LIBRARY_COMMANDS: List<SessionCommand> = listOf(
            SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT,
            SessionCommand.COMMAND_CODE_LIBRARY_SUBSCRIBE,
            SessionCommand.COMMAND_CODE_LIBRARY_UNSUBSCRIBE,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_ITEM,
            SessionCommand.COMMAND_CODE_LIBRARY_SEARCH,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT,
        ).map(::SessionCommand)

        private operator fun SessionCommands.plus(more: List<SessionCommand>): SessionCommands =
            buildUpon().apply { more.forEach(::add) }.build()
    }
}
