package com.opentune.app.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.opentune.app.R
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.light.AmbientBackground
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverWithWaterline
import com.opentune.app.ui.light.rememberAmbientLight
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** A made-up song for the specimens. */
class SpecimenSong(val title: String, val artist: String, val cover: String?)

/** A list of songs running under the dock. Not a screen of the app: steps 3 and 4 build those. */
@Composable
fun DockSpecimen(
    songs: List<SpecimenSong>,
    light: CoverLight?,
    list: LazyListState = rememberLazyListState(),
) {
    val colors = OpenTuneTheme.colors
    val backdrop = rememberLiveBackdrop()
    Box(Modifier.fillMaxSize()) {
        AmbientBackground(rememberAmbientLight(light), Modifier.fillMaxSize().liveBackdrop(backdrop)) {
            LazyColumn(state = list, contentPadding = PaddingValues(Space.ScreenEdge, 64.dp, Space.ScreenEdge, 180.dp)) {
                item { Text("Good evening", style = OpenTuneType.Hero, color = colors.text) }
                item {
                    Row(Modifier.padding(vertical = Space.XLarge), Arrangement.spacedBy(Space.Medium)) {
                        songs.take(2).forEach { song ->
                            GlassSlab(Modifier.size(150.dp)) { Artwork(song.cover, song.artist) }
                        }
                    }
                }
                items(60) { SongRow(songs[it % songs.size]) }
            }
        }
        GlassSurface(
            kind = GlassKind.FROST,
            shape = RoundedCornerShape(Corner.Dock),
            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp, 0.dp, 12.dp, 40.dp).fillMaxWidth().height(132.dp),
            backdrop = backdrop,
        ) { Dock(songs.first()) }
    }
}

@Composable
private fun Dock(song: SpecimenSong) = Column {
    Row(Modifier.height(66.dp).padding(start = 14.dp, end = 14.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Artwork(song.cover, song.artist, Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)))
        Names(song, Modifier.weight(1f))
        Icon(painterResource(R.drawable.ic_pause), null)
        Icon(painterResource(R.drawable.ic_skip_next), null)
    }
    ThinRod({ 0.42f }, Modifier.padding(horizontal = 24.dp))
    Row(Modifier.fillMaxWidth().height(56.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_home_filled), null)
        Icon(painterResource(R.drawable.ic_search), null, tint = OpenTuneTheme.colors.textSecondary)
        Icon(painterResource(R.drawable.ic_library_music), null, tint = OpenTuneTheme.colors.textSecondary)
    }
}

/** The cover and its reflection, with the seek bar and controls over them. */
@Composable
fun PlayerSpecimen(song: SpecimenSong, light: CoverLight?) {
    val colors = OpenTuneTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = min(maxWidth, maxHeight * 0.46f)
        CoverWithWaterline(
            light = rememberAmbientLight(light),
            coverSize = side,
            cover = { Artwork(song.cover, song.artist, Modifier.fillMaxSize()) },
            modifier = Modifier.fillMaxSize(),
        ) {
            GlassSurface(
                GlassKind.LENS,
                CircleShape,
                Modifier.padding(Space.GlassEdge, 44.dp).size(ControlSize.Touch),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_collapse), null) }
            GlassRod({ 0.42f }, Modifier.padding(top = side - 10.dp).padding(horizontal = Space.GlassEdge))
            Column(Modifier.padding(Space.ScreenEdge, side + 48.dp, Space.ScreenEdge, 0.dp)) {
                SongText(song.title, OpenTuneType.Title, color = colors.text)
                SongText(song.artist, OpenTuneType.Artist, color = colors.textSecondary)
            }
            Controls()
        }
    }
}

@Composable
private fun BoxScope.Controls() = GlassSurface(
    kind = GlassKind.FROST,
    shape = RoundedCornerShape(Corner.Panel),
    modifier = Modifier.align(Alignment.BottomCenter).padding(Space.GlassEdge, 0.dp, Space.GlassEdge, 40.dp).fillMaxWidth().height(196.dp),
) {
    Row(Modifier.fillMaxWidth().height(116.dp).padding(horizontal = Space.Large), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_shuffle), null)
        Icon(painterResource(R.drawable.ic_skip_previous), null, Modifier.size(ControlSize.TransportIcon))
        Box(Modifier.size(ControlSize.Play).background(OpenTuneTheme.colors.action, CircleShape), Alignment.Center) {
            Icon(painterResource(R.drawable.ic_pause), null, Modifier.size(ControlSize.TransportIcon), OpenTuneTheme.colors.onAction)
        }
        Icon(painterResource(R.drawable.ic_skip_next), null, Modifier.size(ControlSize.TransportIcon))
        Icon(painterResource(R.drawable.ic_repeat), null)
    }
    SongText(
        "Next: Hollow",
        OpenTuneType.Label,
        Modifier.align(Alignment.BottomCenter).padding(bottom = Space.XXLarge),
        OpenTuneTheme.colors.textSecondary,
    )
}

@Composable
private fun SongRow(song: SpecimenSong) =
    Row(Modifier.fillMaxWidth().height(ControlSize.Row), Arrangement.spacedBy(Space.Large), Alignment.CenterVertically) {
        Artwork(song.cover, song.artist, Modifier.size(52.dp).clip(RoundedCornerShape(Corner.Thumb)))
        Names(song)
    }

@Composable
private fun Names(song: SpecimenSong, modifier: Modifier = Modifier) = Column(modifier) {
    SongText(song.title, OpenTuneType.Song, color = OpenTuneTheme.colors.text)
    SongText(song.artist, OpenTuneType.Artist, color = OpenTuneTheme.colors.textSecondary)
}
