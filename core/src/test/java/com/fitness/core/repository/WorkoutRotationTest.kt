package com.fitness.core.repository

import com.fitness.core.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.Json
import com.fitness.core.util.*

class WorkoutRotationTest {
    private val a = WorkoutPlan(id = "a", name = "רגליים", cycleSlot = "A")
    private val b = WorkoutPlan(id = "b", name = "גב", cycleSlot = "B")
    private fun w(time: Long, plan: String?, finished: Boolean = true, kind: String = "strength") =
        StrengthWorkout(id = "$time", startedAt = time, planId = plan, finishedAt = if (finished) time+1 else null, activityType = kind)
    @Test fun `starts with A and alternates by latest completed assigned plan`() {
        assertEquals(a, nextWorkoutPlan(listOf(a,b), emptyList()))
        assertEquals(b, nextWorkoutPlan(listOf(a,b), listOf(w(3,"a"),w(2,"b"))))
        assertEquals(a, nextWorkoutPlan(listOf(a,b), listOf(w(3,"b"),w(2,"a"))))
    }
    @Test fun `open free walking and video workouts do not advance rotation`() {
        assertEquals(b, nextWorkoutPlan(listOf(a,b), listOf(w(1,"a"),w(2,"b",false),w(3,null),w(4,"b",kind="walking"),w(5,"b",kind="youtube"))))
    }
    @Test fun `requires exactly one of each slot and uses identity not plan names`() {
        assertNull(nextWorkoutPlan(listOf(a), emptyList()))
        assertNull(nextWorkoutPlan(listOf(a,b,a.copy(id="c")), emptyList()))
        assertEquals("b", nextWorkoutPlan(listOf(a.copy(name="renamed"),b),listOf(w(1,"a")))?.id)
    }
    @Test fun `older saved workouts and plans deserialize with defaults`() {
        val workout = Json.decodeFromString<StrengthWorkout>("""{"id":"old","name":"old","startedAt":1,"date":"2026-10-01","finishedAt":2,"exercises":[]}""")
        assertEquals("strength", workout.activityType)
        assertNull(workout.durationMinutes)
        assertNull(Json.decodeFromString<WorkoutPlan>("""{"id":"old","name":"old"}""").cycleSlot)
    }
    @Test fun `unit steps follow food units and exact decimal arithmetic`() {
        assertEquals(10.0, foodQuantityStep("גרמים"),0.0)
        assertEquals(0.25, foodQuantityStep("כפות"),0.0)
        assertEquals(1.0, foodQuantityStep("יחידות"),0.0)
        assertEquals("40.5", steppedNumber("40",0.5,1))
        assertEquals("0.3", steppedNumber("0.2",0.1,1))
        assertEquals("110", steppedNumber("100",10.0,1))
        assertEquals("0", steppedNumber("5",10.0,-1))
        assertEquals("0.5", steppedNumber("0.5",0.5,-1,minimum=0.5))
        assertEquals("1.5", steppedNumber("1,0",0.5,1))
        assertNull(steppedNumber("NaN",1.0,1))
        assertNull(steppedNumber("bad",1.0,1))
    }
    @Test fun `youtube parsing accepts video formats and rejects lookalikes and lists`() {
        val id = "dQw4w9WgXcQ"
        listOf("https://youtu.be/$id?t=15", "https://m.youtube.com/watch?v=$id&list=abc", "https://youtube.com/shorts/$id").forEach {
            assertEquals(id, youtubeVideoId(it))
        }
        listOf("https://youtube.com.evil.com/watch?v=$id", "https://youtube.com/playlist?list=abc", "javascript:alert(1)", "https://user@youtube.com/watch?v=$id").forEach {
            assertNull(youtubeVideoId(it))
        }
    }
}
