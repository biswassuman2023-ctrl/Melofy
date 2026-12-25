package com.opentune.app.ui.feature.about

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.MelofyWordmark
import com.opentune.app.ui.feature.settings.AppIconInMascotLight
import com.opentune.app.ui.feature.settings.Note
import com.opentune.app.ui.feature.settings.RowPress
import com.opentune.app.ui.feature.settings.SectionTitle
import com.opentune.app.ui.feature.settings.settingRow
import com.opentune.app.ui.mascot.LocalNight
import com.opentune.app.ui.mascot.NightColours
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** Under the line the mascot looks over, still in its night: the app's own name and what it stands for. */
@Composable
internal fun Identity() {
    Column(Modifier.fillMaxWidth()) {
        Horizon()
        Column(Modifier.padding(start = Space.ScreenEdge, top = Space.XLarge, end = Space.ScreenEdge, bottom = Space.XXLarge)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AppIconInMascotLight(Modifier.size(LogoSize))
                val name = stringResource(R.string.app_name)
                Box(Modifier.clearAndSetSemantics { text = AnnotatedString(name); heading() }) { MelofyWordmark(Modifier.width(WordmarkWidth), onNight = true) }
            }
            Text(stringResource(R.string.about_developed_by, MelofyLinks.DEVELOPER), style = AboutType.Developer, color = NightColours.Words, modifier = Modifier.padding(top = Space.Small))
            Text(stringResource(R.string.about_tagline), style = AboutType.Tagline, color = LocalNight.current.pool, modifier = Modifier.padding(top = Space.XLarge))
            Text(stringResource(R.string.about_description), style = OpenTuneType.Body, color = NightColours.QuietWords, modifier = Modifier.padding(top = Space.Medium))
        }
    }
}

/** Melofy's waterline, brightest under the mascot. */
@Composable
private fun Horizon() {
    val light = LocalNight.current.pool
    Spacer(
        Modifier.fillMaxWidth().height(1.5.dp).background(
            Brush.horizontalGradient(0f to Color.Transparent, 0.35f to light.copy(alpha = 0.22f), 0.74f to light, 1f to light.copy(alpha = 0.1f)),
        ),
    )
}

/** Version, build and channel side by side, or below each other when the text is large. */
@Composable
internal fun BuildFacts(build: MelofyBuild) {
    val facts = listOf(R.string.settings_version to build.version, R.string.about_build to build.number.toString(), R.string.about_channel to build.channel)
    if (LocalDensity.current.fontScale > 1.4f) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.Medium)) { facts.forEach { (name, value) -> Fact(name, value, Modifier.fillMaxWidth()) } }
        return
    }
    val line = OpenTuneTheme.colors.hairline
    Row(Modifier.fillMaxWidth().padding(top = Space.Medium).height(IntrinsicSize.Min)) {
        facts.forEachIndexed { index, (name, value) ->
            if (index > 0) Spacer(Modifier.padding(end = Space.Large).width(1.dp).fillMaxHeight().background(line))
            Fact(name, value, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Fact(@StringRes name: Int, value: String, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) { }) {
    Text(stringResource(name), style = OpenTuneType.Label, color = OpenTuneTheme.colors.textSecondary)
    Text(value, style = AboutType.Machine, color = OpenTuneTheme.colors.text)
}

/** Only there once a release has notes of its own ([ReleaseNotes.of]). */
@Composable
internal fun WhatsNew(notes: ReleaseNotes) {
    SectionTitle(stringResource(R.string.about_whats_new))
    Column(verticalArrangement = Arrangement.spacedBy(Space.Small)) {
        notes.lines.forEach { Text(stringResource(it), style = OpenTuneType.Body, color = OpenTuneTheme.colors.text) }
    }
}

@Composable
internal fun Credits() {
    val colors = OpenTuneTheme.colors
    SectionTitle(stringResource(R.string.about_credits))
    Column(Modifier.padding(top = Space.Small).semantics(mergeDescendants = true) { }) {
        Text(MelofyLinks.DEVELOPER, style = AboutType.CreditName, color = colors.text)
        Text(stringResource(R.string.about_role), style = OpenTuneType.Artist, color = colors.light, modifier = Modifier.padding(top = Space.XSmall))
    }
    Text(stringResource(R.string.about_thanks), style = OpenTuneType.Body, color = colors.textSecondary, modifier = Modifier.padding(top = Space.XLarge, bottom = Space.Medium))
    Thanks.forEach { (what, who) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(Space.Large)) {
            Text(stringResource(what), style = OpenTuneType.Artist, color = colors.textSecondary, modifier = Modifier.weight(0.32f))
            Text(stringResource(who), style = OpenTuneType.Artist, color = colors.text, modifier = Modifier.weight(0.68f))
        }
    }
    Note(stringResource(R.string.about_no_endorsement))
}

/** The services and projects Melofy really uses; the whole list, with licences, is a page of its own. */
private val Thanks = listOf(
    R.string.thanks_music to R.string.thanks_music_who,
    R.string.thanks_server to R.string.thanks_server_who,
    R.string.thanks_playback to R.string.thanks_playback_who,
    R.string.thanks_lyrics to R.string.thanks_lyrics_who,
    R.string.thanks_account to R.string.thanks_account_who,
    R.string.thanks_interface to R.string.thanks_interface_who,
    R.string.thanks_letters to R.string.thanks_letters_who,
    R.string.thanks_within to R.string.thanks_within_who,
)

@Composable
internal fun Community(open: (String) -> Unit) {
    SectionTitle(stringResource(R.string.about_community))
    BrandRow(Brand.DISCORD, R.string.about_discord, R.string.about_discord_detail, divided = false) { open(MelofyLinks.DISCORD) }
    BrandRow(Brand.INSTAGRAM, R.string.about_instagram, R.string.about_instagram_detail) { open(MelofyLinks.INSTAGRAM) }
}

@Composable
private fun BrandRow(brand: Brand, @StringRes title: Int, @StringRes detail: Int, divided: Boolean = true, onClick: () -> Unit) {
    val moves = rememberCoinMoves()
    AboutRow(stringResource(title), stringResource(detail), { moves.again(); onClick() }, divided) { BrandCoin(brand, moves) }
}

@Composable
internal fun Contact(build: MelofyBuild, apps: OtherApps, say: (String) -> Unit) {
    val noMail = stringResource(R.string.about_no_mail, MelofyLinks.EMAIL)
    val device = stringResource(R.string.mail_device, build.version, build.number, build.channel, android.os.Build.VERSION.RELEASE, "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
    val bugSubject = stringResource(R.string.mail_bug_subject)
    val bugBody = stringResource(R.string.mail_bug_body) + device
    val feedback = stringResource(R.string.mail_feedback_subject)
    val help = stringResource(R.string.mail_help_subject)
    fun write(subject: String, body: String) {
        if (!apps.write(subject, body)) say(noMail)
    }
    SectionTitle(stringResource(R.string.about_contact))
    Note(stringResource(R.string.about_contact_note, MelofyLinks.EMAIL))
    IconRow(R.drawable.ic_bug, R.string.about_bug, R.string.about_bug_detail, divided = false) { write(bugSubject, bugBody) }
    IconRow(R.drawable.ic_feedback, R.string.about_feedback, R.string.about_feedback_detail) { write(feedback, "") }
    IconRow(R.drawable.ic_mail, R.string.about_help, R.string.about_help_detail) { write(help, "\n\n$device") }
}

@Composable
internal fun Project(apps: OtherApps, open: (String) -> Unit, say: (String) -> Unit) {
    val name = stringResource(R.string.app_name)
    val words = listOf(name, stringResource(R.string.about_tagline).replace('\n', ' '), "", stringResource(R.string.about_description), "", MelofyLinks.WEBSITE).joinToString("\n")
    val cannotShare = stringResource(R.string.about_cannot_open)
    SectionTitle(name)
    IconRow(R.drawable.ic_website, R.string.about_website, R.string.about_website_detail, divided = false) { open(MelofyLinks.WEBSITE) }
    IconRow(R.drawable.ic_brand_github, R.string.about_source, R.string.about_source_detail) { open(MelofyLinks.SOURCE_CODE) }
    IconRow(R.drawable.ic_share, R.string.about_share, R.string.about_share_detail, leavesMelofy = false) { if (!apps.share(name, words)) say(cannotShare) }
}

@Composable
internal fun Legal(open: (String) -> Unit, onLicences: () -> Unit) {
    SectionTitle(stringResource(R.string.about_legal))
    IconRow(R.drawable.ic_licences, R.string.about_licences, R.string.about_licences_detail, divided = false, leavesMelofy = false, chevron = true, onClick = onLicences)
    DocumentRow(R.drawable.ic_privacy, R.string.about_privacy, MelofyLinks.PRIVACY_POLICY, open)
    DocumentRow(R.drawable.ic_terms, R.string.about_terms, MelofyLinks.TERMS_OF_USE, open)
}

/** A document of Melofy's own. One without an [address] says so and can't be pressed. */
@Composable
private fun DocumentRow(@DrawableRes icon: Int, @StringRes title: Int, address: String?, open: (String) -> Unit) =
    IconRow(icon, title, if (address == null) R.string.about_unpublished else R.string.about_document, onClick = address?.let { { open(it) } })

@Composable
internal fun Farewell() = Text(
    stringResource(R.string.about_farewell),
    style = OpenTuneType.Artist,
    color = OpenTuneTheme.colors.textSecondary,
    textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().padding(top = Space.Huge, bottom = Space.XLarge),
)

@Composable
private fun IconRow(
    @DrawableRes icon: Int,
    @StringRes title: Int,
    @StringRes detail: Int,
    divided: Boolean = true,
    leavesMelofy: Boolean = true,
    chevron: Boolean = false,
    onClick: (() -> Unit)?,
) = AboutRow(stringResource(title), stringResource(detail), onClick, divided, leavesMelofy, chevron) {
    Box(Modifier.size(IconRoom), contentAlignment = Alignment.CenterStart) {
        Icon(painterResource(icon), null, Modifier.size(ControlSize.Icon), tint = if (onClick == null) OpenTuneTheme.colors.textSecondary else OpenTuneTheme.colors.light)
    }
}

/** One line of About: a symbol, its name and what it is. An arrow says when it leads out of Melofy. */
@Composable
private fun AboutRow(
    title: String,
    detail: String,
    onClick: (() -> Unit)?,
    divided: Boolean = true,
    leavesMelofy: Boolean = true,
    chevron: Boolean = false,
    symbol: @Composable () -> Unit,
) {
    val colors = OpenTuneTheme.colors
    Row(
        Modifier
            .settingRow(divided)
            .then(if (onClick == null) Modifier.semantics(mergeDescendants = true) { } else Modifier.clickable(interactionSource = null, indication = RowPress, role = Role.Button, onClick = onClick)),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        symbol()
        Column(Modifier.weight(1f)) {
            Text(title, style = OpenTuneType.Song, color = if (onClick == null) colors.textSecondary else colors.text)
            Text(detail, style = OpenTuneType.Artist, color = colors.textSecondary)
        }
        when {
            onClick == null -> Unit
            chevron -> Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(ArrowSize), tint = colors.textSecondary)
            leavesMelofy -> Icon(painterResource(R.drawable.ic_leaves), null, Modifier.size(ArrowSize), tint = colors.textSecondary)
        }
    }
}

private val LogoSize = 56.dp
private val WordmarkWidth = 196.dp
private val IconRoom = 32.dp
private val ArrowSize = 20.dp
