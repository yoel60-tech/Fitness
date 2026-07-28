package com.fitness.core.repository

import android.content.Context
import com.fitness.core.local.FitnessDatabase
import com.fitness.core.local.OutboxEntity
import com.fitness.core.local.ProfileEntity
import com.fitness.core.model.Profile
import com.fitness.core.remote.RemoteDataSource
import com.fitness.core.remote.SupabaseProvider
import com.fitness.core.sync.SyncScheduler
import com.fitness.core.sync.UpdateGoalsPayload
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/** Profile, family membership, and the daily goals. */
class ProfileRepository(
    private val context: Context,
    private val remote: RemoteDataSource = RemoteDataSource(),
    private val db: FitnessDatabase = FitnessDatabase.get(context),
) {
    private val dao = db.profileDao()
    private val outboxDao = db.outboxDao()
    private val json = SupabaseProvider.json

    fun observe(userId: String): Flow<ProfileEntity?> = dao.observe(userId)

    /** Just the two goals — what the daily summary and the watch tile need. */
    fun observeGoals(userId: String): Flow<Pair<Int?, Int?>> =
        dao.observe(userId).map { it?.dailyCalorieGoal to it?.dailyProteinGoal }

    suspend fun get(userId: String): ProfileEntity? = dao.get(userId)

    suspend fun refresh(userId: String): ProfileEntity? {
        val profile = remote.profile(userId) ?: return null
        val entity = profile.toEntity()
        dao.upsert(entity)
        return entity
    }

    suspend fun familyMembers(familyId: String): List<Profile> = remote.familyProfiles(familyId)

    suspend fun setGoals(userId: String, calorieGoal: Int?, proteinGoal: Int?) {
        val current = dao.get(userId)
        dao.upsert(
            (current ?: ProfileEntity(userId, null, null, null, null)).copy(
                dailyCalorieGoal = calorieGoal,
                dailyProteinGoal = proteinGoal,
            )
        )
        outboxDao.enqueue(
            OutboxEntity(
                id = UUID.randomUUID().toString(),
                operation = OutboxEntity.OP_UPDATE_GOALS,
                payload = json.encodeToString(UpdateGoalsPayload(userId, calorieGoal, proteinGoal)),
                createdAtMillis = System.currentTimeMillis(),
            )
        )
        SyncScheduler.requestSync(context)
    }

    // Family setup is online-only: an invite code has to be issued by the server.

    suspend fun createFamily(name: String): String = remote.createFamily(name)

    suspend fun createInvite(): String = remote.createInvite()

    suspend fun redeemInvite(code: String): String = remote.redeemInvite(code.trim().uppercase())

    suspend fun setDisplayName(userId: String, name: String) = remote.updateDisplayName(userId, name)
}

fun Profile.toEntity() = ProfileEntity(
    id = id,
    familyId = familyId,
    displayName = displayName,
    dailyCalorieGoal = dailyCalorieGoal,
    dailyProteinGoal = dailyProteinGoal,
)
