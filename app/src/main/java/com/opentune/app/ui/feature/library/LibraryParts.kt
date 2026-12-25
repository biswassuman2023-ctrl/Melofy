package com.opentune.app.ui.feature.library

import com.opentune.app.ui.components.ActionPlace
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.domain.model.details
import com.opentune.app.domain.model.isOnOwnServer
import com.opentune.app.ui.components.Anchor
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.components.SongAction
import com.opentune.app.ui.components.SongMenu
import com.opentune.app.ui.components.SongRow
import com.opentune.app.ui.components.SongSaving
import com.opentune.app.ui.components.boundsOnScreen
import com.opentune.app.ui.components.fadingUnder
import com.opentune.app.ui.components.inWell
import com.opentune.app.ui.components.menuActions
import com.opentune.app.ui.components.playingFormatOf
import com.opentune.app.ui.components.songLength
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** What every song in the library can do from its row and its menu. */
@Immutable
class SongListActions(
    val onPlayNext: (Song) -> Unit,
    val onAddToQueue: (Song) -> Unit,
    val saving: SongSaving,
)

/** A page of the Library: Back, its name, perhaps a button, then [content]. It scrolls as a whole. */
@Composable
internal fun LibraryPage(
    title: String,
    onBack: () -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    list: LazyListState = rememberLazyListState(),
    scrolls: Boolean = true,
    headButton: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val top = padding.calculateTopPadding()
    LazyColumn(
        state = list,
        modifier = modifier.fillMaxSize().fadingUnder(top, top + Space.Small, padding.calculateBottomPadding()),
        contentPadding = PaddingValues(
            start = padding.calculateStartPadding(direction) + Space.Large,
            top = top + Space.Small,
            end = padding.calculateEndPadding(direction) + Space.Large,
            bottom = padding.calculateBottomPadding(),
        ),
        userScrollEnabled = scrolls,
    ) {
        item(key = "head", contentType = "head") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.XSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundButton(R.drawable.ic_back, stringResource(R.string.settings_back), onBack)
                SongText(
                    title,
                    OpenTuneType.Title,
                    Modifier.weight(1f).semantics { heading() },
                    OpenTuneTheme.colors.text,
                    maxLines = 2,
                )
                headButton()
            }
        }
        content()
    }
}

/** Play and Shuffle for the whole list, and whatever else belongs beside them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayButtons(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    room: PaddingValues = PaddingValues(horizontal = Space.Small, vertical = Space.Large),
    more: @Composable () -> Unit = {},
) = FlowRow(
    modifier = modifier.fillMaxWidth().padding(room),
    horizontalArrangement = Arrangement.spacedBy(Space.Small),
    verticalArrangement = Arrangement.spacedBy(Space.Small),
    itemVerticalAlignment = Alignment.CenterVertically,
) {
    MainButton(stringResource(R.string.library_play), onPlay)
    ChipButton(stringResource(R.string.library_shuffle), onShuffle, icon = R.drawable.ic_shuffle)
    more()
}

/** The menu of one song in a list: which one, and where it is on screen. */
internal class RowMenuState {
    var song by mutableStateOf<Song?>(null)
        private set
    var at: Rect? = null
        private set

    fun open(song: Song, at: Rect?) {
        this.at = at
        this.song = song
    }

    fun close() {
        song = null
    }
}

@Composable
internal fun rememberRowMenu(): RowMenuState = remember { RowMenuState() }

/**
 * One song of [count], in the list's well, which starts on the same line as the headings, covers and
 * buttons above it: 24 from the screen's side in a list 16 from it. [extra] are actions of this list alone; TalkBack hears them on the row too.
 */
@Composable
internal fun LibrarySongRow(
    song: Song,
    index: Int,
    count: Int,
    menu: RowMenuState,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    extra: List<SongAction> = emptyList(),
    handle: (@Composable () -> Unit)? = null,
    /** In place of the artist. */
    line: String? = song.artistLine,
    length: String? = song.duration.songLength(),
    under: (@Composable () -> Unit)? = null,
) {
    val anchor = remember { Anchor() }
    SongRow(
        title = song.title,
        artist = line,
        coverUrl = song.artwork?.url,
        onPlay = onPlay,
        onMore = { menu.open(song, anchor.bounds) },
        modifier = Modifier.padding(horizontal = Space.Small).then(modifier).inWell(index, count).onGloballyPositioned { anchor.bounds = it.boundsOnScreen() },
        length = if (handle == null) length else null,
        rowActions = extra,
        handle = handle,
        format = playingFormatOf(song.id),
        fromOwnServer = song.isOnOwnServer,
        under = under,
    )
}

/** The open menu, if one is: play next, add to queue, keep it, then this list's own items. */
@Composable
internal fun RowMenu(menu: RowMenuState, actions: SongListActions, extra: (Song) -> List<SongAction> = { emptyList() }) {
    val song = menu.song ?: return
    SongMenu(
        title = song.title,
        actions = listOf(
            SongAction(R.drawable.ic_play_next, stringResource(R.string.song_menu_play_next), ActionPlace.PLAY) { actions.onPlayNext(song) },
            SongAction(R.drawable.ic_add_to_queue, stringResource(R.string.song_menu_add_to_queue), ActionPlace.PLAY) { actions.onAddToQueue(song) },
        ) + actions.saving.menuActions(song.details()) + extra(song),
        onDismiss = menu::close,
        anchor = menu.at,
    )
}

/** A large title, a sentence, and perhaps one button, in place of a list. */
@Composable
internal fun LibraryNotice(
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
    failed: Boolean = false,
    more: @Composable () -> Unit = {},
) {
    val colors = OpenTuneTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = Space.Small).widthIn(max = NoticeWidth),
        verticalArrangement = Arrangement.spacedBy(Space.Medium),
    ) {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) { if (failed) liveRegion = LiveRegionMode.Assertive },
            verticalArrangement = Arrangement.spacedBy(Space.Medium),
        ) {
            if (failed) Icon(painterResource(R.drawable.ic_info), null, Modifier.size(32.dp).clearAndSetSemantics { }, tint = colors.error)
            Text(title, style = OpenTuneType.Title, color = colors.text, modifier = Modifier.semantics { heading() })
            Text(detail, style = OpenTuneType.Body, color = colors.textSecondary)
        }
        if (action != null) {
            Spacer(Modifier.height(Space.XSmall))
            MainButton(action, onAction)
        }
        more()
    }
}

@Composable
internal fun LibraryFailed(onRetry: () -> Unit, modifier: Modifier = Modifier) = LibraryNotice(
    title = stringResource(R.string.library_failed_title),
    detail = stringResource(R.string.library_failed_detail),
    modifier = modifier,
    action = stringResource(R.string.search_try_again),
    onAction = onRetry,
    failed = true,
)

/** Nothing is drawn while the library is read (a moment); TalkBack is told. */
@Composable
internal fun LibraryLoading(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.library_loading)
    Spacer(modifier.fillMaxWidth().height(1.dp).semantics { contentDescription = label })
}

private val NoticeWidth = 440.dp
