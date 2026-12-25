package com.opentune.app.ui.feature.home

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.MelofyAccount
import com.opentune.app.ui.components.MelofyWordmark
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.feature.account.Portrait
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/**
 * The top of Home: the app's name, across from it the user's own picture, which opens "Your Melofy",
 * and under them the greeting, which is the screen's heading. [turned] on its side there is little
 * height: the greeting takes the name's place, so the first card is seen whole above the dock.
 */
@Composable
internal fun HomeTop(
    greeting: DayPart,
    account: AccountState,
    onYourMelofy: () -> Unit,
    modifier: Modifier = Modifier,
    turned: Boolean = false,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = Space.ScreenEdge)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.Medium), verticalAlignment = Alignment.CenterVertically) {
            // The name is decoration here: TalkBack already says Melofy, and the greeting is the heading.
            if (turned) {
                Greeting(greeting, Modifier.weight(1f))
            } else {
                MelofyWordmark(Modifier.width(WordmarkWidth))
                Spacer(Modifier.weight(1f))
            }
            AccountButton((account as? AccountState.SignedIn)?.account, onYourMelofy)
        }
        if (!turned) Greeting(greeting, Modifier.padding(top = GreetingGap))
    }
}

/** Who is signed in, in a fine ring of the cover's light; with nobody, a figure in a plain ring. */
@Composable
private fun AccountButton(account: MelofyAccount?, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val label = stringResource(R.string.your_melofy)
    val who = account?.let { it.name ?: it.email }?.let { stringResource(R.string.account_signed_in_as, it) }
    Box(
        Modifier
            .size(ControlSize.Touch)
            .clickable(interactionSource = null, indication = PortraitPress, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                who?.let { stateDescription = it }
            }
            .border(RingWidth, if (account != null) colors.light else colors.hairline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Portrait(account, PortraitSize)
    }
}

@Composable
private fun Greeting(greeting: DayPart, modifier: Modifier) = Text(
    text = greeting.text(),
    style = OpenTuneType.Greeting,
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

private val GreetingGap = 10.dp
private val WordmarkWidth = 102.dp
private val PortraitSize = 40.dp
private val RingWidth = 1.5.dp
private val PortraitPress = PressIndication(CircleShape, shrinks = true)
