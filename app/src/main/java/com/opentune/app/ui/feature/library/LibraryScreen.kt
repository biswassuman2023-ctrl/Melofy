package com.opentune.app.ui.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.opentune.app.R
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/**
 * The Library as it is before Phase 5: nothing can be saved yet, so it says so once and offers
 * Search. No empty shelves, and nothing that looks as if it could be pressed but can't.
 */
@Composable
fun LibraryScreen(padding: PaddingValues, onFindSong: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val direction = LocalLayoutDirection.current
    val top = padding.calculateTopPadding()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val lead = max(Space.Huge, maxHeight * MESSAGE_AT - top - TitleRoom)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = padding.calculateStartPadding(direction) + Space.ScreenEdge,
                    end = padding.calculateEndPadding(direction) + Space.ScreenEdge,
                    top = top + Space.Large,
                    bottom = padding.calculateBottomPadding(),
                ),
        ) {
            Text(
                stringResource(R.string.destination_library),
                style = OpenTuneType.Hero,
                color = colors.text,
                modifier = Modifier.semantics { heading() },
            )
            Column(
                Modifier.padding(top = lead).fillMaxWidth().widthIn(max = MessageWidth),
                verticalArrangement = Arrangement.spacedBy(Space.Medium),
            ) {
                Text(stringResource(R.string.library_empty_title), style = OpenTuneType.Title, color = colors.text)
                Text(stringResource(R.string.library_empty_detail), style = OpenTuneType.Body, color = colors.textSecondary)
                MainButton(stringResource(R.string.queue_find_song), onFindSong, Modifier.padding(top = Space.Medium))
            }
        }
    }
}

/** The message sits a little under a third of the way down, as in the specification. */
private const val MESSAGE_AT = 0.29f
private val TitleRoom = 56.dp
private val MessageWidth = 440.dp

@Preview
@Composable
private fun LibraryPreview() = OpenTuneTheme { LibraryScreen(PaddingValues(top = 24.dp), {}) }

@Preview
@Composable
private fun LibraryLightPreview() = OpenTuneTheme(darkTheme = false) { LibraryScreen(PaddingValues(top = 24.dp), {}) }
