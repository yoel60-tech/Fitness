package com.fitness.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val Green = Color(0xFF2E7D5B)
private val GreenLight = Color(0xFF6FBF9A)
private val Amber = Color(0xFFCC8A2E)

private val LightColors = lightColorScheme(
    primary = Green,
    secondary = Amber,
    tertiary = GreenLight,
)

private val DarkColors = darkColorScheme(
    primary = GreenLight,
    secondary = Amber,
    tertiary = Green,
)

/** The whole app is Hebrew, so layout direction is pinned to RTL. */
@Composable
fun FitnessTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            content()
        }
    }
}
