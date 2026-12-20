package com.fitness.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * The colours that make a palette what it is — everything else is derived.
 *
 * Writing all twenty Material roles by hand for every palette would be four
 * hundred hex values nobody could keep consistent. These six are the ones a
 * person actually sees and judges; the containers, outlines and surface steps
 * are mechanical shades of them, so they are computed with the same
 * relationships for every palette and can't drift apart.
 *
 * [error] is deliberately absent: red means failure regardless of what the app
 * is wearing, and letting a palette restyle it would make a warning look like
 * decoration in some themes and not others.
 */
data class PaletteSeed(
    /** The primary metric, and the app's primary colour. */
    val calories: Color,
    /** The second metric. Must differ from [calories] in lightness as well as
     *  hue, so the two stay apart for a red-green colour vision deficiency. */
    val protein: Color,
    /** Over the goal — a notice, never [ColorScheme.error]. */
    val overGoal: Color,
    /** The hue the greys lean toward: what makes a surface feel warm or cool. */
    val neutral: Color,
    val background: Color,
    val onBackground: Color,
)

private val White = Color.White
private val Black = Color.Black

private fun Color.mix(other: Color, amount: Float) = lerp(this, other, amount)

private fun PaletteSeed.toDarkScheme() = darkColorScheme(
    primary = calories,
    onPrimary = calories.mix(Black, 0.72f),
    primaryContainer = calories.mix(background, 0.62f),
    onPrimaryContainer = calories.mix(White, 0.55f),
    inversePrimary = calories.mix(Black, 0.45f),

    secondary = protein,
    onSecondary = protein.mix(Black, 0.72f),
    secondaryContainer = protein.mix(background, 0.6f),
    onSecondaryContainer = protein.mix(White, 0.55f),

    tertiary = overGoal,
    onTertiary = overGoal.mix(Black, 0.7f),
    tertiaryContainer = overGoal.mix(background, 0.62f),
    onTertiaryContainer = overGoal.mix(White, 0.6f),

    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),

    background = background,
    onBackground = onBackground,
    surface = background,
    onSurface = onBackground,
    surfaceVariant = background.mix(neutral, 0.30f),
    onSurfaceVariant = onBackground.mix(background, 0.22f),
    surfaceTint = calories,
    inverseSurface = onBackground.mix(background, 0.14f),
    inverseOnSurface = background.mix(White, 0.06f),

    outline = onBackground.mix(background, 0.48f),
    outlineVariant = onBackground.mix(background, 0.68f),
    scrim = Black,

    surfaceBright = background.mix(White, 0.16f),
    surfaceDim = background,
    surfaceContainerLowest = background.mix(Black, 0.35f),
    surfaceContainerLow = background.mix(White, 0.04f),
    surfaceContainer = background.mix(White, 0.07f),
    surfaceContainerHigh = background.mix(White, 0.11f),
    surfaceContainerHighest = background.mix(White, 0.15f),
)

private fun PaletteSeed.toLightScheme() = lightColorScheme(
    primary = calories,
    onPrimary = White,
    primaryContainer = calories.mix(White, 0.78f),
    onPrimaryContainer = calories.mix(Black, 0.6f),
    inversePrimary = calories.mix(White, 0.45f),

    secondary = protein,
    onSecondary = White,
    secondaryContainer = protein.mix(White, 0.78f),
    onSecondaryContainer = protein.mix(Black, 0.6f),

    tertiary = overGoal,
    onTertiary = White,
    tertiaryContainer = overGoal.mix(White, 0.76f),
    onTertiaryContainer = overGoal.mix(Black, 0.65f),

    error = Color(0xFFB3261E),
    onError = White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),

    background = background,
    onBackground = onBackground,
    surface = background,
    onSurface = onBackground,
    surfaceVariant = background.mix(neutral, 0.34f),
    onSurfaceVariant = onBackground.mix(background, 0.24f),
    surfaceTint = calories,
    inverseSurface = onBackground.mix(background, 0.14f),
    inverseOnSurface = background.mix(White, 0.7f),

    outline = onBackground.mix(background, 0.48f),
    outlineVariant = onBackground.mix(background, 0.68f),
    scrim = Black,

    surfaceBright = White,
    surfaceDim = background.mix(neutral, 0.22f),
    surfaceContainerLowest = White,
    surfaceContainerLow = background.mix(White, 0.55f),
    surfaceContainer = background.mix(neutral, 0.10f),
    surfaceContainerHigh = background.mix(neutral, 0.16f),
    surfaceContainerHighest = background.mix(neutral, 0.22f),
)

private fun PaletteSeed.toFitnessColors(dark: Boolean): FitnessColors {
    val toward = if (dark) White else Black
    val track = if (dark) 0.80f else 0.82f
    val trackTarget = if (dark) background else White

    return FitnessColors(
        calories = calories,
        caloriesTrack = calories.mix(trackTarget, track),
        protein = protein,
        proteinTrack = protein.mix(trackTarget, track),
        overGoal = overGoal,
        overGoalContainer = overGoal.mix(trackTarget, if (dark) 0.66f else 0.78f),
        onOverGoalContainer = overGoal.mix(toward, 0.62f),
        // A caution the eye should find only when looking for it, so it is the
        // over-goal hue pulled most of the way toward the page.
        lowConfidence = overGoal.mix(neutral, 0.5f),
        lowConfidenceContainer = overGoal.mix(trackTarget, if (dark) 0.78f else 0.88f),
        onLowConfidenceContainer = overGoal.mix(toward, 0.7f),
        pendingSync = protein.mix(neutral, 0.5f),
        pendingSyncContainer = protein.mix(trackTarget, if (dark) 0.76f else 0.86f),
        onPendingSyncContainer = protein.mix(toward, 0.66f),
        gridLine = onBackground.mix(background, 0.72f),
        goalLine = onBackground.mix(background, 0.52f),
        // Calories and protein first — the two the user already reads as
        // meaning something — then hues held away from both.
        //
        // Six, because the measurements chart can draw all six body series at
        // once and two lines sharing a colour would make its legend a lie.
        series = listOf(
            calories,
            protein,
            overGoal,
            calories.mix(protein, 0.5f).mix(toward, 0.18f),
            protein.mix(overGoal, 0.55f).mix(toward, 0.10f),
            calories.mix(neutral, 0.55f).mix(toward, 0.22f),
        ),

        // A page lit from two corners rather than a flat fill.
        //
        // Held close to the background on purpose. The first attempt lifted it
        // 16% toward the primary and lit it with two 34% blooms across most of
        // the screen, which turned a deep violet page into a mid purple one —
        // and a light page is the one thing this design cannot survive: 8%
        // white glass on it is invisible, and every muted label loses its
        // contrast at the same time.
        pageTop = background.mix(calories, if (dark) 0.09f else 0.04f),
        pageBottom = background.mix(Black, if (dark) 0.22f else 0.0f)
            .mix(neutral, if (dark) 0.05f else 0.05f),
        bloomA = calories.copy(alpha = if (dark) 0.17f else 0.10f),
        bloomB = protein.copy(alpha = if (dark) 0.09f else 0.07f),

        // On a dark page glass is a wash of light; on a light one it is paper,
        // because 8% white over near-white is nothing at all.
        glass = if (dark) White.copy(alpha = 0.10f) else White.copy(alpha = 0.82f),
        glassBorder = if (dark) White.copy(alpha = 0.18f) else onBackground.copy(alpha = 0.10f),

        heroFrom = calories.mix(White, if (dark) 0.06f else 0.0f),
        heroTo = calories.mix(Black, if (dark) 0.28f else 0.22f),
        onHero = White,
    )
}

/** One complete look, in both modes. */
class Palette(
    val id: String,
    val label: String,
    private val light: PaletteSeed,
    private val dark: PaletteSeed,
) {
    fun scheme(dark: Boolean): ColorScheme =
        if (dark) this.dark.toDarkScheme() else light.toLightScheme()

    fun fitness(dark: Boolean): FitnessColors =
        if (dark) this.dark.toFitnessColors(true) else light.toFitnessColors(false)

    /** The three dots the settings picker shows, without building a scheme. */
    fun swatches(dark: Boolean): List<Color> =
        (if (dark) this.dark else light).let { listOf(it.background, it.calories, it.protein) }
}

/**
 * Every palette the app ships.
 *
 * Each one is a deliberate pair, not a hue rotation: the dark seed is not the
 * light seed inverted, because a colour that carries on a dark page is washed
 * out on a light one and the other way round.
 */
object Palettes {

    val Aurora = Palette(
        id = "aurora",
        label = "אורורה",
        light = PaletteSeed(
            calories = Color(0xFF6340EA),
            protein = Color(0xFF0E9C93),
            overGoal = Color(0xFFB2560F),
            neutral = Color(0xFF6E64A0),
            background = Color(0xFFF7F5FE),
            onBackground = Color(0xFF241547),
        ),
        dark = PaletteSeed(
            calories = Color(0xFF8A63FF),
            protein = Color(0xFF34E0D0),
            overGoal = Color(0xFFFFB68A),
            neutral = Color(0xFFA391D8),
            background = Color(0xFF2A1750),
            onBackground = Color(0xFFF8F5FF),
        ),
    )

    val Forest = Palette(
        id = "forest",
        label = "חורשה",
        light = PaletteSeed(
            calories = Color(0xFF1C7A4B),
            protein = Color(0xFF8A6412),
            overGoal = Color(0xFFB0501B),
            neutral = Color(0xFF5F7A66),
            background = Color(0xFFF4F8F3),
            onBackground = Color(0xFF14261B),
        ),
        dark = PaletteSeed(
            calories = Color(0xFF43C782),
            protein = Color(0xFFE8B44A),
            overGoal = Color(0xFFFFA871),
            neutral = Color(0xFF8FB49B),
            background = Color(0xFF12291B),
            onBackground = Color(0xFFF1F8F2),
        ),
    )

    val Sunset = Palette(
        id = "sunset",
        label = "שקיעה",
        light = PaletteSeed(
            calories = Color(0xFFC1402F),
            protein = Color(0xFF9C651A),
            // Sunset's primary is already warm, so the over-goal notice moves
            // to plum: an amber caution beside a coral primary reads as the
            // same colour twice and the warning stops being a warning.
            overGoal = Color(0xFF8B3A87),
            neutral = Color(0xFF8A6470),
            background = Color(0xFFFDF5F2),
            onBackground = Color(0xFF33170F),
        ),
        dark = PaletteSeed(
            calories = Color(0xFFFF7A63),
            protein = Color(0xFFFFC46B),
            overGoal = Color(0xFFE79BE0),
            neutral = Color(0xFFC49AA6),
            background = Color(0xFF2A1020),
            onBackground = Color(0xFFFFF3EF),
        ),
    )

    val Midnight = Palette(
        id = "midnight",
        label = "חצות",
        light = PaletteSeed(
            calories = Color(0xFF2E4FD9),
            protein = Color(0xFF0D7C74),
            overGoal = Color(0xFFAE5A0C),
            neutral = Color(0xFF5F6C93),
            background = Color(0xFFF4F6FD),
            onBackground = Color(0xFF16203C),
        ),
        dark = PaletteSeed(
            calories = Color(0xFF5B87FF),
            protein = Color(0xFF48E0C8),
            overGoal = Color(0xFFFFB86B),
            neutral = Color(0xFF93A4CE),
            background = Color(0xFF0E1F42),
            onBackground = Color(0xFFEFF4FF),
        ),
    )

    val Sand = Palette(
        id = "sand",
        label = "חול",
        light = PaletteSeed(
            calories = Color(0xFFA64B2C),
            protein = Color(0xFF467054),
            overGoal = Color(0xFF8A6410),
            neutral = Color(0xFF9A8874),
            background = Color(0xFFFBF6EC),
            onBackground = Color(0xFF2C2118),
        ),
        dark = PaletteSeed(
            calories = Color(0xFFE0946E),
            protein = Color(0xFF8FC49F),
            overGoal = Color(0xFFE6C46A),
            neutral = Color(0xFFB0A08C),
            background = Color(0xFF241C14),
            onBackground = Color(0xFFF6EFE4),
        ),
    )

    /** The palette the app shipped with, kept so nothing is taken away. */
    val Classic = Palette(
        id = "classic",
        label = "קלאסי",
        light = PaletteSeed(
            calories = Color(0xFF0E6B48),
            protein = Color(0xFF1F5C8B),
            overGoal = Color(0xFF9C4A00),
            neutral = Color(0xFF5C7466),
            background = Color(0xFFF6F9F6),
            onBackground = Color(0xFF171D1A),
        ),
        dark = PaletteSeed(
            calories = Color(0xFF6EDBA6),
            protein = Color(0xFF9BCBF5),
            overGoal = Color(0xFFFFB68A),
            neutral = Color(0xFF8CA697),
            background = Color(0xFF0E1411),
            onBackground = Color(0xFFE2E7E3),
        ),
    )

    val all = listOf(Aurora, Forest, Sunset, Midnight, Sand, Classic)

    val default = Aurora

    fun byId(id: String?): Palette = all.firstOrNull { it.id == id } ?: default
}
