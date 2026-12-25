package com.opentune.app.ui.launch

import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.AppIcon
import com.opentune.app.ui.components.WhiteStatusBarIcons
import com.opentune.app.ui.feature.settings.AppIconPicture
import com.opentune.app.ui.mascot.Night
import com.opentune.app.ui.mascot.glow
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.PI
import kotlin.math.sin

/**
 * What is seen while Melofy starts: a pane of dark frosted glass over the real first screen, which is
 * being built behind it, with the app's icon in its light. When that screen has what it shows, the
 * glass clears and it is simply there. So nothing is waited for that isn't needed anyway, except that
 * once it has begun it is seen for [SHORTEST], or it would only flash.
 *
 * Its time stands still while the phone is busy: a slow frame counts for no more than [LONGEST_FRAME],
 * so building the first screen delays the movement and never swallows a part of it.
 */
@Stable
class LaunchGlass {
    /** Seconds since it was first seen, slow frames shortened. */
    internal var time by mutableFloatStateOf(0f)
        private set

    /** How far it has cleared, 0 to 1. */
    internal var cleared by mutableFloatStateOf(0f)
        private set
    var isGone by mutableStateOf(false)
        private set

    /** The first screen has what it shows. */
    var isReady by mutableStateOf(false)

    internal suspend fun play(lessMotion: Boolean) {
        val latest = SystemClock.uptimeMillis() + LATEST
        var last = 0L
        suspend fun frame(): Float = withFrameNanos { now ->
            val passed = if (last == 0L) 0f else ((now - last) / NANOS).coerceIn(0f, LONGEST_FRAME)
            last = now
            time += passed
            passed
        }
        val shortest = if (lessMotion) SHORTEST_STILL else SHORTEST
        while (time < shortest || (!isReady && SystemClock.uptimeMillis() < latest)) frame()
        val clearing = if (lessMotion) CLEARS_STILL else CLEARS
        while (cleared < 1f) cleared = (cleared + frame() / clearing).coerceAtMost(1f)
        isGone = true
    }

    internal fun part(from: Float, to: Float) = ((time - from) / (to - from)).coerceIn(0f, 1f)
}

/** [content], the app itself, seen through [glass] until that has cleared. */
@Composable
fun BehindLaunchGlass(glass: LaunchGlass, content: @Composable () -> Unit) {
    val effects = OpenTuneTheme.effects
    val plain by rememberUpdatedState(effects.lessMotion || effects.solidPanels)
    Box(Modifier.fillMaxSize()) {
        Box(if (glass.isGone) Modifier.fillMaxSize() else Modifier.fillMaxSize().throughGlass(glass) { plain }) { content() }
        if (!glass.isGone) {
            val covering by remember(glass) { derivedStateOf { glass.cleared < 0.5f } }
            WhiteStatusBarIcons(active = covering)
            Pane(glass, effects.lessMotion)
            LaunchedEffect(glass) { glass.play(effects.lessMotion) }
        }
    }
}

/** Blurred by the glass, and coming into focus as it clears. Before Android 12 there is no blur, only the tint. */
private fun Modifier.throughGlass(glass: LaunchGlass, plain: () -> Boolean) = graphicsLayer {
    if (plain()) return@graphicsLayer
    val left = 1f - FastOutSlowInEasing.transform(glass.cleared)
    val radius = BlurRadius.toPx() * left
    renderEffect = if (radius >= 1f) BlurEffect(radius, radius, TileMode.Clamp) else null
    scaleX = 1f + NEARER * left
    scaleY = scaleX
}

@Composable
private fun Pane(glass: LaunchGlass, still: Boolean) {
    val field = colorResource(R.color.launch_field)
    Box(
        Modifier
            .fillMaxSize()
            // It says nothing, and what is behind it can't be pressed before it can be seen.
            .clearAndSetSemantics { }
            .pointerInput(glass) {
                awaitEachGesture {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (glass.cleared == 0f) event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer { alpha = 1f - FastOutSlowInEasing.transform(glass.cleared) },
        contentAlignment = Alignment.Center,
    ) {
        // The launch window's own plain colour first, which turns into glass.
        Spacer(Modifier.fillMaxSize().drawBehind { drawRect(field, alpha = 1f - LinearOutSlowInEasing.transform(glass.part(0f, FORMS))) })
        Spacer(Modifier.fillMaxSize().graphicsLayer { alpha = glass.part(0f, FORMS) }.glassPane())
        Spacer(
            Modifier
                .size(GlowSize)
                .graphicsLayer {
                    val breath = if (still) 0f else sin(glass.time * 2f * PI.toFloat() / BREATH)
                    alpha = glass.part(ICON_FROM, ICON_TO + 0.2f) * (0.86f + 0.14f * breath)
                    scaleX = 1f + 0.05f * breath
                    scaleY = scaleX
                }
                .drawWithCache {
                    val light = glow(IconLight, 0.40f, Offset(size.width / 2, size.height / 2), size.width / 2)
                    onDrawBehind { drawRect(light) }
                },
        )
        AppIconPicture(
            AppIcon.Default,
            Modifier
                .graphicsLayer {
                    val come = LinearOutSlowInEasing.transform(glass.part(ICON_FROM, ICON_TO))
                    alpha = come
                    if (still) return@graphicsLayer
                    // It comes out of the glass, floats a little, and passes the viewer as the glass clears.
                    val size = 0.86f + 0.14f * come + 0.10f * glass.cleared
                    scaleX = size
                    scaleY = size
                    translationY = -Floats.toPx() * come * sin(glass.time * 2f * PI.toFloat() / BREATH)
                    val soft = IconBlur.toPx() * (1f - come)
                    renderEffect = if (soft >= 1f) BlurEffect(soft, soft, TileMode.Decal) else null
                }
                .size(IconSize)
                .clip(IconShape)
                .drawWithContent {
                    drawContent()
                    if (!still) sweep(FastOutSlowInEasing.transform(glass.part(SWEEP_FROM, SWEEP_TO)))
                },
        )
    }
}

/** Dark glass: what is behind shows through its middle, with blue light above, violet below and a lit upper edge. */
private fun Modifier.glassPane() = drawWithCache {
    val reach = maxOf(size.width, size.height)
    val body = Brush.verticalGradient(0f to Night.Own.top.copy(alpha = 0.90f), 0.5f to Night.Own.middle.copy(alpha = 0.78f), 1f to Night.Own.low.copy(alpha = 0.90f))
    val blue = glow(Night.Own.blue, 0.24f, Offset(size.width * 0.22f, size.height * 0.16f), reach * 0.58f)
    val violet = glow(Night.Own.violet, 0.30f, Offset(size.width * 0.86f, size.height * 0.90f), reach * 0.62f)
    val sheen = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.07f), 0.34f to Color.White.copy(alpha = 0.015f), 0.36f to Color.Transparent,
        start = Offset.Zero, end = Offset(size.width, size.height * 0.8f),
    )
    onDrawBehind {
        drawRect(body)
        drawRect(violet)
        drawRect(blue)
        drawRect(sheen)
    }
}

/** A narrow band of light going over the icon once, from its upper left. */
private fun DrawScope.sweep(done: Float) {
    if (done <= 0f || done >= 1f) return
    val width = size.width * 0.5f
    val at = -width + (size.width * 2f + width) * done
    drawRect(
        Brush.linearGradient(
            0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.42f), 1f to Color.Transparent,
            start = Offset(at - width, 0f), end = Offset(at, width * 0.6f),
        ),
    )
}

/** In seconds: the glass forms, the icon comes out of it, light goes over it, and one slow breath. */
private const val FORMS = 0.34f
private const val ICON_FROM = 0.06f
private const val ICON_TO = 0.50f
private const val SWEEP_FROM = 0.36f
private const val SWEEP_TO = 1.06f
private const val BREATH = 3.2f

private const val SHORTEST = 0.80f
private const val SHORTEST_STILL = 0.30f
private const val CLEARS = 0.52f
private const val CLEARS_STILL = 0.20f

/** The first screen may be waiting for the network. That isn't starting any more, so then it is shown as it is. */
private const val LATEST = 1_800L
private const val LONGEST_FRAME = 1f / 30
private const val NANOS = 1_000_000_000f

private const val NEARER = 0.04f
private val BlurRadius = 30.dp
/** The light of the pink icon, which is Melofy's own whichever one the home screen has. */
private val IconLight = Color(0xFFF0689A)
private val IconBlur = 14.dp
private val Floats = 4.dp
private val IconSize = 112.dp
private val GlowSize = 360.dp
private val IconShape = RoundedCornerShape(26)
