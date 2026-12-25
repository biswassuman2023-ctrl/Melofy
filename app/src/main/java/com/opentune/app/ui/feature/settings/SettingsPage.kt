package com.opentune.app.ui.feature.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.components.WhiteStatusBarIcons
import com.opentune.app.ui.mascot.InMascotLight
import com.opentune.app.ui.mascot.LocalMascot
import com.opentune.app.ui.mascot.LocalNight
import com.opentune.app.ui.mascot.Night
import com.opentune.app.ui.mascot.rememberMascot
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/**
 * A page of Settings: a band of night with its name, over whose edge the mascot looks at what the
 * user does, then what the page holds. All of it scrolls together. [underBand] goes on in the same
 * night below the line the mascot looks over (About's name).
 */
@Composable
internal fun SettingsPage(
    title: String,
    padding: PaddingValues,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    underBand: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = InMascotLight {
    val scroll = rememberScrollState()
    var bandHeight by remember { mutableIntStateOf(0) }
    val mascot = rememberMascot(peeks = true) { scroll.value < bandHeight || bandHeight == 0 }
    val direction = LocalLayoutDirection.current
    val start = padding.calculateStartPadding(direction)
    val end = padding.calculateEndPadding(direction)
    CompositionLocalProvider(LocalMascot provides mascot) {
        SettingsGround(scroll, bandHeight, modifier) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                PageBand(title, onBack, mascot, PaddingValues(start, padding.calculateTopPadding(), end), Modifier.onSizeChanged { bandHeight = it.height }, underBand)
                Column(
                    Modifier
                        .padding(start = start + Space.ScreenEdge, top = Space.Medium, end = end + Space.ScreenEdge, bottom = padding.calculateBottomPadding())
                        .widthIn(max = Widest),
                    content = content,
                )
            }
        }
    }
}

/**
 * What every page of Settings lies on: nearly black (or pale, in the light theme) with the mascot's
 * light rising from below. The status bar's icons are white while the night, [night] pixels high,
 * lies behind them; after it, what scrolls fades out under them. In a [turned] window half the bar
 * lies on the night and half beside it, so there a shade carries the night on behind it.
 */
@Composable
internal fun SettingsGround(scroll: ScrollState, night: Int, modifier: Modifier = Modifier, turned: Boolean = false, underDock: Dp = 0.dp, content: @Composable () -> Unit) {
    val colors = OpenTuneTheme.colors
    val sky = LocalNight.current
    val bar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val overNight by remember(night, turned) { derivedStateOf { turned || night == 0 || scroll.value < night - NIGHT_LEFT * night } }
    WhiteStatusBarIcons(overNight)
    Box(modifier.fillMaxSize().settingsGround(colors, sky)) {
        content()
        val top = if (colors.isDark) colors.fieldDeep else colors.field
        Box(
            Modifier.fillMaxWidth().height(bar + Space.Medium).drawBehind {
                if (turned && !colors.isDark) drawRect(Brush.verticalGradient(0f to sky.top.copy(alpha = 0.62f), 0.6f to sky.top.copy(alpha = 0.4f), 1f to Color.Transparent))
                if (!overNight || turned && colors.isDark) drawRect(Brush.verticalGradient(0f to top, bar.toPx() / size.height to top.copy(alpha = 0.9f), 1f to top.copy(alpha = 0f)))
            },
        )
        // The rows grow dark beneath the dock, as other tabs' do. A layer that fades them would be drawn again with every move of the mascot.
        if (underDock > 0.dp) {
            val ground = (if (colors.isDark) sky.violet else colors.rimB).copy(alpha = 0.22f).compositeOver(top)
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(underDock)
                    .background(Brush.verticalGradient(0f to ground.copy(alpha = 0f), 0.8f to ground.copy(alpha = 0.94f))),
            )
        }
    }
}

private fun Modifier.settingsGround(colors: OpenTuneColors, sky: Night): Modifier = drawWithCache {
    val base = if (colors.isDark) colors.fieldDeep else colors.field
    val reach = maxOf(size.width, size.height) * 0.62f
    val light = if (colors.isDark) sky.violet else colors.rimB
    val rising = Brush.radialGradient(
        0f to light.copy(alpha = if (colors.isDark) 0.34f else 0.24f),
        0.5f to light.copy(alpha = if (colors.isDark) 0.1f else 0.08f),
        1f to Color.Transparent,
        center = Offset(size.width / 2, size.height * 1.08f),
        radius = reach.coerceAtLeast(1f),
    )
    onDrawBehind {
        drawRect(base)
        drawRect(rising)
    }
}

@Composable
internal fun SectionTitle(text: String, first: Boolean = false) {
    Text(
        text,
        style = OpenTuneType.Section,
        color = OpenTuneTheme.colors.text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (first) Space.Medium else SectionGap, bottom = Space.Small)
            .semantics { heading() },
    )
}

/** A sentence under what it explains. */
@Composable
internal fun Note(text: String) = Text(
    text,
    style = OpenTuneType.Artist,
    color = OpenTuneTheme.colors.textSecondary,
    modifier = Modifier.padding(top = Space.Small, bottom = Space.Medium),
)

private val SectionGap = 30.dp
private val Widest: Dp = 640.dp

/** The icons change once only this part of the night is left. */
private const val NIGHT_LEFT = 0.12f
