package com.opentune.app.ui.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opentune.app.R
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import java.time.format.TextStyle
import androidx.compose.ui.platform.LocalLocale

/**
 * The way into Search, and Settings beside it. Over a cover they are lenses with white marks;
 * over the plain field, frost in the text colour.
 */
@Composable
internal fun HomeTop(onCover: Boolean, onSearch: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val kind = if (onCover) GlassKind.LENS else GlassKind.FROST
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = Space.Large),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassSurface(
            kind = kind,
            shape = EntryShape,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = ControlSize.Touch)
                .clip(EntryShape)
                .clickable(interactionSource = null, indication = EntryPress, role = Role.Button, onClick = onSearch),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = Space.Small),
                horizontalArrangement = Arrangement.spacedBy(Space.Medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_search), null, Modifier.size(ControlSize.Icon), tint = LocalContentColor.current)
                Text(
                    stringResource(R.string.search_field_hint),
                    style = EntryText,
                    color = LocalContentColor.current,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        GlassSurface(kind, CircleShape, Modifier.size(ControlSize.Touch), contentAlignment = Alignment.Center) {
            RoundButton(R.drawable.ic_settings, stringResource(R.string.home_settings), onSettings)
        }
    }
}

/** "Thursday night", in the colour it is given; the screen's heading for TalkBack. */
@Composable
internal fun GreetingText(greeting: Greeting, onCover: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = greeting.text(),
        style = OpenTuneType.Section,
        color = if (onCover) OnCoverWhite else OpenTuneTheme.colors.text,
        modifier = modifier.padding(horizontal = Space.ScreenEdge).semantics { heading() },
    )
}

@Composable
internal fun Greeting.text(): String {
    val name = day.getDisplayName(TextStyle.FULL, LocalLocale.current.platformLocale)
    return stringResource(
        when (part) {
            DayPart.MORNING -> R.string.home_greeting_morning
            DayPart.AFTERNOON -> R.string.home_greeting_afternoon
            DayPart.EVENING -> R.string.home_greeting_evening
            DayPart.NIGHT -> R.string.home_greeting_night
        },
        name,
    )
}

private val EntryShape = RoundedCornerShape(24.dp)
private val EntryPress = PressIndication(EntryShape, shrinks = true)
private val EntryText = OpenTuneType.Chip.copy(fontSize = 16.sp)
internal val OnCoverWhite = Color.White
