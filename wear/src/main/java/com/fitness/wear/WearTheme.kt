package com.fitness.wear

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Typography

/**
 * The watch counterpart of the phone theme: same two accents, but always dark
 * and on a pure black background, which is what the watch face gutter already is
 * and costs nothing on OLED.
 *
 * Contrast on black: primary 12.35:1, secondary 12.25:1, onSurface 16.93:1,
 * onSurfaceVariant 11.22:1 — all far past AA, which matters more here than on
 * the phone because a watch gets read in sunlight at arm's length.
 */
private val WearColors = Colors(
    primary = Color(0xFF6EDBA6),
    primaryVariant = Color(0xFF4FBF8B),
    secondary = Color(0xFF9BCBF5),
    secondaryVariant = Color(0xFF6BA8D8),
    background = Color(0xFF000000),
    surface = Color(0xFF16211C),
    error = Color(0xFFF2B8B5),
    onPrimary = Color(0xFF00301E),
    onSecondary = Color(0xFF00324F),
    onBackground = Color(0xFFE3E8E4),
    onSurface = Color(0xFFE3E8E4),
    onSurfaceVariant = Color(0xFFB6C0B8),
    onError = Color(0xFF601410),
)

/** Over-goal accent — no Wear colour slot maps to it. */
val WearOverGoal = Color(0xFFFFB68A)

private const val TABULAR = "tnum"

private fun style(
    size: Int,
    line: Int,
    weight: FontWeight = FontWeight.W400,
    tabular: Boolean = false,
) = TextStyle(
    fontFamily = FontFamily.Default,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    // Hebrew has no case and its letterforms are already wide; positive
    // tracking pulls words apart. Zero everywhere.
    letterSpacing = 0.sp,
    fontFeatureSettings = if (tabular) TABULAR else null,
)

/**
 * Captions run a point larger than the Wear defaults — 11sp Hebrew on a watch,
 * outdoors, is not readable. The hero number uses tabular figures so it does not
 * reflow as it changes.
 */
private val WearTypography = Typography(
    display1 = style(40, 44, FontWeight.W500, tabular = true),
    display2 = style(34, 38, FontWeight.W500, tabular = true),
    display3 = style(30, 34, FontWeight.W500, tabular = true),
    title1 = style(20, 24, FontWeight.W500),
    title2 = style(17, 22, FontWeight.W500),
    title3 = style(15, 20, FontWeight.W500),
    body1 = style(15, 20),
    body2 = style(14, 18),
    button = style(15, 19, FontWeight.W500),
    caption1 = style(14, 18),
    caption2 = style(12, 16),
    caption3 = style(11, 14),
)

@Composable
fun FitnessWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = WearColors,
        typography = WearTypography,
        content = content,
    )
}
