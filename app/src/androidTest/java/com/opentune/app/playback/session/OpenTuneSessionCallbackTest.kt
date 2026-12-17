package com.opentune.app.playback.session

import android.os.Bundle
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.source.SongUri
import com.opentune.app.playback.testing.ServiceTestHarness.context
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import com.opentune.app.playback.testing.ServiceTestHarness.waitUntil
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The session callback on a real (local) session; no service involved. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class OpenTuneSessionCallbackTest {

    private val callback = OpenTuneSessionCallback(ControllerAccessPolicy(Process.myUid(), context.packageName))
    private lateinit var session: MediaSession

    private val songItem = MediaItem.Builder()
        .setMediaId("song-a")
        .setUri(SongUri(SongId("song-a"), listOf(ProviderRef(ProviderId("test"), "1"))).toUriString())
        .build()

    @Before
    fun setUp() = onMain {
        session = MediaSession.Builder(context, ExoPlayer.Builder(context).build())
            .setId("callback-test")
            .setCallback(callback)
            .build()
    }

    @After
    fun tearDown() = onMain {
        session.player.release()
        session.release()
    }

    private fun controller(
        packageName: String = context.packageName,
        uid: Int = Process.myUid(),
        libraryVersion: Int = 1_011_001,
        trusted: Boolean = false,
        verified: Boolean = true,
    ): ControllerInfo = ControllerInfo.createTestOnlyControllerInfo(
        packageName, /* pid = */ 0, uid, libraryVersion, /* interfaceVersion = */ 1, trusted, Bundle.EMPTY, verified,
    )

    private fun commandsFor(controller: ControllerInfo) = onMain { callback.onConnect(session, controller) }

    @Test
    fun ownVerifiedControllerGetsAllPlayerCommands() {
        val result = commandsFor(controller())

        assertTrue(result.isAccepted)
        assertTrue(result.availablePlayerCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        assertTrue(result.availablePlayerCommands.contains(Player.COMMAND_SET_MEDIA_ITEM))
        assertEquals(QueueEditCommands.available, result.availableSessionCommands)
    }

    @Test
    fun trustedOtherAppStillGetsTransportOnly() {
        val result = commandsFor(controller(packageName = "com.android.systemui", uid = 10_999, trusted = true))

        assertTrue(result.isAccepted)
        assertEquals(OpenTuneSessionCallback.TRANSPORT_COMMANDS, result.availablePlayerCommands)
        assertFalse(result.availablePlayerCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        assertFalse(result.availablePlayerCommands.contains(Player.COMMAND_SET_MEDIA_ITEM))
        assertTrue(result.availableSessionCommands.commands.isEmpty())
    }

    @Test
    fun platformControllerInOwnProcessGetsTransportOnly() {
        val result = commandsFor(controller(libraryVersion = ControllerInfo.LEGACY_CONTROLLER_VERSION))

        assertEquals(OpenTuneSessionCallback.TRANSPORT_COMMANDS, result.availablePlayerCommands)
    }

    @Test
    fun unverifiedPackageNameGetsTransportOnly() {
        assertEquals(OpenTuneSessionCallback.TRANSPORT_COMMANDS, commandsFor(controller(verified = false)).availablePlayerCommands)
    }

    @Test
    fun ownControllerCanAddSongItems() {
        val added = onMain { callback.onAddMediaItems(session, controller(), listOf(songItem)) }.get(5, TimeUnit.SECONDS)

        assertEquals(listOf(songItem), added)
    }

    @Test
    fun nonSongItemsAreRejectedEvenForOwnController() {
        val urlItem = MediaItem.Builder().setMediaId("x").setUri("https://example.com/a.mp3").build()
        val mismatched = songItem.buildUpon().setMediaId("another-song").build()

        listOf(urlItem, mismatched, MediaItem.Builder().setMediaId("song-a").build()).forEach { item ->
            assertFailsWith<UnsupportedOperationException> { callback.onAddMediaItems(session, controller(), listOf(item)) }
        }
    }

    @Test
    fun otherControllersCannotAddItemsEvenIfCommandsWereBypassed() {
        assertFailsWith<SecurityException> {
            callback.onAddMediaItems(session, controller(packageName = "com.example", uid = 10_999, trusted = true), listOf(songItem))
        }
    }

    @Test
    fun platformControllerCanPlayButCannotSetItems() {
        val platformController = onMain {
            android.media.session.MediaController(context, session.platformToken)
        }

        onMain { platformController.transportControls.playFromUri(android.net.Uri.parse("https://example.com/a.mp3"), null) }
        onMain { platformController.transportControls.play() }

        assertTrue(waitUntil(5_000) { onMain { session.player.playWhenReady } })
        assertEquals(0, onMain { session.player.mediaItemCount })
    }

    @Test
    fun aCarMayBrowseAndChooseButNotAddOrEdit() {
        val gearhead = "com.google.android.projection.gearhead"
        val believing = OpenTuneSessionCallback(ControllerAccessPolicy(Process.myUid(), context.packageName), ownsPackage = { uid, _ -> uid == 10_777 })
        val car = controller(packageName = gearhead, uid = 10_777, libraryVersion = ControllerInfo.LEGACY_CONTROLLER_VERSION)
        val result = onMain { believing.onConnect(session, car) }
        assertEquals(OpenTuneSessionCallback.CAR_COMMANDS, result.availablePlayerCommands)
        assertFalse(result.availablePlayerCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        OpenTuneSessionCallback.LIBRARY_COMMANDS.forEach { assertTrue(result.availableSessionCommands.contains(it)) }
        assertEquals(OpenTuneSessionCallback.LIBRARY_COMMANDS.size, result.availableSessionCommands.commands.size)
        assertFailsWith<SecurityException> { believing.onAddMediaItems(session, car, listOf(songItem)) }
        assertFailsWith<SecurityException> { believing.onSetMediaItems(session, car, listOf(songItem), 0, 0) }

        val pretender = controller(packageName = gearhead, uid = 10_778, trusted = true)
        assertEquals(OpenTuneSessionCallback.TRANSPORT_COMMANDS, onMain { believing.onConnect(session, pretender) }.availablePlayerCommands)
        assertFailsWith<SecurityException> { believing.onSetMediaItems(session, pretender, listOf(MediaItem.Builder().setMediaId("favourites/a").build()), 0, 0) }
    }

    @Test
    fun ownControllerEditsTheQueueBySongId() {
        setQueue("a", "b", "c", "d")

        assertEquals(SessionResult.RESULT_SUCCESS, edit(QueueEdit.Remove(SongId("b"))))
        assertEquals(SessionResult.RESULT_SUCCESS, edit(QueueEdit.Move(SongId("d"), after = null)))
        assertEquals(SessionResult.RESULT_SUCCESS, edit(QueueEdit.Move(SongId("a"), after = SongId("c"))))
        assertEquals(listOf("d", "c", "a"), queue())

        assertEquals(SessionError.ERROR_BAD_VALUE, edit(QueueEdit.Remove(SongId("b"))))
        assertEquals(SessionError.ERROR_BAD_VALUE, edit(QueueEdit.Move(SongId("a"), after = SongId("b"))))
        assertEquals(listOf("d", "c", "a"), queue())
    }

    @Test
    fun otherControllersCannotEditTheQueueEvenIfCommandsWereBypassed() {
        setQueue("a", "b")

        listOf(
            controller(packageName = "com.example", uid = 10_999, trusted = true),
            controller(verified = false),
            controller(libraryVersion = ControllerInfo.LEGACY_CONTROLLER_VERSION),
        ).forEach { assertEquals(SessionError.ERROR_PERMISSION_DENIED, edit(QueueEdit.Remove(SongId("a")), it)) }
        assertEquals(listOf("a", "b"), queue())
    }

    @Test
    fun malformedQueueEditsChangeNothing() {
        setQueue("a", "b")
        val remove = QueueEditCommands.commandFor(QueueEdit.Remove(SongId("a")))
        val move = QueueEditCommands.commandFor(QueueEdit.Move(SongId("a"), null))
        val onlySong = Bundle().apply { putString("songId", "b") }

        assertEquals(SessionError.ERROR_NOT_SUPPORTED, send(remove, Bundle.EMPTY))
        assertEquals(SessionError.ERROR_NOT_SUPPORTED, send(remove, Bundle().apply { putString("songId", " ") }))
        assertEquals("a move that names no place", SessionError.ERROR_NOT_SUPPORTED, send(move, onlySong))
        assertEquals(SessionError.ERROR_NOT_SUPPORTED, send(SessionCommand("unknown", Bundle.EMPTY), onlySong))
        assertEquals(listOf("a", "b"), queue())
    }

    @Test
    fun onlySongItemsCanBeAddedByAnEdit() {
        setQueue("a")
        val urlItem = MediaItem.Builder().setMediaId("x").setUri("https://example.com/a.mp3").build()
        val mismatched = songItem.buildUpon().setMediaId("another-song").build()

        AddPlace.entries.forEach { place ->
            listOf(urlItem, mismatched).forEach {
                assertEquals(SessionError.ERROR_NOT_SUPPORTED, edit(QueueEdit.Add(place, listOf(songItem, it))))
            }
        }
        assertEquals(SessionError.ERROR_NOT_SUPPORTED, edit(QueueEdit.Add(AddPlace.END, emptyList())))
        val stranger = controller(packageName = "com.example", uid = 10_999, trusted = true)
        assertEquals(SessionError.ERROR_PERMISSION_DENIED, edit(QueueEdit.Add(AddPlace.PLAY_NOW, listOf(songItem)), stranger))
        assertEquals(listOf("a"), queue())

        assertEquals(SessionResult.RESULT_SUCCESS, edit(QueueEdit.Add(AddPlace.END, listOf(songItem))))
        assertEquals(listOf("a", "song-a"), queue())
        assertEquals(songItem.localConfiguration?.uri, onMain { session.player.getMediaItemAt(1).localConfiguration?.uri })
    }

    private fun setQueue(vararg ids: String) = onMain {
        session.player.setMediaItems(ids.map { MediaItem.Builder().setMediaId(it).setUri("https://cdn.test/$it").build() })
    }

    private fun queue() = onMain { (0 until session.player.mediaItemCount).map { session.player.getMediaItemAt(it).mediaId } }

    private fun edit(edit: QueueEdit, from: ControllerInfo = controller()) =
        send(QueueEditCommands.commandFor(edit), QueueEditCommands.argsFor(edit), from)

    private fun send(command: SessionCommand, args: Bundle, from: ControllerInfo = controller()): Int =
        onMain { callback.onCustomCommand(session, from, command, args) }.get(5, TimeUnit.SECONDS).resultCode

    private inline fun <reified E : Throwable> assertFailsWith(crossinline call: () -> com.google.common.util.concurrent.ListenableFuture<*>) {
        try {
            onMain { call() }.get(5, TimeUnit.SECONDS)
            throw AssertionError("expected ${E::class.simpleName}")
        } catch (failure: ExecutionException) {
            assertTrue("got ${failure.cause}", failure.cause is E)
        }
    }
}
