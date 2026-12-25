package com.opentune.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import com.opentune.app.R

/** Every text style, colour and icon on one screen, for the capture test. Not part of the app. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoundationsSpecimen() {
    val colors = OpenTuneTheme.colors
    Column(
        modifier = Modifier.fillMaxSize().background(colors.field).padding(Space.ScreenEdge, Space.XLarge),
        verticalArrangement = Arrangement.spacedBy(Space.XSmall),
    ) {
        SongText("Stay for the Light", OpenTuneType.Hero, color = colors.text, maxLines = 2)
        SongText("Night Bus Home", OpenTuneType.Title, color = colors.text)
        SongText("Hold on to the morning", OpenTuneType.Lyric, color = colors.text)
        Text("Up next", style = OpenTuneType.Section, color = colors.text)
        Song("Slow Desert", "Idris")
        Song("तुम ही हो", "अरिजीत सिंह")
        Song("أغنية الحب", "فيروز")
        Song("千本桜", "黒うさP")
        Song("Nơi này có anh", "Sơn Tùng M-TP")
        SongText("तुम ही हो कृष्णा", OpenTuneType.Hero, color = colors.text)
        Text(
            "Couldn’t play Undertow. Playback stopped.",
            style = OpenTuneType.Body,
            color = colors.error,
        )
        Text("1:38   4:07   11:11", style = OpenTuneType.Label, color = colors.textSecondary)
        Row(Modifier.fillMaxWidth().height(Space.XLarge).clip(RoundedCornerShape(Corner.Thumb))) {
            listOf(colors.fieldDeep, colors.solid, colors.hairline, colors.light, colors.rimA, colors.rimB, colors.action, colors.error, colors.warning)
                .forEach { Box(Modifier.weight(1f).height(Space.XLarge).background(it)) }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Space.XLarge),
            verticalArrangement = Arrangement.spacedBy(Space.Medium),
        ) {
            ICONS.forEach { Icon(painterResource(it), null, Modifier.size(ControlSize.Icon), tint = colors.text) }
        }
    }
}

@Composable
private fun Song(title: String, artist: String) {
    Column(Modifier.fillMaxWidth()) {
        SongText(title, OpenTuneType.Song, color = OpenTuneTheme.colors.text)
        SongText(artist, OpenTuneType.Artist, color = OpenTuneTheme.colors.textSecondary)
    }
}

private val ICONS = listOf(
    R.drawable.ic_tab_home, R.drawable.ic_tab_settings, R.drawable.ic_search, R.drawable.ic_library_music,
    R.drawable.ic_settings, R.drawable.ic_close, R.drawable.ic_back, R.drawable.ic_forward,
    R.drawable.ic_collapse, R.drawable.ic_more, R.drawable.ic_star, R.drawable.ic_star_filled,
    R.drawable.ic_play, R.drawable.ic_pause, R.drawable.ic_skip_previous, R.drawable.ic_skip_next,
    R.drawable.ic_shuffle, R.drawable.ic_repeat, R.drawable.ic_repeat_one, R.drawable.ic_queue,
    R.drawable.ic_add_to_queue, R.drawable.ic_play_next, R.drawable.ic_clear_queue, R.drawable.ic_drag_handle,
    R.drawable.ic_move_up, R.drawable.ic_move_down, R.drawable.ic_history, R.drawable.ic_offline,
    R.drawable.ic_info, R.drawable.ic_device_phone, R.drawable.ic_device_headphones,
)
