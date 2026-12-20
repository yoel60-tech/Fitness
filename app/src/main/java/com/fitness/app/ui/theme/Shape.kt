package com.fitness.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Corner scale. Per-component radii live in [FitnessShape]. */
val FitnessShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Radii by component class, so a card and a dialog can't drift apart. */
object FitnessShape {
    val hero = RoundedCornerShape(28.dp)
    val card = RoundedCornerShape(20.dp)
    val item = RoundedCornerShape(16.dp)
    val field = RoundedCornerShape(14.dp)
    val button = RoundedCornerShape(16.dp)
    val fab = RoundedCornerShape(18.dp)
    val pill = RoundedCornerShape(percent = 50)
}

/**
 * 4dp grid. The screen gutter is 20dp rather than Material's 16dp — the single
 * cheapest change that stops the app reading like a form.
 */
object Space {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 20.dp
    val x6 = 24.dp
    val x8 = 32.dp
    val x10 = 40.dp
    val x12 = 48.dp

    /** Horizontal page margin. */
    val gutter = 20.dp

    /** Vertical rhythm between sibling cards. */
    val between = 12.dp
}
