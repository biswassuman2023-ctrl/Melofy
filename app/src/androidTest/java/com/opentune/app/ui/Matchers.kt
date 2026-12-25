package com.opentune.app.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performSemanticsAction

/** The tab with this label. */
fun isTab(label: String): SemanticsMatcher = hasText(label) and isSelectable()

/** Search, a tab like the others. */
fun isSearchTab(label: String): SemanticsMatcher = isTab(label)

/** The screen TalkBack calls this. */
fun isScreen(name: String): SemanticsMatcher = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, name)

/** Settings, the last tab. [text] reads a string resource. */
fun androidx.compose.ui.test.junit4.ComposeTestRule.openSettings(text: (Int) -> String) {
    // Pressed through its action, not a touch: before a touch the accessibility checks judge the
    // page behind, where a row may lie half under the dock.
    onNode(isTab(text(com.opentune.app.R.string.destination_settings))).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    // Until Settings has replaced the tab before it, that one's rows would be judged by what is left of them.
    waitUntil(5_000) {
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).fetchSemanticsNodes()
            .singleOrNull()?.config?.get(SemanticsProperties.PaneTitle) == text(com.opentune.app.R.string.settings_title)
    }
    waitForIdle()
}
