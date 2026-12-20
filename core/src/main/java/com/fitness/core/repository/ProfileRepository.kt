package com.fitness.core.repository

import com.fitness.core.model.GoalRecord
import com.fitness.core.model.Profile
import com.fitness.core.remote.FirestoreDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** Profile, family membership, and the daily goals. */
class ProfileRepository(
    private val remote: FirestoreDataSource = FirestoreDataSource(),
) {

    fun observe(uid: String): Flow<Profile?> = remote.observeProfile(uid)

    /** Just the two goals — what the daily summary and the watch tile need. */
    fun observeGoals(uid: String): Flow<Pair<Int?, Int?>> =
        remote.observeProfile(uid).map { it?.dailyCalorieGoal to it?.dailyProteinGoal }

    suspend fun get(uid: String): Profile? = remote.profile(uid)

    /**
     * Sets the goals and records the date they start applying, so days already
     * logged keep being measured against the goal they were lived under.
     * [today] is passed in rather than read here to keep this testable and to
     * let the caller decide the timezone.
     */
    suspend fun setGoals(
        uid: String,
        calorieGoal: Int?,
        proteinGoal: Int?,
        today: String,
        carbGoal: Int?,
        fatGoal: Int?,
    ) {
        val previous = runCatching { get(uid) }.getOrNull()
        val history = goalHistory(uid)

        // The goal in force until this moment was never recorded — goals only
        // started being logged when this feature shipped, and the first one a
        // user ever set predates it. Without seeding it, the single record
        // written below is the *earliest* one, every day before today finds no
        // record at all, and the timeline falls back to the goal being set
        // right now: the whole history redraws against the new number, which
        // is the exact bug recording was meant to prevent.
        val baseline = previous?.takeIf { profile ->
            history.isEmpty() && listOf(
                profile.dailyCalorieGoal, profile.dailyProteinGoal, profile.dailyCarbGoal, profile.dailyFatGoal,
            ).any { it != null }
        }?.let { profile ->
            GoalRecord(
                BEFORE_RECORDS,
                profile.dailyCalorieGoal,
                profile.dailyProteinGoal,
                profile.dailyCarbGoal,
                profile.dailyFatGoal,
            )
        }
        remote.writeGoals(uid, GoalRecord(today, calorieGoal, proteinGoal, carbGoal, fatGoal), baseline)
    }

    companion object {
        /**
         * Stands for "as far back as this app goes". ISO dates sort as strings,
         * which is what [GoalTimeline] relies on, so any date before the first
         * possible entry works.
         */
        const val BEFORE_RECORDS = "1970-01-01"
    }

    fun observeGoalHistory(uid: String): Flow<List<GoalRecord>> = remote.observeGoalHistory(uid)

    /**
     * What the goal was on any given day, live. The single source every screen
     * should ask — reading [observeGoals] directly gives today's number, which
     * is only correct for today.
     */
    fun observeGoalTimeline(uid: String): Flow<GoalTimeline> =
        combine(
            observeGoalHistory(uid).catch { emit(emptyList()) },
            observeGoals(uid),
        ) { history, (calorie, protein) -> GoalTimeline.of(history, calorie, protein) }

    suspend fun goalHistory(uid: String): List<GoalRecord> = remote.goalHistory(uid)

    /** Optional — only used to estimate resting calories burned. */
    suspend fun setBody(uid: String, weightKg: Double?, heightCm: Int?, birthYear: Int?, sex: String?) =
        remote.updateBody(uid, weightKg, heightCm, birthYear, sex)

    suspend fun familyMembers(familyId: String): List<Profile> = remote.familyMembers(familyId)

    // Family setup runs through Cloud Functions: joining writes to another
    // family's data, which the security rules deliberately forbid clients.

    suspend fun createFamily(name: String): String = remote.createFamily(name)

    suspend fun createInvite(): String = remote.createInvite()

    suspend fun redeemInvite(code: String): String = remote.redeemInvite(code.trim().uppercase())
}
