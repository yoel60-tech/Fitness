package com.fitness.wear

import android.content.Context
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.CircularProgressIndicator
import androidx.wear.protolayout.material.Colors
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.EdgeContentLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import androidx.wear.tiles.getUpdater
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

private const val RESOURCES_VERSION = "1"

/**
 * Watch tile: a progress arc for calories with the remaining amount in the
 * middle, and protein underneath. Reads whatever the phone last synced.
 */
class SummaryTileService : TileService() {

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest,
    ): ListenableFuture<TileBuilders.Tile> {
        val summary = SummaryStore.load(this)

        val caloriesCenter = summary.caloriesRemaining?.toString()
            ?: summary.calories.toString()
        val caloriesCaption = if (summary.calorieGoal != null) "נותרו" else "נצרכו"
        val proteinLine = buildString {
            append("חלבון ")
            append(summary.protein.toInt())
            summary.proteinGoal?.let { append(" / $it") }
            append(" ג'")
        }

        val layout = EdgeContentLayout.Builder(requestParams.deviceConfiguration)
            .setEdgeContent(
                CircularProgressIndicator.Builder()
                    .setProgress(summary.calorieProgress)
                    .setCircularProgressIndicatorColors(
                        androidx.wear.protolayout.material.ProgressIndicatorColors(
                            argb(Colors.DEFAULT.primary),
                            argb(Colors.DEFAULT.surface),
                        )
                    )
                    .build()
            )
            .setPrimaryLabelTextContent(
                Text.Builder(this, caloriesCaption)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(argb(Colors.DEFAULT.onSurface))
                    .build()
            )
            .setContent(
                Text.Builder(this, caloriesCenter)
                    .setTypography(Typography.TYPOGRAPHY_DISPLAY2)
                    .setColor(argb(Colors.DEFAULT.onSurface))
                    .build()
            )
            .setSecondaryLabelTextContent(
                Text.Builder(this, proteinLine)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                    .setColor(argb(Colors.DEFAULT.onSurface))
                    .build()
            )
            .build()

        val root = LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(
                        ModifiersBuilders.Clickable.Builder()
                            .setId("open")
                            .setOnClick(
                                androidx.wear.protolayout.ActionBuilders.LaunchAction.Builder()
                                    .setAndroidActivity(
                                        androidx.wear.protolayout.ActionBuilders.AndroidActivity.Builder()
                                            .setPackageName(packageName)
                                            .setClassName(MainActivity::class.java.name)
                                            .build()
                                    )
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .addContent(layout)
            .build()

        val tile = TileBuilders.Tile.Builder()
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

        return Futures.immediateFuture(tile)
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
            getUpdater(context).requestUpdate(SummaryTileService::class.java)
        }
    }
}
