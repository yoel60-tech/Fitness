package com.fitness.core.repository

import com.fitness.core.model.BodyMeasurement
import com.fitness.core.model.MeasurementField
import com.fitness.core.remote.FirestoreDataSource
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * The weekly body-measurement log.
 *
 * One record per Friday, keyed by that date, so a week can be filled in late
 * or corrected without creating a second record for the same week.
 */
class MeasurementRepository(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) {

    /** Newest first. */
    fun observeAll(uid: String): Flow<List<BodyMeasurement>> = remote.observeMeasurements(uid)

    suspend fun get(uid: String, date: LocalDate): BodyMeasurement? =
        remote.measurement(uid, date.toString())

    /**
     * Saves one Friday, and mirrors the weight onto the profile scalar.
     *
     * Profile.weightKg is the only input HealthDataSource.mifflinStJeorBmr has,
     * and it is read on the Today screen's hot path. Rather than teach the BMR
     * estimate to fetch a series, the newest weight is written through to the
     * field it already reads — one extra merge write a week, and the body-data
     * card in settings keeps telling the truth.
     *
     * Guarded on [isNewest] so back-filling a Friday from six weeks ago cannot
     * roll the profile back to a stale weight and quietly change the estimate.
     */
    suspend fun save(
        uid: String,
        measurement: BodyMeasurement,
        isNewest: Boolean,
        cleared: Set<MeasurementField> = emptySet(),
    ) {
        remote.upsertMeasurement(uid, measurement, cleared.map { it.id }.toSet())
        if (isNewest) measurement.weightKg?.let { remote.updateWeight(uid, it) }
    }

    fun delete(uid: String, date: LocalDate) = remote.deleteMeasurement(uid, date.toString())
}
