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
 *
 * The watch face owns the rendering and the colours here, so the only things in
 * our control are the strings: a short value, a title, and a description for
 * TalkBack. No unit is appended — a SHORT_TEXT slot fits roughly seven
 * characters and the unit is the first thing a face will truncate.
 */
class CaloriesComplicationService : ComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? = when (type) {
        ComplicationType.SHORT_TEXT -> shortText("650", "נותרו", "קלוריות שנותרו")
        ComplicationType.RANGED_VALUE -> ranged(1350f, 2000f, "650", "נותרו")
        else -> null
    }

    override fun onComplicationRequest(
        request: ComplicationRequest,
        listener: ComplicationRequestListener,
    ) {
        latestSummary(this) { summary ->
            listener.onComplicationData(complicationFor(request.complicationType, summary))
        }
    }

    private fun complicationFor(
        type: ComplicationType,
        summary: com.fitness.core.model.DailySummary,
    ): ComplicationData? {
        val remaining = summary.caloriesRemaining

        return when (type) {
            ComplicationType.SHORT_TEXT -> shortText(
                text = (remaining ?: summary.calories).toString(),
                title = if (remaining != null) "נותרו" else "נצרכו",
                description = if (remaining != null) "קלוריות שנותרו" else "קלוריות שנצרכו",
            )

            ComplicationType.RANGED_VALUE -> {
                val goal = summary.calorieGoal
                if (goal == null || goal <= 0) {
                    shortText(summary.calories.toString(), "נצרכו", "קלוריות שנצרכו")
                } else {
                    ranged(
                        value = summary.calories.toFloat().coerceAtMost(goal.toFloat()),
                        max = goal.toFloat(),
                        text = (remaining ?: 0).toString(),
                        title = "נותרו",
                    )
                }
            }

            else -> null
        }
    }

    /**
     * The title is what makes the glance unambiguous: without it, "650 left" and
     * "650 eaten" render identically, and most watch faces do show a title.
     */
    private fun shortText(text: String, title: String, description: String) =
        ShortTextComplicationData.Builder(
            text = PlainComplicationText.Builder(text).build(),
            contentDescription = PlainComplicationText.Builder(description).build(),
        )
            .setTitle(PlainComplicationText.Builder(title).build())
            .build()

    private fun ranged(value: Float, max: Float, text: String, title: String) =
        RangedValueComplicationData.Builder(
            value = value,
            min = 0f,
            max = max,
            contentDescription = PlainComplicationText.Builder("קלוריות שנותרו").build(),
        )
            .setText(PlainComplicationText.Builder(text).build())
            .setTitle(PlainComplicationText.Builder(title).build())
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
