package com.opentune.app.ui.feature.home

import androidx.annotation.DrawableRes
import androidx.activity.compose.BackHandler
import androidx.annotation.PluralsRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.RoundButton
import com.opentune.app.ui.feature.account.AccountActions
import com.opentune.app.ui.feature.account.AccountCard
import com.opentune.app.ui.feature.account.AccountPage
import com.opentune.app.ui.feature.account.AccountTask
import com.opentune.app.ui.feature.account.AccountUi
import com.opentune.app.ui.feature.account.DeletePage
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** The panel's views. Back, and the arrow at the top, lead from each to the one before. */
private enum class PanelView(val title: Int) { MAIN(R.string.your_melofy), ACCOUNT(R.string.account_heading), DELETE(R.string.account_delete_title) }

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
    val fade = if (OpenTuneTheme.effects.lessMotion) 0 else VIEW_FADE
    AnimatedContent(
        view,
        modifier,
        transitionSpec = { (fadeIn(tween(fade, delayMillis = fade / 2)) togetherWith fadeOut(tween(fade / 2))) using SizeTransform(clip = false) { _, _ -> tween(fade) } },
        label = "panel",
    ) { shown ->
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Space.Large),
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
    Row(Modifier.fillMaxWidth().padding(start = if (view == PanelView.MAIN) Space.Small else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        if (view != PanelView.MAIN) RoundButton(R.drawable.ic_back, stringResource(R.string.settings_back), { onBack?.invoke() }, tint = colors.text)
        Text(
            stringResource(view.title),
            style = if (view == PanelView.MAIN) OpenTuneType.Title else OpenTuneType.Section,
            color = colors.text,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        RoundButton(R.drawable.ic_close, stringResource(R.string.dialog_close), onDismiss, tint = colors.text)
    }
}

/** Who is here, what is kept on this phone, and the ways on. */
@Composable
private fun Main(kept: YourMelofy?, links: YourMelofyLinks, onDismiss: () -> Unit, account: AccountUi, accountActions: AccountActions, onAccount: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val go = { action: () -> Unit -> { onDismiss(); action() } }
    AccountCard(account, accountActions, onAccount)
    Text(
        stringResource(R.string.your_melofy_kept),
        style = OpenTuneType.Artist,
        color = colors.textSecondary,
        modifier = Modifier.padding(start = Space.Small, top = Space.XSmall),
    )
    KeptSummary(kept, go(links.onLibrary))
    Column(Modifier.fillMaxWidth().well()) {
        PanelRow(R.string.your_melofy_files, R.string.your_melofy_files_detail, R.drawable.ic_library_copy, go(links.onLibraryFiles))
        Box(Modifier.padding(start = LineStart, end = Space.Large).fillMaxWidth().height(1.dp).background(colors.hairline))
        PanelRow(R.string.your_melofy_settings, R.string.your_melofy_settings_detail, R.drawable.ic_settings, go(links.onSettings))
    }
}

/** How much is kept, as one way into the Library. Until [kept] is known its room is there, without numbers. */
@Composable
private fun KeptSummary(kept: YourMelofy?, onClick: () -> Unit) {
    val spoken = if (kept == null) {
        stringResource(R.string.destination_library)
    } else {
        listOfNotNull(
            pluralStringResource(R.plurals.your_melofy_favourites, kept.favourites, kept.favourites),
            pluralStringResource(R.plurals.your_melofy_playlists, kept.playlists, kept.playlists),
            if (kept.downloads > 0) pluralStringResource(R.plurals.your_melofy_downloads, kept.downloads, kept.downloads) else null,
        ).joinToString(", ")
    }
    // Large text has no room side by side: the counts then stand under each other.
    val stacked = LocalDensity.current.fontScale > SIDE_BY_SIDE_UP_TO
    Row(
        Modifier
            .fillMaxWidth()
            .well()
            .clickable(interactionSource = null, indication = WellPress, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { text = AnnotatedString(spoken) }
            .padding(Space.Large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (stacked) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.Medium)) { Cells(kept, stacked, Modifier) }
        } else {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Space.Small)) { Cells(kept, stacked, Modifier.weight(1f)) }
        }
        Forward()
    }
}

@Composable
private fun Cells(kept: YourMelofy?, stacked: Boolean, modifier: Modifier) {
    Cell(R.drawable.ic_star_filled, kept?.favourites, R.plurals.your_melofy_favourites_name, stacked, modifier)
    Cell(R.drawable.ic_library_music, kept?.playlists, R.plurals.your_melofy_playlists_name, stacked, modifier)
    if (kept != null && kept.downloads > 0) Cell(R.drawable.ic_download, kept.downloads, R.plurals.your_melofy_downloads_name, stacked, modifier)
}

@Composable
private fun Cell(@DrawableRes icon: Int, count: Int?, @PluralsRes name: Int, stacked: Boolean, modifier: Modifier) {
    val colors = OpenTuneTheme.colors
    val picture = @Composable { Icon(painterResource(icon), null, Modifier.size(SmallIcon), tint = colors.light) }
    val number = @Composable { Text(count?.toString() ?: " ", style = OpenTuneType.Title, color = colors.text, maxLines = 1) }
    val words = @Composable { Text(pluralStringResource(name, count ?: 0), style = OpenTuneType.Label, color = colors.textSecondary, maxLines = 1) }
    if (stacked) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(Space.Medium), verticalAlignment = Alignment.CenterVertically) {
            picture()
            number()
            words()
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.XSmall)) {
            picture()
            number()
            words()
        }
    }
}

@Composable
private fun PanelRow(label: Int, detail: Int, @DrawableRes icon: Int, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RowHeight)
            .clickable(interactionSource = null, indication = WellPress, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.Medium, vertical = Space.Medium),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(LensSize).background(colors.text.copy(alpha = LENS), CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(SmallIcon), tint = colors.text)
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = OpenTuneType.Song, color = colors.text)
            Text(stringResource(detail), style = OpenTuneType.Artist, color = colors.textSecondary)
        }
        Forward()
    }
}

@Composable
private fun Forward() = Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(SmallIcon), tint = OpenTuneTheme.colors.textSecondary)

/** A quiet group on the panel: a little of the text colour, and a hairline round it. */
@Composable
private fun Modifier.well(): Modifier {
    val colors = OpenTuneTheme.colors
    return clip(WellShape).background(colors.text.copy(alpha = WELL)).border(1.dp, colors.hairline, WellShape)
}

private const val VIEW_FADE = 200
private const val SIDE_BY_SIDE_UP_TO = 1.3f
private const val WELL = 0.06f
private const val LENS = 0.08f
private val WellShape = RoundedCornerShape(24.dp)
private val WellPress = PressIndication(WellShape)
private val RowHeight = 64.dp
private val LensSize = 40.dp
private val SmallIcon = 20.dp

/** The line between the rows starts under their words. */
private val LineStart = Space.Medium + LensSize + Space.Medium
