package com.fitness.core.util

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp

/**
 * One piece of confetti's whole life, as numbers.
 *
 * Here beside [ChartAxis] rather than next to the drawing code for the reason
 * that one is: it is arithmetic, it decides how something looks, and arithmetic
 * that decides how something looks should be checkable without a device. The
 * colour and the drawing stay in the UI module; this only knows where a piece
 * is and how it is turned.
 *
 * Every field is in one consistent spatial unit — the caller converts to pixels
 * once, at the boundary — and every rate is per second.
 */
data class ConfettiSeed(
    /** Seconds after the show starts that this piece appears. */
    val bornAt: Float,
    val lifetime: Float,
    val x0: Float,
    val y0: Float,
    /** Launch velocity, which is spent rather than sustained. */
    val vx: Float,
    val vy: Float,
    /** Sideways wander, constant for the piece's life. */
    val drift: Float,
    /** Terminal downward speed, once the launch is spent. */
    val fall: Float,
    /** Where in its tumble the piece starts. Different per piece on purpose. */
    val phase: Float,
    /** Radians per second of tumble. Signed — paper turns both ways. */
    val spin: Float,
)

/** Where a piece is, and how it is presenting itself, at one instant. */
data class ConfettiSample(
    val x: Float,
    val y: Float,
    /**
     * How much of its width the piece is showing, 0..1.
     *
     * Near zero it is edge-on. Multiplying the drawn width by this is the
     * entire three-dimensional illusion — no transform, one cosine.
     */
    val turn: Float,
    val alpha: Float,
)

/**
 * Confetti motion as a closed-form function of time.
 *
 * **Analytic rather than stepped, and that is the point.** A per-frame velocity
 * integration has to assume how often it will be called, so the same code runs
 * at double speed on a 120Hz panel unless a fixed-timestep accumulator is built
 * around it. Solving the same motion for `t` instead means a faster display
 * simply takes more samples along the identical curve — and it makes the whole
 * thing testable off-device, which a frame loop is not.
 *
 * The motion is a launch impulse damped exponentially, handing over to a capped
 * fall. Not acceleration: real gravity draws a parabola and reads as gravel.
 * Paper reaches terminal velocity almost immediately, and it is the long calm
 * descent after a fast start that makes it look like paper.
 */
object ConfettiPath {

    /** How fast the launch impulse is eaten. Higher is a shorter, sharper throw. */
    const val DRAG = 3.8f

    /** Fraction of a piece's life that passes before it starts to fade. */
    const val FADE_FROM = 0.62f

    /** Edge-on is never quite zero — a zero-width shape draws nothing at all. */
    const val MIN_TURN = 0.06f

    /** Null before the piece is born and after it has died. */
    fun sample(seed: ConfettiSeed, seconds: Float): ConfettiSample? {
        val age = seconds - seed.bornAt
        if (age < 0f || age >= seed.lifetime) return null

        // The integral of a velocity decaying as e^(-DRAG * t): total distance
        // travelled by the launch, which converges rather than growing.
        val impulse = (1f - exp(-DRAG * age)) / DRAG

        val turn = abs(cos(seed.phase + seed.spin * age)).coerceAtLeast(MIN_TURN)
        val fadeFrom = seed.lifetime * FADE_FROM
        val u = ((age - fadeFrom) / (seed.lifetime - fadeFrom)).coerceIn(0f, 1f)
        val fade = 1f - u * u * (3f - 2f * u)

        return ConfettiSample(
            x = seed.x0 + seed.vx * impulse + seed.drift * age,
            y = seed.y0 + seed.vy * impulse + seed.fall * (age - impulse),
            turn = turn,
            // A piece edge-on catches less light, so it dims a little as it
            // narrows. Without this the flip reads as a shape changing size.
            alpha = fade * (0.72f + 0.28f * turn),
        )
    }

    /** How far into its tumble a piece is, in radians, for the draw rotation. */
    fun rotation(seed: ConfettiSeed, seconds: Float): Float =
        seed.phase + seed.spin * (seconds - seed.bornAt)
}
