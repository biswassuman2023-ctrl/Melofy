package com.opentune.app.ui.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** Where the panel's rows lead. */
internal class YourMelofyLinks(val onLibrary: () -> Unit, val onLibraryFiles: () -> Unit)

/**
 * "Your Melofy": what is kept on this phone, the way to copies and imports, and one honest line
 * that accounts are still to come. Every row in it leads somewhere; nothing pretends to sign in.
 * [kept] is null until the library has answered.
 */
@Composable
internal fun YourMelofyPanel(kept: YourMelofy?, links: YourMelofyLinks, onDismiss: () -> Unit) {
    val colors = OpenTuneTheme.colors
    val go = { action: () -> Unit -> { onDismiss(); action() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.dialog_close), style = OpenTuneType.Song, color = colors.text) } },
        title = { Text(stringResource(R.string.your_melofy), style = OpenTuneType.Section, color = colors.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.your_melofy_kept),
                    style = OpenTuneType.Label,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = Space.XSmall).semantics { heading() },
                )
                if (kept != null) {
                    PanelRow(
                        label = listOf(
                            pluralStringResource(R.plurals.your_melofy_favourites, kept.favourites, kept.favourites),
                            pluralStringResource(R.plurals.your_melofy_playlists, kept.playlists, kept.playlists),
                        ).joinToString(", "),
                        detail = if (kept.downloads > 0) {
                            pluralStringResource(R.plurals.your_melofy_downloads, kept.downloads, kept.downloads)
                        } else {
                            null
                        },
                        icon = R.drawable.ic_library_music,
                        onClick = go(links.onLibrary),
                    )
                }
                PanelRow(
                    label = stringResource(R.string.your_melofy_files),
                    detail = stringResource(R.string.your_melofy_files_detail),
                    icon = R.drawable.ic_download,
                    onClick = go(links.onLibraryFiles),
                )
                Text(
                    stringResource(R.string.your_melofy_accounts),
                    style = OpenTuneType.Artist,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = Space.Large),
                )
            }
        },
        shape = RoundedCornerShape(Corner.Dock),
        containerColor = colors.solid,
    )
}

@Composable
private fun PanelRow(label: String, detail: String?, icon: Int, onClick: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RowHeight)
            .clip(RowShape)
            .clickable(interactionSource = null, indication = RowPress, role = Role.Button, onClick = onClick)
            .padding(vertical = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(ControlSize.Icon), tint = colors.text)
        Column(Modifier.weight(1f)) {
            Text(label, style = OpenTuneType.Song, color = colors.text)
            detail?.let { Text(it, style = OpenTuneType.Artist, color = colors.textSecondary) }
        }
        Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(20.dp), tint = colors.textSecondary)
    }
}

private val RowHeight = 56.dp
private val RowShape = RoundedCornerShape(14.dp)
private val RowPress = PressIndication(RowShape)
