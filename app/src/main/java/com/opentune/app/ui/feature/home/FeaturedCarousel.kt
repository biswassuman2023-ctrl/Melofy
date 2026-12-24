package com.opentune.app.ui.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** What the carousel can be asked to do with its songs. */
internal class CarouselActions(
    val onPlay: (Song) -> Unit,
    val onShuffle: (Song) -> Unit,
    val onMore: (Song) -> Unit,
    /** The card in view shows this cover (null: none). */
    val onShown: (String?) -> Unit,
)

/**
 * The songs played most, one card each, swiped through one at a time; the next card peeks in at
 * the end edge. [size] comes from [featuredCardSize]; a [wide] card has its buttons beside its words.
 */
@Composable
internal fun FeaturedCarousel(
    songs: List<FeaturedSong>,
    size: DpSize,
    actions: CarouselActions,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
) {
    val pager = rememberPagerState { songs.size }
    LaunchedEffect(pager, songs) {
        snapshotFlow { pager.currentPage }.collect { page -> actions.onShown(songs.getOrNull(page)?.song?.artwork?.url) }
    }
    Column(modifier) {
        HorizontalPager(
            state = pager,
            pageSize = PageSize.Fixed(size.width),
            contentPadding = PaddingValues(horizontal = Space.ScreenEdge),
            pageSpacing = Space.Medium,
            modifier = Modifier.fillMaxWidth().arrowKeys(pager),
            key = { songs[it].song.id.value },
        ) { page ->
            FeaturedCard(songs[page], page, pager, actions, wide, Modifier.size(size))
        }
        if (songs.size > 1) PageDots(pager, songs.size, Modifier.fillMaxWidth().padding(top = Space.Medium))
    }
}

@Composable
private fun FeaturedCard(featured: FeaturedSong, page: Int, pager: PagerState, actions: CarouselActions, wide: Boolean, modifier: Modifier) {
    val song = featured.song
    val reason = featured.reason.text()
    val position = stringResource(R.string.home_card_position, page + 1, pager.pageCount)
    val playLabel = stringResource(R.string.home_play)
    val shuffleLabel = stringResource(R.string.home_shuffle)
    val moreLabel = stringResource(R.string.player_more)
    val spoken = listOfNotNull(position, song.title, song.artistLine, reason).joinToString(", ")
    val moves = !OpenTuneTheme.effects.lessMotion
    // Wide cards stand side by side, each seen whole, so none of them stands back.
    val standsBack = moves && !wide
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .then(if (standsBack) Modifier.standsBack(pager, page, rtl) else Modifier)
            .shadow(CardShadow, CardShape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(CardShape)
            .then(if (standsBack) Modifier.dimmedAway(pager, page) else Modifier)
            .combinedClickable(
                interactionSource = null,
                indication = CardPress,
                onClickLabel = playLabel,
                onLongClickLabel = moreLabel,
                onLongClick = { actions.onMore(song) },
                onClick = { actions.onPlay(song) },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                role = Role.Button
                customActions = listOf(
                    CustomAccessibilityAction(shuffleLabel) { actions.onShuffle(song); true },
                    CustomAccessibilityAction(moreLabel) { actions.onMore(song); true },
                )
            },
    ) {
        Artwork(song.artwork?.url, song.title, Modifier.fillMaxSize().then(if (moves) Modifier.trailing(pager, page, rtl) else Modifier))
        Box(Modifier.fillMaxSize().background(if (wide) WideScrim else Scrim))
        Box(Modifier.fillMaxSize().border(1.dp, LitEdge, CardShape))
        val buttons = @Composable { buttonsModifier: Modifier ->
            Row(buttonsModifier, horizontalArrangement = Arrangement.spacedBy(Space.Small)) {
                PlayPill(playLabel) { actions.onPlay(song) }
                ShuffleDisc(shuffleLabel) { actions.onShuffle(song) }
            }
        }
        val foot = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(CardInset).clearAndSetSemantics { }
        if (wide) {
            Row(foot, horizontalArrangement = Arrangement.spacedBy(Space.Medium), verticalAlignment = Alignment.Bottom) {
                CardWords(reason, song, titleLines = 1, Modifier.weight(1f))
                buttons(Modifier)
            }
        } else {
            Column(foot) {
                CardWords(reason, song, titleLines = 2)
                buttons(Modifier.padding(top = Space.Medium))
            }
        }
    }
}

/** Why the song is here, its title and its artist. */
@Composable
private fun CardWords(reason: String, song: Song, titleLines: Int, modifier: Modifier = Modifier) = Column(modifier) {
    Text(reason, style = OpenTuneType.Label, color = OnCard.copy(alpha = REASON_ALPHA), maxLines = 1)
    SongText(song.title, OpenTuneType.TopResult, color = OnCard, maxLines = titleLines, modifier = Modifier.padding(top = Space.XSmall))
    song.artistLine?.let { SongText(it, OpenTuneType.TopArtist, color = OnCard.copy(alpha = ARTIST_ALPHA), modifier = Modifier.padding(top = 2.dp)) }
}

/** Play, solid white with dark words: the one thing on the card most meant to be pressed. */
@Composable
private fun PlayPill(label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .height(ButtonHeight)
            .clip(CircleShape)
            .background(OnCard)
            .clickable(interactionSource = null, indication = ButtonPress, role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp), tint = OnPlay)
        Text(label, style = OpenTuneType.Action, color = OnPlay)
    }
}

/** Shuffle, a clear lens on the cover. */
@Composable
private fun ShuffleDisc(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(ButtonHeight)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = LENS_FILL))
            .border(1.dp, Color.White.copy(alpha = LENS_RIM), CircleShape)
            .clickable(interactionSource = null, indication = ButtonPress, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_shuffle), label, Modifier.size(20.dp), tint = OnCard)
    }
}

@Composable
private fun FeaturedReason.text(): String = when (this) {
    is FeaturedReason.Played -> pluralStringResource(R.plurals.home_played_times, times, times)
    FeaturedReason.Favourite -> stringResource(R.string.home_in_favourites)
    FeaturedReason.Discover -> stringResource(R.string.home_discover_reason)
}

private val CardShape = RoundedCornerShape(Corner.Slab)
private val CardPress = PressIndication(CardShape, shrinks = true)
private val ButtonPress = PressIndication(CircleShape, shrinks = true)
private val CardShadow = 10.dp
private val CardInset = 18.dp
private val ButtonHeight = 48.dp

/** Words on a card are always white, on the cover's own darkened foot, in both themes. */
private val OnCard = Color.White
private val OnPlay = Color(0xFF15101C)
private const val REASON_ALPHA = 0.90f
private const val ARTIST_ALPHA = 0.88f
private const val LENS_FILL = 0.16f
private const val LENS_RIM = 0.34f

/**
 * Dark enough under the words that white text keeps 4.5:1 over a white cover, and easing in slowly,
 * so the upper part of the cover stays clear and no edge shows.
 */
private val Scrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.18f to Color.Transparent,
    0.28f to Color.Black.copy(alpha = 0.10f),
    0.38f to Color.Black.copy(alpha = 0.32f),
    0.50f to Color.Black.copy(alpha = 0.58f),
    0.62f to Color.Black.copy(alpha = 0.70f),
    0.80f to Color.Black.copy(alpha = 0.80f),
    1f to Color.Black.copy(alpha = 0.86f),
)

/** A wide card is low, so its words reach higher up it. */
private val WideScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.34f),
    0.20f to Color.Black.copy(alpha = 0.54f),
    1f to Color.Black.copy(alpha = 0.86f),
)
private val LitEdge = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.30f),
    0.45f to Color.White.copy(alpha = 0.06f),
    1f to Color.White.copy(alpha = 0.04f),
)
