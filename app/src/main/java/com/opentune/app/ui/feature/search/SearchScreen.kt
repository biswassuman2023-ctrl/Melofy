package com.opentune.app.ui.feature.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.domain.model.details
import com.opentune.app.ui.components.Anchor
import com.opentune.app.ui.components.ConfirmDialog
import com.opentune.app.ui.components.SongAction
import com.opentune.app.ui.components.SongMenu
import com.opentune.app.ui.components.SongRow
import com.opentune.app.ui.components.SongSaving
import com.opentune.app.ui.components.boundsOnScreen
import com.opentune.app.ui.components.fadingUnder
import com.opentune.app.ui.components.inWell
import com.opentune.app.ui.components.menuActions
import com.opentune.app.ui.components.searchSongActions
import com.opentune.app.ui.components.songLength
import com.opentune.app.ui.light.CoverWash
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Search, connected to its view model. [padding] is the room the bars and the dock take up. */
@Composable
fun SearchScreen(viewModel: SearchViewModel, padding: PaddingValues, onOpenSettings: () -> Unit, saving: SongSaving, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val topLight by viewModel.topLight.collectAsStateWithLifecycle()
    // The words the view model kept, the first time only: from then on the field holds them.
    val field = rememberTextFieldState(ui.query)
    // Before the field reports its text: words sent from elsewhere replace what it had kept.
    LaunchedEffect(field, viewModel) {
        viewModel.fieldRequests.collect { field.setTextAndPlaceCursorAtEnd(it) }
    }
    LaunchedEffect(field, viewModel) {
        snapshotFlow { field.text.toString() }.collect(viewModel::onQueryChanged)
    }
    val actions = remember(viewModel, saving) {
        SearchActions(
            onSearch = viewModel::search,
            onRetry = viewModel::retry,
            onClear = viewModel::clear,
            onPlay = viewModel::play,
            onPlayNext = viewModel::playNext,
            onAddToQueue = viewModel::addToQueue,
            onRemoveRecent = viewModel::removeRecent,
            onClearRecent = viewModel::clearRecent,
            onLookedAt = viewModel::lookAt,
            onForget = viewModel::forgetSong,
            onOpenSettings = onOpenSettings,
            saving = saving,
        )
    }
    SearchContent(ui, field, actions, padding, modifier, topLight, viewModel.typingRequests)
}

/** What Search can be asked to do. */
@Immutable
class SearchActions(
    val onSearch: (String) -> Unit,
    val onRetry: () -> Unit,
    val onClear: () -> Unit,
    val onPlay: (Song) -> Unit,
    val onPlayNext: (Song) -> Unit,
    val onAddToQueue: (Song) -> Unit,
    val onRemoveRecent: (String) -> Unit,
    val onClearRecent: () -> Unit,
    /** The cover in front of the songs picked before. */
    val onLookedAt: (String?) -> Unit = {},
    /** Takes a song out of those picked before. */
    val onForget: (Song) -> Unit = {},
    /** Settings, where a source turned off for search is turned on again. */
    val onOpenSettings: () -> Unit = {},
    /** Without it a song's menu offers no way to keep it (previews). */
    val saving: SongSaving? = null,
)

/**
 * The field at the top, and under it whatever [ui] holds, scrolling beneath the field and the
 * dock. Searching closes the keyboard; the arrow, or Back, returns to the recent searches.
 */
@Composable
fun SearchContent(
    ui: SearchUiState,
    field: TextFieldState,
    actions: SearchActions,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    topLight: TopLight? = null,
    typingRequests: Flow<Unit> = emptyFlow(),
) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    var menuFor by remember { mutableStateOf<MenuFor?>(null) }
    var askingToClear by rememberSaveable { mutableStateOf(false) }

    // Before Android 9, clearing focus makes Android give it straight back to the first
    // thing that can take it, which here is the field, keyboard and all. The screen refuses
    // that one entry; clearFocus() runs it synchronously, so nothing else is refused.
    val leaving = remember { LeavingField() }
    fun leaveField() {
        keyboard?.hide()
        leaving.now = true
        focusManager.clearFocus()
        leaving.now = false
    }
    fun searchFor(words: String) {
        if (words.isBlank()) return
        field.setTextAndPlaceCursorAtEnd(words.trim())
        actions.onSearch(words)
        leaveField()
    }
    fun emptyField() {
        field.clearText()
        actions.onClear()
    }
    fun typeAgain() {
        emptyField()
        focus.requestFocus()
        keyboard?.show()
    }
    fun backToRecent() {
        emptyField()
        leaveField()
    }

    BackHandler(enabled = focused || field.text.isNotEmpty(), onBack = ::backToRecent)
    LaunchedEffect(typingRequests) {
        typingRequests.collect {
            focus.requestFocus()
            keyboard?.show()
        }
    }

    val list = rememberLazyListState()
    val kind = ui.stage?.let { it::class }
    LaunchedEffect(kind) { list.scrollToItem(0) }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }.collect { scrolling -> if (scrolling) keyboard?.hide() }
    }

    val direction = LocalLayoutDirection.current
    val top = padding.calculateTopPadding()
    val start = padding.calculateStartPadding(direction)
    val end = padding.calculateEndPadding(direction)
    CoverWash(
        light = topLight?.light?.takeIf { ui.stage is SearchStage.Results || ui.stage is SearchStage.Resting },
        modifier = modifier
            .fillMaxSize()
            .focusProperties { onEnter = { if (leaving.now) cancelFocusChange() } }
            .focusGroup(),
        // At rest the cover stands in the middle; the first result stands at the start.
        across = if (ui.stage is SearchStage.Resting) 0.5f else FEATURED_AT,
    ) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().fadingUnder(top + FieldTop + FieldHeight / 2, top + FieldTop + FieldHeight + Space.Large, padding.calculateBottomPadding()),
            contentPadding = PaddingValues(
                start = start + Space.Large,
                top = top + FieldTop + FieldHeight + Space.Large,
                end = end + Space.Large,
                bottom = padding.calculateBottomPadding(),
            ),
        ) {
            stage(
                ui = ui,
                onSearch = ::searchFor,
                onNoticeAction = { stage ->
                    when (stage) {
                        SearchStage.NoMatch -> typeAgain()
                        SearchStage.SourcesOff -> actions.onOpenSettings()
                        else -> actions.onRetry()
                    }
                },
                results = ResultActions(onPlay = actions.onPlay, onMore = { song, anchor -> menuFor = MenuFor(song, anchor) }, onRetry = actions.onRetry),
                topLight = topLight,
                found = FoundActions(actions.onPlay, { song, anchor -> menuFor = MenuFor(song, anchor) }, actions.onLookedAt),
                recent = RecentActions(onRemove = actions.onRemoveRecent, onClearAll = { askingToClear = true }),
            )
        }
        SearchField(
            state = field,
            actions = SearchFieldActions(onSearch = { searchFor(field.text.toString()) }, onClear = ::typeAgain, onBack = ::backToRecent),
            focus = focus,
            interactions = interactions,
            modifier = Modifier.padding(start = start + Space.Large, top = top + FieldTop, end = end + Space.Large),
        )
    }

    menuFor?.let { (song, anchor) ->
        SongMenu(
            title = song.title,
            artist = song.artistLine,
            coverUrl = song.artwork?.url,
            actions = searchSongActions({ actions.onPlay(song) }, { actions.onPlayNext(song) }, { actions.onAddToQueue(song) }) +
                actions.saving?.menuActions(song.details()).orEmpty() +
                listOfNotNull(
                    SongAction(R.drawable.ic_close, stringResource(R.string.search_forget_song)) { actions.onForget(song) }
                        .takeIf { (ui.stage as? SearchStage.Resting)?.songs?.contains(song) == true },
                ),
            onDismiss = { menuFor = null },
            anchor = anchor,
        )
    }
    val resting = ui.stage as? SearchStage.Resting
    val recent = resting?.recent.orEmpty()
    if (askingToClear && (recent.isNotEmpty() || !resting?.songs.isNullOrEmpty())) {
        ConfirmDialog(
            question = stringResource(R.string.search_clear_recent_question),
            detail = if (recent.isEmpty()) {
                stringResource(R.string.search_clear_songs_detail)
            } else {
                pluralStringResource(R.plurals.search_clear_recent_detail, recent.size, recent.size)
            },
            confirm = stringResource(R.string.search_clear_recent_confirm),
            cancel = stringResource(R.string.search_cancel),
            onConfirm = actions.onClearRecent,
            onDismiss = { askingToClear = false },
        )
    }
}

/** The song whose menu is open, and where it is on screen. */
private data class MenuFor(val song: Song, val anchor: Rect?)

internal class RecentActions(val onRemove: (String) -> Unit, val onClearAll: () -> Unit)

/** The rows for the stage Search is in. */
private fun LazyListScope.stage(
    ui: SearchUiState,
    onSearch: (String) -> Unit,
    onNoticeAction: (SearchStage) -> Unit,
    results: ResultActions,
    recent: RecentActions,
    found: FoundActions,
    topLight: TopLight?,
) {
    when (val stage = ui.stage) {
        null -> Unit
        is SearchStage.Resting ->
            resting(stage, onSearch, recent, found)
        is SearchStage.Typing -> {
            itemsIndexed(stage.songs, key = { _, song -> "fits:${song.id.value}" }, contentType = { _, _ -> "song" }) { index, song ->
                PickedRow(song, index, stage.songs.size, found)
            }
            suggestions(ui.query, stage.suggestions, onSearch)
        }
        SearchStage.Loading -> loading()
        is SearchStage.Results -> results(stage, results, topLight)
        SearchStage.NoMatch -> notice(stage, onNoticeAction) { noMatchNotice() }
        is SearchStage.Failed -> notice(stage, onNoticeAction) { failedNotice(stage) }
        SearchStage.SourcesOff -> notice(stage, onNoticeAction) { sourcesOffNotice() }
    }
}

/** At rest: the songs picked before on their water, the words, then somewhere to start. */
private fun LazyListScope.resting(stage: SearchStage.Resting, onSearch: (String) -> Unit, recent: RecentActions, found: FoundActions) {
    if (stage.songs.isEmpty() && stage.recent.isEmpty()) item(key = "notice", contentType = "notice") { SearchNotice(firstVisitNotice(), {}) }
    if (stage.songs.isNotEmpty()) item(key = "found") { FoundSongs(stage.songs, found, Modifier.padding(bottom = Space.Large)) }
    if (stage.recent.isNotEmpty()) {
        item(key = "words") { RecentWords(stage.recent, onSearch, recent.onRemove, Modifier.padding(top = Space.Small, bottom = Space.Small)) }
    }
    if (stage.recent.isNotEmpty() || stage.songs.isNotEmpty()) item(key = "clearRecent") { ClearRecent(recent.onClearAll, Modifier.padding(top = Space.Small)) }
    item(key = "starters") { Starters(onSearch, Modifier.padding(top = Space.Huge)) }
}

/** A song picked before that the words typed already fit: it plays at once. */
@Composable
private fun PickedRow(song: Song, index: Int, count: Int, actions: FoundActions) {
    val anchor = remember { Anchor() }
    SongRow(
        title = song.title,
        artist = song.artistLine,
        coverUrl = song.artwork?.url,
        onPlay = { actions.onPlay(song) },
        onMore = { actions.onMore(song, anchor.bounds) },
        modifier = Modifier.inWell(index, count).onGloballyPositioned { anchor.bounds = it.boundsOnScreen() },
        length = song.duration.songLength(),
    )
}

private fun LazyListScope.notice(stage: SearchStage, onAction: (SearchStage) -> Unit, notice: @Composable () -> Notice) {
    item(key = "notice", contentType = "notice") { SearchNotice(notice(), { onAction(stage) }) }
}

/** From the top of the field to its middle. */
private const val FEATURED_AT = 0.26f
private val FieldTop = 8.dp
private val FieldHeight = 56.dp

/** Set only while the screen itself clears the field's focus. */
private class LeavingField {
    var now = false
}
