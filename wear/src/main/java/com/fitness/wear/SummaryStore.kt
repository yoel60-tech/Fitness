package com.fitness.wear

import android.content.Context
import com.fitness.core.model.DailySummary
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.fitness.core.sync.WearSync
import kotlinx.coroutines.tasks.await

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

/**
 * The summary the phone last published, read straight from the Data Layer.
 *
 * The listener below is a push notification, not the source of truth: if the
 * watch app wasn't running when an update arrived — or the callback was simply
 * missed — the stored copy would stay stale forever. The data item itself
 * persists on the watch, so querying it is always safe. Falls back to the
 * stored copy when the Data Layer can't be reached.
 */
suspend fun latestSummary(context: Context): DailySummary = runCatching {
    val buffer = Wearable.getDataClient(context).dataItems.await()
    try {
        buffer.extractSummary(context)
    } finally {
        buffer.release()
    }
}.getOrNull() ?: SummaryStore.load(context)

/**
 * Callback form of [latestSummary], for the tile and complication services —
 * they hand back a result rather than running in a coroutine.
 */
fun latestSummary(context: Context, onResult: (DailySummary) -> Unit) {
    Wearable.getDataClient(context).dataItems.addOnCompleteListener { task ->
        val fromDataLayer = if (task.isSuccessful) {
            val buffer = task.result
            try {
                buffer.extractSummary(context)
            } finally {
                buffer.release()
            }
        } else {
            null
        }
        onResult(fromDataLayer ?: SummaryStore.load(context))
    }
}

/** Pulls the summary out of a Data Layer query and refreshes the cached copy. */
private fun Iterable<DataItem>.extractSummary(context: Context): DailySummary? =
    firstOrNull { it.uri.path == WearSync.PATH_SUMMARY }
        ?.let { WearSync.fromDataMap(DataMapItem.fromDataItem(it).dataMap) }
        ?.also { SummaryStore.save(context, it) }

/**
 * The saved meals the phone last published. Same reasoning as [latestSummary]:
 * read the Data Layer, don't trust a callback to have fired.
 *
 * An empty list is a legitimate answer — the family may have no saved meals —
 * so there is nothing to cache here and nothing to fall back to.
 */
suspend fun latestSavedMeals(context: Context): List<WearSync.WatchMeal> = runCatching {
    val buffer = Wearable.getDataClient(context).dataItems.await()
    try {
        buffer.firstOrNull { it.uri.path == WearSync.PATH_SAVED_MEALS }
            ?.let { WearSync.savedMealsFromDataMap(DataMapItem.fromDataItem(it).dataMap) }
            .orEmpty()
    } finally {
        buffer.release()
    }
}.getOrDefault(emptyList())

/** Yesterday's meals as the phone last published them, with the day they belong to. */
suspend fun latestYesterday(context: Context): Pair<String, List<WearSync.WatchEntry>> = runCatching {
    val buffer = Wearable.getDataClient(context).dataItems.await()
    try {
        buffer.firstOrNull { it.uri.path == WearSync.PATH_YESTERDAY }
            ?.let { WearSync.yesterdayFromDataMap(DataMapItem.fromDataItem(it).dataMap) }
    } finally {
        buffer.release()
    }
}.getOrNull() ?: ("" to emptyList())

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
            ProteinComplicationService.requestUpdate(this)
        }
    }
}
