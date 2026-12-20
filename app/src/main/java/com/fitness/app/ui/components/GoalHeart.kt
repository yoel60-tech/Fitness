package com.fitness.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fitness.app.ui.theme.fitness
import com.fitness.core.repository.DayGoals
import com.fitness.core.repository.GoalOutcome

/**
 * One day, as two heart-shaped rings.
 *
 * Concentric outlines rather than a split filled shape: the two goals are
 * separate achievements that happen to share a day, and nesting them says that
 * without cutting one symbol in half. It is also what makes a whole month
 * readable at a glance — a grid of rings has a texture that a grid of halves
 * does not.
 *
 * Outer ring is calories, inner is protein. Calories go outside because they
 * are the goal checked first and the larger ring is the one the eye finds.
 *
 * Colours are the app's existing two — [FitnessColors.calories] and
 * [FitnessColors.protein] — the same hues these numbers wear on the home card
 * and in every chart. A met ring is drawn twice, a wide faint pass under a
 * crisp one, so it glows rather than merely being present.
 */
@Composable
fun GoalHeart(
    day: DayGoals,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val calories = MaterialTheme.fitness.calories
    val protein = MaterialTheme.fitness.protein
    val page = MaterialTheme.colorScheme.background
    val outline = MaterialTheme.colorScheme.outlineVariant
    val description = describe(day)

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description },
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val full = this.size

            // Outer: calories.
            ring(heartPath(full), day.calories, calories, page, outline, full.minDimension)

            // Inner: protein, concentric inside it. Weighted against its OWN
            // size, not the canvas — a ring drawn at the outer ring's thickness
            // closes its own cavity at calendar size and stops being a ring.
            val innerSize = Size(full.width * INNER_SCALE, full.height * INNER_SCALE)
            val inset = (full.width - innerSize.width) / 2f
            translate(left = inset, top = inset) {
                ring(heartPath(innerSize), day.protein, protein, page, outline, innerSize.minDimension)
            }
        }
    }
}

private fun DrawScope.ring(
    path: Path,
    outcome: GoalOutcome,
    hue: Color,
    page: Color,
    outline: Color,
    extent: Float,
) {
    val width = (extent * STROKE_FRACTION).coerceAtLeast(MIN_STROKE.toPx())

    when (outcome) {
        GoalOutcome.Met -> {
            // Drawn twice: a wide faint pass under a crisp one reads as a glow,
            // which is what separates a met day from a merely present one at
            // the size a month grid allows.
            drawPath(
                path,
                color = hue.copy(alpha = 0.22f),
                style = Stroke(width = width * 2f, cap = StrokeCap.Round),
            )
            drawPath(path, color = hue, style = Stroke(width = width, cap = StrokeCap.Round))
        }

        // Still a pass, and it has to look like one — the whole ring, only
        // quieter. A broken ring here would read as failure, which is the
        // opposite of what "close" means.
        GoalOutcome.Close -> drawPath(
            path,
            color = lerp(hue, page, FADE),
            style = Stroke(width = width, cap = StrokeCap.Round),
        )

        GoalOutcome.Missed -> drawPath(
            path,
            color = outline,
            style = Stroke(width = width * 0.65f, cap = StrokeCap.Round),
        )

        // Dashed, not dim: a day nobody logged differs from a day that went
        // over in KIND, and a difference in kind has to be a difference in
        // shape rather than one more step down the same brightness ramp.
        GoalOutcome.NotLogged -> drawPath(
            path,
            color = outline.copy(alpha = 0.55f),
            style = Stroke(
                width = width * 0.65f,
                cap = StrokeCap.Round,
                // Dashes sized against the heart rather than in fixed dp: a
                // fixed dash that reads as a dashed outline at full size
                // becomes a scatter of unrelated specks in a calendar cell.
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(extent * 0.10f, extent * 0.075f),
                ),
            ),
        )
    }
}

/**
 * A heart drawn to fill [size]: two shoulders as cubics meeting at a point.
 *
 * Hand-built rather than an icon so it can be stroked at any width and nested
 * at any scale — an ImageVector would be a fixed filled shape and would not
 * survive being shrunk to a calendar cell.
 */
private fun heartPath(size: Size): Path {
    val w = size.width
    val h = size.height

    return Path().apply {
        moveTo(w * 0.5f, h * 0.92f)
        cubicTo(w * 0.08f, h * 0.62f, w * 0.04f, h * 0.34f, w * 0.22f, h * 0.18f)
        cubicTo(w * 0.35f, h * 0.06f, w * 0.46f, h * 0.13f, w * 0.5f, h * 0.26f)
        cubicTo(w * 0.54f, h * 0.13f, w * 0.65f, h * 0.06f, w * 0.78f, h * 0.18f)
        cubicTo(w * 0.96f, h * 0.34f, w * 0.92f, h * 0.62f, w * 0.5f, h * 0.92f)
        close()
    }
}

/** Colour is never the only carrier — every heart says its day in words. */
private fun describe(day: DayGoals): String {
    if (day.isBlank) return "לא נרשם"
    return "קלוריות ${word(day.calories)} · חלבון ${word(day.protein)}"
}

private fun word(outcome: GoalOutcome): String = when (outcome) {
    GoalOutcome.Met -> "ביעד"
    GoalOutcome.Close -> "קרוב"
    GoalOutcome.Missed -> "מחוץ ליעד"
    GoalOutcome.NotLogged -> "אין נתון"
}

/** How much smaller the inner ring is. Enough to breathe at calendar size. */
private const val INNER_SCALE = 0.66f

/** Ring weight relative to the heart, so it holds up shrunk or enlarged. */
private const val STROKE_FRACTION = 0.072f

/** Below this a ring stops being a line and starts being a suggestion. */
private val MIN_STROKE = 1.1.dp

/** How far a "close" ring is pulled toward the page. Quieter, still clearly there. */
private const val FADE = 0.5f
