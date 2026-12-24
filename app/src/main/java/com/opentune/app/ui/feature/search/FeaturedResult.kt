package com.opentune.app.ui.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.domain.model.isOnOwnServer
import com.opentune.app.ui.components.Anchor
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.FormatBadge
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.components.boundsOnScreen
import com.opentune.app.ui.components.playingFormatOf
import com.opentune.app.ui.components.songLength
import com.opentune.app.ui.glass.GlassSlab
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.ambientTone
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.InCoverColours
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space
import kotlin.math.roundToInt

/**
 * The best song found, set apart as the one object Search is lit by: its cover in a slab of glass
 * whose edge takes the cover's own colours, with a lit top edge and, below it, the cover's light
 * reflected as on still water (the player's waterline). The words rest on the slab's lower edge
 * with a Play of their own, in the cover's colours. With large text the words move under the
 * cover. Pressing anywhere plays it, so TalkBack hears the whole as one Play, with More as an
 * action. The cover's light on the rest of the screen is drawn by [CoverWash].
 */
@Composable
internal fun FeaturedResult(song: Song, light: TopLight?, actions: ResultActions) {
    val ownLight = light?.takeIf { it.coverUrl == song.artwork?.url }?.light
    val more = stringResource(R.string.search_more_for, song.title)
    val largeText = LocalDensity.current.fontScale >= LARGE_TEXT
    val anchor = remember { Anchor() }
    val whole = Modifier
        .fillMaxWidth()
        .onGloballyPositioned { anchor.bounds = it.boundsOnScreen() }
        .clickable(
            interactionSource = null,
            indication = FeaturedPress,
            onClickLabel = stringResource(R.string.search_play),
            role = Role.Button,
            onClick = { actions.onPlay(song) },
        )
        .semantics { customActions = listOf(CustomAccessibilityAction(more) { actions.onMore(song, anchor.bounds); true }) }
        .padding(top = Space.Small, bottom = Space.Small + ReflectionDepth)
    val onMore = { actions.onMore(song, anchor.bounds) }
    if (largeText) {
        Column(whole, verticalArrangement = Arrangement.spacedBy(Space.XLarge + ReflectionDepth)) {
            CoverInItsLight(song, ownLight)
            Words(song, more, actions, onMore, ownLight, Modifier.fillMaxWidth(), titleLines = 4)
        }
    } else {
        Row(whole, horizontalArrangement = Arrangement.spacedBy(WordsGap)) {
            CoverInItsLight(song, ownLight)
            Words(song, more, actions, onMore, ownLight, Modifier.weight(1f).heightIn(min = SlabSize), titleLines = 3)
        }
    }
}

@Composable
private fun CoverInItsLight(song: Song, light: CoverLight?) {
    val colors = OpenTuneTheme.colors
    val glass = !OpenTuneTheme.effects.solidPanels
    val reflection = remember(light) { light?.let { it.picture.fadedBy(upsideDown = true, alpha = ::reflectionAlpha) } }
    InCoverColours(light?.colours) {
        val glow = OpenTuneTheme.colors.light.copy(alpha = if (colors.isDark) GLOW_DARK else GLOW_LIGHT)
        GlassSlab(
            Modifier
                .size(SlabSize)
                .drawBehind { if (glass && light != null) drawGlow(glow) }
                .drawWithContent {
                    drawContent()
                    if (glass) {
                        drawLitEdge()
                        if (light != null && reflection != null) drawReflection(light, reflection, colors)
                    }
                },
        ) {
            Artwork(song.artwork?.url, song.artistLine ?: song.title, Modifier.fillMaxSize())
        }
    }
}

/** Title, artist and length, then Play and More, resting on the bottom of [modifier]'s space. */
@Composable
private fun Words(
    song: Song,
    more: String,
    actions: ResultActions,
    onMore: () -> Unit,
    light: CoverLight?,
    modifier: Modifier,
    titleLines: Int,
) {
    val colors = OpenTuneTheme.colors
    Column(modifier, verticalArrangement = Arrangement.Bottom) {
        SongText(song.title, OpenTuneType.TopResult, color = colors.text, maxLines = titleLines)
        song.artistLine?.let {
            Spacer(Modifier.height(Space.Small))
            SongText(it, OpenTuneType.TopArtist, color = colors.textSecondary)
        }
        val ownServer = if (song.isOnOwnServer) stringResource(R.string.song_on_own_server) else null
        listOfNotNull(song.duration.songLength(), ownServer).takeIf { it.isNotEmpty() }?.let {
            Spacer(Modifier.height(2.dp))
            Text(it.joinToString("  "), style = OpenTuneType.Label, color = colors.textSecondary)
        }
        playingFormatOf(song.id)?.takeIf { it.lossless }?.let { FormatBadge(it, Modifier.padding(top = Space.Small)) }
        Spacer(Modifier.height(Space.Large))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.Small)) {
            InCoverColours(light?.colours) { PlayDisc { actions.onPlay(song) } }
            RoundButton(R.drawable.ic_more, more, onMore, tint = colors.textSecondary)
        }
    }
}

/**
 * The one solid button in Search's results, in the cover's own colours, with a soft contact
 * shadow in the light theme (in the dark one a shadow would read as a glow). TalkBack skips it:
 * the whole result already plays when pressed, so it would only be heard twice.
 */
@Composable
private fun PlayDisc(onPlay: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val lifted = if (colors.isDark) Modifier else Modifier.shadow(DiscShadow, CircleShape, ambientColor = colors.shade, spotColor = colors.shade)
    Box(
        modifier = Modifier
            .size(ControlSize.Touch)
            .then(lifted)
            .background(colors.action, CircleShape)
            .clickable(interactionSource = null, indication = DiscPress, onClick = onPlay)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_play), null, Modifier.size(PlayIcon).offset(x = 1.dp), tint = colors.onAction)
    }
}

/**
 * The cover's own light colour glowing out from behind the slab, a little below its middle, and
 * gone a short way past its edges, so it lights the space round the cover, not the words.
 */
private fun DrawScope.drawGlow(colour: Color) {
    val centre = Offset(size.width / 2, size.height / 2 + GlowDrop.toPx())
    val radius = size.width / 2 + GlowReach.toPx()
    drawCircle(
        brush = Brush.radialGradient(
            0f to colour,
            0.55f to colour.copy(alpha = colour.alpha * 0.55f),
            1f to Color.Transparent,
            center = centre,
            radius = radius,
        ),
        radius = radius,
        center = centre,
    )
}

/** Light catching the slab's top edge: brightest at the top left, gone by the middle of the sides. */
private fun DrawScope.drawLitEdge() {
    val width = LitEdge.toPx()
    val radius = Corner.Slab.toPx() - width / 2
    drawRoundRect(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = LIT_EDGE),
            0.45f to Color.White.copy(alpha = 0f),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        topLeft = Offset(width / 2, width / 2),
        size = Size(size.width - width, size.height - width),
        cornerRadius = CornerRadius(radius),
        style = Stroke(width),
    )
}

/**
 * The cover's light, upside down beneath the slab as on still water, fading within
 * [ReflectionDepth]. Toned like the shell's light, so it never glares or makes a hole.
 */
private fun DrawScope.drawReflection(light: CoverLight, reflection: ImageBitmap, colors: OpenTuneColors) {
    val tone = ColorFilter.colorMatrix(ambientTone(light.brightest, light.darkest, colors.isDark, REFLECTION_SATURATION))
    val gap = ReflectionGap.toPx()
    drawImage(
        image = reflection,
        dstOffset = IntOffset(0, (size.height + gap).roundToInt()),
        dstSize = IntSize(size.width.roundToInt(), ReflectionDepth.toPx().roundToInt()),
        colorFilter = tone,
    )
}

/**
 * How much of the reflection shows: strongest just under the middle of the slab, gone at its
 * sides and at the bottom, so it pools like light on a surface rather than drawing a band.
 */
private fun reflectionAlpha(x: Float, y: Float): Float {
    val across = 1f - (2f * x - 1f).let { it * it }
    val down = (1f - y).let { it * it }
    return REFLECTION * across * down
}

internal val SlabSize = 176.dp
private val WordsGap = 20.dp
private val PlayIcon = 22.dp
private val DiscShadow = 10.dp
private val LitEdge = 1.5.dp
private val ReflectionGap = 6.dp
private val GlowDrop = 14.dp
private val GlowReach = 64.dp
private val ReflectionDepth = 36.dp
private val FeaturedPress = PressIndication(RoundedCornerShape(Corner.Panel))
private val DiscPress = PressIndication(CircleShape, shrinks = true)

/** From this text size on, the words go under the cover. */
private const val LARGE_TEXT = 1.3f
private const val LIT_EDGE = 0.55f
private const val REFLECTION = 0.75f
private const val GLOW_DARK = 0.75f
private const val GLOW_LIGHT = 0.5f
private const val REFLECTION_SATURATION = 1.15f
