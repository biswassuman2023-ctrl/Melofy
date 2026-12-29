package com.opentune.app.ui.feature.about

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.UpdateCheck
import com.opentune.app.domain.model.UpdateState
import com.opentune.app.ui.feature.settings.LinkRow
import com.opentune.app.ui.feature.settings.SectionTitle
import com.opentune.app.ui.feature.settings.SettingSwitch
import com.opentune.app.ui.feature.update.UpdateViewModel

/** What About shows of Melofy's own updates; [looksByItself] is null until it has been read. */
class UpdatesUi(val state: UpdateState, val looksByItself: Boolean?, val onLook: () -> Unit, val onLooksByItself: (Boolean) -> Unit)

@Composable
fun updatesUi(updates: UpdateViewModel): UpdatesUi {
    val state by updates.state.collectAsStateWithLifecycle()
    val looks by updates.looksByItself.collectAsStateWithLifecycle()
    return UpdatesUi(state, looks, updates::lookNow, updates::setLooksByItself)
}

@Composable
internal fun Updates(ui: UpdatesUi) {
    SectionTitle(stringResource(R.string.update_section))
    val update = ui.state.update
    LinkRow(
        title = stringResource(if (update != null) R.string.update_show else R.string.update_look),
        detail = when {
            update != null -> stringResource(R.string.update_title, update.version)
            ui.state.check == UpdateCheck.RUNNING -> stringResource(R.string.update_looking)
            ui.state.check == UpdateCheck.UP_TO_DATE -> stringResource(R.string.update_newest)
            ui.state.check == UpdateCheck.FAILED -> stringResource(R.string.update_look_failed)
            else -> null
        },
        onClick = ui.onLook,
        divided = false,
    )
    ui.looksByItself?.let { SettingSwitch(stringResource(R.string.update_by_itself), stringResource(R.string.update_by_itself_detail), it, ui.onLooksByItself) }
}
