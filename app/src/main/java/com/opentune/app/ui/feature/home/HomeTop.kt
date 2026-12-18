package com.opentune.app.ui.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/**
 * The top of Home: the app's name, the round button to "Your Melofy", and under them the greeting,
 * which is the screen's heading.
 */
@Composable
internal fun HomeTop(greeting: DayPart, onYourMelofy: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = Space.ScreenEdge)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            // The name is decoration here: TalkBack already says Melofy, and the greeting is the heading.
            Text(
                stringResource(R.string.home_wordmark),
                style = OpenTuneType.Wordmark,
                color = colors.text,
                modifier = Modifier.clearAndSetSemantics { },
            )
            GlassSurface(GlassKind.FROST, CircleShape, Modifier.size(ControlSize.Touch), contentAlignment = Alignment.Center) {
                RoundButton(R.drawable.ic_person, stringResource(R.string.your_melofy), onYourMelofy, tint = colors.textSecondary)
            }
        }
        Text(
            text = greeting.text(),
            style = OpenTuneType.Title,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = GreetingGap).semantics { heading() },
        )
    }
}

@Composable
internal fun DayPart.text(): String = stringResource(
    when (this) {
        DayPart.MORNING -> R.string.home_greeting_morning
        DayPart.AFTERNOON -> R.string.home_greeting_afternoon
        DayPart.EVENING -> R.string.home_greeting_evening
    },
)

private val GreetingGap = 14.dp
