package com.opentune.app.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable

/** The tab with this label. */
fun isTab(label: String): SemanticsMatcher = hasText(label) and isSelectable()

/** The round Search button beside the tabs (or at the top of the rail). */
fun isSearchButton(label: String): SemanticsMatcher =
    hasContentDescription(label) and hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

/** The screen TalkBack calls this. */
fun isScreen(name: String): SemanticsMatcher = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, name)
