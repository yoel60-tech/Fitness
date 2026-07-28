package com.fitness.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
}
