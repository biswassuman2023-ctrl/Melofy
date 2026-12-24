package com.opentune.app.ui.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.MelofyWordmark
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/**
 * The top of Home: the app's name, the round button to "Your Melofy", and under them the greeting,
 * which is the screen's heading. [turned] on its side there is little height: the greeting takes the
 * name's place beside the button, so the first card is seen whole above the dock.
 */
@Composable
internal fun HomeTop(greeting: DayPart, onYourMelofy: () -> Unit, modifier: Modifier = Modifier, turned: Boolean = false) {
    val colors = OpenTuneTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = Space.ScreenEdge)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            // The name is decoration here: TalkBack already says Melofy, and the greeting is the heading.
            if (turned) {
                Greeting(greeting, OpenTuneType.Title, Modifier.weight(1f))
            } else {
                MelofyWordmark(Modifier.width(WordmarkWidth))
            }
            GlassSurface(GlassKind.FROST, CircleShape, Modifier.size(ControlSize.Touch), contentAlignment = Alignment.Center) {
                RoundButton(R.drawable.ic_person, stringResource(R.string.your_melofy), onYourMelofy, tint = colors.textSecondary)
            }
        }
        // At its largest it fits one line of a narrow phone only at the usual text size.
        val large = LocalDensity.current.fontScale <= LARGE_UP_TO
        if (!turned) Greeting(greeting, if (large) OpenTuneType.Hero else OpenTuneType.Title, Modifier.padding(top = GreetingGap))
    }
}

@Composable
private fun Greeting(greeting: DayPart, style: TextStyle, modifier: Modifier) = Text(
    text = greeting.text(),
    style = style,
    color = OpenTuneTheme.colors.text,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier.semantics { heading() },
)

@Composable
internal fun DayPart.text(): String = stringResource(
    when (this) {
        DayPart.MORNING -> R.string.home_greeting_morning
        DayPart.AFTERNOON -> R.string.home_greeting_afternoon
        DayPart.EVENING -> R.string.home_greeting_evening
    },
)

private const val LARGE_UP_TO = 1.1f
private val GreetingGap = 14.dp
private val WordmarkWidth = 118.dp
