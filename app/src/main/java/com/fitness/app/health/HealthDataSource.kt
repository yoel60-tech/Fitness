package com.fitness.app.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.fitness.core.model.Profile
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Calories burned and steps for today — display only, never changes the goal. */
data class BurnSummary(
    val caloriesBurned: Int,
    val steps: Int,
    /** True once BMR (from a device reading or estimated from body data) was folded in. */
    val includesRest: Boolean,
)

val HEALTH_PERMISSIONS: Set<String> = setOf(
    HealthPermission.getReadPermission(StepsRecord::class),
    HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
    HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
    HealthPermission.getReadPermission(BasalMetabolicRateRecord::class),
)

sealed interface HealthAvailability {
    data object Available : HealthAvailability
    data object NotInstalled : HealthAvailability
    data object Unsupported : HealthAvailability
}

/**
 * Reads today's activity from Health Connect. Never writes anything, and never
 * throws past its own boundary — a missing app, a revoked permission, or a
 * device with no data all just mean "nothing to show", not a crash.
 */
class HealthDataSource(private val context: Context) {

    fun availability(): HealthAvailability = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthAvailability.Available
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthAvailability.NotInstalled
        else -> HealthAvailability.Unsupported
    }

    private val client: HealthConnectClient? by lazy {
        if (availability() == HealthAvailability.Available) {
            HealthConnectClient.getOrCreate(context)
        } else {
            null
        }
    }

    suspend fun hasPermission(): Boolean {
        val client = client ?: return false
        return client.permissionController.getGrantedPermissions()
            .containsAll(HEALTH_PERMISSIONS)
    }

    /**
     * Today's burn, or null if Health Connect isn't usable, permission hasn't
     * been granted, or there is simply nothing recorded yet — all three look
     * the same to the caller: don't show the row.
     */
    suspend fun todaySummary(profile: Profile?, zone: ZoneId = ZoneId.systemDefault()): BurnSummary? {
        val client = client ?: return null
        if (!hasPermission()) return null

        val now = Instant.now()
        val startOfDay = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val range = TimeRangeFilter.between(startOfDay, now)

        val steps = readSteps(client, range)
        val total = readTotalCalories(client, range)
        if (total != null) {
            return BurnSummary(caloriesBurned = total, steps = steps, includesRest = true)
        }

        val active = readActiveCalories(client, range)
        val bmrToday = restingCaloriesSoFar(client, startOfDay, now, zone, profile)

        if (active == null && bmrToday == null) return null
        val burned = (active ?: 0) + (bmrToday ?: 0)
        return BurnSummary(caloriesBurned = burned, steps = steps, includesRest = bmrToday != null)
    }

    private suspend fun readSteps(client: HealthConnectClient, range: TimeRangeFilter): Int =
        runCatching {
            aggregateOrNull(client, setOf(StepsRecord.COUNT_TOTAL), range)
                ?.get(StepsRecord.COUNT_TOTAL)?.toInt()
        }.getOrNull() ?: 0

    /** Already includes rest — if this is present, no BMR maths are needed. */
    private suspend fun readTotalCalories(client: HealthConnectClient, range: TimeRangeFilter): Int? =
        runCatching {
            aggregateOrNull(client, setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL), range)
                ?.get(TotalCaloriesBurnedRecord.ENERGY_TOTAL)?.inKilocalories?.roundToInt()
        }.getOrNull()

    private suspend fun readActiveCalories(client: HealthConnectClient, range: TimeRangeFilter): Int? =
        runCatching {
            aggregateOrNull(client, setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), range)
                ?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories?.roundToInt()
        }.getOrNull()

    private suspend fun aggregateOrNull(
        client: HealthConnectClient,
        metrics: Set<androidx.health.connect.client.aggregate.AggregateMetric<*>>,
        range: TimeRangeFilter,
    ): AggregationResult? = client.aggregate(AggregateRequest(metrics, range))

    /**
     * Basal calories burned so far today, prorated to the fraction of the day
     * elapsed — a full day's BMR at 10am overstates the burn by roughly 60%.
     * Prefers the watch's own reading; falls back to Mifflin-St Jeor from the
     * body data in the profile. Null when neither is available.
     */
    private suspend fun restingCaloriesSoFar(
        client: HealthConnectClient,
        startOfDay: Instant,
        now: Instant,
        zone: ZoneId,
        profile: Profile?,
    ): Int? {
        val dailyRate = latestBmrReading(client) ?: mifflinStJeorBmr(profile) ?: return null

        val secondsInDay = 24 * 60 * 60
        val elapsedSeconds = (now.epochSecond - startOfDay.epochSecond).coerceIn(0, secondsInDay.toLong())
        val fractionOfDay = elapsedSeconds.toDouble() / secondsInDay

        return (dailyRate * fractionOfDay).roundToInt()
    }

    /** The most recent BMR the watch itself has measured, in kcal/day. */
    private suspend fun latestBmrReading(client: HealthConnectClient): Double? = runCatching {
        val request = ReadRecordsRequest(
            recordType = BasalMetabolicRateRecord::class,
            timeRangeFilter = TimeRangeFilter.before(Instant.now()),
        )
        client.readRecords(request).records
            .maxByOrNull { it.time }
            ?.basalMetabolicRate?.inKilocaloriesPerDay
    }.getOrNull()

    /** kcal/day. Requires weight, height, birth year and sex; null without all four. */
    private fun mifflinStJeorBmr(profile: Profile?): Double? {
        val weightKg = profile?.weightKg ?: return null
        val heightCm = profile.heightCm ?: return null
        val birthYear = profile.birthYear ?: return null
        val sex = profile.sex ?: return null

        val age = LocalDate.now().year - birthYear
        val base = 10 * weightKg + 6.25 * heightCm - 5 * age
        return when (sex) {
            Profile.SEX_MALE -> base + 5
            Profile.SEX_FEMALE -> base - 161
            else -> return null
        }
    }
}
