package com.opentune.app.ui.feature.search

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** The words searched for, newest first, as loose chips: each searches again, its cross forgets it. */
@Composable
internal fun RecentWords(recent: List<String>, onSearch: (String) -> Unit, onRemove: (String) -> Unit, modifier: Modifier = Modifier) = Column(modifier) {
    PartHeading(stringResource(R.string.search_recent))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
        recent.take(MOST_WORDS).forEach { words -> WordChip(words, { onSearch(words) }, { onRemove(words) }) }
    }
}

@Composable
private fun WordChip(words: String, onSearch: () -> Unit, onRemove: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(Modifier.border(1.dp, colors.hairline, ChipShape), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f, fill = false)
                .heightIn(min = ControlSize.Touch)
                .clickable(interactionSource = null, indication = ChipPress, role = Role.Button, onClick = onSearch)
                .padding(start = Space.Large, end = Space.XSmall),
            contentAlignment = Alignment.CenterStart,
        ) { SongText(words, OpenTuneType.Recent, Modifier.widthIn(max = WidestWords), colors.text) }
        RoundButton(R.drawable.ic_close, stringResource(R.string.search_remove_recent, words), onRemove, iconSize = 16.dp, tint = colors.textSecondary)
    }
}

/** Kinds of music in large type, for somebody who has no song in mind. Pressing one searches for it. */
@Composable
internal fun Starters(onSearch: (String) -> Unit, modifier: Modifier = Modifier) = Column(modifier) {
    val colors = OpenTuneTheme.colors
    PartHeading(stringResource(R.string.search_starters))
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.Large)) {
        stringArrayResource(R.array.search_starter_words).forEachIndexed { index, words ->
            Box(
                Modifier
                    .heightIn(min = ControlSize.Touch)
                    .clickable(interactionSource = null, indication = StarterPress, role = Role.Button) { onSearch(words) }
                    .padding(horizontal = Space.Small),
                contentAlignment = Alignment.CenterStart,
            ) { Text(words, style = OpenTuneType.Hero, color = tone(index, colors.text, colors.textSecondary, lerp(colors.text, colors.light, 0.5f))) }
        }
    }
}

/** Bright, quiet and lit by turns, so the words read as a drawing and not as a list. */
private fun tone(index: Int, bright: Color, quiet: Color, lit: Color): Color = when (index % 3) {
    0 -> bright
    1 -> quiet
    else -> lit
}

@Composable
internal fun ClearRecent(onClear: () -> Unit, modifier: Modifier = Modifier) = Box(modifier) { ChipButton(stringResource(R.string.search_clear_recent), onClear) }

@Composable
private fun PartHeading(text: String) = Text(
    text,
    style = OpenTuneType.Section,
    color = OpenTuneTheme.colors.text,
    modifier = Modifier.padding(start = Space.Small, bottom = Space.Medium).semantics { heading() },
)

private const val MOST_WORDS = 12
private val WidestWords = 220.dp
private val ChipShape = RoundedCornerShape(24.dp)
private val ChipPress = PressIndication(ChipShape)
private val StarterPress = PressIndication(RoundedCornerShape(16.dp), shrinks = true)
