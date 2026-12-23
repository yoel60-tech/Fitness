package com.fitness.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class ExternalWorkoutTest {

    private val now = 1_798_000_000_000L
    private fun parse(vararg params: Pair<String, String>) =
        parseExternalWorkout(params.toMap()::get, now)

    @Test
    fun `reads a full link`() {
        val workout = parse("id" to "abc-1", "minutes" to "12", "kcal" to "95", "name" to "בטן")!!

        assertEquals(ExternalWorkout("abc-1", "בטן", 12, 95, now), workout)
    }

    @Test
    fun `refuses missing or absurd numbers`() {
        assertNull(parse("kcal" to "95"))
        assertNull(parse("minutes" to "0"))
        assertNull(parse("minutes" to "12", "kcal" to "-3"))
        assertNull(parse("minutes" to "12", "kcal" to "999999"))
    }

    @Test
    fun `an unbelievable time or id is replaced`() {
        val workout = parse("minutes" to "10", "at" to "5", "id" to "../users")!!

        assertEquals(now, workout.finishedAt)
        assertEquals("t$now", workout.id)
    }

    @Test
    fun `calories are estimated from weight only when not sent`() {
        val estimated = parse("minutes" to "12")!!.toStrengthWorkout(70.0, ZoneOffset.UTC)
        val sent = parse("minutes" to "12", "kcal" to "50")!!.toStrengthWorkout(70.0, ZoneOffset.UTC)

        assertEquals(88, estimated.caloriesBurned)
        assertEquals(true, estimated.caloriesEstimated)
        assertEquals(50, sent.caloriesBurned)
        assertEquals(false, sent.caloriesEstimated)
    }
}
