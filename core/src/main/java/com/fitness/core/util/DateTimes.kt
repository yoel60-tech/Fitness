package com.fitness.core.util

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/**
 * The day a meal belongs to is decided by its `eaten_at` in the device's local
 * timezone — midnight to midnight. Everything that aggregates by day goes
 * through here so the phone, the watch, and the export agree.
 */
object DateTimes {

    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

    fun nowIso(): String = isoFormatter.format(Instant.now())

    fun toIso(epochMillis: Long): String =
        isoFormatter.format(Instant.ofEpochMilli(epochMillis))

    fun toEpochMillis(iso: String): Long = Instant.parse(iso).toEpochMilli()

    /** Local calendar date (yyyy-MM-dd) for an instant. */
    fun localDate(iso: String, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.parse(iso).atZone(zone).toLocalDate().toString()

    fun today(zone: ZoneId = ZoneId.systemDefault()): String = LocalDate.now(zone).toString()

    /** Inclusive start of a local day, as an ISO instant. */
    fun startOfDayIso(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String =
        isoFormatter.format(date.atStartOfDay(zone).toInstant())

    /** Exclusive end of a local day (= start of the next), as an ISO instant. */
    fun endOfDayIso(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String =
        isoFormatter.format(date.plusDays(1).atStartOfDay(zone).toInstant())

    /** Combines a picked date and time into an instant — used for late entry. */
    fun fromLocalDateTime(
        dateTime: LocalDateTime,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = isoFormatter.format(dateTime.atZone(zone).toInstant())

    fun toLocalDateTime(iso: String, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime =
        Instant.parse(iso).atZone(zone).toLocalDateTime()

    /** "07:45" for display in the daily list. */
    fun timeLabel(iso: String, zone: ZoneId = ZoneId.systemDefault()): String =
        toLocalDateTime(iso, zone).format(DateTimeFormatter.ofPattern("HH:mm"))

    /** 0..23, for the hour-of-day chart. */
    fun hourOfDay(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Int =
        Instant.ofEpochMilli(epochMillis).atZone(zone).hour

    // ---- weekly measurement dates ----

    /**
     * The Friday on or before [today] — what the measurement form opens on.
     *
     * On a Friday it returns that same Friday, so someone measuring in the
     * morning lands on today rather than being sent a week back.
     */
    fun mostRecentFriday(today: LocalDate = LocalDate.now(ZoneId.systemDefault())): LocalDate =
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY))

    /** [count] Fridays, newest first — the backfill picker's options. */
    fun fridaysBack(
        count: Int,
        from: LocalDate = mostRecentFriday(),
    ): List<LocalDate> =
        generateSequence(from) { it.minusWeeks(1) }.take(count).toList()

    /**
     * Milliseconds from [now] until the next [dayOfWeek] at [time], strictly in
     * the future.
     *
     * A delay rather than an absolute instant because that is what WorkManager
     * takes, and because computing it once at schedule time is what keeps the
     * reminder pinned to the wall clock instead of drifting by however long the
     * previous run happened to be delayed.
     */
    fun millisUntilNextWeekly(
        dayOfWeek: DayOfWeek,
        time: LocalTime,
        zone: ZoneId = ZoneId.systemDefault(),
        now: ZonedDateTime = ZonedDateTime.now(zone),
    ): Long {
        val sameWeek = now.with(TemporalAdjusters.nextOrSame(dayOfWeek)).with(time)
        // Strictly after: firing again for a time that has just passed would
        // mean two notifications on the same morning.
        val target = if (sameWeek.isAfter(now)) sameWeek else sameWeek.plusWeeks(1)
        return Duration.between(now, target).toMillis()
    }
}
