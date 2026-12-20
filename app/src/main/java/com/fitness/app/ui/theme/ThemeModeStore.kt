package com.fitness.app.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Whether the app follows the phone, or insists. */
enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "לפי המכשיר"),
    DARK("dark", "כהה תמיד"),
    LIGHT("light", "בהיר תמיד"),
}

/**
 * Which theme this device uses.
 *
 * Device-local, like the palette and the home metrics beside it: two people
 * share one family document but not one pair of eyes, and one of them wanting
 * a dark screen at night has no business darkening the other's phone.
 *
 * Read synchronously from SharedPreferences before the first frame — a stored
 * choice that arrived a frame late would show as a flash of the wrong theme on
 * every cold start.
 */
object ThemeModeStore {

    private const val PREFS = "theme"
    private const val KEY = "mode"

    fun read(context: Context): ThemeMode {
        val stored = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        return ThemeMode.entries.firstOrNull { it.id == stored } ?: ThemeMode.SYSTEM
    }

    fun write(context: Context, mode: ThemeMode) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, mode.id)
            .apply()
    }
}

/** Lets settings change the theme and the whole tree recompose into it. */
class ThemeModeState(
    initial: ThemeMode,
    private val onChange: (ThemeMode) -> Unit,
) {
    var current by mutableStateOf(initial)
        private set

    fun set(mode: ThemeMode) {
        if (mode == current) return
        current = mode
        onChange(mode)
    }
}

val LocalThemeMode = staticCompositionLocalOf<ThemeModeState> {
    error("No ThemeModeState provided — FitnessTheme must wrap this content")
}

@Composable
fun rememberThemeModeState(context: Context): ThemeModeState = remember {
    ThemeModeState(ThemeModeStore.read(context)) { ThemeModeStore.write(context, it) }
}

/** The chosen mode resolved against the phone's own setting. */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}
