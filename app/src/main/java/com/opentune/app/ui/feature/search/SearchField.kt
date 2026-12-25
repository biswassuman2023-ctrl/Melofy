package com.opentune.app.ui.feature.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.forText

/** What the search field can do. */
class SearchFieldActions(
    /** The words were sent with the keyboard's search key. */
    val onSearch: () -> Unit,
    /** The ✕: empties the field, keeping the keyboard. */
    val onClear: () -> Unit,
    /** The arrow: back to recent searches. */
    val onBack: () -> Unit,
)

/**
 * The frosted field at the top of Search. While it has the keyboard, or holds words, its search
 * icon is an arrow back to the recent searches. The caret, the selection and, while it has the
 * keyboard, the field's edge take the cover's light.
 */
@Composable
fun SearchField(
    state: TextFieldState,
    actions: SearchFieldActions,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
    interactions: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val colors = OpenTuneTheme.colors
    val focused by interactions.collectIsFocusedAsState()
    val showsBack = focused || state.text.isNotEmpty()
    val label = stringResource(R.string.search_field_label)
    val lit by animateFloatAsState(if (focused) 1f else 0f, Motion.fade(Motion.FIELD_ICON, OpenTuneTheme.effects), label = "fieldEdge")
    GlassSurface(GlassKind.FROST, FieldShape, modifier.fillMaxWidth().height(FieldHeight).litEdge(lit, colors.light), contentAlignment = Alignment.CenterStart) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LeadingIcon(showsBack, actions.onBack)
            CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(colors.light, colors.light.copy(alpha = SELECTION))) {
                BasicTextField(
                    state = state,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focus)
                        .semantics { contentDescription = label },
                    textStyle = OpenTuneType.Field.forText(state.text.toString()).copy(color = colors.text),
                    cursorBrush = SolidColor(colors.light),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Search),
                    onKeyboardAction = { actions.onSearch() },
                    interactionSource = interactions,
                    decorator = { field ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (state.text.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.search_field_hint),
                                    style = OpenTuneType.Field,
                                    color = colors.textSecondary,
                                    modifier = Modifier.clearAndSetSemantics { },
                                )
                            }
                            field()
                        }
                    },
                )
            }
            if (state.text.isNotEmpty()) {
                RoundButton(
                    R.drawable.ic_close,
                    stringResource(R.string.search_clear_text),
                    actions.onClear,
                    Modifier.padding(end = 4.dp),
                    iconSize = ClearIcon,
                    tint = colors.textSecondary,
                )
            } else {
                Box(Modifier.size(Space4))
            }
        }
    }
}

/** The search icon, or the arrow back. Only the arrow can be pressed. */
@Composable
private fun LeadingIcon(showsBack: Boolean, onBack: () -> Unit) {
    val effects = OpenTuneTheme.effects
    AnimatedContent(
        targetState = showsBack,
        transitionSpec = {
            fadeIn(Motion.fade(Motion.FIELD_ICON, effects)) togetherWith fadeOut(Motion.fade(Motion.FIELD_ICON, effects)) using null
        },
        contentAlignment = Alignment.Center,
        label = "fieldIcon",
    ) { back ->
        if (back) {
            RoundButton(R.drawable.ic_back, stringResource(R.string.search_back), onBack, Modifier.padding(start = 4.dp))
        } else {
            Box(Modifier.padding(start = 4.dp).size(ControlSize.Touch), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_search), null, Modifier.size(ControlSize.Icon), tint = OpenTuneTheme.colors.textSecondary)
            }
        }
    }
}

/** A line of the cover's light round the field, as strong as [lit]. */
private fun Modifier.litEdge(lit: Float, light: Color): Modifier = drawWithContent {
    drawContent()
    if (lit > 0f) {
        val width = EdgeWidth.toPx()
        val radius = FieldHeight.toPx() / 2 - width / 2
        drawRoundRect(
            color = light.copy(alpha = light.alpha * lit),
            topLeft = Offset(width / 2, width / 2),
            size = Size(size.width - width, size.height - width),
            cornerRadius = CornerRadius(radius),
            style = Stroke(width),
        )
    }
}

private val FieldHeight = 56.dp
private val EdgeWidth = 1.5.dp
private val ClearIcon = 20.dp
private val FieldShape = RoundedCornerShape(28.dp)
private val Space4 = 16.dp
private const val SELECTION = 0.35f

@Preview
@Composable
private fun SearchFieldPreview() = OpenTuneTheme {
    SearchField(rememberTextFieldState("night bus"), SearchFieldActions({}, {}, {}), remember { FocusRequester() }, Modifier.padding(16.dp))
}
