package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.feature.account.AccountUi
import com.opentune.app.ui.feature.account.Portrait
import com.opentune.app.ui.feature.account.SyncLine
import com.opentune.app.ui.feature.account.shownName
import com.opentune.app.ui.mascot.Gesture
import com.opentune.app.ui.mascot.InMascotLight
import com.opentune.app.ui.mascot.MascotState
import com.opentune.app.ui.mascot.rememberMascot
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/**
 * Settings' first page: the mascot at night, then who is signed in, the two parts changed most as
 * tiles that say how they are set, and the others as lists. A window wider than it is tall has the
 * night at its start and the parts beside it.
 */
@Composable
fun SettingsMenu(
    ui: SettingsUiState,
    padding: PaddingValues,
    onBack: (() -> Unit)?,
    onOpen: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
    account: AccountUi = AccountUi(),
) = InMascotLight {
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val turned = maxWidth > maxHeight
        val part = if (LocalDensity.current.fontScale > LARGE_TEXT) HERO_WITH_LARGE_TEXT else HERO
        val heroHeight = (maxHeight * part).coerceIn(LeastHero, MostHero)
        val night = with(LocalDensity.current) { heroHeight.roundToPx() }
        val mascot = rememberMascot { turned || scroll.value < night }
        val open: (SettingsSection) -> Unit = { mascot.react(Gesture.HOP); onOpen(it) }
        val direction = LocalLayoutDirection.current
        val start = padding.calculateStartPadding(direction)
        val end = padding.calculateEndPadding(direction)
        val top = padding.calculateTopPadding()
        val bottom = padding.calculateBottomPadding()
        SettingsGround(scroll, night, turned = turned, underDock = (bottom - Space.XLarge).coerceAtLeast(0.dp)) {
            if (turned) {
                Row(Modifier.fillMaxSize()) {
                    SettingsHero(mascot, PaddingValues(start, top, bottom = bottom), onBack, turned = true, Modifier.width(start + (this@BoxWithConstraints.maxWidth - start) * TURNED_HERO).fillMaxHeight())
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll).padding(top = top + Space.Small, end = end, bottom = bottom)) {
                        Parts(ui, account, open)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    SettingsHero(mascot, PaddingValues(start, top, end), onBack, turned = false, Modifier.fillMaxWidth().height(heroHeight))
                    Column(Modifier.padding(start = start, end = end, bottom = bottom)) { Parts(ui, account, open) }
                }
            }
        }
    }
}

@Composable
private fun Parts(ui: SettingsUiState, account: AccountUi, onOpen: (SettingsSection) -> Unit) {
    val there = ui.sections
    Column(Modifier.padding(horizontal = Space.ScreenEdge).widthIn(max = WidestParts)) {
        if (SettingsSection.ACCOUNT in there && account.state != AccountState.NotSetUp) {
            AccountRow(account) { onOpen(SettingsSection.ACCOUNT) }
        } else {
            Spacer(Modifier.height(Space.Large))
        }
        Tiles(ui, there.filter { it.group == SettingsGroup.LEADING }, onOpen)
        for (group in listOf(SettingsGroup.MUSIC, SettingsGroup.APP)) {
            val parts = there.filter { it.group == group }
            if (parts.isEmpty()) continue
            GroupTitle(stringResource(if (group == SettingsGroup.MUSIC) R.string.settings_group_music else R.string.settings_group_app))
            parts.forEachIndexed { index, section -> PartRow(section, ui.now(section), divided = index > 0) { onOpen(section) } }
        }
    }
}

/** The tiles side by side, or under each other when large text leaves no room. */
@Composable
private fun Tiles(ui: SettingsUiState, parts: List<SettingsSection>, onOpen: (SettingsSection) -> Unit) {
    if (LocalDensity.current.fontScale > LARGE_TEXT) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.Medium)) { parts.forEach { Tile(it, ui.now(it), Modifier.fillMaxWidth()) { onOpen(it) } } }
    } else {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.Medium)) {
            parts.forEach { Tile(it, ui.now(it), Modifier.weight(1f).fillMaxHeight()) { onOpen(it) } }
        }
    }
}

/** Clear material, lit from above: light on its upper edge, nothing on its lower one. */
@Composable
private fun Tile(section: SettingsSection, detail: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Column(
        modifier
            .heightIn(min = TileHeight)
            .clip(TileShape)
            .background(if (colors.isDark) Brush.verticalGradient(listOf(colors.rimB.copy(alpha = 0.16f), colors.rimB.copy(alpha = 0.05f))) else SolidColor(colors.solid))
            .border(1.dp, Brush.verticalGradient(0f to colors.text.copy(alpha = 0.3f), 0.55f to colors.text.copy(alpha = 0.06f), 1f to Color.Transparent), TileShape)
            .clickable(interactionSource = null, indication = TilePress, role = Role.Button, onClick = onClick)
            .padding(Space.Large),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(section.icon), null, Modifier.size(TileIcon), tint = colors.light)
            Spacer(Modifier.weight(1f))
            Forward()
        }
        Spacer(Modifier.weight(1f).heightIn(min = Space.XLarge))
        Text(stringResource(section.title), style = OpenTuneType.Section, color = colors.text)
        Text(detail, style = OpenTuneType.Artist, color = colors.textSecondary)
    }
}

@Composable
private fun PartRow(section: SettingsSection, detail: String, divided: Boolean, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val line = colors.hairline
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = PartHeight)
            .drawBehind { if (divided) underWords(line) }
            .clickable(interactionSource = null, indication = RowPress, role = Role.Button, onClick = onClick)
            .padding(vertical = Space.Medium),
        horizontalArrangement = Arrangement.spacedBy(WordsAfterIcon),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(section.icon), null, Modifier.size(ControlSize.Icon), tint = colors.light)
        RowWords(stringResource(section.title), detail, Modifier.weight(1f))
        Forward()
    }
}

/** A hairline that starts where the words do. */
private fun DrawScope.underWords(line: Color) {
    val inset = (ControlSize.Icon + WordsAfterIcon).toPx()
    val fromLeft = layoutDirection == LayoutDirection.Ltr
    drawLine(line, Offset(if (fromLeft) inset else 0f, 0f), Offset(if (fromLeft) size.width else size.width - inset, 0f), 1.dp.toPx())
}

/** Who is signed in and whether their library is saved, as the way to the account. */
@Composable
private fun AccountRow(ui: AccountUi, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val account = (ui.state as? AccountState.SignedIn)?.account
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Space.Medium)
            .heightIn(min = PartHeight)
            .clickable(interactionSource = null, indication = RowPress, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Portrait(account, PortraitSize)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.account_heading), style = OpenTuneType.Song, color = colors.text)
            when (account) {
                null -> Text(stringResource(SettingsSection.ACCOUNT.detail), style = OpenTuneType.Artist, color = colors.textSecondary)
                else -> {
                    SongText(account.shownName(), OpenTuneType.Artist, color = colors.textSecondary, maxLines = 1)
                    SyncLine(ui.sync, Modifier.padding(top = Space.XSmall))
                }
            }
        }
        Forward()
    }
}

@Composable
private fun GroupTitle(text: String) = Text(
    text,
    style = OpenTuneType.Chip,
    color = OpenTuneTheme.colors.textSecondary,
    modifier = Modifier.padding(top = Space.XLarge, bottom = Space.XSmall).semantics { heading() },
)

@Composable
private fun Forward() = Box { Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(ForwardSize), tint = OpenTuneTheme.colors.textSecondary) }

private val TileShape = RoundedCornerShape(Corner.Slab)
private val TilePress = PressIndication(TileShape, shrinks = true)
private val TileHeight = 138.dp
private val TileIcon = 28.dp
private val PartHeight = 64.dp
private val WordsAfterIcon = 18.dp
private val PortraitSize = 48.dp
private val ForwardSize = 20.dp
private val WidestParts = 640.dp

private const val TURNED_HERO = 0.42f

/** How much of the window the night takes, which leaves the first tiles in sight. */
private const val HERO = 0.41f
private const val HERO_WITH_LARGE_TEXT = 0.32f
private const val LARGE_TEXT = 1.3f
private val LeastHero = 240.dp
private val MostHero = 400.dp
