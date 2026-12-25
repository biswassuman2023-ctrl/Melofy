package com.opentune.app.ui.feature.home

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.feature.account.AccountActions
import com.opentune.app.ui.feature.account.AccountCard
import com.opentune.app.ui.feature.account.AccountGap
import com.opentune.app.ui.feature.account.AccountNoteText
import com.opentune.app.ui.feature.account.AccountPage
import com.opentune.app.ui.feature.account.AccountPicture
import com.opentune.app.ui.feature.account.AccountTask
import com.opentune.app.ui.feature.account.AccountUi
import com.opentune.app.ui.feature.account.DeletePage
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** The panel's views. Back, and the arrow at the top, lead from each to the one before. */
private enum class PanelView(val title: Int) { MAIN(R.string.accounts_title), ACCOUNT(R.string.account_heading), DELETE(R.string.account_delete_title) }

/** What stands in the panel; it scrolls when the window is low or the text large. */
@Composable
internal fun YourMelofyContent(
    kept: YourMelofy?,
    links: YourMelofyLinks,
    onDismiss: () -> Unit,
    modifier: Modifier,
    account: AccountUi,
    accountActions: AccountActions,
) {
    var wanted by rememberSaveable { mutableStateOf(PanelView.MAIN) }
    val signedIn = account.state as? AccountState.SignedIn
    // Signing out or deleting leads back by itself.
    val view = if (signedIn == null) PanelView.MAIN else wanted
    LaunchedEffect(signedIn == null) { if (signedIn == null) wanted = PanelView.MAIN }
    val back = { wanted = if (view == PanelView.DELETE) PanelView.ACCOUNT else PanelView.MAIN }
    // While something is deleted there is no way back, so that its outcome is always seen.
    val waiting = account.task == AccountTask.DELETING
    BackHandler(enabled = view != PanelView.MAIN) { if (!waiting) back() }
    val lessMotion = OpenTuneTheme.effects.lessMotion
    val fade = if (lessMotion) 0 else VIEW_FADE
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val step = with(LocalDensity.current) { if (lessMotion) 0 else VIEW_STEP.roundToPx() }
    AnimatedContent(
        view,
        modifier,
        // Deeper views come from the end, and Back takes them there again.
        transitionSpec = {
            val way = (if (targetState > initialState) step else -step) * (if (rtl) -1 else 1)
            (fadeIn(tween(fade, delayMillis = fade / 3)) + slideInHorizontally(tween(fade)) { way } togetherWith
                fadeOut(tween(fade / 2)) + slideOutHorizontally(tween(fade)) { -way }) using SizeTransform(clip = false) { _, _ -> tween(fade) }
        },
        label = "panel",
    ) { shown ->
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.Large, vertical = Space.Medium),
            verticalArrangement = Arrangement.spacedBy(Space.Medium),
        ) {
            PanelHead(shown, onBack = back.takeIf { !waiting }, onDismiss = onDismiss)
            when {
                shown == PanelView.MAIN || signedIn == null -> Main(kept, links, onDismiss, account, accountActions) { wanted = PanelView.ACCOUNT }
                shown == PanelView.ACCOUNT -> AccountPage(account, signedIn, accountActions) { wanted = PanelView.DELETE }
                else -> DeletePage(account, signedIn.account, accountActions, onKeep = back)
            }
        }
    }
}

@Composable
private fun PanelHead(view: PanelView, onBack: (() -> Unit)?, onDismiss: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(Modifier.fillMaxWidth().padding(start = if (view == PanelView.MAIN) RowInset else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        if (view != PanelView.MAIN) RoundButton(R.drawable.ic_back, stringResource(R.string.settings_back), { onBack?.invoke() }, tint = colors.text)
        Text(stringResource(view.title), style = OpenTuneType.Section, color = colors.text, modifier = Modifier.weight(1f).semantics { heading() })
        RoundButton(R.drawable.ic_close, stringResource(R.string.dialog_close), onDismiss, iconSize = SmallIcon, tint = colors.textSecondary)
    }
}

/** Who is here; what can be done about it; and, apart from that, what is kept on this phone. */
@Composable
private fun Main(kept: YourMelofy?, links: YourMelofyLinks, onDismiss: () -> Unit, account: AccountUi, accountActions: AccountActions, onAccount: () -> Unit) {
    val go = { action: () -> Unit -> { onDismiss(); action() } }
    AccountCard(account, accountActions, onAccount)
    Column(Modifier.fillMaxWidth()) {
        if (account.state is AccountState.SignedIn) {
            val adding = account.task == AccountTask.SIGNING_IN
            PanelRow(
                stringResource(if (adding) R.string.account_signing_in else R.string.accounts_add),
                R.drawable.ic_add,
                accountActions.onSignIn,
                detail = stringResource(R.string.accounts_add_detail),
                enabled = account.task == null,
                waiting = adding,
            )
            account.note?.let { AccountNoteText(it, Modifier.padding(start = WordsStart, bottom = Space.Small)) }
            PanelRow(stringResource(R.string.accounts_manage), R.drawable.ic_person, onAccount)
        }
        PanelRow(stringResource(R.string.your_melofy_settings), R.drawable.ic_tab_settings, go(links.onSettings))
        Box(Modifier.padding(horizontal = RowInset, vertical = Space.Small).fillMaxWidth().height(1.dp).background(OpenTuneTheme.colors.hairline))
        PanelRow(stringResource(R.string.accounts_library), R.drawable.ic_tab_library, go(links.onLibrary), detail = kept?.inWords())
        PanelRow(stringResource(R.string.your_melofy_files), R.drawable.ic_library_copy, go(links.onLibraryFiles))
    }
}

/** "12 favourites, 3 playlists", and the downloads when there are some. */
@Composable
private fun YourMelofy.inWords(): String = listOfNotNull(
    pluralStringResource(R.plurals.your_melofy_favourites, favourites, favourites),
    pluralStringResource(R.plurals.your_melofy_playlists, playlists, playlists),
    if (downloads > 0) pluralStringResource(R.plurals.your_melofy_downloads, downloads, downloads) else null,
).joinToString(", ")

/** One thing to press: an icon on the line of the account's picture, and its words on the line of the name. */
@Composable
private fun PanelRow(
    label: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    detail: String? = null,
    enabled: Boolean = true,
    waiting: Boolean = false,
) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RowHeight)
            .clickable(interactionSource = null, indication = RowPress, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = RowInset, vertical = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(AccountGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(AccountPicture), contentAlignment = Alignment.Center) {
            if (waiting) {
                CircularProgressIndicator(Modifier.size(SmallIcon), colors.text, strokeWidth = 2.dp)
            } else {
                Icon(painterResource(icon), null, Modifier.size(RowIcon), tint = colors.text)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = OpenTuneType.Song, color = colors.text)
            detail?.let { Text(it, style = OpenTuneType.Artist, color = colors.textSecondary) }
        }
    }
}

private const val VIEW_FADE = 240
private val VIEW_STEP = 28.dp
private val RowPress = PressIndication(RoundedCornerShape(18.dp), shrinks = true)
private val RowHeight = 52.dp
private val RowInset = Space.Small
private val RowIcon = 22.dp
private val SmallIcon = 20.dp

/** Where a row's words begin. */
private val WordsStart = RowInset + AccountPicture + AccountGap
