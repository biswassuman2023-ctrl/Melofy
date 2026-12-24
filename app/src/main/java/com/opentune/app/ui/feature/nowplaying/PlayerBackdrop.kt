package com.opentune.app.ui.feature.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.feature.player.PlayingFrom
import com.opentune.app.ui.light.AmbientBackground
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.rememberAmbientLight
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/**
 * The cover's light over the whole player, and the cover itself across the top, full width, fading
 * into that light over its lower part. [coverShown] (0 to 1) lets the queue take its place;
 * [topShade] darkens its top, for the status bar and the handle. [content] lies over both.
 */
@Composable
internal fun CoverBackdrop(
    light: CoverLight?,
    coverUrl: String?,
    name: String,
    coverHeight: Dp,
    coverShown: () -> Float,
    topShade: () -> Float,
    modifier: Modifier = Modifier,
    coverWidth: Dp? = null,
    /** Beside the controls (turned on its side) the cover also fades out towards its end edge. */
    fadesToEnd: Boolean = false,
    /** Darkens the light behind the status bar too, where the cover doesn't reach across the window. */
    shadesStatusBar: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    AmbientBackground(rememberAmbientLight(light), modifier) {
        // Behind the cover, so where the cover is, only its own shade is seen.
        if (shadesStatusBar) StatusBarShade { topShade() * coverShown() }
        Box(
            Modifier
                .then(if (coverWidth != null) Modifier.size(coverWidth, coverHeight) else Modifier.fillMaxWidth().height(coverHeight))
                .graphicsLayer {
                    alpha = coverShown().coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    // Before the fades, so the shade fades out with the cover and leaves no edge of its own.
                    drawRect(Brush.verticalGradient(*TopShade, endY = TopShadeDepth.toPx()), alpha = topShade().coerceIn(0f, 1f))
                    // The lower part fades into the light, so the song's name below reads on it.
                    drawRect(Brush.verticalGradient(FADE_FROM to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                    if (fadesToEnd) {
                        val toEnd = Brush.horizontalGradient(SIDE_FADE_FROM to Color.Black, 1f to Color.Transparent)
                        val toStart = Brush.horizontalGradient(0f to Color.Transparent, 1f - SIDE_FADE_FROM to Color.Black)
                        drawRect(if (layoutDirection == LayoutDirection.Rtl) toStart else toEnd, blendMode = BlendMode.DstIn)
                    }
                }
                .clearAndSetSemantics { },
        ) {
            Artwork(coverUrl, name, Modifier.fillMaxSize())
        }
        content()
    }
}

/**
 * The status bar has one colour of icons for the whole window: white, over the darkened cover. This
 * carries that shade across the pale light beside it, and fades out under the bar.
 */
@Composable
private fun StatusBarShade(shown: () -> Float) {
    val bar = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    if (bar == 0.dp) return
    val depth = bar + StatusShadeFade
    val shade = Brush.verticalGradient(
        0f to Color.Black.copy(alpha = STATUS_SHADE),
        bar / depth to Color.Black.copy(alpha = STATUS_SHADE_FOOT),
        (bar + StatusShadeFade / 3) / depth to Color.Black.copy(alpha = STATUS_SHADE_FOOT * 0.45f),
        1f to Color.Transparent,
    )
    Spacer(Modifier.fillMaxWidth().height(depth).drawBehind { drawRect(shade, alpha = shown().coerceIn(0f, 1f)) })
}

/**
 * The top of the player: a handle that closes it (pressed, or the whole player pulled down), and
 * under it where the songs were started from, when that is known.
 */
@Composable
internal fun PlayerTop(onClose: () -> Unit, from: PlayingFrom?, overCover: Boolean, showsOrigin: Boolean) {
    val colors = OpenTuneTheme.colors
    val ink = if (overCover) OnCover else colors.textSecondary
    val close = stringResource(R.string.player_close)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(HandleTouch.width, HandleTouch.height)
                .clickable(interactionSource = null, indication = HandlePress, role = Role.Button, onClick = onClose)
                .clearAndSetSemantics {
                    contentDescription = close
                    role = Role.Button
                    onClick { onClose(); true }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(HandleWidth, HandleHeight).background(ink.copy(alpha = HANDLE_ALPHA), CircleShape))
        }
        val words = from?.let { stringResource(R.string.playing_from, it.words()) }
        // Its room is kept even when it says nothing, so nothing below it moves.
        Box(Modifier.heightIn(min = OriginHeight).padding(horizontal = Space.XLarge), contentAlignment = Alignment.TopCenter) {
            if (showsOrigin && words != null) {
                // On the cover the words lie on a dark pill of their own: a cover can be white just there.
                val behind = if (overCover) Modifier.background(OriginPill, CircleShape) else Modifier
                SongText(words, OpenTuneType.PlayerSmall, behind.padding(horizontal = 10.dp, vertical = 4.dp), ink)
            }
        }
    }
}

@Composable
private fun PlayingFrom.words(): String = when (this) {
    PlayingFrom.Home -> stringResource(R.string.playing_from_home)
    PlayingFrom.Search -> stringResource(R.string.playing_from_search)
    PlayingFrom.Favourites -> stringResource(R.string.playing_from_favourites)
    PlayingFrom.RecentlyPlayed -> stringResource(R.string.playing_from_recently_played)
    PlayingFrom.Downloads -> stringResource(R.string.playing_from_downloads)
    PlayingFrom.MusicServer -> stringResource(R.string.playing_from_server)
    PlayingFrom.Explore -> stringResource(R.string.playing_from_explore)
    is PlayingFrom.Playlist -> name
}

private class TouchSize(val width: Dp, val height: Dp)

private val HandleTouch = TouchSize(96.dp, 48.dp)
private val HandleWidth = 36.dp
private val HandleHeight = 5.dp
private val HandlePress = PressIndication(RoundedCornerShape(16.dp), shrinks = false)
private val OriginHeight = 23.dp
private const val HANDLE_ALPHA = 0.7f

/** The words over the darkened top of the cover are white in both themes. */
private val OnCover = Color.White.copy(alpha = 0.86f)

/** Dark enough that those words keep 4.5:1 even over a white cover. */
private val OriginPill = Color.Black.copy(alpha = 0.6f)

/** Where the cover starts to fade, as a share of its height. */
private const val FADE_FROM = 0.58f

/** Where a cover beside the controls starts to fade towards them, as a share of its width. */
private const val SIDE_FADE_FROM = 0.62f

/** Darkens the top of the cover, for the status bar and the handle over it. */
private val TopShade = arrayOf(
    0f to Color.Black.copy(alpha = 0.5f),
    0.6f to Color.Black.copy(alpha = 0.22f),
    1f to Color.Transparent,
)
private val TopShadeDepth = 140.dp

/** Dark enough for 3:1 behind white icons over white light, and soft where it ends. */
private const val STATUS_SHADE = 0.48f
private const val STATUS_SHADE_FOOT = 0.4f
private val StatusShadeFade = 32.dp
