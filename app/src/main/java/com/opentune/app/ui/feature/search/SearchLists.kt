package com.opentune.app.ui.feature.search

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import com.opentune.app.ui.theme.forText

/** The recent searches, newest first, each removable, then a way to clear them all. */
internal fun LazyListScope.recentSearches(recent: List<String>, onSearch: (String) -> Unit, onRemove: (String) -> Unit, onClearAll: () -> Unit) {
    item(key = "recentHeading", contentType = "heading") {
        Text(
            text = stringResource(R.string.search_recent),
            style = OpenTuneType.Section,
            color = OpenTuneTheme.colors.text,
            modifier = Modifier.padding(start = TextAxis, top = Space.Small, bottom = Space.Small).semantics { heading() },
        )
    }
    items(recent, key = { "recent:$it" }, contentType = { "recent" }) { words ->
        WordsRow(R.drawable.ic_history, AnnotatedString(words), OpenTuneType.Recent.forText(words), { onSearch(words) }) {
            RoundButton(
                R.drawable.ic_close,
                stringResource(R.string.search_remove_recent, words),
                { onRemove(words) },
                iconSize = RemoveIcon,
                tint = OpenTuneTheme.colors.textSecondary,
            )
        }
    }
    item(key = "clearRecent", contentType = "chip") {
        Box(Modifier.padding(start = TextAxis - ChipInset, top = Space.Large)) {
            ChipButton(stringResource(R.string.search_clear_recent), onClearAll)
        }
    }
}

/** Suggestions for the words typed. The letters already typed are lighter than the rest. */
internal fun LazyListScope.suggestions(typed: String, suggestions: List<String>, onSearch: (String) -> Unit) {
    items(suggestions, key = { "suggestion:$it" }, contentType = { "suggestion" }) { suggestion ->
        val style = OpenTuneType.SuggestionTyped.forText(suggestion)
        WordsRow(R.drawable.ic_search, suggestion.markedAfter(typed, style.fontFamily == FontFamily.Default), style, { onSearch(suggestion) })
    }
}

/** [this], with whatever follows the letters [typed] in a heavier weight. */
private fun String.markedAfter(typed: String, systemFont: Boolean): AnnotatedString {
    val start = typed.trim()
    val from = if (startsWith(start, ignoreCase = true)) start.length else 0
    val heavier = if (systemFont) SpanStyle(fontWeight = FontWeight(REST_WEIGHT)) else OpenTuneType.SuggestionRest.toSpanStyle()
    return buildAnnotatedString {
        append(substring(0, from))
        withStyle(heavier) { append(substring(from)) }
    }
}

/**
 * A row of words to search for: an icon, the words, and perhaps a button at the end. The icon and
 * the words hang on the same lines as the field's own icon and words, so the eye runs straight down.
 */
@Composable
private fun WordsRow(
    @DrawableRes icon: Int,
    words: AnnotatedString,
    style: androidx.compose.ui.text.TextStyle,
    onClick: () -> Unit,
    end: @Composable () -> Unit = {},
) {
    val colors = OpenTuneTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = WordsHeight), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = WordsHeight)
                .clickable(interactionSource = null, indication = WordsPress, role = Role.Button, onClick = onClick)
                .padding(horizontal = RowInset),
            horizontalArrangement = Arrangement.spacedBy(IconGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), null, Modifier.size(ControlSize.Icon).clearAndSetSemantics { }, tint = colors.textSecondary)
            Text(words, style = style, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}

private val WordsHeight = 56.dp

/** Puts the icon's middle under the field's icon (4 + 24 from the field's edge). */
private val RowInset = 16.dp
private val IconGap = 12.dp

/** Where the field's words begin, counted from the list's edge. */
private val TextAxis = RowInset + ControlSize.Icon + IconGap

/** A chip's words start this far inside it. */
private val ChipInset = 18.dp
private val RemoveIcon = 20.dp
private val WordsPress = PressIndication(RoundedCornerShape(16.dp))
private const val REST_WEIGHT = 680
