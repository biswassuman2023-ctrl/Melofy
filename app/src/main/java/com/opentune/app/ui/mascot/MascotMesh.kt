package com.opentune.app.ui.mascot

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * The mascot's picture as a net that can be pulled: each knot knows how much it belongs to the
 * antenna, the head, the cloak or a foot. The head's knots all move together, so the face keeps its
 * shape whatever the rest does.
 */
class MascotMesh {
    private val restX = FloatArray(COUNT)
    private val restY = FloatArray(COUNT)
    private val head = FloatArray(COUNT)
    private val antenna = FloatArray(COUNT)
    private val curl = FloatArray(COUNT)
    private val drop = FloatArray(COUNT)
    private val cloak = FloatArray(COUNT)
    private val hem = FloatArray(COUNT)
    private val leftFoot = FloatArray(COUNT)
    private val rightFoot = FloatArray(COUNT)

    /** x and y of each knot, row by row, as `Canvas.drawBitmapMesh` takes them. */
    val knots = FloatArray(COUNT * 2)

    init {
        for (i in 0 until COUNT) {
            val x = (i % (COLUMNS + 1)) * WIDTH / COLUMNS
            val y = (i / (COLUMNS + 1)) * HEIGHT / ROWS
            restX[i] = x
            restY[i] = y
            val fromFace = sqrt(square((x - FACE_X) / 104f) + square((y - FACE_Y) / 90f))
            head[i] = maxOf(1f - rise(fromFace, 1.04f, 1.4f), 1f - rise(y, 138f, 170f))
            antenna[i] = (1f - rise(y, 72f, 150f)) * (1f - rise(x, 300f, 372f))
            curl[i] = rise(x, 205f, 262f) * (1f - rise(y, 112f, 138f))
            drop[i] = rise(x, 212f, 236f) * (1f - rise(x, 268f, 290f)) * (1f - rise(y, 34f, 58f))
            cloak[i] = (1f - head[i]) * rise(y, 150f, 200f)
            hem[i] = cloak[i] * rise(fromFace, 1.1f, 2f)
            val low = rise(y, 398f, 440f)
            leftFoot[i] = low * (1f - rise(x, 148f, 176f))
            rightFoot[i] = low * rise(x, 246f, 272f)
        }
    }

    /** Pulls every knot to where [motion] has it. */
    fun pull(motion: MascotMotion) {
        val time = motion.time
        val awake = motion.awake
        val breath = awake * 0.013f * sin(time * BREATH) + motion.squash.value * 0.1f
        val flow = time * 1.45f
        val swing = awake * 0.05f * sin(time * 1.25f) - motion.lift.velocity * 0.0003f
        // However hard it swings, the antenna bends only so far, or its curl would fold into the head.
        val bow = atMost(motion.antenna.value, MOST_BOW)
        val bend = atMost(motion.tip.value, MOST_BEND)
        val headTurn = Turn(motion.tilt.value)
        for (i in 0 until COUNT) {
            var x = restX[i]
            var y = restY[i]
            if (antenna[i] > 0f) {
                x = turnX(restX[i], restY[i], NECK_X, NECK_Y, bow * antenna[i])
                y = turnY(restX[i], restY[i], NECK_X, NECK_Y, bow * antenna[i])
                if (curl[i] > 0f) {
                    val fromX = x
                    x = turnX(fromX, y, CURL_X, CURL_Y, bend * curl[i])
                    y = turnY(fromX, y, CURL_X, CURL_Y, bend * curl[i])
                }
                y += drop[i] * (awake * 3f * sin(time * 1.9f) - bend * 14f)
            }
            if (cloak[i] > 0f) {
                x += (restX[i] - MIDDLE_X) * breath * cloak[i] + hem[i] * awake * 2.2f * sin(flow * 0.8f + restY[i] * 0.021f)
                y += hem[i] * awake * 3.2f * sin(flow + restX[i] * 0.02f)
            }
            if (leftFoot[i] > 0f) x += (restY[i] - ANKLE_Y) * swing * leftFoot[i]
            if (rightFoot[i] > 0f) x += (restY[i] - ANKLE_Y) * (awake * 0.05f * sin(time * 1.25f + 1.4f) + motion.lift.velocity * 0.0003f) * rightFoot[i]
            val part = head[i]
            if (part > 0f) {
                x += part * (headTurn.x(restX[i], restY[i]) + motion.headX.value)
                y += part * (headTurn.y(restX[i], restY[i]) + motion.headY.value)
            }
            knots[i * 2] = x
            knots[i * 2 + 1] = y
        }
    }

    /** How far a point of the head moves when it leans by [angle] round the chin. */
    private class Turn(angle: Float) {
        private val c = cos(angle) - 1f
        private val s = sin(angle)
        fun x(x: Float, y: Float) = (x - CHIN_X) * c - (y - CHIN_Y) * s
        fun y(x: Float, y: Float) = (x - CHIN_X) * s + (y - CHIN_Y) * c
    }

    companion object {
        const val COLUMNS = 18
        const val ROWS = 21
        const val COUNT = (COLUMNS + 1) * (ROWS + 1)

        /** The picture's size, whose pixels everything here is counted in. */
        const val WIDTH = 432f
        const val HEIGHT = 500f

        /** The head leans round its chin. */
        const val CHIN_X = 183f
        const val CHIN_Y = 322f
        const val FACE_X = 183f
        const val FACE_Y = 240f

        const val BREATH = 1.9f
        private const val MOST_BOW = 0.2f
        private const val MOST_BEND = 0.17f
        private const val NECK_X = 184f
        private const val NECK_Y = 152f
        private const val CURL_X = 214f
        private const val CURL_Y = 98f
        private const val MIDDLE_X = 200f
        private const val ANKLE_Y = 398f

        private fun square(value: Float) = value * value

        /** Nearly [value] while it is small, and never more than [most] either way. */
        private fun atMost(value: Float, most: Float) = most * tanh(value / most)

        /** 0 up to [from], 1 from [to] on, and smoothly between. */
        private fun rise(value: Float, from: Float, to: Float): Float {
            val part = ((value - from) / (to - from)).coerceIn(0f, 1f)
            return part * part * (3f - 2f * part)
        }

        private fun turnX(x: Float, y: Float, aroundX: Float, aroundY: Float, angle: Float) =
            aroundX + (x - aroundX) * cos(angle) - (y - aroundY) * sin(angle)

        private fun turnY(x: Float, y: Float, aroundX: Float, aroundY: Float, angle: Float) =
            aroundY + (x - aroundX) * sin(angle) + (y - aroundY) * cos(angle)
    }
}
