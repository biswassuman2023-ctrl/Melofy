package com.opentune.app.ui.feature.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.opentune.app.domain.model.CollectionCard
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/**
 * Explore's first new release, large: its own cover from edge to edge, its words on the cover's
 * darkened foot. Pressed, it opens like any other.
 */
@Composable
internal fun LeadRelease(card: CollectionCard, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val largeText = LocalDensity.current.fontScale > LARGE_TEXT
    Box(
        modifier
            .leadSize()
            .clip(LeadShape)
            .clickable(interactionSource = null, indication = LeadPress, role = Role.Button, onClick = onOpen),
    ) {
        Artwork(card.artwork?.url, card.title, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(if (largeText) TallScrim else LeadScrim).border(1.dp, LeadEdge, LeadShape))
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            SongText(card.title, OpenTuneType.TopResult, color = OnPicture, maxLines = 2)
            card.line()?.let { SongText(it, OpenTuneType.TopArtist, color = OnPicture.copy(alpha = 0.9f)) }
        }
    }
}

/** Where the large release will be, while it loads. The row below it says "Loading". */
@Composable
internal fun LeadLoading(modifier: Modifier = Modifier) = Box(modifier.leadSize().background(OpenTuneTheme.colors.hairline, LeadShape))

/** Wide like a cinema still; taller for large text, and never as wide as a wide window. */
@Composable
private fun Modifier.leadSize(): Modifier {
    val shape = if (LocalDensity.current.fontScale > LARGE_TEXT) 1.15f else 1.6f
    val most = if (windowIsTurned()) LeadMostTurned else LeadMost
    return padding(horizontal = Space.ScreenEdge).widthIn(max = most).fillMaxWidth().aspectRatio(shape)
}

/** The window is wider than it is tall. */
@Composable
internal fun windowIsTurned(): Boolean = LocalWindowInfo.current.containerSize.let { it.width > it.height }

private val LeadShape = RoundedCornerShape(Corner.Slab)
private val LeadPress = PressIndication(LeadShape, shrinks = true)
private val LeadMost = 440.dp
private val LeadMostTurned = 360.dp

/** Dark enough under the words that white keeps 4.5:1 over a white cover. */
private val LeadScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.04f),
    0.22f to Color.Black.copy(alpha = 0.12f),
    0.46f to Color.Black.copy(alpha = 0.58f),
    1f to Color.Black.copy(alpha = 0.86f),
)

/** The same for large text, whose words reach higher. */
private val TallScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.40f),
    0.2f to Color.Black.copy(alpha = 0.58f),
    1f to Color.Black.copy(alpha = 0.86f),
)
private val LeadEdge = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.30f),
    0.45f to Color.White.copy(alpha = 0.06f),
    1f to Color.White.copy(alpha = 0.04f),
)
