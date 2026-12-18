package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** A page of Settings: plain, with no glass anywhere. Its name is its heading, and what it holds scrolls. */
@Composable
internal fun SettingsPage(
    title: String,
    padding: PaddingValues,
    /** Null on Settings' own tab, which has nothing to go back to. */
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = OpenTuneTheme.colors
    val direction = LocalLayoutDirection.current
    Column(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(colors.field, colors.fieldDeep)))
            .verticalScroll(rememberScrollState())
            .padding(
                start = padding.calculateStartPadding(direction),
                end = padding.calculateEndPadding(direction),
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding(),
            ),
    ) {
        PageHead(title, onBack)
        Column(Modifier.padding(horizontal = Space.ScreenEdge).widthIn(max = Widest), content = content)
    }
}

/** Back, if there is somewhere to go back to, then the page's name, which is its heading. */
@Composable
internal fun PageHead(title: String, onBack: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .heightIn(min = ControlSize.Touch)
            .padding(start = if (onBack == null) Space.ScreenEdge else Space.Small, top = Space.Small, end = Space.ScreenEdge),
        horizontalArrangement = Arrangement.spacedBy(Space.XSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) RoundButton(R.drawable.ic_back, stringResource(R.string.settings_back), onBack, tint = OpenTuneTheme.colors.text)
        Text(title, style = OpenTuneType.Title, color = OpenTuneTheme.colors.text, modifier = Modifier.semantics { heading() })
    }
}

@Composable
internal fun SectionTitle(text: String, first: Boolean = false) {
    Text(
        text,
        style = OpenTuneType.Section,
        color = OpenTuneTheme.colors.text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (first) Space.Large else SectionGap, bottom = Space.Small)
            .semantics { heading() },
    )
}

/** A sentence under what it explains. */
@Composable
internal fun Note(text: String) = Text(
    text,
    style = OpenTuneType.Artist,
    color = OpenTuneTheme.colors.textSecondary,
    modifier = Modifier.padding(top = Space.Small, bottom = Space.Medium),
)

private val SectionGap = 26.dp
private val Widest: Dp = 640.dp
