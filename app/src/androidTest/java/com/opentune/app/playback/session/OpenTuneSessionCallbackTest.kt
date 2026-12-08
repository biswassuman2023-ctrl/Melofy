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
        assertTrue(result.availableSessionCommands.commands.isEmpty())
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

    private inline fun <reified E : Throwable> assertFailsWith(crossinline call: () -> com.google.common.util.concurrent.ListenableFuture<*>) {
        try {
            onMain { call() }.get(5, TimeUnit.SECONDS)
            throw AssertionError("expected ${E::class.simpleName}")
        } catch (failure: ExecutionException) {
            assertTrue("got ${failure.cause}", failure.cause is E)
        }
    }
}
