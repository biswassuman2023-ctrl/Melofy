package com.opentune.app.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction

/** The tab with this label. */
fun isTab(label: String): SemanticsMatcher = hasText(label) and isSelectable()

/** Search, the last of the four tabs since Phase 8 (before it, a round button beside them). */
fun isSearchTab(label: String): SemanticsMatcher = isTab(label)

/** The screen TalkBack calls this. */
fun isScreen(name: String): SemanticsMatcher = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, name)

/**
 * Settings, as the app opens it since Phase 8: Home's Your Melofy, then its Settings row. [text]
 * reads a string resource.
 */
fun androidx.compose.ui.test.junit4.ComposeTestRule.openSettings(text: (Int) -> String) {
    onNode(isTab(text(com.opentune.app.R.string.destination_home))).performClick()
    waitForIdle()
    // Home may have been left scrolled down, with its top row off screen. Back to its top, where
    // nothing lies half under the dock (a part-way scroll would leave a row cut by it).
    val page = androidx.compose.ui.test.hasScrollAction() and
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    if (onAllNodes(page).fetchSemanticsNodes().isNotEmpty()) {
        onAllNodes(page).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, -1_000_000f) }
        waitForIdle()
    }
    // Pressed through its action, not a touch: Home's top has a heading partly under the dock,
    // which the accessibility checks (that run before a touch) judge by what is left of it.
    onNode(androidx.compose.ui.test.hasContentDescription(text(com.opentune.app.R.string.your_melofy)))
        .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    waitUntil(5_000) { onAllNodes(androidx.compose.ui.test.hasText(text(com.opentune.app.R.string.your_melofy_settings))).fetchSemanticsNodes().isNotEmpty() }
    onNode(androidx.compose.ui.test.hasText(text(com.opentune.app.R.string.your_melofy_settings)))
        .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    // Until Settings has replaced Home, Home's rows would be judged by what is left of them.
    waitUntil(5_000) {
        onAllNodes(isScreen(text(com.opentune.app.R.string.settings_title))).fetchSemanticsNodes().size == 1 &&
            onAllNodes(isScreen(text(com.opentune.app.R.string.destination_home))).fetchSemanticsNodes().isEmpty()
    }
    waitForIdle()
}
