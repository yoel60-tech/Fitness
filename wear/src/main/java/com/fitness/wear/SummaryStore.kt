package com.fitness.wear

import android.content.Context
import com.fitness.core.model.DailySummary
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import com.fitness.core.sync.WearSync

/**
 * The watch keeps the last summary the phone sent in SharedPreferences. The
 * tile and complication read from here, so they render instantly and still show
 * the last known numbers when the phone is out of range.
 */
object SummaryStore {

    private const val PREFS = "fitness_wear"
    private const val KEY_DATE = "date"
    private const val KEY_CALORIES = "calories"
    private const val KEY_PROTEIN = "protein"
    private const val KEY_CALORIE_GOAL = "calorie_goal"
    private const val KEY_PROTEIN_GOAL = "protein_goal"

    fun save(context: Context, summary: DailySummary) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putString(KEY_DATE, summary.date)
            putInt(KEY_CALORIES, summary.calories)
            putFloat(KEY_PROTEIN, summary.protein.toFloat())
            putInt(KEY_CALORIE_GOAL, summary.calorieGoal ?: 0)
            putInt(KEY_PROTEIN_GOAL, summary.proteinGoal ?: 0)
            apply()
        }
    }

    fun load(context: Context): DailySummary {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return DailySummary(
            date = prefs.getString(KEY_DATE, "").orEmpty(),
            calories = prefs.getInt(KEY_CALORIES, 0),
            protein = prefs.getFloat(KEY_PROTEIN, 0f).toDouble(),
            calorieGoal = prefs.getInt(KEY_CALORIE_GOAL, 0).takeIf { it > 0 },
            proteinGoal = prefs.getInt(KEY_PROTEIN_GOAL, 0).takeIf { it > 0 },
        )
    }
}

/** Receives the phone's pushes and refreshes the tile and complication. */
class SummaryListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        dataEvents.forEach { event ->
            if (event.type != DataEvent.TYPE_CHANGED) return@forEach
            if (event.dataItem.uri.path != WearSync.PATH_SUMMARY) return@forEach

            val map = DataMapItem.fromDataItem(event.dataItem).dataMap
            SummaryStore.save(this, WearSync.fromDataMap(map))

            SummaryTileService.requestUpdate(this)
            CaloriesComplicationService.requestUpdate(this)
        }
    }
}
