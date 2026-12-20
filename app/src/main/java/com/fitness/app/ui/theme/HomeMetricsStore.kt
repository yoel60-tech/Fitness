package com.fitness.app.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** A value the home screen can show under the hero card. */
enum class HomeMetric(val id: String, val label: String) {
    PROTEIN("protein", "חלבון"),
    CARBS("carbs", "פחמימות"),
    FAT("fat", "שומן"),
    FIBER("fiber", "סיבים"),
}

/**
 * Which figures this device shows under the hero card.
 *
 * Device-local for the same reason the palette is: two people share one family
 * document but not one home screen, and one of them wanting to watch fibre has
 * no business rearranging the other's. It is also applied before the first
 * frame, with no round trip to wait for.
 *
 * Empty by default, so installing this update changes nothing visible for
 * someone who never goes looking for it.
 */
object HomeMetricsStore {

    private const val PREFS = "home"
    private const val KEY = "metrics"

    /** More than three and the row stops being a glance. */
    const val MAX = 3

    fun read(context: Context): List<HomeMetric> {
        val stored = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
            .orEmpty()
        if (stored.isBlank()) return emptyList()
        return stored.split(",")
            .mapNotNull { id -> HomeMetric.entries.firstOrNull { it.id == id } }
            .take(MAX)
    }

    fun write(context: Context, metrics: List<HomeMetric>) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, metrics.take(MAX).joinToString(",") { it.id })
            .apply()
    }
}

/** Lets the home screen read the choice, and settings change it. */
class HomeMetricsState(
    initial: List<HomeMetric>,
    private val onChange: (List<HomeMetric>) -> Unit,
) {
    var current by mutableStateOf(initial)
        private set

    /** True while [metric] can still be added — the row is capped. */
    fun canAdd(metric: HomeMetric): Boolean =
        metric in current || current.size < HomeMetricsStore.MAX

    fun toggle(metric: HomeMetric) {
        val next = if (metric in current) current - metric else (current + metric)
        if (next.size > HomeMetricsStore.MAX) return
        current = next
        onChange(next)
    }
}

val LocalHomeMetrics = staticCompositionLocalOf<HomeMetricsState> {
    error("No HomeMetricsState provided — FitnessTheme must wrap this content")
}

@Composable
fun rememberHomeMetricsState(context: Context): HomeMetricsState = remember {
    HomeMetricsState(HomeMetricsStore.read(context)) { HomeMetricsStore.write(context, it) }
}
