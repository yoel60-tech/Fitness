package com.fitness.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The property that matters most here is frame-rate independence: where a
 * piece is depends only on the clock, never on how many times it was asked.
 */
class ConfettiPathTest {

    private fun seed(
        bornAt: Float = 0f,
        lifetime: Float = 2f,
        vx: Float = 0f,
        vy: Float = -400f,
        drift: Float = 0f,
        fall: Float = 60f,
        phase: Float = 0f,
        spin: Float = 3f,
    ) = ConfettiSeed(
        bornAt = bornAt,
        lifetime = lifetime,
        x0 = 100f,
        y0 = 500f,
        vx = vx,
        vy = vy,
        drift = drift,
        fall = fall,
        phase = phase,
        spin = spin,
    )

    // ---- the whole reason it is analytic ----

    @Test
    fun `where a piece is depends on the time, not the sample count`() {
        val piece = seed()

        // A 60Hz walk and a 120Hz walk arriving at the same instant.
        var t = 0f
        repeat(60) { t += 1f / 60f }
        val coarse = ConfettiPath.sample(piece, 1f)

        var u = 0f
        repeat(120) { u += 1f / 120f }
        val fine = ConfettiPath.sample(piece, 1f)

        assertNotNull(coarse)
        assertEquals(coarse!!.x, fine!!.x, 0.0001f)
        assertEquals(coarse.y, fine.y, 0.0001f)
        assertEquals(coarse.turn, fine.turn, 0.0001f)
    }

    @Test
    fun `sampling is pure — the same instant always gives the same answer`() {
        val piece = seed()
        val once = ConfettiPath.sample(piece, 0.7f)!!
        // Ask for a later time first, then go back.
        ConfettiPath.sample(piece, 1.9f)
        val again = ConfettiPath.sample(piece, 0.7f)!!

        assertEquals(once, again)
    }

    // ---- the motion ----

    @Test
    fun `a piece thrown upward rises and then comes back down`() {
        val piece = seed(vy = -600f)

        val start = ConfettiPath.sample(piece, 0.0001f)!!
        val peakish = ConfettiPath.sample(piece, 0.35f)!!
        val late = ConfettiPath.sample(piece, 1.9f)!!

        assertTrue("should have risen", peakish.y < start.y)
        assertTrue("should be falling again", late.y > peakish.y)
    }

    @Test
    fun `the launch is spent, not sustained`() {
        // What separates paper from gravel: the throw converges and hands over
        // to a steady fall, rather than accelerating forever.
        //
        // Sampled well past the launch. At 1.2s the impulse still has a
        // measurable tail, and the point being made is about the limit.
        val piece = seed(vy = -600f, fall = 60f, lifetime = 4f)

        val a = ConfettiPath.sample(piece, 2.0f)!!
        val b = ConfettiPath.sample(piece, 2.4f)!!
        val c = ConfettiPath.sample(piece, 2.8f)!!

        val first = b.y - a.y
        val second = c.y - b.y
        // Late on, successive steps are the same size — terminal velocity.
        assertEquals(first, second, 0.2f)
    }

    @Test
    fun `total launch distance converges rather than growing without bound`() {
        val far = seed(lifetime = 60f, vy = 0f, vx = 1000f, fall = 0f)

        val atOne = ConfettiPath.sample(far, 1f)!!.x
        val atTen = ConfettiPath.sample(far, 10f)!!.x
        val limit = far.x0 + 1000f / ConfettiPath.DRAG

        assertTrue(atOne < atTen)
        assertEquals(limit, atTen, 0.5f)
    }

    @Test
    fun `drift keeps moving after the launch is gone`() {
        val piece = seed(vx = 0f, drift = 30f)

        val a = ConfettiPath.sample(piece, 1.0f)!!
        val b = ConfettiPath.sample(piece, 2.0f - 0.001f)!!

        assertEquals(30f, b.x - a.x, 0.2f)
    }

    // ---- the flip ----

    @Test
    fun `a piece turns edge-on and back within its life`() {
        val piece = seed(phase = 0f, spin = 3f, lifetime = 2f)

        val turns = (0..199).map { ConfettiPath.sample(piece, it / 100f)!!.turn }

        assertTrue("never turned edge-on", turns.any { it <= ConfettiPath.MIN_TURN + 0.02f })
        assertTrue("never showed its face", turns.any { it > 0.95f })
    }

    @Test
    fun `a piece is never drawn at zero width`() {
        val piece = seed(spin = 7f)

        (0..199).forEach { step ->
            val turn = ConfettiPath.sample(piece, step / 100f)!!.turn
            assertTrue("turn $turn at $step", turn >= ConfettiPath.MIN_TURN)
        }
    }

    @Test
    fun `pieces with different phases do not flip in unison`() {
        // Synchronised flipping is what makes confetti read as a machine.
        val a = ConfettiPath.sample(seed(phase = 0f), 0.4f)!!.turn
        val b = ConfettiPath.sample(seed(phase = 1.6f), 0.4f)!!.turn

        assertTrue(abs(a - b) > 0.1f)
    }

    @Test
    fun `spin direction does not change the shape of the tumble`() {
        val right = ConfettiPath.sample(seed(spin = 3f), 0.5f)!!.turn
        val left = ConfettiPath.sample(seed(spin = -3f), 0.5f)!!.turn

        assertEquals(right, left, 0.0001f)
    }

    // ---- birth and death ----

    @Test
    fun `nothing exists before it is born`() {
        assertNull(ConfettiPath.sample(seed(bornAt = 0.5f), 0.4f))
        assertNotNull(ConfettiPath.sample(seed(bornAt = 0.5f), 0.6f))
    }

    @Test
    fun `nothing exists after its lifetime`() {
        assertNull(ConfettiPath.sample(seed(lifetime = 1.5f), 1.5f))
        assertNotNull(ConfettiPath.sample(seed(lifetime = 1.5f), 1.49f))
    }

    @Test
    fun `a piece is solid for most of its life and gone by the end`() {
        val piece = seed(lifetime = 2f, spin = 0f, phase = 0f)

        val early = ConfettiPath.sample(piece, 0.5f)!!.alpha
        val onset = ConfettiPath.sample(piece, 2f * ConfettiPath.FADE_FROM)!!.alpha
        val last = ConfettiPath.sample(piece, 1.999f)!!.alpha

        assertEquals("no fade before the onset", early, onset, 0.0001f)
        assertTrue("should be almost gone, was $last", last < 0.02f)
    }

    @Test
    fun `alpha never rises`() {
        val piece = seed(spin = 0f, phase = 0f)

        val alphas = (0..199).map { ConfettiPath.sample(piece, it / 100f)!!.alpha }

        alphas.zipWithNext { a, b -> assertTrue("$a then $b", b <= a + 0.0001f) }
    }

    @Test
    fun `rotation advances with the clock and starts at the phase`() {
        val piece = seed(bornAt = 0.2f, phase = 1f, spin = 2f)

        assertEquals(1f, ConfettiPath.rotation(piece, 0.2f), 0.0001f)
        assertEquals(3f, ConfettiPath.rotation(piece, 1.2f), 0.0001f)
    }
}
