package com.fitness.app.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Which palette this device wears.
 *
 * Deliberately local rather than on the profile: two people share one family
 * document but not one screen, and one of them picking a colour has no reason
 * to repaint the other's phone. It also means the choice is applied before the
 * first frame, with no round trip to wait for.
 */
object PaletteStore {

    private const val PREFS = "appearance"
    private const val KEY = "paletteId"

    fun read(context: Context): Palette =
        Palettes.byId(
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, null),
        )

    fun write(context: Context, palette: Palette) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, palette.id)
            .apply()
    }
}

/** Lets any screen read the palette, and the settings screen change it. */
class PaletteState(initial: Palette, private val onChange: (Palette) -> Unit) {
    var current by mutableStateOf(initial)
        private set

    fun select(palette: Palette) {
        current = palette
        onChange(palette)
    }
}

val LocalPalette = staticCompositionLocalOf<PaletteState> {
    error("No PaletteState provided — FitnessTheme must wrap this content")
}

@Composable
fun rememberPaletteState(context: Context): PaletteState = remember {
    PaletteState(PaletteStore.read(context)) { PaletteStore.write(context, it) }
}
