package com.opentune.app.data.preferences

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.domain.model.AppIcon
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The launcher finds exactly one entry for Melofy, whichever icon is chosen. */
@RunWith(AndroidJUnit4::class)
class SystemAppIconTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val icons = SystemAppIcon(context)

    @After
    fun tearDown() {
        icons.choose(AppIcon.Default)
        icons.onLeft()
    }

    /** An older Melofy had another icon for new installs: the update switches the new one on by itself. */
    @Test
    fun anUpdateWithAnotherFirstIconKeepsTheChosenOneAlone() {
        icons.choose(AppIcon.TIDE)
        icons.onLeft()
        val rose = ComponentName(context.packageName, "com.opentune.app.icon.Rose")
        context.packageManager.setComponentEnabledSetting(rose, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        assertEquals(2, context.packageManager.queryIntentActivities(launcher, 0).size)
        val updated = SystemAppIcon(context)
        assertEquals(AppIcon.TIDE, updated.icon.value)
        updated.onLeft()
        assertEquals("com.opentune.app.icon.Tide", context.packageManager.queryIntentActivities(launcher, 0).single().activityInfo.name)
    }

    @Test
    fun everyIconLeavesOneEntryThatOpensMelofy() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        (AppIcon.entries + AppIcon.Default).forEach { icon ->
            fun entry() = context.packageManager.queryIntentActivities(launcher, 0).single().activityInfo
            val before = entry().name
            icons.choose(icon)
            assertEquals("nothing changes while Melofy is open", before, entry().name)
            icons.onLeft()
            val entry = entry()
            assertEquals("com.opentune.app.icon.${icon.name}".lowercase(), entry.name.lowercase())
            assertEquals("com.opentune.app.MainActivity", entry.targetActivity)
            assertEquals(icon, icons.icon.value)
            assertEquals("remembered by Android", icon, SystemAppIcon(context).icon.value)
        }
    }
}
