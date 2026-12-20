package com.fitness.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * The whole app is Hebrew, so layout direction is pinned to RTL.
 *
 * Light or dark is the stored preference resolved against the phone, not
 * `isSystemInDarkTheme()` directly: someone who wants the app dark at noon has
 * to be able to say so and have it stick.
 */
@Composable
fun FitnessTheme(
    content: @Composable () -> Unit,
) {
    val palette = rememberPaletteState(LocalContext.current)
    val chosen = palette.current
    val homeMetrics = rememberHomeMetricsState(LocalContext.current)
    val themeMode = rememberThemeModeState(LocalContext.current)
    val darkTheme = themeMode.current.isDark()

    CompositionLocalProvider(
        LocalFitnessColors provides chosen.fitness(darkTheme),
        LocalDarkTheme provides darkTheme,
        LocalPalette provides palette,
        LocalHomeMetrics provides homeMetrics,
        LocalThemeMode provides themeMode,
        LocalLayoutDirection provides LayoutDirection.Rtl,
    ) {
        MaterialTheme(
            colorScheme = chosen.scheme(darkTheme),
            typography = FitnessTypography,
            shapes = FitnessShapes,
            content = content,
        )
    }
}

/**
 * Surface tiers.
 *
 * Cards are glass on a lit page rather than opaque blocks on a flat one: a
 * wash of light plus a hairline edge, over the gradient [AuroraBackground]
 * draws. Every card in the app already resolves its colour through here, so
 * this is the single switch between the two looks.
 *
 * Tonal elevation is deliberately not used anywhere: it tints with
 * `surfaceTint` and would double up with these tones, muddying the glass.
 */
object Tier {

    /** Content cards — chart cards, section cards, the meal list group. */
    val content: Color
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.fitness.glass

    /** The one raised card per screen, when it is not the solid hero. */
    val hero: Color
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.fitness.glass

    /**
     * Nested inside a card. Stronger than [content] because glass over glass
     * at the same strength is invisible.
     */
    val inset: Color
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.fitness.glass.copy(
            alpha = if (LocalDarkTheme.current) 0.14f else 0.92f,
        )

    /** Skeleton placeholder blocks. */
    val skeleton: Color
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
}
