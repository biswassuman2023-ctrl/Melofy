package com.opentune.app.ui.feature.about

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** A service's own symbol, on its own colour. The symbol is never redrawn or recoloured, only moved. */
internal enum class Brand(@param:DrawableRes val icon: Int, val ground: Color, val ink: Color, val lasts: Int) {
    /** It greets with a small wave. */
    DISCORD(R.drawable.ic_brand_discord, Color(0xFF5865F2), Color.White, 900),

    /** Its lens closes and opens, as a shutter does. */
    INSTAGRAM(R.drawable.ic_brand_instagram, Color(0xFFD62976), Color.White, 620),

    /** The cup is set down, and steams. */
    COFFEE(R.drawable.ic_brand_coffee, Color(0xFFFFDD00), Color(0xFF0D0C22), 2_600),
}

/** Counts how often a coin has moved: once when it is first seen whole, then with every press. */
internal class CoinMoves(private val seen: () -> Boolean, private val onSeen: () -> Unit) {
    var count by mutableIntStateOf(0)
        private set

    fun again() {
        count++
    }

    fun shown() {
        if (seen()) return
        onSeen()
        count++
    }
}

@Composable
internal fun rememberCoinMoves(): CoinMoves {
    var seen by rememberSaveable { mutableIntStateOf(0) }
    return remember { CoinMoves({ seen > 0 }, { seen = 1 }) }
}

/** [brand]'s coin. It moves once for each of [moves] and then rests; with less motion it never does. */
@Composable
internal fun BrandCoin(brand: Brand, moves: CoinMoves, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val still = OpenTuneTheme.effects.lessMotion
    val time = remember { Animatable(1f) }
    LaunchedEffect(moves.count, still) {
        if (moves.count == 0 || still) return@LaunchedEffect time.snapTo(1f)
        time.snapTo(0f)
        time.animateTo(1f, tween(brand.lasts, easing = LinearEasing))
    }
    Box(
        modifier
            .size(size)
            .onVisibilityChanged(minFractionVisible = 1f) { if (it) moves.shown() }
            .drawBehind { if (brand == Brand.COFFEE && time.value < 1f) steam(time.value) }
            .background(brand.ground, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(brand.icon),
            contentDescription = null,
            modifier = Modifier.size(size * 0.54f).graphicsLayer {
                val t = time.value
                when (brand) {
                    Brand.DISCORD -> rotationZ = 10f * sin(t * 4 * PI.toFloat()) * (1f - t)
                    Brand.INSTAGRAM -> (1f - 0.2f * sin(t * PI.toFloat())).let { scaleX = it; scaleY = it }
                    Brand.COFFEE -> rotationZ = (t / 0.4f).coerceAtMost(1f).let { -7f * sin(it * 2 * PI.toFloat()) * (1f - it) }
                }
            },
            tint = brand.ink,
        )
    }
}

/** Three threads of steam that rise over the coin, sway and thin out. */
private fun DrawScope.steam(time: Float) {
    val wide = size.width
    for (thread in 0..2) {
        val own = ((time - thread * 0.1f) / 0.8f).coerceIn(0f, 1f)
        if (own == 0f || own == 1f) continue
        val x = wide * (0.38f + 0.12f * thread)
        val foot = -wide * (0.04f + 0.16f * own)
        val sway = wide * 0.05f * sin(own * 5f + thread)
        val path = Path().apply {
            moveTo(x, foot)
            cubicTo(x + sway + wide * 0.05f, foot - wide * 0.09f, x + sway - wide * 0.05f, foot - wide * 0.15f, x + sway, foot - wide * 0.24f)
        }
        val seen = sin(own * PI.toFloat()) * (1f - abs(thread - 1) * 0.25f)
        drawPath(path, SteamColour.copy(alpha = 0.6f * seen), style = Stroke(wide * 0.035f, cap = StrokeCap.Round))
    }
}

private val SteamColour = Color(0xFFE9D9B8)
