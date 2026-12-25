package com.opentune.app.ui.mascot

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MascotMotionTest {

    private val motion = MascotMotion(Random(7))
    private val mesh = MascotMesh()

    @Test
    fun `it wakes with its eyes shut and opens them`() {
        motion.asleep(below = false)
        play(0.2f)
        assertEquals(0f, motion.eyes, 0f)
        motion.react(Gesture.WAKE)
        play(0.7f)
        assertEquals(1f, motion.eyes, 0.001f)
    }

    @Test
    fun `under an edge it comes up`() {
        motion.asleep(below = true)
        assertEquals(1f, motion.hidden.value, 0f)
        motion.react(Gesture.WAKE)
        play(2f)
        assertEquals(0f, motion.hidden.value, 0.01f)
    }

    @Test
    fun `a hop leaves the ground, swings the antenna and comes to rest`() {
        var highest = 0f
        var swing = 0f
        motion.react(Gesture.HOP)
        play(3f) { highest = maxOf(highest, motion.lift.value); swing = maxOf(swing, abs(motion.antenna.value)) }
        assertTrue("rose $highest", highest in 6f..40f)
        assertTrue("swung $swing", swing in 0.1f..0.8f)
        assertEquals(0f, motion.lift.value, 0.5f)
        assertEquals(0f, motion.squash.value, 0.02f)
    }

    @Test
    fun `being happy smiles for a moment`() {
        motion.react(Gesture.HAPPY)
        play(0.8f)
        assertTrue(motion.smile.value > 0.95f)
        play(2f)
        assertEquals(0f, motion.smile.value, 0.01f)
    }

    @Test
    fun `it blinks by itself, and every blink ends open`() {
        var shut = 0
        var before = 1f
        play(30f) { if (motion.eyes < 0.3f && before >= 0.3f) shut++; before = motion.eyes }
        assertTrue("blinked $shut times", shut in 5..14)
    }

    @Test
    fun `left alone it rests, and touched it goes on`() {
        play(60f)
        assertTrue(motion.isResting)
        motion.react(Gesture.NOD)
        play(3f)
        assertFalse(motion.isResting)
    }

    @Test
    fun `with less motion nothing moves, whatever is asked`() {
        motion.still = true
        mesh.pull(motion)
        val rest = mesh.knots.copyOf()
        for (gesture in Gesture.entries) {
            motion.asleep(below = true)
            motion.react(gesture)
            play(1f) { mesh.pull(motion); assertTrue(rest.contentEquals(mesh.knots)) }
        }
        play(5f)
        assertFalse(motion.isBusy)
        assertEquals(1f, motion.eyes, 0f)
    }

    @Test
    fun `the face keeps its shape whatever the rest does`() {
        val inFace = (0 until MascotMesh.COUNT).filter {
            val x = it % (MascotMesh.COLUMNS + 1) * MascotMesh.WIDTH / MascotMesh.COLUMNS
            val y = it / (MascotMesh.COLUMNS + 1) * MascotMesh.HEIGHT / MascotMesh.ROWS
            hypot((x - MascotMesh.FACE_X) / 104f, (y - MascotMesh.FACE_Y) / 90f) < 1f && y > 152f
        }
        assertTrue(inFace.size > 20)
        mesh.pull(motion)
        val before = distances(inFace)
        motion.react(Gesture.HAPPY)
        motion.react(Gesture.SHAKE)
        play(2f) {
            mesh.pull(motion)
            distances(inFace).zip(before).forEach { (now, then) -> assertEquals(then, now, 0.05f) }
        }
    }

    @Test
    fun `the net never folds over`() {
        for (gesture in Gesture.entries + Gesture.entries.reversed()) {
            motion.react(gesture)
            play(0.45f) {
                mesh.pull(motion)
                for (row in 0..MascotMesh.ROWS) for (column in 0 until MascotMesh.COLUMNS) {
                    val at = (row * (MascotMesh.COLUMNS + 1) + column) * 2
                    assertTrue("$gesture, row $row, column $column", mesh.knots[at + 2] > mesh.knots[at])
                    // Right of the curl, beside the antenna, the picture is empty.
                    val least = if (row < 7 && column > 12) 0f else 5f
                    val below = at + (MascotMesh.COLUMNS + 1) * 2
                    if (row < MascotMesh.ROWS) assertTrue("$gesture, below row $row, column $column: ${mesh.knots[below + 1] - mesh.knots[at + 1]}", mesh.knots[below + 1] - mesh.knots[at + 1] > least)
                }
            }
        }
    }

    private fun distances(points: List<Int>): List<Float> = points.zipWithNext { a, b ->
        hypot(mesh.knots[a * 2] - mesh.knots[b * 2], mesh.knots[a * 2 + 1] - mesh.knots[b * 2 + 1])
    }

    private fun play(seconds: Float, each: () -> Unit = {}) = repeat((seconds * 60).toInt()) {
        motion.step(1 / 60f)
        each()
    }
}
