package com.fitness.app.reminder

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fitness.app.MainActivity
import com.fitness.app.Routes
import com.fitness.app.R
import com.fitness.core.AppContainer
import com.fitness.core.util.DateTimes
import java.time.DayOfWeek
import java.util.concurrent.TimeUnit

/**
 * The Friday-morning nudge to step on the scale.
 *
 * Scheduled as a one-shot that re-enqueues itself rather than as a
 * PeriodicWorkRequest: a periodic request measures its interval from the
 * moment it was enqueued, so "Friday 08:00" drifts into "some Friday-ish
 * morning" and eventually into Thursday night. Recomputing the delay from the
 * wall clock each time keeps it pinned to the day it is about.
 */
object MeasurementReminder {

    private const val WORK_NAME = "weekly-measurement-reminder"
    private const val CHANNEL_ID = "measurements"
    private const val NOTIFICATION_ID = 4201

    /** The day the whole feature is built around. */
    val DAY: DayOfWeek = DayOfWeek.FRIDAY

    /**
     * Brings the schedule in line with the stored setting.
     *
     * Safe to call as often as you like — it replaces the pending work rather
     * than stacking onto it, so app start, a settings change and a worker
     * finishing all funnel through the same call.
     */
    fun sync(context: Context) {
        val work = WorkManager.getInstance(context.applicationContext)

        if (!MeasurementReminderStore.isEnabled(context)) {
            work.cancelUniqueWork(WORK_NAME)
            return
        }

        ensureChannel(context)

        val delay = DateTimes.millisUntilNextWeekly(DAY, MeasurementReminderStore.time(context))
        work.enqueueUniqueWork(
            WORK_NAME,
            // REPLACE, not KEEP: a changed reminder time has to take effect
            // this week rather than after the pending one has fired. UPDATE
            // exists only for periodic work.
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<MeasurementReminderWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build(),
        )
    }

    /** Creating a channel that already exists is a no-op, so this is idempotent. */
    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.reminder_channel_description)
        }
        NotificationManagerCompat.from(context).createNotificationChannel(channel)
    }

    /**
     * Whether a notification posted right now would actually be seen.
     *
     * The settings toggle reflects this rather than the stored flag alone: on
     * API 33+ the permission can be refused, or revoked later from system
     * settings, and a switch that reads "on" while nothing ever fires is worse
     * than no switch at all.
     */
    fun canNotify(context: Context): Boolean =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } else {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

    internal fun buildNotification(context: Context): Notification {
        val open = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ROUTE, Routes.MEASUREMENTS)
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_measure)
            .setContentTitle(context.getString(R.string.reminder_title))
            .setContentText(context.getString(R.string.reminder_body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    internal const val NOTIFICATION = NOTIFICATION_ID
}

/**
 * Posts the reminder, then books itself for next week.
 *
 * The re-enqueue happens whether or not a notification was posted, and before
 * any early return — a week that was skipped must not end the series.
 */
class MeasurementReminderWorker(
    private val context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        try {
            if (shouldNotify()) {
                NotificationManagerCompat.from(context).notify(
                    MeasurementReminder.NOTIFICATION,
                    MeasurementReminder.buildNotification(context),
                )
            }
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post. Nothing to do
            // but skip this week; the toggle will show the real state next
            // time settings is opened.
        } finally {
            MeasurementReminder.sync(context)
        }
        return Result.success()
    }

    /**
     * Skips the week if this Friday already has a record. Nagging about
     * something already done is how a reminder gets turned off for good.
     *
     * A failed lookup (offline, signed out) errs toward notifying: a reminder
     * too many is a smaller cost than a silently missed week.
     */
    private suspend fun shouldNotify(): Boolean {
        if (!MeasurementReminderStore.isEnabled(context)) return false
        if (!MeasurementReminder.canNotify(context)) return false

        val container = AppContainer.get()
        val uid = container.currentUserId ?: return false

        return runCatching {
            container.measurements.get(uid, DateTimes.mostRecentFriday())?.isEmpty != false
        }.getOrDefault(true)
    }
}
