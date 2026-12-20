package com.fitness.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * "Quiet clinical" palette: a calm paper-like light theme and a deep, non-black
 * dark theme. One deep evergreen for calories, one slate blue for protein,
 * everything else neutral. Hierarchy comes from surface tone, not from colour.
 *
 * Green/blue rather than green/amber so the two primary metrics stay apart for
 * red-green colour vision deficiency. Every foreground/background pair the app
 * renders was measured against WCAG AA; the tightest is 4.90:1.
 *
 * Dynamic colour is deliberately not used — the calorie/protein hues carry
 * meaning, and letting the wallpaper recolour them would break the one thing
 * the app has to communicate.
 */

val LightColors = lightColorScheme(
    primary = Color(0xFF0E6B48),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA6F2CB),
    onPrimaryContainer = Color(0xFF002114),
    inversePrimary = Color(0xFF6EDBA6),

    secondary = Color(0xFF1F5C8B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFE5FA),
    onSecondaryContainer = Color(0xFF001D31),

    tertiary = Color(0xFF7C5800),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA6),
    onTertiaryContainer = Color(0xFF271900),

    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),

    background = Color(0xFFF6F9F6),
    onBackground = Color(0xFF171D1A),
    surface = Color(0xFFF6F9F6),
    onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFDCE5DE),
    onSurfaceVariant = Color(0xFF414942),
    surfaceTint = Color(0xFF0E6B48),
    inverseSurface = Color(0xFF2C322E),
    inverseOnSurface = Color(0xFFEDF2EE),

    outline = Color(0xFF717972),
    outlineVariant = Color(0xFFC4CDC5),
    scrim = Color(0xFF000000),

    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDCE2DD),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5F1),
    surfaceContainer = Color(0xFFEBF0EC),
    surfaceContainerHigh = Color(0xFFE5EBE6),
    surfaceContainerHighest = Color(0xFFDFE5E0),
)

val DarkColors = darkColorScheme(
    primary = Color(0xFF6EDBA6),
    onPrimary = Color(0xFF00301E),
    primaryContainer = Color(0xFF005134),
    onPrimaryContainer = Color(0xFF8CF8C1),
    inversePrimary = Color(0xFF0E6B48),

    secondary = Color(0xFF9BCBF5),
    onSecondary = Color(0xFF00324F),
    secondaryContainer = Color(0xFF00486F),
    onSecondaryContainer = Color(0xFFCFE5FA),

    tertiary = Color(0xFFEFBF6D),
    onTertiary = Color(0xFF422C00),
    tertiaryContainer = Color(0xFF5E4100),
    onTertiaryContainer = Color(0xFFFFDEA6),

    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),

    background = Color(0xFF0E1411),
    onBackground = Color(0xFFE2E7E3),
    surface = Color(0xFF0E1411),
    onSurface = Color(0xFFE2E7E3),
    surfaceVariant = Color(0xFF3F4942),
    onSurfaceVariant = Color(0xFFBFC9C1),
    surfaceTint = Color(0xFF6EDBA6),
    inverseSurface = Color(0xFFE2E7E3),
    inverseOnSurface = Color(0xFF2C322E),

    outline = Color(0xFF899389),
    outlineVariant = Color(0xFF3F4942),
    scrim = Color(0xFF000000),

    surfaceBright = Color(0xFF343B36),
    surfaceDim = Color(0xFF0E1411),
    surfaceContainerLowest = Color(0xFF090E0B),
    surfaceContainerLow = Color(0xFF161C18),
    surfaceContainer = Color(0xFF1A211D),
    surfaceContainerHigh = Color(0xFF252C27),
    surfaceContainerHighest = Color(0xFF303832),
)

/**
 * Roles Material 3 has no slot for. `overGoal` is a notice, not an error — the
 * red `error` role stays reserved for actual failures.
 *
 * Note on [overGoal]: it sits at essentially the same luminance as [calories]
 * (1.06:1 in light, 1.00:1 in dark) — they differ in hue only. Over-goal is
 * therefore never signalled by colour alone: the overshoot is drawn as a
 * separate concentric ring and is always paired with a text caption.
 */
@Immutable
data class FitnessColors(
    val calories: Color,
    val caloriesTrack: Color,
    val protein: Color,
    val proteinTrack: Color,
    val overGoal: Color,
    val overGoalContainer: Color,
    val onOverGoalContainer: Color,
    val lowConfidence: Color,
    val lowConfidenceContainer: Color,
    val onLowConfidenceContainer: Color,
    val pendingSync: Color,
    val pendingSyncContainer: Color,
    val onPendingSyncContainer: Color,
    val gridLine: Color,
    val goalLine: Color,
    val series: List<Color>,

    // ---- the form: what makes a screen look like glass on lit ground ----

    /** The page itself, top to bottom. */
    val pageTop: Color,
    val pageBottom: Color,

    /** Two soft lights behind the page, so the gradient comes from somewhere. */
    val bloomA: Color,
    val bloomB: Color,

    /** A translucent card and its hairline edge. */
    val glass: Color,
    val glassBorder: Color,

    /** The one solid card per screen, and the ink that survives on it. */
    val heroFrom: Color,
    val heroTo: Color,
    val onHero: Color,
)

/**
 * A default only previews and tests ever see — [FitnessTheme] always provides
 * the chosen palette. Derived rather than hand-written so it cannot drift from
 * what the app actually ships.
 */
val LocalFitnessColors = staticCompositionLocalOf { Palettes.default.fitness(dark = false) }

/** `MaterialTheme.fitness.calories` — the app-semantic companion to `colorScheme`. */
val androidx.compose.material3.MaterialTheme.fitness: FitnessColors
    @Composable
    @ReadOnlyComposable
    get() = LocalFitnessColors.current
