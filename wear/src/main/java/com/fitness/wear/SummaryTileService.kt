package com.fitness.wear

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.CircularProgressIndicator
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Colors
import androidx.wear.protolayout.material.ProgressIndicatorColors
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.fitness.core.model.DailySummary
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.util.Locale
import kotlin.math.roundToInt

private const val RESOURCES_VERSION = "1"

/**
 * Watch palette. ProtoLayout gives four theme slots, so anything beyond them —
 * the ring track, the caption grey, the over-goal accent — is an explicit
 * constant rather than a theme role.
 *
 * The background stays pure black: it is what the watch face gutter already is,
 * and it costs nothing on OLED.
 */
private val TileColors = Colors(
    /* primary   = */ 0xFF6EDBA6.toInt(),
    /* onPrimary = */ 0xFF00301E.toInt(),
    /* surface   = */ 0xFF16211C.toInt(),
    /* onSurface = */ 0xFFE3E8E4.toInt(),
)

private const val CAPTION = 0xFFB6C0B8.toInt()
private const val PROTEIN = 0xFF9BCBF5.toInt()
private const val CAL_TRACK = 0xFF1C382A.toInt()
private const val OVER_GOAL = 0xFFFFB68A.toInt()

private const val RING_SIZE_DP = 86f
private const val RING_STROKE_DP = 8f

/**
 * Watch tile: one calorie ring with the remaining amount inside it, and protein
 * as a single line underneath. Reads whatever the phone last synced.
 *
 * A glance is one number and one word. The previous two-ring layout put four
 * text elements and two 60dp rings on a 1.2" screen, which left the number —
 * the only thing anyone actually reads — no bigger than its own caption.
 */
class SummaryTileService : TileService() {

    /**
     * Reads the summary from the Data Layer rather than only from the local
     * cache, so a missed listener callback can't leave the tile showing zeros.
     */
    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest,
    ): ListenableFuture<TileBuilders.Tile> {
        val future = SettableFuture.create<TileBuilders.Tile>()
        latestSummary(this) { summary ->
            future.set(buildTile(summary, requestParams.deviceConfiguration))
        }
        return future
    }

    /** Opens the watch app, optionally straight onto a list. */
    private fun openApp(id: String, open: String? = null): ModifiersBuilders.Clickable {
        val activity = ActionBuilders.AndroidActivity.Builder()
            .setPackageName(packageName)
            .setClassName(MainActivity::class.java.name)
        if (open != null) {
            activity.addKeyToExtraMapping(
                MainActivity.EXTRA_OPEN,
                ActionBuilders.AndroidStringExtra.Builder().setValue(open).build(),
            )
        }
        return ModifiersBuilders.Clickable.Builder()
            .setId(id)
            .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity.build()).build())
            .build()
    }

    private fun buildTile(
        summary: DailySummary,
        device: DeviceParametersBuilders.DeviceParameters,
    ): TileBuilders.Tile {
        val glance = glanceOf(summary)

        val ring = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(RING_SIZE_DP))
            .setHeight(dp(RING_SIZE_DP))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(
                CircularProgressIndicator.Builder()
                    .setProgress(glance.progress)
                    .setStrokeWidth(RING_STROKE_DP)
                    .setCircularProgressIndicatorColors(
                        ProgressIndicatorColors(
                            argb(if (glance.over) OVER_GOAL else TileColors.primary),
                            // The old track was Colors.DEFAULT.surface, which on a
                            // black tile was all but invisible.
                            argb(CAL_TRACK),
                        )
                    )
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Column.Builder()
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(
                        Text.Builder(this, glance.value)
                            .setTypography(Typography.TYPOGRAPHY_DISPLAY2)
                            .setColor(argb(if (glance.over) OVER_GOAL else TileColors.onSurface))
                            .setMaxLines(1)
                            .build()
                    )
                    .addContent(
                        // Hebrew on a tile has to be short: "קלוריות נותרו" wraps
                        // at caption size on a small round watch.
                        Text.Builder(this, glance.label)
                            .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                            .setColor(argb(CAPTION))
                            .setMaxLines(1)
                            .build()
                    )
                    .build()
            )
            .build()

        val content = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(ring)
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setHeight(dp(8f))
                    .build()
            )
            .addContent(
                Text.Builder(this, proteinLine(summary))
                    .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                    .setColor(argb(PROTEIN))
                    .setMaxLines(1)
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setHeight(dp(4f))
                    .build()
            )
            .addContent(
                CompactChip.Builder(
                    this,
                    "כמו אתמול",
                    openApp("yesterday", MainActivity.OPEN_YESTERDAY),
                    device,
                ).build()
            )
            .build()

        val root = LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(openApp("open"))
                    .setSemantics(
                        ModifiersBuilders.Semantics.Builder()
                            .setContentDescription(describe(glance, summary))
                            .build()
                    )
                    .build()
            )
            .addContent(content)
            .build()

        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            // The phone pushes updates, but refresh hourly so a new day resets it.
            .setFreshnessIntervalMillis(60 * 60 * 1000)
            .setTileTimeline(
                TimelineBuilders.Timeline.Builder()
                    .addTimelineEntry(
                        TimelineBuilders.TimelineEntry.Builder()
                            .setLayout(
                                LayoutElementBuilders.Layout.Builder()
                                    .setRoot(root)
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .build()
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> =
        Futures.immediateFuture(
            ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)
                .build()
        )

    companion object {
        fun requestUpdate(context: Context) {
            TileService.getUpdater(context).requestUpdate(SummaryTileService::class.java)
        }
    }
}

/** What the ring and its centre should say. */
private class TileGlance(
    val value: String,
    val label: String,
    val progress: Float,
    val over: Boolean,
)

private const val MET_TOLERANCE = 0.02f

/**
 * The same four-state vocabulary the phone uses, so the two surfaces never
 * disagree. A negative remaining count is never shown: past the goal this flips
 * to the positive overshoot and "מעל היעד".
 */
private fun glanceOf(summary: DailySummary): TileGlance {
    val goal = summary.calorieGoal
    if (goal == null || goal <= 0) {
        return TileGlance(number(summary.calories), "קלוריות", 0f, over = false)
    }
    val ratio = summary.calories.toFloat() / goal
    return when {
        ratio >= 1f - MET_TOLERANCE && ratio <= 1f + MET_TOLERANCE ->
            TileGlance("0", "ביעד", 1f, over = false)

        ratio > 1f ->
            TileGlance(number(summary.calories - goal), "מעל היעד", 1f, over = true)

        else ->
            TileGlance(number(goal - summary.calories), "נותרו", summary.calorieProgress, false)
    }
}

/**
 * One line. The "62/140" fraction carries progress and goal together in a single
 * left-to-right run, so bidi has no neutral separator it can move.
 */
private fun proteinLine(summary: DailySummary): String {
    val consumed = summary.protein.roundToInt()
    val goal = summary.proteinGoal
    return if (goal != null && goal > 0) "חלבון $consumed/$goal" else "חלבון $consumed ג׳"
}

private fun describe(glance: TileGlance, summary: DailySummary): String = buildString {
    append("${glance.value} ${glance.label}")
    summary.calorieGoal?.let { append(", מתוך יעד ${number(it)} קלוריות") }
    append(". ")
    append(proteinLine(summary))
}

private fun number(value: Int): String = String.format(Locale.US, "%,d", value)
