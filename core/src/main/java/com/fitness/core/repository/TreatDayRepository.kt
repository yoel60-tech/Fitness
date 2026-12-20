package com.fitness.core.repository

import com.fitness.core.remote.FirestoreDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * The days marked as treat days.
 *
 * One document per date under the user, keyed by the date itself, exactly like
 * the weekly measurements — so marking the same day twice overwrites rather
 * than piling up two records nobody can tell apart.
 *
 * Per user rather than per family: this is a decision one person makes about
 * their own week, and the two people who share this app share saved food, not
 * a plan.
 */
class TreatDayRepository(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) {

    /**
     * Every marked day, lifted into [LocalDate].
     *
     * No `catch { emit(empty) }` here, deliberately, against the habit of every
     * other repository in this module: a read that failed must arrive as
     * [TreatMarks.UNKNOWN] and not as "nothing is marked". The datasource
     * already carries that distinction; this only has to avoid throwing it away.
     *
     * A date that will not parse is dropped rather than crashing the flow, but
     * it also forces [TreatMarks.loaded] false — an unreadable document is a
     * day we cannot rule out, and the rule has to stay conservative.
     */
    fun observeAll(uid: String): Flow<TreatMarks> =
        remote.observeTreatDays(uid).map { page ->
            if (!page.loaded) return@map TreatMarks.UNKNOWN

            var complete = true
            val parsed = page.markedAt.mapNotNull { (iso, millis) ->
                val date = runCatching { LocalDate.parse(iso) }.getOrNull()
                if (date == null) complete = false
                date?.to(millis)
            }.toMap()

            TreatMarks(
                dates = parsed.keys,
                markedAt = parsed,
                loaded = complete,
            )
        }

    /** [markedAt] is the tiebreak if two devices race; see [TreatDays.effective]. */
    fun mark(uid: String, date: LocalDate, markedAt: Long = System.currentTimeMillis()) =
        remote.markTreatDay(uid, date.toString(), markedAt)

    fun unmark(uid: String, date: LocalDate) = remote.unmarkTreatDay(uid, date.toString())
}
