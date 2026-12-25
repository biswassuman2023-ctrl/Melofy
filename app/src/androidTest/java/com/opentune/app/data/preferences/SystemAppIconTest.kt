package com.opentune.app.data.preferences

import android.content.Intent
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
