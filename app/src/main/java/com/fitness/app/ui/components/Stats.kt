package com.fitness.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.fitness.core.model.MacroTotal
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.Tier
import com.fitness.app.ui.theme.fitness
import java.util.Locale

// ---- number formatting ----------------------------------------------------
//
// Digits are always Latin 0-9. A number and its unit are never concatenated
// into one string with another number: the separator would be a neutral
// character between two mixed-direction runs, and the bidi algorithm is free to
// move it. Use [ValueUnit] inside a Row instead.

/** Thousands separator on calories: 1850 -> "1,850". */
fun formatCalories(value: Int): String = String.format(Locale.US, "%,d", value)

/** One decimal at most, no trailing ".0". */
fun formatGrams(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

// ---- goal vocabulary ------------------------------------------------------

enum class GoalState { NoGoal, Under, Met, Over }

/**
 * One shared reading of "how am I doing", used by the hero ring and by any
 * caption that describes it.
 *
 * `DailySummary.calorieProgress` clamps to 1f, which is exactly why the
 * overshoot has to be computed here from the public `calories` / `calorieGoal`
 * values rather than read off the model.
 *
 * A negative remaining count is never shown: past the goal the vocabulary flips
 * to "מעל היעד" and the positive overshoot is displayed.
 */
data class Glance(
    val state: GoalState,
    val value: Int,
    val caption: String,
    val progress: Float,
    val overflow: Float,
)

private const val MET_TOLERANCE = 0.02f

fun calorieGlance(consumed: Int, goal: Int?): Glance {
    if (goal == null || goal <= 0) {
        return Glance(GoalState.NoGoal, consumed, "נצרכו היום", 0f, 0f)
    }
    val ratio = consumed.toFloat() / goal
    return when {
        ratio >= 1f - MET_TOLERANCE && ratio <= 1f + MET_TOLERANCE ->
            Glance(GoalState.Met, 0, "הגעת ליעד", 1f, 0f)

        ratio > 1f ->
            Glance(
                state = GoalState.Over,
                value = consumed - goal,
                caption = "מעל היעד",
                progress = 1f,
                overflow = (ratio - 1f).coerceIn(0f, 1f),
            )

        else ->
            Glance(GoalState.Under, goal - consumed, "נותרו", ratio.coerceIn(0f, 1f), 0f)
    }
}

// ---- primitives -----------------------------------------------------------

/**
 * A number and its unit as two Texts in one Row.
 *
 * Under RTL child 0 lands on the right, so the digits sit to the right of the
 * unit — which is how "1850 קק״ל" reads in Hebrew.
 */
@Composable
fun ValueUnit(
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    unitColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    valueStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
    unitStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodySmall,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(text = value, style = valueStyle, color = valueColor, maxLines = 1)
        Text(
            text = unit,
            style = unitStyle,
            color = unitColor,
            maxLines = 1,
            modifier = Modifier.padding(bottom = 1.dp),
        )
    }
}

/** Flat card. Hierarchy comes from the container tone, never from a shadow. */
@Composable
fun FitnessCard(
    modifier: Modifier = Modifier,
    container: Color = Tier.content,
    shape: Shape = FitnessShape.card,
    // Glass without an edge is a smudge; the hairline is what separates a
    // translucent card from the lit page behind it.
    border: BorderStroke? = BorderStroke(1.dp, MaterialTheme.fitness.glassBorder),
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier,
        shape = shape,
        // contentColor must be stated. Material derives it with
        // contentColorFor(containerColor), which only knows the scheme's own
        // colours — a translucent white returns Unspecified, and every label
        // in the card fell back to a dark default that vanished on the page.
        colors = CardDefaults.cardColors(
            containerColor = container,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = border,
    ) {
        content()
    }
}

/** Small status marker — pending sync, low confidence, shared. */
@Composable
fun StatusPill(
    text: String,
    container: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .background(container, FitnessShape.pill)
            .padding(horizontal = Space.x2, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Section title with an optional trailing value on the far side. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        trailing?.invoke()
    }
}

/** Placeholder block for first paint. No spinner — a spinner for 80ms is a flash of anxiety. */
@Composable
fun Skeleton(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    Box(modifier = modifier.background(Tier.skeleton, shape))
}

// ---- protein meter --------------------------------------------------------

/**
 * Protein as a linear meter rather than a second ring: a ring plus a bar has an
 * obvious winner, two rings compete.
 *
 * Drawn by hand rather than with `LinearProgressIndicator` because of the goal
 * notch and the over-goal segment — so the fill direction is mirrored
 * explicitly from `layoutDirection`, which the Canvas does not do for us.
 *
 * Over goal, the bar is scaled to the consumed amount: the notch marks where
 * the goal sits and the segment past it is the overshoot.
 */
@Composable
fun ProteinMeter(
    consumed: Double,
    goal: Int?,
    modifier: Modifier = Modifier,
) {
    val proteinColor = MaterialTheme.fitness.protein
    val trackColor = MaterialTheme.fitness.proteinTrack
    val overColor = MaterialTheme.fitness.overGoal
    val notchColor = MaterialTheme.colorScheme.outline

    val goalValue = goal?.takeIf { it > 0 }?.toDouble()
    val denominator = if (goalValue == null) consumed.coerceAtLeast(1.0) else maxOf(consumed, goalValue)
    val fillFraction = if (goalValue == null) 0f else (consumed / denominator).toFloat().coerceIn(0f, 1f)
    val notchFraction = if (goalValue != null && consumed > goalValue) {
        (goalValue / denominator).toFloat()
    } else {
        null
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = "חלבון",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (goalValue == null) {
                ValueUnit(value = formatGrams(consumed), unit = "ג׳")
            } else {
                ValueUnit(
                    value = "${formatGrams(consumed)} / ${goal}",
                    unit = "ג׳",
                    valueColor = if (notchFraction != null) overColor
                    else MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x2)
                .height(10.dp),
        ) {
            val radius = size.height / 2f
            val rtl = layoutDirection == LayoutDirection.Rtl
            val outline = Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = Rect(0f, 0f, size.width, size.height),
                        cornerRadius = CornerRadius(radius, radius),
                    )
                )
            }

            drawPath(outline, color = trackColor)

            if (fillFraction > 0f) {
                // Clipping to the rounded outline gives the fill its rounded
                // ends without a second path.
                clipPath(outline) {
                    val minVisible = 10.dp.toPx()
                    val fillWidth = (size.width * fillFraction).coerceAtLeast(minVisible)
                        .coerceAtMost(size.width)

                    fun bar(fromFraction: Float, toFraction: Float, color: Color) {
                        val from = size.width * fromFraction
                        val to = size.width * toFraction
                        if (to <= from) return
                        val left = if (rtl) size.width - to else from
                        drawRect(
                            color = color,
                            topLeft = Offset(left, 0f),
                            size = Size(to - from, size.height),
                        )
                    }

                    if (notchFraction == null) {
                        bar(0f, fillWidth / size.width, proteinColor)
                    } else {
                        val gap = 2.dp.toPx() / size.width
                        bar(0f, notchFraction, proteinColor)
                        bar(notchFraction + gap, 1f, overColor)
                    }
                }

                if (notchFraction != null) {
                    val x = if (rtl) {
                        size.width - size.width * notchFraction
                    } else {
                        size.width * notchFraction
                    }
                    drawLine(
                        color = notchColor,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
        }
    }
}

/** Standard content padding inside a card. */
/**
 * A figure that is real but built from only part of what it describes.
 *
 * Drawn with a dashed rule under it and a word beside it, never a colour alone:
 * "84 g of carbohydrate, of a day that is one-fifth unmeasured" is a different
 * claim from "84 g", and the difference has to survive a glance.
 */
@Composable
fun PartialValue(partial: Boolean, content: @Composable () -> Unit) {
    if (!partial) {
        content()
        return
    }
    val rule = MaterialTheme.fitness.lowConfidence
    Box(
        modifier = Modifier.drawBehind {
            val y = size.height
            var x = 0f
            val dash = 3.dp.toPx()
            val gap = 2.dp.toPx()
            while (x < size.width) {
                drawLine(
                    color = rule,
                    start = Offset(x, y),
                    end = Offset(minOf(x + dash, size.width), y),
                    strokeWidth = 1.dp.toPx(),
                )
                x += dash + gap
            }
        },
    ) { content() }
}

/** A macro figure, or a dash when nothing in the day knew its number. */
@Composable
fun MacroValue(
    total: MacroTotal,
    label: String,
    modifier: Modifier = Modifier,
    valueStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
    goal: Int? = null,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (goal != null) {
            Text(
                text = "יעד $goal ג׳",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        PartialValue(partial = total.isPartial) {
            ValueUnit(
                // A dash, not a zero: nothing here was measured, and a zero
                // would say it was measured and came to nothing.
                value = if (total.isUnknown) "—" else formatGrams(total.grams),
                unit = "ג׳",
                valueStyle = valueStyle,
            )
        }
        if (total.isPartial) {
            Text(
                text = "חלקי",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.fitness.lowConfidence,
            )
        }
    }
}

val CardPadding = PaddingValues(Space.x4)
