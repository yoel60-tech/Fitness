package com.fitness.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.theme.LocalDarkTheme
import com.fitness.app.ui.theme.fitness

/**
 * The lit page every screen sits on.
 *
 * Two soft blooms behind a shallow gradient. Both are held off the centre and
 * kept well under a screenful wide: a bloom that reaches the middle stops
 * being a light source and becomes the page colour, which is what washed the
 * first version out until the glass on top of it disappeared.
 */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val fitness = MaterialTheme.fitness

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                Brush.linearGradient(
                    colors = listOf(fitness.pageTop, fitness.pageBottom),
                    start = Offset(size.width, 0f),
                    end = Offset(0f, size.height),
                ),
            )
            bloom(fitness.bloomA, Offset(size.width * 1.02f, -size.height * 0.02f), size.minDimension * 0.78f)
            bloom(fitness.bloomB, Offset(-size.width * 0.22f, size.height * 0.55f), size.minDimension * 0.62f)
        }
        content()
    }
}

private fun DrawScope.bloom(color: Color, centre: Offset, radius: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color, color.copy(alpha = 0f)),
            center = centre,
            radius = radius,
        ),
        radius = radius,
        center = centre,
    )
}

/**
 * A pane of frosted glass.
 *
 * Four things together make it read as glass rather than as a lighter
 * rectangle, and dropping any one of them collapses the effect:
 *
 *  - **grain**, because frosting is scattered light and scattering is visible;
 *  - a **directional body**, brighter where the light lands, so the surface
 *    has an orientation;
 *  - an **edge that catches light** on the lit side and almost nothing on the
 *    far one, which is what gives the pane thickness;
 *  - a **shadow** underneath, so it floats above the page instead of being
 *    painted onto it.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = FitnessShape.card,
    content: @Composable () -> Unit,
) {
    val fitness = MaterialTheme.fitness
    val dark = LocalDarkTheme.current
    val frost = rememberFrostBrush()
    val tint = Color.White

    Box(
        modifier = modifier
            .shadow(
                elevation = if (dark) 16.dp else 10.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.55f),
                spotColor = Color.Black.copy(alpha = 0.55f),
            )
            .clip(shape)
            .background(
                if (dark) glassBody(tint, 0.16f, 0.065f) else glassBody(tint, 0.93f, 0.74f),
            )
            .drawWithContent {
                // Grain under the content: frost sits in the pane, not on top
                // of the text.
                drawRect(brush = frost, alpha = if (dark) 0.055f else 0.03f)
                // A hairline of light along the near edge — the bright line on
                // the top face of a real pane.
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            tint.copy(alpha = if (dark) 0.32f else 0.95f),
                            Color.Transparent,
                        ),
                        endY = 2.dp.toPx(),
                    ),
                    size = Size(size.width, 2.dp.toPx()),
                )
                drawContent()
            }
            .border(1.dp, glassEdge(if (dark) tint else fitness.glassBorder), shape),
    ) {
        content()
    }
}

/** The one solid card per screen, carrying the answer. */
@Composable
fun SolidCard(
    modifier: Modifier = Modifier,
    shape: Shape = FitnessShape.hero,
    content: @Composable () -> Unit,
) {
    val fitness = MaterialTheme.fitness
    Box(
        modifier = modifier
            .shadow(
                elevation = 20.dp,
                shape = shape,
                clip = false,
                ambientColor = fitness.heroTo.copy(alpha = 0.9f),
                spotColor = fitness.heroTo.copy(alpha = 0.9f),
            )
            .clip(shape)
            .background(Brush.linearGradient(listOf(fitness.heroFrom, fitness.heroTo)))
            .drawWithContent {
                // The same lit near edge the glass has, so both card kinds are
                // lit by one imaginary source.
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                        endY = 3.dp.toPx(),
                    ),
                    size = Size(size.width, 3.dp.toPx()),
                )
                drawContent()
            },
    ) {
        content()
    }
}

/**
 * Calories as liquid in a glass ball, with a dashed line at the level the day
 * should still be holding by now.
 *
 * Two horizontal lines is a comparison the eye makes across a room without
 * reading a digit — the whole reason this sits beside a number that already
 * says how much is left. See `DayPace` for where the levels come from.
 *
 * Built the way a rendered sphere is, and the order matters: body shading,
 * then what is inside, then the shell's own inward shadow, then the highlights
 * the shell throws. Drawing the highlights first — the obvious order —
 * flattens it back into a disc.
 *
 * [tint] carries alarm only. Being *under* pace is information, not a warning,
 * so the caller leaves it at the ordinary colour and lets the gap between the
 * two lines tell that story.
 */
@Composable
fun PaceOrb(
    left: Float,
    due: Float,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 104.dp,
    label: String = "",
) {
    val fill by animateFloatAsState(
        targetValue = left.coerceIn(0f, 1f),
        animationSpec = tween(700),
        label = "orbFill",
    )

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { if (label.isNotEmpty()) contentDescription = label },
    ) {
        val r = this.size.minDimension / 2f * 0.87f
        val c = Offset(this.size.width / 2f, this.size.height / 2f - r * 0.07f)
        val top = c.y - r
        val bottom = c.y + r

        // ---- the shadow it sits in ----
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color.Black.copy(alpha = 0.40f), Color.Transparent),
                center = Offset(c.x, bottom + r * 0.14f),
                radius = r * 0.9f,
            ),
            topLeft = Offset(c.x - r * 0.85f, bottom - r * 0.04f),
            size = Size(r * 1.7f, r * 0.44f),
        )

        val ball = Path().apply {
            addOval(Rect(offset = Offset(c.x - r, top), size = Size(r * 2, r * 2)))
        }

        // ---- the empty glass: dark, so the liquid has somewhere to be ----
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.36f)),
                center = Offset(c.x - r * 0.3f, c.y - r * 0.35f),
                radius = r * 1.5f,
            ),
            radius = r,
            center = c,
        )

        clipPath(ball) {
            val surface = bottom - (bottom - top) * fill

            if (fill > 0.005f) {
                // The liquid, lighter at the surface and again near the floor
                // where light gathers under it.
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            tint.copy(alpha = 0.95f),
                            tint.copy(alpha = 0.70f),
                            tint.copy(alpha = 0.93f),
                        ),
                        startY = surface,
                        endY = bottom,
                    ),
                    topLeft = Offset(c.x - r, surface),
                    size = Size(r * 2, bottom - surface),
                )

                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.36f), Color.Transparent),
                        center = Offset(c.x, bottom - r * 0.18f),
                        radius = r * 0.75f,
                    ),
                    topLeft = Offset(c.x - r * 0.8f, bottom - r * 0.5f),
                    size = Size(r * 1.6f, r * 0.5f),
                )

                // The meniscus: a bright rim on the surface, which is what
                // makes a level look like a level and not a paint edge.
                drawOval(
                    color = Color.White.copy(alpha = 0.5f),
                    topLeft = Offset(c.x - r, surface - r * 0.055f),
                    size = Size(r * 2, r * 0.11f),
                )
                drawOval(
                    color = tint.copy(alpha = 0.92f),
                    topLeft = Offset(c.x - r, surface - r * 0.026f),
                    size = Size(r * 2, r * 0.085f),
                )
            }

            // ---- where the day should still be ----
            val dueY = bottom - (bottom - top) * due.coerceIn(0f, 1f)
            drawLine(
                color = Color.White.copy(alpha = 0.9f),
                start = Offset(c.x - r * 0.97f, dueY),
                end = Offset(c.x + r * 0.97f, dueY),
                strokeWidth = 1.8.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            )

            // ---- the shell's shadow, cast inward ----
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.44f),
                    ),
                    center = c,
                    radius = r,
                ),
                radius = r,
                center = c,
            )
        }

        // ---- highlights the shell throws ----
        clipPath(ball) {
            // The broad soft one, where the light source is.
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.5f), Color.Transparent),
                    center = Offset(c.x - r * 0.34f, c.y - r * 0.46f),
                    radius = r * 0.6f,
                ),
                topLeft = Offset(c.x - r * 0.92f, c.y - r * 0.98f),
                size = Size(r * 1.15f, r * 1.0f),
            )
            // The small sharp catchlight that sells it as glass.
            rotate(degrees = -28f, pivot = Offset(c.x - r * 0.36f, c.y - r * 0.52f)) {
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f),
                            Color.White.copy(alpha = 0f),
                        ),
                        center = Offset(c.x - r * 0.36f, c.y - r * 0.52f),
                        radius = r * 0.28f,
                    ),
                    topLeft = Offset(c.x - r * 0.60f, c.y - r * 0.66f),
                    size = Size(r * 0.48f, r * 0.27f),
                )
            }
            // Light bouncing back up off the surface behind the ball.
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Transparent,
                        Color.White.copy(alpha = 0.45f),
                        Color.Transparent,
                        Color.Transparent,
                    ),
                    center = c,
                ),
                startAngle = 20f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = Offset(c.x - r, top),
                size = Size(r * 2, r * 2),
                style = Stroke(width = r * 0.10f),
            )
        }

        // ---- the rim ----
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.12f)),
                start = Offset(c.x - r, top),
                end = Offset(c.x + r, bottom),
            ),
            radius = r,
            center = c,
            style = Stroke(width = 1.4.dp.toPx()),
        )
    }
}

/**
 * Protein as blocks that stack.
 *
 * The opposite form to [PaceOrb] on purpose: calories are a ceiling you spend
 * down from, protein is a floor you build up to, so one drains and the other
 * fills. Blocks rather than a bar because they can be counted — "two and a bit
 * more" is a thought you can have without reading a digit.
 */
@Composable
fun ProteinBlocks(
    eaten: Double,
    goal: Double,
    tint: Color,
    modifier: Modifier = Modifier,
    blocks: Int = 6,
    height: Dp = 26.dp,
) {
    val perBlock = (goal / blocks).coerceAtLeast(1.0)
    val track = tint.copy(alpha = 0.18f)

    Row(
        modifier = modifier.fillMaxWidth().height(height),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(blocks) { index ->
            val into = (eaten - index * perBlock).coerceIn(0.0, perBlock)
            val filled = (into / perBlock).toFloat()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(track),
            ) {
                if (filled > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            // Height only. fillMaxSize(fraction) sets BOTH axes,
                            // so a part-filled block drew a tiny square in the
                            // middle instead of rising from the bottom.
                            .fillMaxHeight(fraction = filled)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        // The block being worked on is dimmer,
                                        // so the edge of progress reads without
                                        // counting from the start.
                                        if (filled >= 1f) tint else tint.copy(alpha = 0.62f),
                                        if (filled >= 1f) tint.copy(alpha = 0.80f)
                                        else tint.copy(alpha = 0.5f),
                                    ),
                                ),
                            ),
                    )
                }
            }
        }
    }
}

/**
 * How the day is going: the fact, the meter, and a word about it.
 *
 * The headline is the point and gets the size to match. An earlier version put
 * a stock sentence beside four dots in body text, and it read as decoration —
 * you could not tell what it was based on, so there was no reason to look at
 * it twice. Stating the actual gap in numbers is what earns it the space.
 *
 * The meter fills *and* warms: filling alone is a readout, while a colour
 * moving from "look at me" to "fine" is what makes three of four lit feel
 * worth closing. Four steps rather than a bar for the same reason the protein
 * blocks are blocks — a step you can count is a step you can aim at.
 */
@Composable
fun GradeMeter(
    filled: Int,
    headline: String,
    note: String,
    modifier: Modifier = Modifier,
    steps: Int = 4,
) {
    val fitness = MaterialTheme.fitness
    // Attention at the bottom, settled at the top. Blended by step so the two
    // middle grades are visibly between the ends.
    val tint = when (filled) {
        0, 1 -> fitness.overGoal
        2 -> androidx.compose.ui.graphics.lerp(fitness.overGoal, fitness.calories, 0.5f)
        else -> fitness.calories
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(steps) { index ->
                val lit = index < filled
                Box(
                    modifier = Modifier
                        .size(width = 20.dp, height = 6.dp)
                        .clip(FitnessShape.pill)
                        .background(if (lit) tint else tint.copy(alpha = 0.20f)),
                )
            }
        }

        if (headline.isNotEmpty()) {
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (note.isNotEmpty()) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = tint,
            )
        }
    }
}


/**
 * What the dashed line on [PaceOrb] means, said once in words.
 *
 * The orb encodes two levels and expects the reader to know that the dashed
 * one is the target. Nobody knows that on first sight — the gauge was
 * unreadable until it named its own line, which is the ordinary cost of
 * inventing a chart type instead of using a known one.
 */
@Composable
fun PaceOrbLegend(tint: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(modifier = Modifier.size(width = 16.dp, height = 2.dp)) {
            drawLine(
                color = tint,
                start = Offset(0f, size.height / 2),
                end = Offset(size.width, size.height / 2),
                strokeWidth = size.height,
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(3.dp.toPx(), 3.dp.toPx()),
                ),
            )
        }
        Text(
            text = "היעד לשעה זו",
            style = MaterialTheme.typography.labelSmall,
            color = tint,
        )
    }
}
