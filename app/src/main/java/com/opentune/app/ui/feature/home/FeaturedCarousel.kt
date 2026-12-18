package com.opentune.app.ui.feature.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.launch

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
 * the end edge. [size] comes from [featuredCardSize].
 */
@Composable
internal fun FeaturedCarousel(
    songs: List<FeaturedSong>,
    size: DpSize,
    actions: CarouselActions,
    modifier: Modifier = Modifier,
) {
    val pager = rememberPagerState { songs.size }
    val cardWidth = size.width
    val cardHeight = size.height
    LaunchedEffect(pager, songs) {
        snapshotFlow { pager.currentPage }.collect { page -> actions.onShown(songs.getOrNull(page)?.song?.artwork?.url) }
    }
    Column(modifier) {
        HorizontalPager(
            state = pager,
            pageSize = PageSize.Fixed(cardWidth),
            contentPadding = PaddingValues(horizontal = Space.ScreenEdge),
            pageSpacing = Space.Medium,
            modifier = Modifier.fillMaxWidth().arrowKeys(pager),
            key = { songs[it].song.id.value },
        ) { page ->
            FeaturedCard(songs[page], page, songs.size, actions, Modifier.width(cardWidth).height(cardHeight))
        }
        if (songs.size > 1) PageDots(pager, songs.size, Modifier.fillMaxWidth().padding(top = Space.Medium))
    }
}

@Composable
private fun FeaturedCard(featured: FeaturedSong, page: Int, count: Int, actions: CarouselActions, modifier: Modifier) {
    val song = featured.song
    val reason = featured.reason.text()
    val position = stringResource(R.string.home_card_position, page + 1, count)
    val playLabel = stringResource(R.string.home_play)
    val shuffleLabel = stringResource(R.string.home_shuffle)
    val moreLabel = stringResource(R.string.player_more)
    val spoken = listOfNotNull(position, song.title, song.artistLine, reason).joinToString(", ")
    Box(
        modifier
            .shadow(CardShadow, CardShape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(CardShape)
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
        Artwork(song.artwork?.url, song.title, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Scrim))
        Box(Modifier.fillMaxSize().border(1.dp, LitEdge, CardShape))
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(CardInset).clearAndSetSemantics { },
        ) {
            Text(reason, style = OpenTuneType.Label, color = OnCard.copy(alpha = REASON_ALPHA), maxLines = 1)
            SongText(song.title, OpenTuneType.TopResult, color = OnCard, maxLines = 2, modifier = Modifier.padding(top = Space.XSmall))
            song.artistLine?.let { SongText(it, OpenTuneType.TopArtist, color = OnCard.copy(alpha = ARTIST_ALPHA), modifier = Modifier.padding(top = 2.dp)) }
            Row(Modifier.padding(top = Space.Medium), horizontalArrangement = Arrangement.spacedBy(Space.Small)) {
                PlayPill(playLabel) { actions.onPlay(song) }
                ShuffleDisc(shuffleLabel) { actions.onShuffle(song) }
            }
        }
    }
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

/** Where the carousel is: the current dot is longer. TalkBack reads the card's own position instead. */
@Composable
private fun PageDots(pager: PagerState, count: Int, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val effects = OpenTuneTheme.effects
    Row(modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
        repeat(count) { page ->
            val current = page == pager.currentPage
            val width by animateDpAsState(if (current) DotLong else DotSize, Motion.fade(Motion.TAB_FADE, effects), label = "dot")
            Box(
                Modifier
                    .size(width, DotSize)
                    .background(if (current) colors.text else colors.textSecondary.copy(alpha = DOT_ALPHA), CircleShape),
            )
        }
    }
}

/** Left and right arrows move a card at a time, as a finger does. */
@Composable
private fun Modifier.arrowKeys(pager: PagerState): Modifier {
    val scope = rememberCoroutineScope()
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    return onPreviewKeyEvent { event ->
        val step = when (event.key) {
            Key.DirectionRight -> forward
            Key.DirectionLeft -> -forward
            else -> return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) {
            val target = (pager.currentPage + step).coerceIn(0, pager.pageCount - 1)
            if (target == pager.currentPage) return@onPreviewKeyEvent false
            scope.launch { pager.animateScrollToPage(target) }
        }
        true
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
private val CardShadow = 18.dp
private val CardInset = 18.dp
private val ButtonHeight = 48.dp

/** The next card shows this much at the end edge. */
private val PeekRoom = 48.dp
/**
 * A card's size. Upright, it is as wide as the room across less the peek, and a little taller than
 * wide. In a window wider than it is tall, the room left once the page is scrolled to the card
 * ([roomAbove], between the status bar and the dock) sets its height, so a card can always be seen
 * whole, Play included; it is then wider than tall, so more of them show.
 */
internal fun featuredCardSize(across: Dp, windowHeight: Dp, roomAbove: Dp): DpSize =
    if (across > windowHeight) {
        val height = roomAbove.coerceIn(TurnedLeast, TurnedMost)
        DpSize(min(height * TURNED_RATIO, across * 0.55f), height)
    } else {
        val width = across - Space.ScreenEdge - PeekRoom
        DpSize(width, min(width * CARD_RATIO, CardMost))
    }

private const val CARD_RATIO = 1.04f
private val CardMost = 380.dp
private const val TURNED_RATIO = 1.45f
private val TurnedLeast = 216.dp
private val TurnedMost = 300.dp
private val DotSize = 5.dp
private val DotLong = 14.dp
private const val DOT_ALPHA = 0.45f

/** Words on a card are always white, on the cover's own darkened foot, in both themes. */
private val OnCard = Color.White
private val OnPlay = Color(0xFF15101C)
private const val REASON_ALPHA = 0.82f
private const val ARTIST_ALPHA = 0.88f
private const val LENS_FILL = 0.16f
private const val LENS_RIM = 0.34f

/** Dark enough under the words that white text keeps 4.5:1 over a white cover. */
private val Scrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.30f to Color.Transparent,
    0.62f to Color.Black.copy(alpha = 0.50f),
    1f to Color.Black.copy(alpha = 0.82f),
)
private val LitEdge = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.30f),
    0.45f to Color.White.copy(alpha = 0.06f),
    1f to Color.White.copy(alpha = 0.04f),
)
