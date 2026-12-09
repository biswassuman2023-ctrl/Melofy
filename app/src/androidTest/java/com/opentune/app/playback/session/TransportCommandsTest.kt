package com.opentune.app.playback.session

import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

/** D-3F-3: controllers other than Melofy's own may only use transport commands. */
@RunWith(AndroidJUnit4::class)
class TransportCommandsTest {

    private val commands = OpenTuneSessionCallback.TRANSPORT_COMMANDS

    @Test
    fun transportOnlyControllersCanPlayPauseSeekAndSkip() {
        listOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE,
        ).forEach { assertTrue("missing $it", commands.contains(it)) }
    }

    @Test
    fun transportOnlyControllersCannotChangeTheQueueShuffleRepeatOrJumpToAnItem() {
        listOf(
            Player.COMMAND_CHANGE_MEDIA_ITEMS,
            Player.COMMAND_SET_MEDIA_ITEM,
            Player.COMMAND_SET_SHUFFLE_MODE,
            Player.COMMAND_SET_REPEAT_MODE,
            Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SET_PLAYLIST_METADATA,
            Player.COMMAND_RELEASE,
        ).forEach { assertFalse("allowed $it", commands.contains(it)) }
    }
}
