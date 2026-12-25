package com.opentune.app.ui.mascot

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.opentune.app.R
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Melofy's mascot, alive: the maintainer's own picture (`tools/mascot`), never redrawn. Its height
 * is what [modifier] gives it; its glow and its hops reach past its edges. It says nothing to
 * TalkBack, because it never tells anything the page doesn't. With [onGround], its light falls on
 * the ground under it, less while it is in the air.
 */
@Composable
fun Mascot(state: MascotState, modifier: Modifier = Modifier, onGround: Boolean = false) {
    val body = ImageBitmap.imageResource(R.drawable.mascot_body)
    val eyes = ImageBitmap.imageResource(R.drawable.mascot_eyes)
    val glow = ImageBitmap.imageResource(R.drawable.mascot_glow)
    val tint = LocalMascotTint.current
    // In another light its pictures are made anew, off the main thread; until then it keeps the last ones.
    val painter by produceState(if (tint == null) MascotPainter(body.asAndroidBitmap(), eyes, glow) else Made.painter.takeIf { Made.tint == tint }, tint, body, eyes, glow) {
        if (tint == null) {
            value = MascotPainter(body.asAndroidBitmap(), eyes, glow)
        } else if (Made.tint != tint || Made.painter == null) {
            val made = withContext(Dispatchers.Default) {
                val (inBody, inEyes, inGlow) = listOf(body, eyes, glow).map { tint.turned(it.asAndroidBitmap()) }
                MascotPainter(inBody, inEyes.asImageBitmap(), inGlow.asImageBitmap(), tint.turned(Night.Own.pool))
            }
            Made.tint = tint
            Made.painter = made
            value = made
        } else {
            value = Made.painter
        }
    }
    Spacer(
        modifier
            .aspectRatio(MascotMesh.WIDTH / MascotMesh.HEIGHT, matchHeightConstraintsFirst = true)
            .clearAndSetSemantics { }
            // A layer of its own: while it moves, nothing else on the page is drawn again.
            .graphicsLayer { }
            .drawBehind {
                state.frame
                painter?.let {
                    if (onGround) it.lightTheGround(this, state.motion)
                    it.draw(this, state.motion)
                }
            },
    )
}

/** The last pictures made in another light, so the next page of Settings has them at once. Main thread only. */
private object Made {
    var tint: MascotTint? = null
    var painter: MascotPainter? = null
}

private class MascotPainter(private val body: Bitmap, private val eyes: ImageBitmap, private val glow: ImageBitmap, ground: Color = Night.Own.pool) {
    private val mesh = MascotMesh()
    private val arch = Path()
    private val pool = glow(ground, 0.5f, Ground, POOL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun lightTheGround(scope: DrawScope, motion: MascotMotion) = with(scope) {
        scale(size.height / MascotMesh.HEIGHT, Offset.Zero) {
            scale(1f, POOL_FLATNESS, Ground) { drawCircle(pool, POOL, Ground, alpha = (1f - motion.lift.value / OUT_OF_REACH).coerceIn(0.2f, 1f)) }
        }
    }

    fun draw(scope: DrawScope, motion: MascotMotion) = with(scope) {
        mesh.pull(motion)
        val drift = motion.awake * DRIFT * sin(motion.time * MascotMesh.BREATH + 0.7f)
        val down = motion.hidden.value * MascotMesh.HEIGHT - motion.lift.value - drift
        val press = motion.squash.value * 0.1f + motion.awake * 0.008f * sin(motion.time * MascotMesh.BREATH)
        scale(size.height / MascotMesh.HEIGHT, Offset.Zero) {
            withTransform({
                translate(0f, down)
                scale(1f + press * 0.7f, 1f - press, Offset(MIDDLE, FEET))
            }) {
                glow(motion)
                drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(body, MascotMesh.COLUMNS, MascotMesh.ROWS, mesh.knots, 0, null, 0, paint) }
                withTransform({
                    translate(motion.headX.value, motion.headY.value)
                    rotate(Math.toDegrees(motion.tilt.value.toDouble()).toFloat(), Offset(MascotMesh.CHIN_X, MascotMesh.CHIN_Y))
                }) { eyes(motion) }
            }
        }
    }

    private fun DrawScope.glow(motion: MascotMotion) = drawImage(
        image = glow,
        dstOffset = IntOffset(-GLOW_REACH, -GLOW_REACH),
        dstSize = IntSize(glow.width * GLOW_SCALE, glow.height * GLOW_SCALE),
        alpha = (GLOW + motion.awake * 0.07f * sin(motion.time * 1.1f) + motion.brightness.value * 0.5f).coerceIn(0f, 1f),
    )

    /** Shut they are a thin line; smiling, that line rises into two arches. */
    private fun DrawScope.eyes(motion: MascotMotion) {
        val smile = motion.smile.value.coerceIn(0f, 1f)
        val open = maxOf(OPEN_AT_LEAST, motion.eyes * (1f - smile * SHUTS_FASTER))
        if (smile < SMILE_SHOWS) scale(1f, open, Offset(0f, EYE_LINE)) { drawImage(eyes, Offset(EYES_X, EYES_Y)) }
        if (smile * SHUTS_FASTER < 1f - OPEN_AT_LEAST) return
        val rise = (smile - 1f / SHUTS_FASTER) / (1f - 1f / SHUTS_FASTER)
        for (eye in SmilingEyes) {
            arch.rewind()
            arch.moveTo(eye.left, eye.bottom)
            // Halfway along, the curve is half as high as its two handles are.
            arch.cubicTo(eye.left + eye.width * 0.12f, eye.bottom - eye.height * rise, eye.right - eye.width * 0.12f, eye.bottom - eye.height * rise, eye.right, eye.bottom)
            drawPath(arch, Color.White, style = SmileLine)
        }
    }

    private companion object {
        val Ground = Offset(208f, 482f)
        const val POOL = 230f
        const val POOL_FLATNESS = 0.14f

        /** This high above the ground, hardly any light falls on it. */
        const val OUT_OF_REACH = 55f
        const val MIDDLE = 200f
        const val FEET = 470f
        const val DRIFT = 6f
        const val GLOW = 0.6f

        /** The glow is a quarter as large as the picture and reaches this far past it. */
        const val GLOW_SCALE = 4
        const val GLOW_REACH = 132

        /** Where the eyes' picture lies in the body's (`tools/mascot/MascotLayers.java`). */
        const val EYES_X = 88f
        const val EYES_Y = 214f
        const val EYE_LINE = 266f
        const val OPEN_AT_LEAST = 0.07f

        /** Its eyes are shut before the smile is half done, and the arches rise from there. */
        const val SHUTS_FASTER = 2.4f
        const val SMILE_SHOWS = 0.42f
        val SmilingEyes = listOf(Rect(107f, 246f, 157f, 278f), Rect(194f, 243f, 250f, 277f))
        val SmileLine = Stroke(width = 9.5f, cap = StrokeCap.Round)
    }
}
