package com.opentune.app.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme

/** A cover set in a thick slab of glass: the next songs, or the best search result. */
@Composable
fun GlassSlab(modifier: Modifier = Modifier, cover: @Composable BoxScope.() -> Unit) {
    val solid = OpenTuneTheme.effects.solidPanels
    val sheen = remember {
        Wash(118f, 0f to white(0.30f), 0.30f to white(0f), 0.82f to white(0f), 1f to white(0.12f)).brush()
    }
    GlassSurface(GlassKind.SLAB, RoundedCornerShape(Corner.Slab), modifier) {
        Box(
            modifier = Modifier
                .padding(SlabRim)
                .clip(RoundedCornerShape(Corner.Slab - SlabRim))
                .drawWithContent {
                    drawContent()
                    if (!solid) drawRect(sheen)
                },
            propagateMinConstraints = true,
            content = cover,
        )
    }
}

private val SlabRim = 6.dp
