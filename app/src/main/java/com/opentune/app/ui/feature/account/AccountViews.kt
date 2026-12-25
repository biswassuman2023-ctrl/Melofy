package com.opentune.app.ui.feature.account

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.MelofyAccount
import com.opentune.app.domain.model.SyncStatus
import com.opentune.app.ui.components.LocalImageLoader
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the account's parts of the panel can do. */
@Immutable
class AccountActions(
    /** Google's sheet: to sign in, or to change to another account. */
    val onSignIn: () -> Unit = {},
    val onSignOut: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** The panel was opened. */
    val onOpened: () -> Unit = {},
    val onSync: () -> Unit = {},
    val onKeepSettings: (Boolean) -> Unit = {},
    val onKeepHistory: (Boolean) -> Unit = {},
)

/** The account's place at the top of the switcher: the way in, or who is signed in. */
@Composable
internal fun AccountCard(ui: AccountUi, actions: AccountActions, onOpen: () -> Unit) {
    when (val state = ui.state) {
        // The room of the card, so that nothing moves when the answer comes a moment later.
        AccountState.Loading -> Box(Modifier.fillMaxWidth().heightIn(min = CardHeight).accountWell())
        AccountState.NotSetUp -> Text(
            stringResource(R.string.account_not_set_up),
            style = OpenTuneType.Artist,
            color = OpenTuneTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = Space.Small),
        )
        is AccountState.SignedOut -> Invitation(ui, state.ended, actions)
        is AccountState.SignedIn -> ActiveAccount(state.account, ui.sync, onOpen)
    }
}

@Composable
private fun Invitation(ui: AccountUi, ended: Boolean, actions: AccountActions) {
    val colors = OpenTuneTheme.colors
    Column(
        Modifier.fillMaxWidth().accountWell(lit = true).padding(Space.Large),
        verticalArrangement = Arrangement.spacedBy(Space.Medium),
    ) {
        Text(stringResource(R.string.account_invite), style = OpenTuneType.Section, color = colors.text, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.account_invite_detail), style = OpenTuneType.Artist, color = colors.textSecondary)
        val note = ui.note?.text ?: R.string.account_ended.takeIf { ended }
        note?.let { Note(it, isProblem = ui.note != AccountNote.DELETED) }
        GoogleButton(waiting = ui.task == AccountTask.SIGNING_IN, onClick = actions.onSignIn)
    }
}

/** The account in use: marked with a tick, and leading to its own view. */
@Composable
private fun ActiveAccount(account: MelofyAccount, sync: SyncStatus, onOpen: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val active = stringResource(R.string.accounts_active)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.text.copy(alpha = 0.08f))
            .clickable(interactionSource = null, indication = CardPress, role = Role.Button, onClick = onOpen)
            .semantics { stateDescription = active }
            .padding(horizontal = Space.Small, vertical = Space.Medium),
        horizontalArrangement = Arrangement.spacedBy(AccountGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Portrait(account, AccountPicture)
        Column(Modifier.weight(1f)) {
            SongText(account.shownName(), OpenTuneType.Song.copy(fontWeight = FontWeight.SemiBold), color = colors.text, maxLines = 1)
            account.email?.takeIf { account.name != null }?.let {
                Text(it, style = OpenTuneType.Artist, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            SyncLine(sync, Modifier.padding(top = Space.XSmall))
        }
        Icon(painterResource(R.drawable.ic_check), null, Modifier.padding(end = Space.Small).size(22.dp), tint = colors.text)
    }
}

/** The account's own view of the panel. */
@Composable
internal fun AccountPage(ui: AccountUi, state: AccountState.SignedIn, actions: AccountActions, onDelete: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val account = state.account
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.Medium), horizontalAlignment = Alignment.CenterHorizontally) {
        Portrait(account, 96.dp, Modifier.padding(top = Space.Small), glow = true)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            SongText(account.shownName(), OpenTuneType.Title.copy(textAlign = TextAlign.Center), color = colors.text, maxLines = 2)
            account.email?.takeIf { account.name != null }?.let {
                Text(it, style = OpenTuneType.Artist, color = colors.textSecondary, textAlign = TextAlign.Center)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalAlignment = Alignment.CenterVertically) {
                if (state.confirmed) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp), tint = colors.light)
                Text(
                    stringResource(if (state.confirmed) R.string.account_signed_in else R.string.account_signed_in_offline),
                    style = OpenTuneType.Label,
                    color = colors.text,
                    textAlign = TextAlign.Center,
                )
            }
            account.since?.let {
                Text(stringResource(R.string.account_since, monthAndYear(it)), style = OpenTuneType.Label, color = colors.textSecondary)
            }
        }
        ui.note?.let { Note(it.text) }
        SyncCard(ui.sync, enabled = ui.task == null, onSync = actions.onSync)
        ui.sync.extras?.let { ExtrasCard(it, actions) }
        GoogleButton(R.string.account_switch, waiting = ui.task == AccountTask.SIGNING_IN, enabled = ui.task == null, onClick = actions.onSignIn)
        WideButton(
            stringResource(if (ui.task == AccountTask.SIGNING_OUT) R.string.account_signing_out else R.string.account_sign_out),
            actions.onSignOut,
            enabled = ui.task == null,
        )
        QuietButton(stringResource(R.string.account_delete), colors.error, onDelete, enabled = ui.task == null)
    }
}

/** What goes and what stays, before anything is deleted. */
@Composable
internal fun DeletePage(ui: AccountUi, account: MelofyAccount, actions: AccountActions, onKeep: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val deleting = ui.task == AccountTask.DELETING
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.Medium)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.Medium), verticalAlignment = Alignment.CenterVertically) {
            Portrait(account, 40.dp)
            Text(account.email ?: account.shownName(), style = OpenTuneType.Artist, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Fate(R.string.account_delete_goes, R.string.account_delete_goes_detail, colors.error)
        Fate(R.string.account_delete_stays, R.string.account_delete_stays_detail, colors.light)
        ui.note?.let { Note(it.text) }
        WideButton(
            stringResource(if (deleting) R.string.account_deleting else R.string.account_delete_confirm),
            actions.onDelete,
            enabled = ui.task == null,
            waiting = deleting,
            fill = colors.error,
            words = colors.solid,
        )
        WideButton(stringResource(R.string.account_delete_keep), onKeep, enabled = ui.task == null)
    }
}

@Composable
private fun Fate(@StringRes title: Int, @StringRes detail: Int, mark: Color) {
    val colors = OpenTuneTheme.colors
    Row(
        Modifier.fillMaxWidth().accountWell().padding(Space.Large).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
    ) {
        Box(Modifier.padding(top = 7.dp).size(8.dp).background(mark, CircleShape))
        Column {
            Text(stringResource(title), style = OpenTuneType.Song, color = colors.text)
            Text(stringResource(detail), style = OpenTuneType.Artist, color = colors.textSecondary)
        }
    }
}

/**
 * The picture Google has, or the first letter of the name on the cover's light. The picture isn't
 * kept on disk, so nothing of it is left after signing out. With nobody signed in ([account] is
 * null), a figure. TalkBack passes over it.
 */
@Composable
internal fun Portrait(account: MelofyAccount?, size: Dp, modifier: Modifier = Modifier, glow: Boolean = false) {
    val colors = OpenTuneTheme.colors
    val images = LocalImageLoader.current
    val context = LocalContext.current
    val picture = remember(account?.pictureUrl) { account?.pictureUrl?.let(::largePortraitUrl) }
    var shown by remember(picture) { mutableStateOf(false) }
    val lit = Brush.linearGradient(listOf(lerp(colors.solid, colors.light, 0.5f), lerp(colors.solid, colors.light, 0.18f)))
    val halo = if (glow && !OpenTuneTheme.effects.solidPanels) {
        Modifier.drawBehind {
            val reach = this.size.minDimension * 0.95f
            drawCircle(Brush.radialGradient(listOf(colors.light.copy(alpha = 0.34f), Color.Transparent), center, reach), reach)
        }
    } else {
        Modifier
    }
    Box(modifier.then(halo).size(size).clip(CircleShape).background(lit).border(1.dp, colors.hairline, CircleShape).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        val letter = (account?.name ?: account?.email)?.firstOrNull { it.isLetterOrDigit() }?.uppercase()
        when {
            shown -> Unit
            letter != null -> Text(letter, style = if (size > 60.dp) OpenTuneType.Hero else OpenTuneType.Section, color = colors.text)
            else -> Icon(painterResource(R.drawable.ic_person), null, Modifier.size(size / 2), tint = colors.text)
        }
        if (picture != null && images != null) {
            AsyncImage(
                model = remember(context, picture) { ImageRequest.Builder(context).data(picture).diskCachePolicy(CachePolicy.DISABLED).build() },
                contentDescription = null,
                imageLoader = images,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onState = { shown = it is AsyncImagePainter.State.Success },
            )
        }
    }
}

/** Google gives its pictures 96 pixels wide, too few for a phone: the same picture, larger. Other addresses stay as they are. */
internal fun largePortraitUrl(url: String): String =
    if (GooglePicture.containsMatchIn(url)) url.replace(GoogleSize, "=s$PORTRAIT_PIXELS-c") else url

private val GooglePicture = Regex("""^https://[a-z0-9-]+\.googleusercontent\.com/""")
private val GoogleSize = Regex("""=s\d+-c$""")
private const val PORTRAIT_PIXELS = 384

/** Google's button in Melofy's shape: its mark, words and colours are the ones its branding rules give. */
@Composable
private fun GoogleButton(@StringRes label: Int = R.string.account_google, waiting: Boolean, enabled: Boolean = !waiting, onClick: () -> Unit) {
    val dark = !OpenTuneTheme.colors.isDark
    val words = if (dark) Color(0xFFE3E3E3) else Color(0xFF1F1F1F)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = ButtonHeight)
            .clip(ButtonShape)
            .background(if (dark) Color(0xFF131314) else Color.White)
            .border(1.dp, if (dark) Color(0xFF8E918F) else Color(0xFF747775), ButtonShape)
            .clickable(interactionSource = null, indication = ButtonPress, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.Large, vertical = Space.Medium),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (waiting) CircularProgressIndicator(Modifier.size(20.dp), words, strokeWidth = 2.dp) else Image(painterResource(R.drawable.ic_google), null, Modifier.size(20.dp))
        Text(stringResource(if (waiting) R.string.account_signing_in else label), style = OpenTuneType.Chip, color = words)
    }
}

@Composable
internal fun WideButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    waiting: Boolean = false,
    fill: Color = OpenTuneTheme.colors.text.copy(alpha = 0.07f),
    words: Color = OpenTuneTheme.colors.text,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = ButtonHeight)
            .clip(ButtonShape)
            .background(fill)
            .border(1.dp, OpenTuneTheme.colors.hairline, ButtonShape)
            .clickable(interactionSource = null, indication = ButtonPress, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.Large, vertical = Space.Medium),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (waiting) CircularProgressIndicator(Modifier.size(20.dp), words, strokeWidth = 2.dp)
        Text(text, style = OpenTuneType.Chip, color = words)
    }
}

@Composable
private fun QuietButton(text: String, color: Color, onClick: () -> Unit, enabled: Boolean) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(ButtonShape)
            .clickable(interactionSource = null, indication = ButtonPress, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.Large),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = OpenTuneType.Chip, color = color) }
}

/** What went wrong, or right, with the last thing asked of the account. */
@Composable
internal fun AccountNoteText(note: AccountNote, modifier: Modifier = Modifier) = Box(modifier) { Note(note.text, isProblem = note != AccountNote.DELETED) }

/** Read out by TalkBack as soon as it appears. */
@Composable
private fun Note(@StringRes text: Int, isProblem: Boolean = true) {
    val colors = OpenTuneTheme.colors
    Text(
        stringResource(text),
        style = OpenTuneType.Artist,
        color = if (isProblem) colors.error else colors.text,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun MelofyAccount.shownName(): String = name ?: email ?: stringResource(R.string.account_no_name)

@Composable
private fun monthAndYear(time: java.time.Instant): String {
    val locale = LocalLocale.current.platformLocale
    return remember(time, locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(time.atZone(ZoneId.systemDefault())) }
}

/** A quiet group; [lit] gives it a little of the cover's light, so the account reads as the user's own. */
@Composable
internal fun Modifier.accountWell(lit: Boolean = false): Modifier {
    val colors = OpenTuneTheme.colors
    val quiet = colors.text.copy(alpha = 0.06f)
    return clip(CardShape)
        .background(Brush.linearGradient(listOf(if (lit) colors.light.copy(alpha = 0.2f) else quiet, quiet)))
        .border(1.dp, colors.hairline, CardShape)
}

private val AccountNote.text: Int
    @StringRes get() = when (this) {
        AccountNote.OFFLINE -> R.string.account_note_offline
        AccountNote.BUSY -> R.string.account_note_busy
        AccountNote.REFUSED -> R.string.account_note_refused
        AccountNote.SERVICE -> R.string.account_note_service
        AccountNote.NOT_SAVED -> R.string.account_note_not_saved
        AccountNote.ENDED -> R.string.account_ended
        AccountNote.NOT_DELETED -> R.string.account_note_not_deleted
        AccountNote.UNSURE_DELETED -> R.string.account_note_unsure
        AccountNote.NO_PLAY_SERVICES -> R.string.account_note_play_services
        AccountNote.NO_GOOGLE_ACCOUNT -> R.string.account_note_no_google
        AccountNote.GOOGLE_FAILED -> R.string.account_note_google_failed
        AccountNote.DELETED -> R.string.account_note_deleted
    }

/** The picture of the account in use, and from it to the name: the switcher's rows keep to the same lines. */
internal val AccountPicture = 48.dp
internal val AccountGap = Space.Medium
private val CardHeight = 76.dp
private val ButtonHeight = 52.dp
private val CardShape = RoundedCornerShape(24.dp)
private val ButtonShape = RoundedCornerShape(26.dp)
private val CardPress = PressIndication(CardShape)
private val ButtonPress = PressIndication(ButtonShape, shrinks = true)
