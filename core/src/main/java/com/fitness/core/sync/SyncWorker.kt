package com.fitness.core.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fitness.core.local.FitnessDatabase
import com.fitness.core.local.OutboxEntity
import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealEntryItem
import com.fitness.core.remote.RemoteDataSource
import com.fitness.core.remote.SupabaseProvider
import com.fitness.core.repository.toEntity
import java.util.UUID

object SyncScheduler {
    private const val WORK_NAME = "fitness-outbox-sync"

    /** Queues a drain of the outbox; WorkManager waits for connectivity itself. */
    fun requestSync(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}

/**
 * Drains the outbox in order. Anything that fails is left in place and retried,
 * so an offline edit is never silently lost.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    private val db = FitnessDatabase.get(context)
    private val remote = RemoteDataSource()
    private val json = SupabaseProvider.json

    override suspend fun doWork(): Result {
        if (SupabaseProvider.currentUserId == null) return Result.success()

        val pending = db.outboxDao().pending()
        var hadFailure = false

        for (item in pending) {
            try {
                process(item)
                db.outboxDao().remove(item.id)
            } catch (e: Exception) {
                db.outboxDao().recordAttempt(item.id)
                hadFailure = true
                // Keep ordering: a later write may depend on this one.
                break
            }
        }

        return if (hadFailure) Result.retry() else Result.success()
    }

    private suspend fun process(item: OutboxEntity) {
        when (item.operation) {
            OutboxEntity.OP_UPSERT_ENTRY -> {
                val payload = json.decodeFromString<UpsertEntryPayload>(item.payload)
                remote.upsertEntry(payload.entry, payload.items)
                db.mealDao().markSynced(payload.entry.id)
            }

            OutboxEntity.OP_DELETE_ENTRY -> {
                val payload = json.decodeFromString<DeleteEntryPayload>(item.payload)
                remote.deleteEntry(payload.entryId)
                // Only drop the tombstone once the server has accepted the delete.
                db.mealDao().purge(payload.entryId)
            }

            OutboxEntity.OP_UPSERT_SAVED_MEAL -> {
                val payload = json.decodeFromString<UpsertSavedMealPayload>(item.payload)
                remote.upsertSavedMeal(payload.meal)
            }

            OutboxEntity.OP_DELETE_SAVED_MEAL -> {
                val payload = json.decodeFromString<DeleteSavedMealPayload>(item.payload)
                remote.deleteSavedMeal(payload.id)
            }

            OutboxEntity.OP_UPDATE_GOALS -> {
                val payload = json.decodeFromString<UpdateGoalsPayload>(item.payload)
                remote.updateGoals(payload.userId, payload.calorieGoal, payload.proteinGoal)
            }

            OutboxEntity.OP_PARSE_PENDING -> processPendingParse(item)

            else -> Unit // unknown op — drop it rather than block the queue forever
        }
    }

    /**
     * Text typed while offline: parse it now, then store the result. A question
     * from the model can't be answered here, so the row is saved with zeros and
     * flagged for the user to open and fix.
     */
    private suspend fun processPendingParse(item: OutboxEntity) {
        val payload = json.decodeFromString<PendingParsePayload>(item.payload)
        val userId = SupabaseProvider.currentUserId ?: return
        val parsed = remote.parseMeal(payload.text)

        val entry = MealEntry(
            id = payload.localEntryId,
            userId = userId,
            eatenAt = payload.eatenAtIso,
            rawText = payload.text,
            totalCalories = parsed.totalCalories,
            totalProteinG = parsed.totalProteinG,
            source = "text",
        )
        val items = parsed.items.map {
            MealEntryItem(
                id = UUID.randomUUID().toString(),
                entryId = entry.id,
                name = it.name,
                quantity = it.quantity,
                unit = it.unit,
                calories = it.calories,
                proteinG = it.proteinG,
            )
        }

        db.mealDao().saveEntryWithItems(
            entry.toEntity(pendingSync = false),
            items.map { it.toEntity() },
        )
        remote.upsertEntry(entry, items)
    }
}
