package com.opentune.app.data.preferences

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.opentune.app.domain.model.AppIcon
import com.opentune.app.domain.repository.AppIconRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Android has no way to change an app's icon, only to say which of its entries the launcher lists. So
 * the manifest has one entry (`activity-alias`) for each icon, all opening the same activity, and
 * exactly one is switched on. Android remembers which; nothing else is saved.
 *
 * Android closes an app's screen when the entry it was opened from is switched off. So that is only
 * done once Melofy has been left; what is chosen before that waits here.
 */
@Singleton
class SystemAppIcon @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : AppIconRepository {

    private val packages = context.packageManager
    private val shown = MutableStateFlow(AppIcon.entries.firstOrNull(::isChosen) ?: AppIcon.Default)

    override val icon: StateFlow<AppIcon> = shown.asStateFlow()

    override fun choose(icon: AppIcon) {
        shown.value = icon
    }

    override fun onLeft() {
        val icon = shown.value
        // The new one first, so there is never a moment without any.
        if (!isOn(icon)) switch(icon, on = true)
        // Even when nothing new was chosen: an update that gives new installs another icon switches that one on beside this.
        AppIcon.entries.filter { it != icon && isOn(it) }.forEach { switch(it, on = false) }
    }

    private fun switch(icon: AppIcon, on: Boolean) = packages.setComponentEnabledSetting(
        entry(icon),
        if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.DONT_KILL_APP,
    )

    /** Whether somebody chose it, rather than the manifest. */
    private fun isChosen(icon: AppIcon): Boolean = packages.getComponentEnabledSetting(entry(icon)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    /** The manifest starts with [AppIcon.Default] on and the others off. */
    private fun isOn(icon: AppIcon): Boolean = when (packages.getComponentEnabledSetting(entry(icon))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.Default
        else -> false
    }

    /** `com.opentune.app.icon.Night` and so on, in the manifest. */
    private fun entry(icon: AppIcon) =
        ComponentName(context.packageName, "com.opentune.app.icon." + icon.name.lowercase().replaceFirstChar { it.uppercase() })
}
