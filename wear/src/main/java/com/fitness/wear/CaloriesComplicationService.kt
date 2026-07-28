package com.fitness.wear

import android.content.Context
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import android.content.ComponentName

/**
 * Watch-face complication showing calories left for today — the fastest possible
 * glance, without opening anything.
 */
class CaloriesComplicationService : ComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? = when (type) {
        ComplicationType.SHORT_TEXT -> shortText("650", "נותרו")
        ComplicationType.RANGED_VALUE -> ranged(1350f, 2000f, "650")
        else -> null
    }

    override fun onComplicationRequest(
        request: ComplicationRequest,
        listener: ComplicationRequestListener,
    ) {
        val summary = SummaryStore.load(this)
        val remaining = summary.caloriesRemaining

        val data = when (request.complicationType) {
            ComplicationType.SHORT_TEXT -> shortText(
                text = (remaining ?: summary.calories).toString(),
                description = if (remaining != null) "קלוריות שנותרו" else "קלוריות שנצרכו",
            )

            ComplicationType.RANGED_VALUE -> {
                val goal = summary.calorieGoal
                if (goal == null || goal <= 0) {
                    shortText(summary.calories.toString(), "קלוריות שנצרכו")
                } else {
                    ranged(
                        value = summary.calories.toFloat().coerceAtMost(goal.toFloat()),
                        max = goal.toFloat(),
                        text = (remaining ?: 0).toString(),
                    )
                }
            }

            else -> null
        }

        listener.onComplicationData(data)
    }

    private fun shortText(text: String, description: String) = ShortTextComplicationData.Builder(
        text = PlainComplicationText.Builder(text).build(),
        contentDescription = PlainComplicationText.Builder(description).build(),
    ).build()

    private fun ranged(value: Float, max: Float, text: String) = RangedValueComplicationData.Builder(
        value = value,
        min = 0f,
        max = max,
        contentDescription = PlainComplicationText.Builder("קלוריות שנותרו").build(),
    )
        .setText(PlainComplicationText.Builder(text).build())
        .build()

    companion object {
        fun requestUpdate(context: Context) {
            ComplicationDataSourceUpdateRequester
                .create(
                    context,
                    ComponentName(context, CaloriesComplicationService::class.java),
                )
                .requestUpdateAll()
        }
    }
}
