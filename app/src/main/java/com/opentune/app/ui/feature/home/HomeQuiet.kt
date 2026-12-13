package com.opentune.app.ui.feature.home

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opentune.app.R
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.glass.GlassSlab
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** Up to three covers as glass slabs, leaning a little and overlapping, the next song in front. */
@Composable
internal fun UpNextSlabs(covers: List<HomeSong>, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(SlabRow).clearAndSetSemantics { }) {
        covers.take(SLABS.size).withIndex().reversed().forEach { (index, song) ->
            val slab = SLABS[index]
            GlassSlab(
                Modifier
                    .offset(x = slab.x, y = slab.y)
                    .size(slab.size)
                    .graphicsLayer { rotationZ = if (TurnsCleanly) slab.turn else 0f },
            ) {
                Box(Modifier.fillMaxSize()) {
                    Artwork(song.coverUrl, song.artist ?: song.title, Modifier.matchParentSize())
                    if (slab.dim > 0f) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = slab.dim)))
                }
            }
        }
    }
}

private class Slab(val x: Dp, val y: Dp, val size: Dp, val turn: Float, val dim: Float)

private val SLABS = listOf(
    Slab(0.dp, 0.dp, 132.dp, -3f, 0f),
    Slab(96.dp, 7.dp, 116.dp, 2f, 0.13f),
    Slab(164.dp, 14.dp, 100.dp, 5f, 0.26f),
)
private val SlabRow = 150.dp

/**
 * Before Android 9 a turned slab's shadow is not clipped where it should be and shows as a pale
 * box behind the slabs (seen on the Android 8 emulator), so there they lie straight.
 */
private val TurnsCleanly = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

/**
 * Nothing queued: the question stands on a waterline, with its reflection under it, and one way on.
 * [lead] is the room above the words.
 */
@Composable
internal fun EmptyHome(lead: Dp, onFindSong: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val words = stringResource(R.string.home_empty_title)
    Column(modifier.fillMaxWidth().padding(horizontal = Space.ScreenEdge)) {
        Text(
            words,
            style = EmptyHero,
            color = colors.text,
            modifier = Modifier.padding(top = lead).semantics { heading() },
        )
        Box(
            Modifier
                .padding(top = Space.Medium)
                .fillMaxWidth()
                .height(Waterline)
                .clip(CircleShape)
                .background(colors.hairline),
        )
        Text(
            words,
            style = EmptyHero,
            color = colors.text,
            maxLines = 2,
            modifier = Modifier
                .padding(top = Space.Small)
                .graphicsLayer {
                    scaleY = -1f
                    alpha = REFLECTION_ALPHA
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(5.dp) else Modifier)
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black), blendMode = BlendMode.DstIn)
                }
                .clearAndSetSemantics { },
        )
        MainButton(stringResource(R.string.queue_find_song), onFindSong, Modifier.padding(top = Space.XLarge))
    }
}

/** While playback hasn't answered: the space a cover will take, so nothing jumps when it comes. */
@Composable
internal fun LoadingCover(height: Dp, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val label = stringResource(R.string.home_loading)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(Brush.verticalGradient(0f to colors.hairline, 1f to Color.Transparent))
            .semantics { contentDescription = label },
    )
}

private val EmptyHero = OpenTuneType.Hero.copy(fontSize = 44.sp, lineHeight = 46.sp)
private val Waterline = 2.dp
private const val REFLECTION_ALPHA = 0.34f
