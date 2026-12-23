package com.fitness.core.sync

import android.content.Context
import android.util.Log
import com.fitness.core.model.DailySummary
import com.fitness.core.model.QuickAddEntry
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/**
 * Pushes today's numbers to the watch over the Wear Data Layer. The watch tile
 * reads the last synced value, so it still shows something sensible when the
 * phone isn't reachable.
 *
 * The watch has no Firebase session of its own — it is deliberately a
 * non-standalone app — so everything it knows arrives through here.
 */
object WearSync {

    private const val TAG = "WearSync"

    const val PATH_SUMMARY = "/fitness/summary"

    /** Phone → watch: the saved meals the watch can log with one tap. */
    const val PATH_SAVED_MEALS = "/fitness/saved-meals"

    /**
     * Watch → phone: "log this". Payload is "m:<id>" for a saved meal or
     * "i:<id>" for a saved item — the id alone was ambiguous once items
     * started reaching the watch, and they are different collections.
     */
    const val PATH_LOG_SAVED = "/fitness/log-saved"

    /**
     * Phone → watch: what actually happened to the last thing it sent.
     *
     * A DataItem rather than a message, because the watch app is routinely
     * backgrounded between sending and the phone answering, and a message to a
     * dead process is simply lost. A DataItem waits. The request id in the
     * payload is what makes an unchanged answer still register as new.
     */
    const val PATH_LOG_RESULT = "/fitness/log-result"

    /** Phone → watch: yesterday's meals, for "like yesterday". */
    const val PATH_YESTERDAY = "/fitness/yesterday"

    /** Watch → phone: "log this again". Payload is [COPY_ALL] or an entry id. */
    const val PATH_COPY_YESTERDAY = "/fitness/copy-yesterday"

    /** Watch → phone: "send me fresh lists", when the watch app opens. */
    const val PATH_REFRESH = "/fitness/refresh"

    const val COPY_ALL = "all"

    const val KEY_REQUEST_ID = "request_id"
    const val KEY_STATUS = "status"
    const val KEY_SUMMARY_TEXT = "summary"

    /** Logged, with numbers. */
    const val STATUS_LOGGED = "logged"

    /** Saved, but the model needed detail the watch cannot ask for. */
    const val STATUS_NEEDS_INPUT = "needs_input"

    /** Nothing was written. */
    const val STATUS_FAILED = "failed"

    /** A watch screen can't usefully scroll more than this. */
    const val MAX_WATCH_MEALS = 12

    const val KEY_DATE = "date"
    const val KEY_CALORIES = "calories"
    const val KEY_PROTEIN = "protein"
    const val KEY_CALORIE_GOAL = "calorie_goal"
    const val KEY_PROTEIN_GOAL = "protein_goal"
    const val KEY_UPDATED_AT = "updated_at"

    const val KEY_MEALS = "meals"
    const val KEY_MEAL_ID = "id"
    const val KEY_MEAL_NAME = "name"
    const val KEY_MEAL_IS_MEAL = "is_meal"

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

        // A silent failure here looks identical to "the watch shows zeros", so
        // say which of the two it is.
        try {
            Wearable.getDataClient(context).putDataItem(request).await()
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            if (nodes.isEmpty()) {
                Log.w(TAG, "summary stored but no watch is connected — it will sync when one is")
            } else {
                Log.d(
                    TAG,
                    "summary pushed to ${nodes.size} node(s): " +
                        nodes.joinToString { "${it.displayName}(nearby=${it.isNearby})" },
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "pushing the summary to the watch failed", e)
            throw e
        }
    }

    /**
     * Publishes what the watch may log, already ranked.
     *
     * The order is decided here rather than on the watch, because the phone is
     * the only side that knows how often anything is used. It used to be
     * alphabetical, which meant a meal eaten every morning could sit below the
     * cut while something saved once and never repeated stayed visible.
     *
     * Saved items travel too, not just meals — they were invisible on the watch
     * entirely, which is half the library.
     */
    suspend fun pushSavedEntries(context: Context, entries: List<QuickAddEntry>) {
        val rows = entries
            .take(MAX_WATCH_MEALS)
            .map { entry ->
                DataMap().apply {
                    putString(KEY_MEAL_ID, entry.id)
                    putString(KEY_MEAL_NAME, entry.name)
                    putInt(KEY_CALORIES, entry.calories)
                    putDouble(KEY_PROTEIN, entry.proteinG)
                    putBoolean(KEY_MEAL_IS_MEAL, entry.isMeal)
                }
            }

        val request = PutDataMapRequest.create(PATH_SAVED_MEALS).apply {
            dataMap.putDataMapArrayList(KEY_MEALS, ArrayList(rows))
            dataMap.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()

        try {
            Wearable.getDataClient(context).putDataItem(request).await()
            Log.d(TAG, "pushed ${rows.size} saved meal(s) to the watch")
        } catch (e: Exception) {
            Log.w(TAG, "pushing saved meals to the watch failed", e)
        }
    }

    /** The watch-side view of a saved food — just enough to draw a row. */
    data class WatchMeal(
        val id: String,
        val name: String,
        val calories: Int,
        val proteinG: Double,
        val isMeal: Boolean = true,
    ) {
        /** What travels back when this row is tapped. */
        val payload: String get() = "${if (isMeal) "m" else "i"}:$id"
    }

    /** One of yesterday's meals, as a row on the watch. */
    data class WatchEntry(val id: String, val name: String, val calories: Int)

    suspend fun pushYesterday(context: Context, date: String, entries: List<WatchEntry>) {
        val rows = entries.take(MAX_WATCH_MEALS).map { entry ->
            DataMap().apply {
                putString(KEY_MEAL_ID, entry.id)
                putString(KEY_MEAL_NAME, entry.name)
                putInt(KEY_CALORIES, entry.calories)
            }
        }
        val request = PutDataMapRequest.create(PATH_YESTERDAY).apply {
            dataMap.putString(KEY_DATE, date)
            dataMap.putDataMapArrayList(KEY_MEALS, ArrayList(rows))
            dataMap.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()

        runCatching { Wearable.getDataClient(context).putDataItem(request).await() }
            .onFailure { Log.w(TAG, "pushing yesterday to the watch failed", it) }
    }

    /** The day the rows belong to, and the rows. */
    fun yesterdayFromDataMap(map: DataMap): Pair<String, List<WatchEntry>> =
        (map.getString(KEY_DATE) ?: "") to map.getDataMapArrayList(KEY_MEALS).orEmpty().map { row ->
            WatchEntry(
                id = row.getString(KEY_MEAL_ID) ?: "",
                name = row.getString(KEY_MEAL_NAME) ?: "",
                calories = row.getInt(KEY_CALORIES, 0),
            )
        }.filter { it.id.isNotEmpty() }

    /** Tells the watch how its last request turned out. */
    suspend fun pushLogResult(
        context: Context,
        requestId: String,
        status: String,
        summary: String,
    ) {
        val request = PutDataMapRequest.create(PATH_LOG_RESULT).apply {
            dataMap.putString(KEY_REQUEST_ID, requestId)
            dataMap.putString(KEY_STATUS, status)
            dataMap.putString(KEY_SUMMARY_TEXT, summary)
            dataMap.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()

        runCatching { Wearable.getDataClient(context).putDataItem(request).await() }
            .onFailure { Log.w(TAG, "could not tell the watch what happened", it) }
    }

    fun savedMealsFromDataMap(map: DataMap): List<WatchMeal> =
        map.getDataMapArrayList(KEY_MEALS).orEmpty().map { row ->
            WatchMeal(
                id = row.getString(KEY_MEAL_ID) ?: "",
                name = row.getString(KEY_MEAL_NAME) ?: "",
                calories = row.getInt(KEY_CALORIES, 0),
                proteinG = row.getDouble(KEY_PROTEIN, 0.0),
                isMeal = row.getBoolean(KEY_MEAL_IS_MEAL, true),
            )
        }.filter { it.id.isNotEmpty() }

    fun fromDataMap(map: DataMap): DailySummary = DailySummary(
        date = map.getString(KEY_DATE) ?: "",
        calories = map.getInt(KEY_CALORIES, 0),
        protein = map.getDouble(KEY_PROTEIN, 0.0),
        calorieGoal = map.getInt(KEY_CALORIE_GOAL, 0).takeIf { it > 0 },
        proteinGoal = map.getInt(KEY_PROTEIN_GOAL, 0).takeIf { it > 0 },
    )
}
