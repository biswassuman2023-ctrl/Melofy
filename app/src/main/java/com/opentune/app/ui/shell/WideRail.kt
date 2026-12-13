package com.opentune.app.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.Space

/** The tabs one above another, at the side of a wide window. */
@Composable
fun WideRail(selected: TopLevelDestination?, onSelect: (TopLevelDestination) -> Unit, modifier: Modifier = Modifier) =
    GlassSurface(GlassKind.FROST, RoundedCornerShape(Corner.Dock), modifier.width(RailWidth)) {
        Column(
            modifier = Modifier.padding(vertical = Space.Medium, horizontal = Space.XSmall).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Space.Small),
        ) {
            TopLevelDestination.entries.forEach { tab ->
                Tab(tab, tab == selected, { onSelect(tab) }, Modifier.fillMaxWidth().height(TabHeight))
            }
        }
    }

internal val RailWidth = 80.dp
