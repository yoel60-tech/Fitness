package com.fitness.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Charts are drawn directly on a Canvas rather than pulled from a charting
 * library — the shapes we need are simple, and this keeps the API stable.
 */

/** Ring showing consumed vs goal, with the remaining amount in the middle. */
@Composable
fun ProgressRing(
    progress: Float,
    label: String,
    centerValue: String,
    centerCaption: String,
    color: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 140.dp,
    strokeWidth: Dp = 14.dp,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        label = "ring",
    )
    val trackColor = color.copy(alpha = 0.18f)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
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
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = centerValue,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = centerCaption,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = label,
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

data class ChartPoint(val label: String, val value: Float)

/** Daily totals as bars, with an optional dashed goal line. */
@Composable
fun BarChart(
    points: List<ChartPoint>,
    goal: Float? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    if (points.isEmpty()) {
        EmptyChart(modifier)
        return
    }
    val maxValue = maxOf(points.maxOf { it.value }, goal ?: 0f).takeIf { it > 0f } ?: 1f
    val goalColor = MaterialTheme.colorScheme.error

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
        ) {
            val slot = size.width / points.size
            val barWidth = slot * 0.55f

            points.forEachIndexed { index, point ->
                val barHeight = (point.value / maxValue) * size.height
                drawRect(
                    color = color,
                    topLeft = Offset(
                        x = index * slot + (slot - barWidth) / 2,
                        y = size.height - barHeight,
                    ),
                    size = Size(barWidth, barHeight),
                )
            }

            goal?.takeIf { it > 0f }?.let {
                val y = size.height - (it / maxValue) * size.height
                drawLine(
                    color = goalColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                        floatArrayOf(12f, 10f)
                    ),
                )
            }
        }
        AxisLabels(points)
    }
}

/** Trend over time. */
@Composable
fun LineChart(
    points: List<ChartPoint>,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    if (points.size < 2) {
        EmptyChart(modifier)
        return
    }
    val maxValue = points.maxOf { it.value }.takeIf { it > 0f } ?: 1f

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
        ) {
            val stepX = size.width / (points.size - 1)
            val coords = points.mapIndexed { index, point ->
                Offset(index * stepX, size.height - (point.value / maxValue) * size.height)
            }

            // Soft fill under the line for readability.
            val fill = Path().apply {
                moveTo(coords.first().x, size.height)
                coords.forEach { lineTo(it.x, it.y) }
                lineTo(coords.last().x, size.height)
                close()
            }
            drawPath(fill, color = color.copy(alpha = 0.15f))

            val line = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                coords.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(line, color = color, style = Stroke(width = 3.dp.toPx()))

            coords.forEach { drawCircle(color = color, radius = 4.dp.toPx(), center = it) }
        }
        AxisLabels(points)
    }
}

@Composable
private fun AxisLabels(points: List<ChartPoint>) {
    // Thin out labels so they stay legible on a month view.
    val every = if (points.size > 10) points.size / 6 else 1
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        points.forEachIndexed { index, point ->
            Text(
                text = if (index % every == 0) point.label else "",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyChart(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "אין עדיין מספיק נתונים להצגה",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
