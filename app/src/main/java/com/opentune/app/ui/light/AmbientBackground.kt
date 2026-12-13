package com.opentune.app.ui.light

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import com.opentune.app.ui.glass.LocalBackdrop
import com.opentune.app.ui.glass.StillBackdrop
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme

/**
 * The light of the current cover behind everything in [content], filling the space it is given.
 * Glass panels in [content] show it through themselves.
 */
@Composable
fun AmbientBackground(
    light: AmbientLight,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = rememberUpdatedState(OpenTuneTheme.colors)
    val backdrop = remember(light) {
        StillBackdrop { size, saturation -> drawAmbient(light, size, colors.value, saturation) }
    }
    CompositionLocalProvider(LocalBackdrop provides backdrop) {
        Box(
            modifier = modifier
                .onGloballyPositioned { backdrop.place = it }
                .drawBehind { drawAmbient(light, size, colors.value) },
            content = content,
        )
    }
}

private fun DrawScope.drawAmbient(
    light: AmbientLight,
    size: Size,
    colors: OpenTuneColors,
    saturation: Float = 1f,
) {
    light.draw(this, size, colors, saturation)
    if (light.isShowing) {
        drawRect(Brush.verticalGradient(*ambientVeil(colors).toTypedArray(), endY = size.height), size = size)
    }
}
