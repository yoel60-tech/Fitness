package com.fitness.core.repository

import com.fitness.core.model.Profile
import com.fitness.core.remote.FirestoreDataSource
import kotlinx.coroutines.flow.Flow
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

    suspend fun setGoals(uid: String, calorieGoal: Int?, proteinGoal: Int?) =
        remote.updateGoals(uid, calorieGoal, proteinGoal)

    suspend fun familyMembers(familyId: String): List<Profile> = remote.familyMembers(familyId)

    // Family setup runs through Cloud Functions: joining writes to another
    // family's data, which the security rules deliberately forbid clients.

    suspend fun createFamily(name: String): String = remote.createFamily(name)

    suspend fun createInvite(): String = remote.createInvite()

    suspend fun redeemInvite(code: String): String = remote.redeemInvite(code.trim().uppercase())
}
