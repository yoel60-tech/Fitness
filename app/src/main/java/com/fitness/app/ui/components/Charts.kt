package com.fitness.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fitness.app.ui.theme.AxisLabelStyle
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.Tier
import com.fitness.app.ui.theme.fitness
import com.fitness.core.util.ChartAxis
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Charts are drawn directly on a Canvas rather than pulled from a charting
 * library — the shapes we need are simple, and this keeps the API stable.
 *
 * Axis labels are drawn inside the Canvas on purpose: Canvas coordinates are
 * always left-to-right, so in an RTL layout a Row of labels would run opposite
 * to the bars it describes. This was a real bug. Every label below — value,
 * category, "יעד", "היום" — is a drawText call inside the DrawScope. Do not
 * reintroduce a Row or Column of axis labels.
 *
 * The time axis deliberately does NOT mirror: oldest left, newest right, which
 * matches Sheets, banking apps and Google Fit in Hebrew. Because of that the
 * newest bar is drawn at full strength and labelled "היום", so the direction is
 * unmistakable to a reader scanning from the right.
 */

private const val RING_ANIM_MS = 700

/**
 * Ring showing consumed vs goal.
 *
 * [progress] is the primary sweep, clamped to 0..1. [overflow] is a second lap
 * (also 0..1) drawn as a *concentric* ring inside the first. Over-goal is never
 * signalled by colour alone — [overflowColor] sits at essentially the same
 * luminance as [color], so the separation has to be spatial, and callers pair it
 * with a caption change.
 *
 * The sweep stays clockwise from -90°. Progress rings are a non-linguistic
 * convention; a counter-clockwise ring under RTL just reads as broken.
 */
@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    overflow: Float = 0f,
    overflowColor: Color = color,
    size: Dp = 200.dp,
    strokeWidth: Dp = 12.dp,
    content: @Composable () -> Unit = {},
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = RING_ANIM_MS, easing = FastOutSlowInEasing),
        label = "ring",
    )
    val animatedOverflow by animateFloatAsState(
        targetValue = overflow.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = RING_ANIM_MS, easing = FastOutSlowInEasing),
        label = "ringOverflow",
    )

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)

            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke),
            )
            // A round cap on a zero sweep renders as a stray dot.
            if (animated > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }

            if (animatedOverflow > 0f) {
                val overStroke = (stroke * 0.5f).coerceAtLeast(4.dp.toPx())
                val overInset = stroke + 4.dp.toPx() + overStroke / 2
                drawArc(
                    color = overflowColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedOverflow,
                    useCenter = false,
                    topLeft = Offset(overInset, overInset),
                    size = Size(
                        this.size.width - overInset * 2,
                        this.size.height - overInset * 2,
                    ),
                    style = Stroke(width = overStroke, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

data class ChartPoint(
    val label: String,
    val value: Float,
    /**
     * The goal in force on this particular day, which is not necessarily
     * today's. Carried per point rather than passed once for the whole chart
     * so a goal change draws as the step it actually was — see [GoalTimeline].
     */
    val goal: Float? = null,
)

private val CHART_HEIGHT = 208.dp
private val LINE_CHART_HEIGHT = 180.dp

/**
 * Daily totals as bars, with a value axis and an optional dashed goal line.
 *
 * The goal line is drawn per day from [ChartPoint.goal], so a target that
 * changed mid-period steps at the day it changed rather than being redrawn
 * flat at today's value across days that were never lived under it.
 *
 * When [emphasizeLast] is set the final bar is drawn at full strength and
 * labelled [lastLabel]; earlier bars step back to 55% so the newest point is
 * obviously the newest.
 */
@Composable
fun BarChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    emphasizeLast: Boolean = false,
    lastLabel: String = "היום",
    height: Dp = CHART_HEIGHT,
) {
    val anyGoal = points.any { (it.goal ?: 0f) > 0f }
    if (points.isEmpty() || (points.all { it.value <= 0f } && !anyGoal)) {
        EmptyChart(modifier, height)
        return
    }

    val measurer = rememberTextMeasurer()
    val labelStyle = AxisLabelStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = MaterialTheme.fitness.gridLine
    val baselineColor = MaterialTheme.colorScheme.outline
    val goalColor = MaterialTheme.fitness.goalLine
    val overColor = MaterialTheme.fitness.overGoal
    // Bars stay zero-based: a bar's length IS its value, so cropping the axis
    // would draw a 5% difference as a 3x one.
    val axis = ChartAxis.fromZero(
        maxOf(points.maxOf { it.value }, points.maxOf { it.goal ?: 0f }),
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val plot = drawAxes(measurer, labelStyle, gridColor, baselineColor, axis)

        val slot = plot.width / points.size
        val barWidth = (slot * 0.56f).coerceIn(6.dp.toPx(), 24.dp.toPx())
        val radius = 6.dp.toPx()
        // One y per day, so each bar is judged against its own day's target.
        val goalYs = points.map { point ->
            point.goal?.takeIf { it > 0f }?.let { plot.bottom - axis.fraction(it) * plot.height }
        }

        points.forEachIndexed { index, point ->
            val barHeight = axis.fraction(point.value) * plot.height
            if (barHeight <= 0f) return@forEachIndexed

            val isLast = index == points.lastIndex
            val full = !emphasizeLast || isLast
            val barColor = if (full) color else color.copy(alpha = 0.55f)
            val left = plot.left + index * slot + (slot - barWidth) / 2
            val top = plot.bottom - barHeight

            val bar = Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = Rect(left, top, left + barWidth, plot.bottom),
                        topLeft = CornerRadius(radius, radius),
                        topRight = CornerRadius(radius, radius),
                        bottomRight = CornerRadius.Zero,
                        bottomLeft = CornerRadius.Zero,
                    )
                )
            }
            drawPath(bar, color = barColor)

            // The slice of a bar standing above the goal line carries the
            // over-goal colour, so exceeding the goal is legible from the bar
            // itself and not only from the dashed line.
            val goalY = goalYs[index]
            if (goalY != null && top < goalY) {
                clipRect(top = 0f, bottom = goalY) {
                    drawPath(
                        bar,
                        color = if (full) overColor else overColor.copy(alpha = 0.55f),
                    )
                }
            }
        }

        // A dashed step: one flat segment per day, joined by a riser wherever
        // the goal actually moved. A single line across the whole plot would
        // claim today's target had always applied.
        val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
        val strokeWidth = 1.5.dp.toPx()
        goalYs.forEachIndexed { index, goalY ->
            if (goalY == null) return@forEachIndexed
            val segmentLeft = plot.left + index * slot
            drawLine(
                color = goalColor,
                start = Offset(segmentLeft, goalY),
                end = Offset(segmentLeft + slot, goalY),
                strokeWidth = strokeWidth,
                pathEffect = dash,
            )
            // The riser that makes a change visible as a change.
            val previous = goalYs.getOrNull(index - 1)
            if (previous != null && previous != goalY) {
                drawLine(
                    color = goalColor,
                    start = Offset(segmentLeft, previous),
                    end = Offset(segmentLeft, goalY),
                    strokeWidth = strokeWidth,
                )
            }
        }

        // Labelled once, against the most recent goal — repeating it on every
        // step would crowd the plot without saying anything new.
        goalYs.lastOrNull { it != null }?.let { goalY ->
            val goalLabel = measurer.measure("יעד", labelStyle.copy(color = goalColor))
            drawText(
                textLayoutResult = goalLabel,
                topLeft = Offset(
                    x = plot.left + 2.dp.toPx(),
                    y = (goalY - goalLabel.size.height - 2.dp.toPx()).coerceAtLeast(0f),
                ),
            )
        }

        drawCategoryLabels(
            measurer = measurer,
            labelStyle = labelStyle,
            labels = points.map { it.label },
            plot = plot,
            slot = slot,
            centerInSlot = true,
            lastLabel = if (emphasizeLast) lastLabel else null,
            lastLabelColor = color,
        )
    }
}

/**
 * One line of a [MultiLineChart].
 *
 * [values] is one entry per x slot, null where this series has no reading —
 * body measurements are not all taken every week, and the series still have to
 * line up in time. A gap breaks the line rather than being interpolated across:
 * a straight segment through a missing week is a measurement nobody took.
 */
data class ChartSeries(
    val label: String,
    val unit: String,
    val color: Color,
    val values: List<Float?>,
)

/** Trend over time. Single series, zero-based — the long-standing behaviour. */
@Composable
fun LineChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    height: Dp = LINE_CHART_HEIGHT,
    fitted: Boolean = false,
) {
    MultiLineChart(
        labels = points.map { it.label },
        series = listOf(ChartSeries("", "", color, points.map { it.value })),
        modifier = modifier,
        height = height,
        fitted = fitted,
    )
}

/**
 * Several trends on one time axis.
 *
 * [fitted] crops the value axis to the data instead of starting at zero. A
 * waist going 95 to 105 cm against a zero baseline occupies eight percent of
 * the chart and reads as a flat line — the change, which is the whole reason
 * the chart exists, becomes invisible. A line means its slope, so cropping
 * costs nothing here; a bar chart must never do it.
 *
 * The gradient fill is drawn only for a single zero-based series. Filling down
 * to a cropped baseline would claim the area below 95 cm meant something, and
 * two overlapping fills obscure both lines.
 */
@Composable
fun MultiLineChart(
    labels: List<String>,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    height: Dp = LINE_CHART_HEIGHT,
    fitted: Boolean = false,
    onPointSelected: ((Int) -> Unit)? = null,
    minimumStep: Float = 0f,
) {
    val drawn = series.filter { line -> line.values.count { it != null } >= 2 }
    if (labels.size < 2 || drawn.isEmpty()) {
        EmptyChart(modifier, height)
        return
    }

    val measurer = rememberTextMeasurer()
    val labelStyle = AxisLabelStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = MaterialTheme.fitness.gridLine
    val baselineColor = MaterialTheme.colorScheme.outline
    val dotCore = Tier.content

    val present = drawn.flatMap { it.values }.filterNotNull()
    val axis = if (fitted) ChartAxis.fitted(present.min(), present.max(), minimumStep)
    else ChartAxis.fromZero(present.max())
    val fill = !fitted && drawn.size == 1
    // Use the actual plotted coordinates, including the measured label margin.
    val hitPoints = remember { mutableListOf<Pair<Int, Offset>>() }
    val selectionModifier = if (onPointSelected == null) Modifier else Modifier.pointerInput(labels, series, onPointSelected) {
        detectTapGestures { tap ->
            hitPoints.minByOrNull { (_, position) -> (position - tap).getDistanceSquared() }
                ?.first?.let(onPointSelected)
        }
    }

    Canvas(
        modifier = modifier
            .then(selectionModifier)
            .fillMaxWidth()
            .height(height),
    ) {
        val plot = drawAxes(measurer, labelStyle, gridColor, baselineColor, axis)
        val stepX = plot.width / (labels.size - 1)
        hitPoints.clear()

        drawn.forEach { line ->
            // Each unbroken run of readings is its own path, so a missing week
            // leaves a gap instead of a line nobody measured.
            val runs = mutableListOf<List<Offset>>()
            var run = mutableListOf<Offset>()
            line.values.forEachIndexed { index, value ->
                if (value == null) {
                    if (run.isNotEmpty()) {
                        runs += run
                        run = mutableListOf()
                    }
                } else {
                    val position = Offset(
                        x = plot.left + index * stepX,
                        y = plot.bottom - axis.fraction(value) * plot.height,
                    )
                    run += position
                    hitPoints += index to position
                }
            }
            if (run.isNotEmpty()) runs += run

            if (fill) {
                val coords = runs.flatten()
                val area = Path().apply {
                    moveTo(coords.first().x, plot.bottom)
                    coords.forEach { lineTo(it.x, it.y) }
                    lineTo(coords.last().x, plot.bottom)
                    close()
                }
                drawPath(
                    area,
                    brush = Brush.verticalGradient(
                        colors = listOf(line.color.copy(alpha = 0.22f), Color.Transparent),
                        startY = plot.top,
                        endY = plot.bottom,
                    ),
                )
            }

            runs.forEach { coords ->
                if (coords.size >= 2) {
                    val path = Path().apply {
                        moveTo(coords.first().x, coords.first().y)
                        coords.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        path,
                        color = line.color,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
                // Past ten points the dots become noise rather than reference
                // marks — but a lone reading is only visible as a dot.
                if (labels.size <= 10 || coords.size == 1) {
                    coords.forEach {
                        drawCircle(color = line.color, radius = 4.dp.toPx(), center = it)
                        drawCircle(color = dotCore, radius = 2.dp.toPx(), center = it)
                    }
                }
            }
        }

        drawCategoryLabels(
            measurer = measurer,
            labelStyle = labelStyle,
            labels = labels,
            plot = plot,
            slot = stepX,
            centerInSlot = false,
            lastLabel = null,
            lastLabelColor = drawn.first().color,
        )
    }
}

/**
 * Names every line in a [MultiLineChart].
 *
 * Colour is never the only cue — each swatch carries its own label, so the
 * chart still reads for someone who cannot separate two of the hues.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChartLegend(series: List<ChartSeries>, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Space.x3),
        verticalArrangement = Arrangement.spacedBy(Space.x1),
    ) {
        series.forEach { line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(line.color),
                )
                Text(
                    text = line.label,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = Space.x1),
                )
                if (line.unit.isNotBlank()) {
                    Text(
                        text = line.unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Space.x1),
                    )
                }
            }
        }
    }
}

/** The rectangle the data is drawn into, once the axes have taken their space. */
private class PlotArea(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

/**
 * Draws the horizontal gridlines and their value labels, and returns the area
 * left over for the data itself.
 *
 * The value gutter stays on the LEFT. Canvas coordinates do not mirror, and
 * moving the gutter buys nothing while touching the code path that was fixed.
 */
private fun DrawScope.drawAxes(
    measurer: TextMeasurer,
    labelStyle: TextStyle,
    gridColor: Color,
    baselineColor: Color,
    axis: ChartAxis,
): PlotArea {
    // Top to bottom, so index 0 is the highest value.
    val valueLabels = (ChartAxis.TICKS downTo 0).map { tick ->
        measurer.measure(formatAxisValue(axis.tickValue(tick), axis.step), labelStyle)
    }

    val gutter = valueLabels.maxOf { it.size.width }.toFloat() + 8.dp.toPx()
    val plot = PlotArea(
        left = gutter,
        // Half a line of headroom so the top label isn't clipped.
        top = 8.dp.toPx(),
        right = size.width,
        bottom = size.height - 20.dp.toPx(),
    )

    valueLabels.forEachIndexed { index, label ->
        val y = plot.top + plot.height * index / ChartAxis.TICKS
        drawLine(
            color = if (index == ChartAxis.TICKS) baselineColor else gridColor,
            // The topmost rule is hairline so the plot doesn't look boxed in.
            strokeWidth = if (index == 0) 0.5.dp.toPx() else 1.dp.toPx(),
            start = Offset(plot.left, y),
            end = Offset(plot.right, y),
        )
        drawText(
            textLayoutResult = label,
            topLeft = Offset(
                x = plot.left - 4.dp.toPx() - label.size.width,
                y = y - label.size.height / 2f,
            ),
        )
    }

    return plot
}

/**
 * Category labels under the plot. Thinned out so a month view stays legible,
 * and positioned from the same slot maths as the data so they always line up.
 *
 * When [lastLabel] is given it replaces the final category label and is drawn
 * whatever the thinning would otherwise do — it is the "you are here" marker for
 * a time axis that deliberately does not mirror.
 */
private fun DrawScope.drawCategoryLabels(
    measurer: TextMeasurer,
    labelStyle: TextStyle,
    labels: List<String>,
    plot: PlotArea,
    slot: Float,
    centerInSlot: Boolean,
    lastLabel: String?,
    lastLabelColor: Color,
) {
    val every = ceil(labels.size / 8f).toInt().coerceAtLeast(1)
    labels.forEachIndexed { index, text ->
        val isMarker = index == labels.lastIndex && lastLabel != null
        if (index % every != 0 && !isMarker) return@forEachIndexed

        val label: TextLayoutResult = measurer.measure(
            if (isMarker) lastLabel!! else text,
            if (isMarker) labelStyle.copy(color = lastLabelColor) else labelStyle,
        )
        val center = plot.left + index * slot + if (centerInSlot) slot / 2 else 0f
        drawText(
            textLayoutResult = label,
            topLeft = Offset(
                // Keep the first and last labels inside the chart.
                x = (center - label.size.width / 2f)
                    .coerceIn(0f, size.width - label.size.width),
                y = plot.bottom + 4.dp.toPx(),
            ),
        )
    }
}

/**
 * [step] is the gap between gridlines, and it decides the precision: a weight
 * axis stepping by 0.5 kg would print 74, 74, 75, 75 as whole numbers and look
 * broken. Calorie axes step by hundreds and stay integers, as before.
 */
private fun formatAxisValue(value: Float, step: Float): String = when {
    abs(value) >= 1000f -> {
        val thousands = value / 1000f
        if (thousands % 1f == 0f) "${thousands.toInt()}k" else "${(thousands * 10).roundToInt() / 10.0}k"
    }
    step < 1f -> String.format(java.util.Locale.US, "%.1f", value)
    else -> value.roundToInt().toString()
}

@Composable
private fun EmptyChart(modifier: Modifier = Modifier, height: Dp = CHART_HEIGHT) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "אין עדיין מספיק נתונים להצגה",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
