package com.opentune.app.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable

/** The tab with this label. */
fun isTab(label: String): SemanticsMatcher = hasText(label) and isSelectable()

/** The screen TalkBack calls this. */
fun isScreen(name: String): SemanticsMatcher = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, name)
