package com.opentune.app.ui.feature.home

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opentune.app.R
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/**
 * Nothing played or starred yet, and no songs to discover: the question stands on a waterline, with
 * its reflection under it, then why there are no songs to show ([why], when known; Try again when
 * asking again could help) and one way on: Search, or with no music source turned on, the settings
 * for them ([onSources]), because Search would find nothing. [lead] is the room above the words.
 */
@Composable
internal fun EmptyHome(
    lead: Dp,
    why: DiscoveryGap?,
    onFindSong: () -> Unit,
    onSources: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
        why?.note()?.let { note ->
            Text(
                stringResource(note),
                style = OpenTuneType.Body,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = Space.Small).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Row(Modifier.padding(top = Space.XLarge), horizontalArrangement = Arrangement.spacedBy(Space.Medium), verticalAlignment = Alignment.CenterVertically) {
            if (why == DiscoveryGap.NO_SOURCE) {
                MainButton(stringResource(R.string.search_open_settings), onSources)
            } else {
                MainButton(stringResource(R.string.queue_find_song), onFindSong)
            }
            if (why == DiscoveryGap.OFFLINE || why == DiscoveryGap.FAILED) ChipButton(stringResource(R.string.search_try_again), onRetry)
        }
    }
}

private fun DiscoveryGap.note(): Int? = when (this) {
    DiscoveryGap.OFFLINE -> R.string.home_discover_offline
    DiscoveryGap.FAILED -> R.string.home_discover_failed
    DiscoveryGap.NO_SOURCE -> R.string.home_discover_no_source
    DiscoveryGap.NOTHING_FOUND -> null
}

/**
 * While the library hasn't answered: the shapes of a card and three rows, in hairline, so nothing
 * jumps when they come. No spinner.
 */
@Composable
internal fun HomeLoading(cardHeight: Dp, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val label = stringResource(R.string.home_loading)
    Column(modifier.fillMaxWidth().semantics { contentDescription = label }) {
        Box(
            Modifier
                .padding(start = Space.ScreenEdge, end = 72.dp)
                .fillMaxWidth()
                .height(cardHeight)
                .clip(RoundedCornerShape(Corner.Slab))
                .background(Brush.verticalGradient(0f to colors.hairline, 1f to colors.hairline.copy(alpha = 0.3f))),
        )
        repeat(LOADING_ROWS) {
            Row(Modifier.padding(start = Space.ScreenEdge, top = if (it == 0) 40.dp else Space.Large), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(Corner.Thumb)).background(colors.hairline))
                Box(Modifier.padding(start = Space.Medium).size(width = 140.dp, height = 12.dp).clip(CircleShape).background(colors.hairline))
            }
        }
    }
}

/** What has been played couldn't be read: one plain line, and Try again. */
@Composable
internal fun HomeFailed(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = Space.ScreenEdge)) {
        Text(
            stringResource(R.string.home_failed),
            style = OpenTuneType.Body,
            color = OpenTuneTheme.colors.text,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        ChipButton(stringResource(R.string.search_try_again), onRetry, Modifier.padding(top = Space.Large))
    }
}

private const val LOADING_ROWS = 3
private val EmptyHero = OpenTuneType.Hero.copy(fontSize = 44.sp, lineHeight = 46.sp)
private val Waterline = 2.dp
private const val REFLECTION_ALPHA = 0.34f
