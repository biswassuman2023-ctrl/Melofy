package com.opentune.app.ui.feature.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.opentune.app.R

/** What Melofy is. [version] is null when Android won't tell. */
@Composable
internal fun AboutSection(version: String?, onLicence: () -> Unit) {
    version?.let { InfoRow(stringResource(R.string.settings_version), it, divided = false) }
    LinkRow(
        title = stringResource(R.string.settings_licence),
        detail = stringResource(R.string.settings_licence_detail),
        onClick = onLicence,
        divided = version != null,
        chevron = true,
    )
}

/** Android's own name for this build, such as 1.0; null if it won't say. */
internal fun appVersion(context: Context): String? = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
} catch (_: Exception) {
    null
}
