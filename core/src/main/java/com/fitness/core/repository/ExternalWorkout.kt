package com.fitness.core.repository

import com.fitness.core.model.StrengthWorkout
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * A workout another app reports through `fitness://workout?...` (today: "אימון
 * קצר"). Parameters:
 *
 * - `minutes` (required) 1..600
 * - `kcal` (optional) calories burned, 1..5000; estimated from body weight if absent
 * - `at` (optional) epoch millis the workout ended; now if absent
 * - `id` (optional but recommended) unique per workout, so sending twice saves once
 * - `name` (optional)
 */
data class ExternalWorkout(
    val id: String,
    val name: String,
    val minutes: Int,
    val calories: Int?,
    val finishedAt: Long,
)

private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,64}")
private const val DAY_MS = 24L * 60 * 60 * 1000
private const val MAX_AGE_MS = 30 * DAY_MS
private const val CLOCK_SKEW_MS = 10L * 60 * 1000

const val ACTIVITY_EXTERNAL = "external"

/** Null when the link does not describe a believable workout. Any web page can build one. */
fun parseExternalWorkout(parameter: (String) -> String?, now: Long): ExternalWorkout? {
    val minutes = parameter("minutes")?.toIntOrNull()?.takeIf { it in 1..600 } ?: return null
    val calories = parameter("kcal")?.let { raw -> raw.toIntOrNull()?.takeIf { it in 1..5000 } ?: return null }
    val at = parameter("at")?.toLongOrNull()?.takeIf { it in (now - MAX_AGE_MS)..(now + CLOCK_SKEW_MS) } ?: now
    val name = parameter("name")?.filterNot { it.isISOControl() }?.trim()?.take(60)
    return ExternalWorkout(
        id = parameter("id")?.takeIf { SAFE_ID.matches(it) } ?: "t$at",
        name = name?.takeIf { it.isNotEmpty() } ?: "אימון קצר",
        minutes = minutes,
        calories = calories,
        finishedAt = at,
    )
}

/**
 * MET formula for a short bodyweight circuit (about 6 MET). A rough figure, and
 * labelled as an estimate wherever it is shown.
 */
fun estimateWorkoutCalories(minutes: Int, weightKg: Double?): Int {
    val weight = weightKg?.takeIf { it in 30.0..300.0 } ?: 70.0
    return (6.0 * 3.5 * weight / 200.0 * minutes).roundToInt()
}

fun ExternalWorkout.toStrengthWorkout(weightKg: Double?, zone: ZoneId = ZoneId.systemDefault()) = StrengthWorkout(
    id = "ext-$id",
    name = name,
    startedAt = finishedAt - minutes * 60_000L,
    date = Instant.ofEpochMilli(finishedAt).atZone(zone).toLocalDate().toString(),
    zoneId = zone.id,
    finishedAt = finishedAt,
    activityType = ACTIVITY_EXTERNAL,
    durationMinutes = minutes.toDouble(),
    caloriesBurned = calories ?: estimateWorkoutCalories(minutes, weightKg),
    caloriesEstimated = calories == null,
)
