package com.fitness.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import android.graphics.Color
import android.view.View
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.fitness.app.ui.theme.FitnessColors
import com.fitness.core.repository.DayGrade
import com.fitness.core.repository.DayPace
import com.fitness.core.repository.PaceState
import com.fitness.core.repository.DayGrades
import com.fitness.core.repository.GradeLevel
import java.time.LocalTime
import com.fitness.app.MainActivity
import com.fitness.app.R
import com.fitness.core.model.DailySummary
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Home-screen widget: how much of today's calorie and protein budget is left.
 *
 * Reads the cached summary rather than the network — see [WidgetSummaryStore]
 * for why. Stale-but-instant beats correct-but-blank on a home screen.
 */
/** The three shapes a placed widget can take. */
private enum class WidgetSize(val layout: Int) {
    /** Two by one: one number and the meter. */
    Small(R.layout.widget_today_small),
    Medium(R.layout.widget_today),
    /** Four by three: everything, plus the orb. */
    Large(R.layout.widget_today_large),
}

class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, buildViews(context, sizeOf(appWidgetManager, id)))
        }
    }

    /** Resizing has to re-pick the layout, or a stretched one stays stretched. */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        appWidgetManager.updateAppWidget(
            appWidgetId,
            buildViews(context, sizeOf(appWidgetManager, appWidgetId)),
        )
    }

    companion object {

        /** Redraws every placed widget. Safe to call from anywhere, any thread. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, TodayWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            // Built per widget rather than once: two widgets can be placed at
            // different sizes and a shared RemoteViews would force one layout
            // on both.
            ids.forEach { manager.updateAppWidget(it, buildViews(context, sizeOf(manager, it))) }
        }

        /**
         * Which of the three layouts a placed widget gets.
         *
         * Read from the host's reported minimum width and height rather than
         * API 31's sized RemoteViews, because the app runs back to API 26 and
         * one code path is easier to reason about than two.
         */
        private fun sizeOf(manager: AppWidgetManager, id: Int): WidgetSize {
            val options = manager.getAppWidgetOptions(id)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            return when {
                width <= 0 || height <= 0 -> WidgetSize.Medium
                height < 100 -> WidgetSize.Small
                width >= 250 && height >= 150 -> WidgetSize.Large
                else -> WidgetSize.Medium
            }
        }

        private fun buildViews(context: Context, size: WidgetSize): RemoteViews {
            val views = RemoteViews(context.packageName, size.layout)
            val stored = WidgetSummaryStore.load(context)

            // Yesterday's numbers on today's home screen would be a lie, and
            // the widget has no way to fetch the new day itself.
            val isToday = stored.date == LocalDate.now().toString()
            val summary = if (isToday) stored else DailySummary.empty(LocalDate.now().toString())

            // The page and every ink colour come from the palette the app is
            // wearing, so the widget cannot drift into looking like a
            // different app on the same home screen.
            val fitness = WidgetBackdrop.colors(context)
            views.setImageViewBitmap(R.id.widget_backdrop, WidgetBackdrop.render(context))
            applyInk(views, fitness, WidgetBackdrop.isDark(context))

            applyCalories(context, views, summary, hasData = isToday, fitness = fitness)
            applyGrade(views, summary, fitness, hasData = isToday)

            // Only the sizes whose layout has these views.
            if (size != WidgetSize.Small) {
                applyProtein(context, views, summary, fitness)
                views.setTextViewText(
                    R.id.widget_owner,
                    WidgetSummaryStore.ownerName(context).takeIf { isToday }.orEmpty(),
                )
            }
            if (size == WidgetSize.Large) applyOrb(views, summary, fitness, isToday)

            views.setOnClickPendingIntent(R.id.widget_root, openApp(context))
            return views
        }

        /** The orb, at the one size with room for it. */
        private fun applyOrb(
            views: RemoteViews,
            summary: DailySummary,
            fitness: FitnessColors,
            hasData: Boolean,
        ) {
            val now = LocalTime.now()
            val levels = if (hasData) {
                DayPace.levels(summary.calories, summary.calorieGoal, now.hour * 60 + now.minute)
            } else {
                null
            }
            if (levels == null) {
                views.setViewVisibility(R.id.widget_orb, View.GONE)
                return
            }
            views.setViewVisibility(R.id.widget_orb, View.VISIBLE)

            val pace = DayPace.state(summary.calories, summary.calorieGoal, now.hour * 60 + now.minute)
            val tint = when (pace) {
                PaceState.Over, PaceState.Ahead -> fitness.overGoal
                else -> lerp(fitness.heroFrom, androidx.compose.ui.graphics.Color.White, 0.62f)
            }
            views.setImageViewBitmap(
                R.id.widget_orb,
                WidgetOrb.render(levels.first.toFloat(), levels.second.toFloat(), tint),
            )
        }

        /** Text colours follow the palette rather than a fixed widget colour set. */
        private fun applyInk(views: RemoteViews, fitness: FitnessColors, dark: Boolean) {
            val ink = if (dark) Color.WHITE else Color.argb(235, 20, 16, 30)
            val muted = if (dark) Color.argb(165, 255, 255, 255) else Color.argb(150, 20, 16, 30)
            // setTextColor on an id the current layout does not contain is a
            // no-op, so one list covers all three sizes.
            listOf(
                R.id.widget_title, R.id.widget_owner,
                R.id.widget_calories_caption, R.id.widget_protein_caption,
                R.id.widget_grade_message,
            ).forEach { views.setTextColor(it, muted) }
            listOf(R.id.widget_calories_value, R.id.widget_protein_value)
                .forEach { views.setTextColor(it, ink) }
        }

        /**
         * The meter fills *and* warms: filling alone is a readout, while a
         * colour moving from "look at me" to "fine" is what makes three of
         * four lit feel worth closing.
         */
        private fun applyGrade(
            views: RemoteViews,
            summary: DailySummary,
            fitness: FitnessColors,
            hasData: Boolean,
        ) {
            val now = LocalTime.now()
            val grade = if (hasData) {
                DayGrades.of(summary, now.hour * 60 + now.minute)
            } else {
                DayGrade(GradeLevel.Unknown, "", "")
            }

            views.setViewVisibility(
                R.id.widget_grade_row,
                if (grade.level == GradeLevel.Unknown) View.GONE else View.VISIBLE,
            )
            if (grade.level == GradeLevel.Unknown) return

            // The headline, not the stock note: a home screen has room for one
            // line, and the one worth having is the one built from the numbers.
            views.setTextViewText(R.id.widget_grade_message, grade.headline)

            val lit = when (grade.level.filled) {
                0, 1 -> fitness.overGoal
                2 -> lerp(fitness.overGoal, fitness.calories, 0.5f)
                else -> fitness.calories
            }.toArgb()
            val dim = Color.argb(56, Color.red(lit), Color.green(lit), Color.blue(lit))

            listOf(
                R.id.widget_grade_1, R.id.widget_grade_2,
                R.id.widget_grade_3, R.id.widget_grade_4,
            ).forEachIndexed { index, id ->
                // setColorFilter rather than a second drawable: RemoteViews can
                // tint an ImageView but cannot swap what it draws.
                views.setInt(
                    id,
                    "setColorFilter",
                    if (index < grade.level.filled) lit else dim,
                )
            }
        }

        private fun applyCalories(
            context: Context,
            views: RemoteViews,
            summary: DailySummary,
            hasData: Boolean,
            fitness: FitnessColors,
        ) {
            val goal = summary.calorieGoal
            val remaining = summary.caloriesRemaining

            val value: String
            val caption: String
            when {
                !hasData -> {
                    value = "—"
                    caption = context.getString(R.string.widget_no_data)
                }
                goal == null -> {
                    value = format(summary.calories)
                    caption = context.getString(R.string.widget_consumed)
                }
                remaining != null && remaining < 0 -> {
                    value = format(abs(remaining))
                    caption = context.getString(R.string.widget_over_goal)
                }
                else -> {
                    value = format(remaining ?: 0)
                    caption = context.getString(R.string.widget_remaining)
                }
            }

            views.setTextViewText(R.id.widget_calories_value, value)
            views.setTextViewText(R.id.widget_calories_caption, caption)
            // Over-goal is called out in words as well as colour — the two
            // colours are too close in luminance to carry the meaning alone.
            if (remaining != null && remaining < 0) {
                views.setTextColor(R.id.widget_calories_value, fitness.overGoal.toArgb())
            }
            views.setProgressBar(
                R.id.widget_calories_bar,
                100,
                (summary.calorieProgress * 100).roundToInt(),
                false,
            )
        }

        private fun applyProtein(
            context: Context,
            views: RemoteViews,
            summary: DailySummary,
            fitness: FitnessColors,
        ) {
            val remaining = summary.proteinRemaining
            val value = when {
                summary.proteinGoal == null -> summary.protein.roundToInt()
                else -> remaining?.coerceAtLeast(0.0)?.roundToInt() ?: 0
            }

            views.setTextViewText(R.id.widget_protein_value, format(value))
            views.setProgressBar(
                R.id.widget_protein_bar,
                100,
                (summary.proteinProgress * 100).roundToInt(),
                false,
            )
        }

        private fun format(value: Int): String = String.format(Locale.US, "%,d", value)

        private fun openApp(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
