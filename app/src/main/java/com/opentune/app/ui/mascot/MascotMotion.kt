package com.opentune.app.ui.mascot

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** What the mascot does in answer to the user. */
enum class Gesture {
    /** It wakes: its eyes open and it stretches. */
    WAKE,

    /** Something was opened: a quick hop. */
    HOP,

    /** Something was turned on or chosen: a nod. */
    NOD,

    /** Something was turned off: a small shake of the head. */
    SHAKE,

    /** Something worked: a high hop with smiling eyes. */
    HAPPY,
}

/**
 * How the mascot moves, in the pixels of its picture. Everything a gesture moves hangs on a spring,
 * so one gesture runs into the next from wherever the last had come, and the antenna swings after
 * the body by itself. Pure: it knows nothing of screens or frames, only of the time that passed.
 */
class MascotMotion(private val random: Random = Random.Default) {
    /** How far the body is above its place, and how much it is pressed together (stretched below 0). */
    val lift = Spring(stiffness = 150f, damping = 0.62f)
    val squash = Spring(stiffness = 330f, damping = 0.42f)

    /** The head's lean, in radians, and where it turns to. */
    val tilt = Spring(stiffness = 170f, damping = 0.55f)
    val headX = Spring(stiffness = 110f, damping = 0.9f)
    val headY = Spring(stiffness = 190f, damping = 0.6f)

    /** The antenna's swing, and its curled tip's, which comes later. */
    val antenna = Spring(stiffness = 74f, damping = 0.2f)
    val tip = Spring(stiffness = 58f, damping = 0.18f)

    /** How far it still hides below an edge: 1 is out of sight. */
    val hidden = Spring(stiffness = 130f, damping = 0.68f)
    val smile = Spring(stiffness = 210f, damping = 1f)
    val brightness = Spring(stiffness = 60f, damping = 1f)

    /** Where the slow, never-ending movements are; [awake] fades them out when nobody has touched anything for long. */
    var time = 0f
        private set
    var awake = 1f
        private set

    /** 1 is open, 0 shut. */
    var eyes = 1f
        private set

    /** Nothing moves; only light answers. */
    var still = false
        set(value) {
            field = value
            if (value) comeToRest()
        }

    private val coming = mutableListOf<Step>()
    private var blinkFor = -1f
    private var nextBlink = 2.2f
    private var nextGlance = 4f
    private var untouched = 0f
    private var shut = false

    /** Whether something other than the slow movements is going on, which wants every frame. */
    val isBusy: Boolean
        get() = coming.isNotEmpty() || blinkFor >= 0f || (if (still) listOf(smile, brightness) else springs).any { it.isMoving }

    /** Whether it rests: only its eyes move now and then. */
    val isResting: Boolean get() = still || awake < 0.02f

    private val springs = listOf(lift, squash, tilt, headX, headY, antenna, tip, hidden, smile, brightness)

    /** Eyes shut before [Gesture.WAKE]; with [below], out of sight under an edge too. */
    fun asleep(below: Boolean) {
        if (still) return
        shut = !below
        eyes = if (shut) 0f else 1f
        if (below) hidden.set(1f)
    }

    fun react(gesture: Gesture) {
        untouched = 0f
        if (still) return shine(gesture)
        when (gesture) {
            Gesture.WAKE -> wake()
            Gesture.HOP -> hop(height = 500f, press = 2f)
            Gesture.NOD -> {
                headY.velocity += 190f
                after(0.1f) { blink() }
                after(0.02f) { brightness.velocity += 2.2f }
            }
            Gesture.SHAKE -> {
                tilt.velocity += 1.5f
                headX.velocity -= 90f
                after(0.14f) { headX.velocity += 150f }
            }
            Gesture.HAPPY -> {
                shine(gesture)
                hop(height = 700f, press = 2.6f)
                after(0.62f) { hop(height = 340f, press = 1.4f) }
            }
        }
    }

    /** Goes on by [seconds]; a long pause counts as a short one. */
    fun step(seconds: Float) {
        var left = min(seconds, LONGEST_STEP)
        while (left > 0f) {
            val part = min(left, SUBSTEP)
            advance(part)
            left -= part
        }
    }

    private fun advance(dt: Float) {
        coming.forEach { it.left -= dt }
        val due = coming.filter { it.left <= 0f }
        coming.removeAll(due)
        due.forEach { it.what() }
        if (still) {
            smile.step(dt)
            brightness.step(dt)
            return
        }
        untouched += dt
        time += dt * awake
        awake += ((if (untouched < REST_AFTER) 1f else 0f) - awake) * (1 - exp(-dt * 1.4f))
        lookRound(dt)
        val before = lift.velocity + tilt.velocity * 90f
        antenna.target = awake * (0.075f * sin(time * 1.55f) + 0.03f * sin(time * 2.7f + 1f))
        springs.forEach { if (it !== antenna && it !== tip) it.step(dt) }
        // What the body does, the antenna does after it.
        antenna.velocity -= (lift.velocity + tilt.velocity * 90f - before) * 0.0052f
        antenna.step(dt)
        tip.target = antenna.value * 0.9f
        tip.step(dt)
    }

    private fun lookRound(dt: Float) {
        if (shut) return
        nextBlink -= dt
        if (nextBlink <= 0f) {
            blink()
            // Now and then twice, as eyes do.
            if (random.nextFloat() < 0.18f) after(0.3f) { blink() }
            nextBlink = 2.6f + random.nextFloat() * 3.6f
        }
        nextGlance -= dt
        if (nextGlance <= 0f && awake > 0.5f) {
            headX.target = if (headX.target != 0f) 0f else (random.nextFloat() - 0.5f) * 13f
            nextGlance = 2f + random.nextFloat() * 4f
        }
        if (blinkFor < 0f) return
        blinkFor += dt
        eyes = when {
            blinkFor < SHUTTING -> 1f - ease(blinkFor / SHUTTING)
            blinkFor < SHUTTING + OPENING -> ease((blinkFor - SHUTTING) / OPENING)
            else -> 1f.also { blinkFor = -1f }
        }
    }

    private fun wake() {
        after(if (hidden.value > 0f) 0.2f else 0.32f) {
            hidden.target = 0f
            if (shut) {
                shut = false
                blinkFor = SHUTTING
                squash.velocity -= 0.9f
                lift.velocity += 70f
            }
            nextBlink = 1.1f
        }
    }

    private fun hop(height: Float, press: Float) {
        squash.velocity += press
        after(0.07f) {
            lift.velocity += height
            squash.velocity -= press * 1.7f
        }
    }

    private fun shine(gesture: Gesture) {
        brightness.velocity += if (gesture == Gesture.SHAKE) 1f else 4f
        if (gesture != Gesture.HAPPY) return
        smile.target = 1f
        after(1.25f) { smile.target = 0f }
    }

    private fun blink() {
        if (blinkFor < 0f && !shut) blinkFor = 0f
    }

    private fun comeToRest() {
        coming.clear()
        springs.forEach { it.set(0f) }
        blinkFor = -1f
        shut = false
        eyes = 1f
        time = 0f
    }

    private fun after(seconds: Float, what: () -> Unit) {
        coming += Step(seconds, what)
    }

    private class Step(var left: Float, val what: () -> Unit)

    private companion object {
        const val SUBSTEP = 0.008f
        const val LONGEST_STEP = 0.064f
        const val SHUTTING = 0.075f
        const val OPENING = 0.15f
        const val REST_AFTER = 40f

        fun ease(part: Float): Float = 0.5f - 0.5f * kotlin.math.cos(part.coerceIn(0f, 1f) * PI.toFloat())
    }
}

/** A value drawn to [target]. A [damping] of 1 comes to rest without swinging; less swings. */
class Spring(private val stiffness: Float, private val damping: Float) {
    var value = 0f
        private set
    var velocity = 0f
    var target = 0f

    val isMoving: Boolean get() = abs(velocity) > 0.004f * reach || abs(value - target) > 0.001f * reach

    /** What counts as still depends on how large the value gets. */
    private var reach = 1f

    fun step(dt: Float) {
        val pull = stiffness * (target - value) - 2f * damping * sqrt(stiffness) * velocity
        velocity += pull * dt
        value += velocity * dt
        reach = maxOf(1f, reach, abs(value))
    }

    fun set(to: Float) {
        value = to
        target = 0f
        velocity = 0f
    }
}
