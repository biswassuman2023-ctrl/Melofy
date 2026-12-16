package com.opentune.app.ui

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Shows whether [AccessibilityChecksTest] can fail on this device: a 20 dp button must be refused.
 * Without this, checks that never ran would look the same as checks that passed. Where they don't
 * run, this test is skipped, and that device's accessibility results count for nothing.
 */
@RunWith(AndroidJUnit4::class)
class AccessibilityChecksCanaryTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aButtonTooSmallToTouchIsRefused() {
        composeRule.setContent {
            Box(Modifier.size(20.dp).clickable { }.semantics { contentDescription = "Too small" })
        }
        // The same checks, set up the same way, as AccessibilityChecksTest.
        composeRule.enableScreenAccessibilityChecks()
        val refused = runCatching { composeRule.checkScreenAccessibility() }.exceptionOrNull()
        // Found on the Android 8 emulator: Compose's own checks see nothing of a Compose screen below
        // Android 14 (ScreenAccessibilityChecks.kt). If the checks ever stop seeing it, this is
        // reported as skipped rather than passed, and AccessibilityChecksTest proves nothing there.
        assumeTrue("the accessibility checks don't run on this device (Android ${Build.VERSION.RELEASE})", refused != null)
    }
}
