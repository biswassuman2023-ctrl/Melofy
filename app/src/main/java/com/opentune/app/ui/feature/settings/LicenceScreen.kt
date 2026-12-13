package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** The typeface's licence, word for word, as it ships with Melofy. */
@Composable
fun LicenceScreen(viewModel: LicenceViewModel, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val text by viewModel.text.collectAsStateWithLifecycle(initialValue = "")
    LicenceContent(text, padding, onBack, modifier)
}

/** [text] is empty while it is read, null if it couldn't be. */
@Composable
fun LicenceContent(text: String?, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) {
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
        PageHead(stringResource(R.string.settings_licence), onBack)
        SelectionContainer(Modifier.padding(horizontal = Space.ScreenEdge, vertical = Space.Large).widthIn(max = 640.dp)) {
            Text(
                text ?: stringResource(R.string.licence_unreadable),
                style = OpenTuneType.Artist,
                color = if (text == null) colors.error else colors.textSecondary,
            )
        }
    }
}
