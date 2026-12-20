package com.fitness.wear

import android.content.ComponentName
import android.content.Context
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import kotlin.math.roundToInt

/**
 * Watch-face complication showing protein left for today — a separate slot
 * from the calories complication, so both can sit on the watch face at once.
 *
 * The unit no longer rides along in the value text, because a SHORT_TEXT slot
 * truncates it first. It moved into the title, which is also what tells the two
 * complications apart when they sit side by side on the same face.
 */
class ProteinComplicationService : ComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? = when (type) {
        ComplicationType.SHORT_TEXT -> shortText("42", "חלבון", "חלבון שנותר")
        ComplicationType.RANGED_VALUE -> ranged(58f, 100f, "42")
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
        val remaining = summary.proteinRemaining

        return when (type) {
            ComplicationType.SHORT_TEXT -> shortText(
                text = "${(remaining ?: summary.protein).roundToInt()}",
                title = "חלבון",
                description = if (remaining != null) "חלבון שנותר" else "חלבון שנצרך",
            )

            ComplicationType.RANGED_VALUE -> {
                val goal = summary.proteinGoal
                if (goal == null || goal <= 0) {
                    shortText("${summary.protein.roundToInt()}", "חלבון", "חלבון שנצרך")
                } else {
                    ranged(
                        value = summary.protein.toFloat().coerceAtMost(goal.toFloat()),
                        max = goal.toFloat(),
                        text = "${(remaining ?: 0.0).roundToInt()}",
                    )
                }
            }

            else -> null
        }
    }

    private fun shortText(text: String, title: String, description: String) =
        ShortTextComplicationData.Builder(
            text = PlainComplicationText.Builder(text).build(),
            contentDescription = PlainComplicationText.Builder(description).build(),
        )
            .setTitle(PlainComplicationText.Builder(title).build())
            .build()

    private fun ranged(value: Float, max: Float, text: String) =
        RangedValueComplicationData.Builder(
            value = value,
            min = 0f,
            max = max,
            contentDescription = PlainComplicationText.Builder("חלבון שנותר").build(),
        )
            .setText(PlainComplicationText.Builder(text).build())
            .setTitle(PlainComplicationText.Builder("חלבון").build())
            .build()

    companion object {
        fun requestUpdate(context: Context) {
            ComplicationDataSourceUpdateRequester
                .create(
                    context,
                    ComponentName(context, ProteinComplicationService::class.java),
                )
                .requestUpdateAll()
        }
    }
}
