package com.opentune.app.ui

import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.accessibility.disableAccessibilityChecks
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.Parameters
import com.google.android.apps.common.testing.accessibility.framework.uielement.AccessibilityHierarchyAndroid
import com.google.android.apps.common.testing.accessibility.framework.utils.contrast.BitmapImage
import java.util.Locale

/*
 * Google's Accessibility Test Framework (4.1.1) over what is on screen now.
 *
 * From Android 14 Compose's own checks are used (`enableAccessibilityChecks`). Below Android 14 they
 * see nothing of a Compose screen: the framework then builds its tree from Android Views only
 * (`AccessibilityHierarchyAndroid.BuilderAndroid.build`, gated on `BuildCompat.isAtLeastU`), and
 * Compose draws its content inside one View. A probe on the Android 8 emulator showed a 20 dp button
 * missing from that tree and every check "not run". So below Android 14 the same checks (the LATEST
 * preset, a screenshot for contrast, any ERROR fails) run on the tree the window gives through
 * UiAutomation, which does hold Compose's nodes.
 */

/** Whether Compose's own checks can see Compose content on this Android version. */
private val composeChecksSeeCompose get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

/** Call once, before the first [checkScreenAccessibility]. */
@OptIn(ExperimentalTestApi::class)
internal fun AndroidComposeTestRule<*, *>.enableScreenAccessibilityChecks() {
    if (composeChecksSeeCompose) enableAccessibilityChecks()
}

/** Until [enableScreenAccessibilityChecks], pressing things is not checked too, only [checkScreenAccessibility]'s screens. */
@OptIn(ExperimentalTestApi::class)
internal fun AndroidComposeTestRule<*, *>.pauseScreenAccessibilityChecks() {
    if (composeChecksSeeCompose) disableAccessibilityChecks()
}

/** Fails if Google's checks report an error for what is on screen now. */
@OptIn(ExperimentalTestApi::class)
internal fun <A : ComponentActivity> AndroidComposeTestRule<*, A>.checkScreenAccessibility() {
    waitForIdle()
    if (composeChecksSeeCompose) {
        onRoot().tryPerformAccessibilityChecks()
        return
    }
    val problems = windowProblems(activity)
    if (problems.isNotEmpty()) {
        throw AssertionError("The accessibility checks found ${problems.size} error(s):\n" + problems.joinToString("\n"))
    }
}

private fun windowProblems(activity: ComponentActivity): List<String> {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    val deadline = SystemClock.uptimeMillis() + WINDOW_TIMEOUT
    var root = automation.rootInActiveWindow
    while (root?.packageName?.toString() != activity.packageName && SystemClock.uptimeMillis() < deadline) {
        Thread.sleep(50)
        root = automation.rootInActiveWindow
    }
    checkNotNull(root?.takeIf { it.packageName?.toString() == activity.packageName }) { "Melofy's window isn't the active one" }
    val hierarchy = AccessibilityHierarchyAndroid.newBuilder(root, activity).build()
    val parameters = Parameters()
    automation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false)?.let { parameters.putScreenCapture(BitmapImage(it)) }
    return AccessibilityCheckPreset.getAccessibilityHierarchyChecksForPreset(AccessibilityCheckPreset.LATEST).flatMap { check ->
        check.runCheckOnHierarchy(hierarchy, null, parameters)
            .filter { it.type == AccessibilityCheckResultType.ERROR }
            .map { result ->
                val element = result.element
                val name = element?.contentDescription ?: element?.text
                "${check.javaClass.simpleName}: ${element?.className} \"$name\" ${element?.boundsInScreen}: ${result.getMessage(Locale.ENGLISH)}"
            }
    }
}

private const val WINDOW_TIMEOUT = 5_000L
