package com.opentune.app.ui.feature.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.CollectionCard
import com.opentune.app.domain.model.CollectionKind
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** An album, single or playlist: its cover, its name and whose it is. Pressed, it opens. */
@Composable
internal fun CollectionTile(card: CollectionCard, onOpen: () -> Unit, width: Dp, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val line = card.line()
    Column(
        modifier
            .width(width)
            .clickable(interactionSource = null, indication = TilePress, role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (card.kind == CollectionKind.PLAYLIST) SheetsBehind()
        Artwork(
            card.artwork?.url,
            card.title,
            Modifier.fillMaxWidth().aspectRatio(1f).clip(TileShape).border(1.dp, colors.hairline, TileShape),
        )
        SongText(card.title, OpenTuneType.Song, Modifier.padding(top = Space.Small), colors.text, maxLines = 2)
        line?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary) }
    }
}

/** Two sheets behind a playlist's cover, their edges showing above it: a collection, not one record. */
@Composable
private fun SheetsBehind() {
    val sheet = OpenTuneTheme.colors.text
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth(0.76f).height(3.dp).background(sheet.copy(alpha = 0.16f), SheetShape))
        Box(Modifier.fillMaxWidth(0.88f).height(4.dp).background(sheet.copy(alpha = 0.30f), SheetShape))
    }
}

/** "Single by …", "Album by …", or a playlist's own line. */
@Composable
internal fun CollectionCard.line(): String? {
    val by = subtitle
    return when (kind) {
        CollectionKind.PLAYLIST -> by
        CollectionKind.ALBUM -> by?.let { stringResource(R.string.browse_album_by, it) } ?: stringResource(R.string.browse_album)
        CollectionKind.SINGLE -> by?.let { stringResource(R.string.browse_single_by, it) } ?: stringResource(R.string.browse_single)
        CollectionKind.EP -> by?.let { stringResource(R.string.browse_ep_by, it) } ?: stringResource(R.string.browse_ep)
    }
}

/**
 * A music video, wide like the video, labelled as one. Pressing it plays its sound like any song
 * (Melofy has no video player); holding it, or More for TalkBack, opens the song's menu.
 */
@Composable
internal fun VideoTile(song: Song, onPlay: () -> Unit, onMore: () -> Unit, width: Dp, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val more = stringResource(R.string.search_more_for, song.title)
    val spoken = stringResource(R.string.browse_video_spoken, song.title, song.artistLine.orEmpty())
    Column(
        modifier
            .width(width)
            .combinedClickable(
                interactionSource = null,
                indication = TilePress,
                role = Role.Button,
                onClickLabel = stringResource(R.string.browse_video_play),
                onLongClick = onMore,
                onClick = onPlay,
            )
            .clearAndSetSemantics {
                contentDescription = spoken
                customActions = listOf(CustomAccessibilityAction(more) { onMore(); true })
            },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box {
            Artwork(
                song.artwork?.url,
                song.title,
                Modifier.fillMaxWidth().aspectRatio(VIDEO_SHAPE).clip(TileShape).border(1.dp, colors.hairline, TileShape),
            )
            Box(Modifier.matchParentSize().clip(TileShape).background(VideoShade))
            VideoBadge(Modifier.align(Alignment.TopStart).padding(Space.Small))
            PlayLens(Modifier.align(Alignment.BottomEnd).padding(Space.Small))
        }
        SongText(song.title, OpenTuneType.Song, Modifier.padding(top = Space.Small), colors.text, maxLines = 2)
        song.artistLine?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary) }
    }
}

/** "Video", on a dark pill over the picture, so it reads on any thumbnail. */
@Composable
private fun VideoBadge(modifier: Modifier = Modifier) = Row(
    modifier
        .clip(RoundedCornerShape(50))
        .background(Color.Black.copy(alpha = 0.62f))
        .padding(horizontal = Space.Small, vertical = 3.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(R.drawable.ic_video), null, Modifier.size(14.dp), tint = OnPicture)
    Text(stringResource(R.string.browse_video_label), style = OpenTuneType.Label, color = OnPicture)
}

/** A dark lens with a play sign on a video's picture. Only a sign: the whole tile plays it. */
@Composable
private fun PlayLens(modifier: Modifier = Modifier) = Box(
    modifier
        .size(36.dp)
        .background(Color.Black.copy(alpha = 0.52f), CircleShape)
        .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape),
    contentAlignment = Alignment.Center,
) {
    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(16.dp), tint = OnPicture)
}

private const val VIDEO_SHAPE = 16f / 9f
private val SheetShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
private val VideoShade = Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.38f))
