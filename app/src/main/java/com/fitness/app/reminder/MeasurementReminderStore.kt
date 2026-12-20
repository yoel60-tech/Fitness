package com.fitness.app.reminder

import android.content.Context
import java.time.LocalTime

/**
 * Whether the weekly measurement reminder is on, and when it fires.
 *
 * Device-local for the same reason the palette is: two people share one family
 * document but not one morning routine, and one of them turning the nudge off
 * has no business silencing the other's phone.
 *
 * A plain object with no Compose state holder, unlike PaletteStore — this is
 * read by the settings screen and by the worker, never mid-composition on a
 * screen someone else is looking at.
 */
object MeasurementReminderStore {

    private const val PREFS = "reminders"
    private const val KEY_ENABLED = "measurementEnabled"
    private const val KEY_HOUR = "measurementHour"
    private const val KEY_MINUTE = "measurementMinute"

    /** Late enough to be awake on a day off, early enough to be before breakfast. */
    private const val DEFAULT_HOUR = 8

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun time(context: Context): LocalTime = prefs(context).let {
        LocalTime.of(
            it.getInt(KEY_HOUR, DEFAULT_HOUR).coerceIn(0, 23),
            it.getInt(KEY_MINUTE, 0).coerceIn(0, 59),
        )
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setTime(context: Context, time: LocalTime) {
        prefs(context).edit()
            .putInt(KEY_HOUR, time.hour)
            .putInt(KEY_MINUTE, time.minute)
            .apply()
    }
}
