package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.opentune.app.R
import com.opentune.app.domain.model.Appearance
import com.opentune.app.ui.theme.DeviceEffects
import com.opentune.app.ui.theme.Space

/** How Melofy looks. [device] says what the phone itself asks for, so a switch it overrules can say so. */
@Composable
internal fun AppearanceSection(appearance: Appearance, device: DeviceEffects, actions: SettingsActions) {
    ThemeChoices(appearance.theme, actions.onTheme, Modifier.padding(top = Space.Large, bottom = Space.Small))
    val phoneWantsSolid = device.blurOff || device.batterySaver || device.lowMemory
    SwitchRow(
        title = stringResource(R.string.settings_solid_panels),
        detail = stringResource(if (!appearance.solidPanels && phoneWantsSolid) R.string.settings_phone_asks else R.string.settings_solid_panels_detail),
        checked = appearance.solidPanels,
        onChange = actions.onSolidPanels,
        divided = false,
    )
    SwitchRow(
        title = stringResource(R.string.settings_less_motion),
        detail = stringResource(if (!appearance.lessMotion && device.animationsOff) R.string.settings_phone_asks else R.string.settings_less_motion_detail),
        checked = appearance.lessMotion,
        onChange = actions.onLessMotion,
    )
}
