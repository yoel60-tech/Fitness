package com.fitness.core.sync

import android.content.Context
import com.fitness.core.model.DailySummary
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/**
 * Pushes today's numbers to the watch over the Wear Data Layer. The watch tile
 * reads the last synced value, so it still shows something sensible when the
 * phone isn't reachable.
 */
object WearSync {

    const val PATH_SUMMARY = "/fitness/summary"

    const val KEY_DATE = "date"
    const val KEY_CALORIES = "calories"
    const val KEY_PROTEIN = "protein"
    const val KEY_CALORIE_GOAL = "calorie_goal"
    const val KEY_PROTEIN_GOAL = "protein_goal"
    const val KEY_UPDATED_AT = "updated_at"

    suspend fun push(context: Context, summary: DailySummary) {
        val request = PutDataMapRequest.create(PATH_SUMMARY).apply {
            dataMap.putString(KEY_DATE, summary.date)
            dataMap.putInt(KEY_CALORIES, summary.calories)
            dataMap.putDouble(KEY_PROTEIN, summary.protein)
            dataMap.putInt(KEY_CALORIE_GOAL, summary.calorieGoal ?: 0)
            dataMap.putInt(KEY_PROTEIN_GOAL, summary.proteinGoal ?: 0)
            // Forces a new data item even when the numbers are unchanged.
            dataMap.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()

        Wearable.getDataClient(context).putDataItem(request).await()
    }

    fun fromDataMap(map: DataMap): DailySummary = DailySummary(
        date = map.getString(KEY_DATE) ?: "",
        calories = map.getInt(KEY_CALORIES, 0),
        protein = map.getDouble(KEY_PROTEIN, 0.0),
        calorieGoal = map.getInt(KEY_CALORIE_GOAL, 0).takeIf { it > 0 },
        proteinGoal = map.getInt(KEY_PROTEIN_GOAL, 0).takeIf { it > 0 },
    )
}
