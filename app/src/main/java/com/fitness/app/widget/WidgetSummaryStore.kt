package com.fitness.app.widget

import android.content.Context
import com.fitness.core.model.DailySummary

/**
 * The last summary the app displayed, cached for the widget.
 *
 * A widget is drawn by the launcher in a different process, long after the app
 * has been killed, so it cannot read Firestore or wait on a suspend call — it
 * has milliseconds to hand back a view. Same reasoning as the watch's own
 * store: the app writes whatever it is showing, the widget reads it.
 */
object WidgetSummaryStore {

    private const val PREFS = "fitness_widget"
    private const val KEY_DATE = "date"
    private const val KEY_CALORIES = "calories"
    private const val KEY_PROTEIN = "protein"
    private const val KEY_CALORIE_GOAL = "calorie_goal"
    private const val KEY_PROTEIN_GOAL = "protein_goal"
    private const val KEY_OWNER = "owner"

    fun save(context: Context, summary: DailySummary, ownerName: String?) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DATE, summary.date)
            .putInt(KEY_CALORIES, summary.calories)
            .putFloat(KEY_PROTEIN, summary.protein.toFloat())
            .putInt(KEY_CALORIE_GOAL, summary.calorieGoal ?: 0)
            .putInt(KEY_PROTEIN_GOAL, summary.proteinGoal ?: 0)
            .putString(KEY_OWNER, ownerName)
            .apply()
    }

    fun load(context: Context): DailySummary {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return DailySummary(
            date = prefs.getString(KEY_DATE, "").orEmpty(),
            calories = prefs.getInt(KEY_CALORIES, 0),
            protein = prefs.getFloat(KEY_PROTEIN, 0f).toDouble(),
            calorieGoal = prefs.getInt(KEY_CALORIE_GOAL, 0).takeIf { it > 0 },
            proteinGoal = prefs.getInt(KEY_PROTEIN_GOAL, 0).takeIf { it > 0 },
        )
    }

    fun ownerName(context: Context): String? = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_OWNER, null)
}
