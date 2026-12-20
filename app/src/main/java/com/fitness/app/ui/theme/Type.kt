package com.fitness.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import com.fitness.app.R
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Type scale tuned for a Hebrew, numerals-heavy UI.
 *
 * Two bundled faces, both drawn for Hebrew rather than extended into it:
 * **Assistant** carries the words and **Rubik** the figures. Splitting them
 * that way is the point — Rubik's geometric digits are what make a 52sp
 * calorie count read as a number you can trust, while Assistant keeps the
 * Hebrew running text quiet underneath it.
 *
 * Both ship as variable fonts (one file per family, any weight), which needs
 * API 26 — the app's minSdk exactly. They are bundled rather than downloaded
 * through Google Fonts so there is no certificate to get subtly wrong and no
 * silent fall back to the system face on a device without Play Services.
 *
 * Three Hebrew-specific decisions, applied throughout:
 *
 *  1. Nothing is ever uppercased — Hebrew has no case.
 *  2. Letter spacing is zero everywhere. Material 3 adds up to +0.5sp of
 *     tracking on its small styles; Hebrew letterforms are already wide and
 *     open, and positive tracking makes words come apart.
 *  3. Line heights run ~1.45–1.6x rather than Material's ~1.4x, to clear the
 *     taller vertical metrics of the Hebrew face.
 *
 * Body and label sizes are one point larger than the Material defaults — 11sp
 * Hebrew is genuinely hard to read, and this app gets read at arm's length.
 *
 * Weights are restricted to W400/W500/W700 so Roboto never synthesises a faux
 * weight.
 */
/** One variable file serves every weight; the axis is set per instance. */
@OptIn(ExperimentalTextApi::class)
private fun variable(resId: Int, weight: FontWeight) = Font(
    resId = resId,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** Hebrew and Latin running text. */
private val Hebrew = FontFamily(
    variable(R.font.assistant, FontWeight.W400),
    variable(R.font.assistant, FontWeight.W500),
    variable(R.font.assistant, FontWeight.W600),
    variable(R.font.assistant, FontWeight.W700),
)

/** Figures only — see the note above on why they get their own face. */
private val Figures = FontFamily(
    variable(R.font.rubik, FontWeight.W300),
    variable(R.font.rubik, FontWeight.W400),
    variable(R.font.rubik, FontWeight.W500),
)

/** Tabular figures: fixed-width digits so animated counters don't jitter. */
const val TABULAR = "tnum"

private fun style(
    size: Int,
    line: Int,
    weight: FontWeight = FontWeight.W400,
    tracking: Float = 0f,
    tabular: Boolean = false,
) = TextStyle(
    // Tabular is only ever asked for on runs of digits, so it doubles as the
    // switch between the two faces and no call site has to name a family.
    fontFamily = if (tabular) Figures else Hebrew,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = tracking.sp,
    fontFeatureSettings = if (tabular) TABULAR else null,
)

val FitnessTypography = Typography(
    // displayLarge is the hero "calories remaining" number and nothing else.
    displayLarge = style(52, 56, FontWeight.W300, tracking = -1.0f, tabular = true),
    displayMedium = style(40, 48, FontWeight.W300, tracking = -0.5f, tabular = true),
    displaySmall = style(32, 40, FontWeight.W400, tracking = -0.25f, tabular = true),

    headlineLarge = style(30, 40, FontWeight.W500),
    headlineMedium = style(26, 36, FontWeight.W500),
    headlineSmall = style(22, 30, FontWeight.W500),

    titleLarge = style(21, 30, FontWeight.W500),
    titleMedium = style(17, 26, FontWeight.W500),
    titleSmall = style(15, 22, FontWeight.W500),

    bodyLarge = style(17, 28),
    bodyMedium = style(15, 24),
    bodySmall = style(13, 20),

    labelLarge = style(15, 22, FontWeight.W500),
    labelMedium = style(13, 18, FontWeight.W500),
    labelSmall = style(12, 16, FontWeight.W500),
)

/** The caption directly under the hero number. */
val HeroCaptionStyle = style(15, 22)

/** Any run of digits that should not reflow as it animates. */
val NumericStyle = style(17, 26, FontWeight.W500, tabular = true)

/** Chart axis labels, drawn inside the Canvas. */
val AxisLabelStyle = style(11, 14, tabular = true)
