package com.opentune.app.ui.feature.account

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.SyncExtras
import com.opentune.app.domain.model.SyncState
import com.opentune.app.domain.model.SyncStatus
import com.opentune.app.ui.feature.settings.SwitchRow
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import java.time.Instant

/** One quiet line under the user's name: whether their library is saved. */
@Composable
internal fun SyncLine(sync: SyncStatus, modifier: Modifier = Modifier) {
    if (sync.state == SyncState.OFF) return
    val colors = OpenTuneTheme.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Space.Small), verticalAlignment = Alignment.CenterVertically) {
        SyncMark(sync, 18.dp)
        Text(sync.words(), style = OpenTuneType.Label, color = if (sync.state == SyncState.PROBLEM) colors.error else colors.textSecondary)
    }
}

/** On the account's own view: the same, when it was last saved, what waits, and a way to ask again. */
@Composable
internal fun SyncCard(sync: SyncStatus, enabled: Boolean, onSync: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Column(Modifier.fillMaxWidth().accountWell().padding(Space.Large), verticalArrangement = Arrangement.spacedBy(Space.Medium)) {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
            horizontalArrangement = Arrangement.spacedBy(Space.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SyncMark(sync, 28.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.sync_heading), style = OpenTuneType.Label, color = colors.textSecondary)
                Text(sync.words(), style = OpenTuneType.Song, color = if (sync.state == SyncState.PROBLEM) colors.error else colors.text)
                Text(sync.lastSaved(), style = OpenTuneType.Artist, color = colors.textSecondary)
            }
        }
        val waits = sync.waiting > 0 && sync.state in setOf(SyncState.OFFLINE, SyncState.PROBLEM)
        if (waits) Detail(pluralStringResource(R.plurals.sync_waiting, sync.waiting, sync.waiting), colors.text)
        when {
            sync.refused > 0 -> Detail(pluralStringResource(R.plurals.sync_refused, sync.refused, sync.refused))
            sync.state == SyncState.PROBLEM -> Detail(stringResource(R.string.sync_problem_detail))
            sync.state == SyncState.OFFLINE -> Detail(stringResource(R.string.sync_offline_detail))
        }
        if (sync.sameName > 0) Detail(pluralStringResource(R.plurals.sync_same_name, sync.sameName, sync.sameName))
        if (sync.othersAside) Detail(stringResource(R.string.sync_aside))
        val again = sync.state in setOf(SyncState.OFFLINE, SyncState.PROBLEM)
        WideButton(stringResource(if (again) R.string.sync_retry else R.string.sync_button), onSync, enabled = enabled && sync.state != SyncState.RUNNING)
        Detail(stringResource(R.string.sync_about))
    }
}

/** What may go along with the library, each only if the user wants it on this phone. */
@Composable
internal fun ExtrasCard(extras: SyncExtras, actions: AccountActions) {
    Column(Modifier.fillMaxWidth().accountWell().padding(Space.Large), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
        Text(stringResource(R.string.sync_extras), style = OpenTuneType.Label, color = OpenTuneTheme.colors.textSecondary, modifier = Modifier.semantics { heading() })
        SwitchRow(stringResource(R.string.sync_settings), stringResource(R.string.sync_settings_detail), extras.settings, actions.onKeepSettings)
        SwitchRow(stringResource(R.string.sync_history), stringResource(R.string.sync_history_detail), extras.history, actions.onKeepHistory, divided = false)
    }
}

@Composable
private fun Detail(text: String, color: Color = OpenTuneTheme.colors.textSecondary) = Text(text, style = OpenTuneType.Artist, color = color)

@Composable
private fun SyncMark(sync: SyncStatus, size: Dp) {
    val colors = OpenTuneTheme.colors
    if (sync.state == SyncState.RUNNING) {
        CircularProgressIndicator(Modifier.size(size).padding(size / 9), colors.light, strokeWidth = 2.dp)
        return
    }
    @DrawableRes val icon = when (sync.state) {
        SyncState.SYNCED -> R.drawable.ic_cloud_saved
        SyncState.PROBLEM -> R.drawable.ic_cloud_problem
        SyncState.OFFLINE -> R.drawable.ic_offline
        else -> R.drawable.ic_cloud_waiting
    }
    val tint = when (sync.state) {
        SyncState.SYNCED -> colors.light
        SyncState.PROBLEM -> colors.error
        else -> colors.textSecondary
    }
    Icon(painterResource(icon), null, Modifier.size(size), tint = tint)
}

@Composable
private fun SyncStatus.words(): String = when (state) {
    SyncState.RUNNING -> stringResource(if (lastSynced == null) R.string.sync_first else R.string.sync_running)
    SyncState.SYNCED -> stringResource(R.string.sync_done)
    SyncState.OFFLINE -> stringResource(R.string.sync_offline)
    SyncState.PROBLEM -> stringResource(R.string.sync_problem)
    SyncState.WAITING, SyncState.OFF -> if (waiting > 0) pluralStringResource(R.plurals.sync_waiting, waiting, waiting) else stringResource(R.string.sync_running)
}

@Composable
private fun SyncStatus.lastSaved(): String {
    val last = lastSynced ?: return stringResource(R.string.sync_never)
    val now = Instant.now()
    val words = if (now.epochSecond - last.epochSecond < DateUtils.MINUTE_IN_MILLIS / 1_000) {
        stringResource(R.string.sync_now)
    } else {
        DateUtils.getRelativeTimeSpanString(last.toEpochMilli(), now.toEpochMilli(), DateUtils.MINUTE_IN_MILLIS).toString()
    }
    return stringResource(R.string.sync_last, words)
}
