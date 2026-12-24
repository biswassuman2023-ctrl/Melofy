package com.opentune.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.sound.PlayingFormat
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType

/** The playing song's real format, for its row in any list; gives null where nothing plays (previews). */
val LocalPlayingFormat = staticCompositionLocalOf<() -> PlayingFormat?> { { null } }

/** What is really heard of [songId], if it is the song that is loaded. */
@Composable
fun playingFormatOf(songId: SongId): PlayingFormat? = LocalPlayingFormat.current().takeIf { it?.songId == songId }

/**
 * The codec, in a fine outline, only while the sound itself is lossless. Compressed sound and what
 * isn't known yet get nothing. TalkBack hears the whole format.
 */
@Composable
internal fun FormatBadge(format: PlayingFormat?, modifier: Modifier = Modifier) {
    val codec = format?.takeIf { it.lossless }?.codec ?: return
    val colors = OpenTuneTheme.colors
    val whole = format.describe(LocalResources.current) ?: codec
    Text(
        text = codec,
        style = OpenTuneType.Tab,
        color = colors.text,
        maxLines = 1,
        modifier = modifier
            .border(1.dp, colors.solidEdge, BadgeShape)
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clearAndSetSemantics { contentDescription = whole },
    )
}

private val BadgeShape = RoundedCornerShape(6.dp)

@Preview
@Composable
private fun FormatBadgePreview() = OpenTuneTheme {
    FormatBadge(PlayingFormat(SongId("a"), "FLAC", lossless = true, bitrate = null, sampleRate = 96_000, bitDepth = 24))
}
