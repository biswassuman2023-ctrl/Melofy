package com.opentune.app.ui.feature.search

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.MainButton
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** What Search says in place of results. */
internal data class Notice(
    val title: String,
    val detail: String,
    @param:DrawableRes val icon: Int? = null,
    val iconColor: Color = Color.Unspecified,
    val action: String? = null,
    /** Read out by TalkBack as soon as it appears: something went wrong. */
    val urgent: Boolean = false,
)

@Composable
internal fun firstVisitNotice() = Notice(stringResource(R.string.search_title), stringResource(R.string.search_first_visit))

@Composable
internal fun noMatchNotice() = Notice(
    title = stringResource(R.string.search_no_match_title),
    detail = stringResource(R.string.search_no_match_detail),
    action = stringResource(R.string.search_no_match_action),
)

@Composable
internal fun failedNotice(failed: SearchStage.Failed): Notice {
    val colors = OpenTuneTheme.colors
    val retry = stringResource(R.string.search_try_again)
    return when (failed.reason) {
        FailReason.NETWORK -> Notice(
            title = stringResource(R.string.search_offline_title),
            detail = stringResource(R.string.search_offline_detail),
            icon = R.drawable.ic_offline,
            iconColor = colors.error,
            action = retry,
            urgent = true,
        )
        FailReason.SOURCE -> Notice(
            title = stringResource(R.string.search_source_error_title),
            detail = failed.sources.distinct().singleOrNull()
                ?.let { stringResource(R.string.search_source_error_detail, it) }
                ?: stringResource(R.string.search_source_error_detail_unnamed),
            icon = R.drawable.ic_info,
            iconColor = colors.error,
            action = retry,
            urgent = true,
        )
    }
}

/** Nothing can be searched; Settings is where a source is turned on again. */
@Composable
internal fun sourcesOffNotice() = Notice(
    title = stringResource(R.string.search_off_title),
    detail = stringResource(R.string.search_off_detail),
    action = stringResource(R.string.search_open_settings),
)

/** A large title, a sentence, and perhaps one button. */
@Composable
internal fun SearchNotice(notice: Notice, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = NoticeTop, start = Space.Small, end = Space.Small)
            .widthIn(max = NoticeWidth)
            .semantics(mergeDescendants = true) { if (notice.urgent) liveRegion = LiveRegionMode.Assertive },
        verticalArrangement = Arrangement.spacedBy(Space.Medium),
    ) {
        notice.icon?.let {
            Icon(painterResource(it), null, Modifier.size(NoticeIcon).clearAndSetSemantics { }, tint = notice.iconColor)
        }
        Text(notice.title, style = OpenTuneType.Hero, color = colors.text, modifier = Modifier.semantics { heading() })
        Text(notice.detail, style = OpenTuneType.Body, color = colors.textSecondary)
        notice.action?.let {
            Spacer(Modifier.height(Space.Small))
            MainButton(it, onAction)
        }
    }
}

private val NoticeTop = 56.dp
private val NoticeWidth = 440.dp
private val NoticeIcon = 32.dp

@Preview
@Composable
private fun OfflinePreview() = OpenTuneTheme {
    SearchNotice(failedNotice(SearchStage.Failed(FailReason.NETWORK, listOf("YouTube Music"))), {})
}

@Preview
@Composable
private fun NoMatchPreview() = OpenTuneTheme(darkTheme = false) { SearchNotice(noMatchNotice(), {}) }
