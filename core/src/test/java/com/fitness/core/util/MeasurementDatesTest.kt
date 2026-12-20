package com.fitness.core.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The weekly measurement log is pinned to Fridays, so every date it offers has
 * to actually be one — including the day the reminder fires.
 */
class MeasurementDatesTest {

    private val zone = ZoneId.of("Asia/Jerusalem")

    // 2026-09-04 is a Friday.
    private val friday = LocalDate.of(2026, 9, 4)

    @Test
    fun `on a Friday the form opens on that same Friday`() {
        // Measuring on Friday morning should land on today, not send you back
        // a week to a record you already filled in.
        assertEquals(friday, DateTimes.mostRecentFriday(friday))
    }

    @Test
    fun `mid-week falls back to the Friday just gone`() {
        assertEquals(friday, DateTimes.mostRecentFriday(friday.plusDays(1)))  // Saturday
        assertEquals(friday, DateTimes.mostRecentFriday(friday.plusDays(6)))  // Thursday
    }

    @Test
    fun `the backfill picker offers consecutive Fridays, newest first`() {
        val fridays = DateTimes.fridaysBack(4, from = friday)

        assertEquals(4, fridays.size)
        assertEquals(
            listOf(
                LocalDate.of(2026, 9, 4),
                LocalDate.of(2026, 8, 28),
                LocalDate.of(2026, 8, 21),
                LocalDate.of(2026, 8, 14),
            ),
            fridays,
        )
        fridays.forEach { assertEquals(DayOfWeek.FRIDAY, it.dayOfWeek) }
    }

    @Test
    fun `a reminder set for later today fires today`() {
        val thursdayEvening = ZonedDateTime.of(2026, 9, 3, 20, 0, 0, 0, zone)

        val delay = DateTimes.millisUntilNextWeekly(
            DayOfWeek.FRIDAY, LocalTime.of(8, 0), zone, now = thursdayEvening,
        )

        assertEquals(Duration.ofHours(12).toMillis(), delay)
    }

    @Test
    fun `a reminder whose time has passed waits a full week`() {
        // Friday 09:00, reminder set for 08:00. Firing "now" would mean two
        // notifications on the same morning.
        val fridayMorning = ZonedDateTime.of(2026, 9, 4, 9, 0, 0, 0, zone)

        val delay = DateTimes.millisUntilNextWeekly(
            DayOfWeek.FRIDAY, LocalTime.of(8, 0), zone, now = fridayMorning,
        )

        assertEquals(Duration.ofDays(7).minusHours(1).toMillis(), delay)
    }

    @Test
    fun `exactly on the minute counts as passed, not as due`() {
        val onTheDot = ZonedDateTime.of(2026, 9, 4, 8, 0, 0, 0, zone)

        val delay = DateTimes.millisUntilNextWeekly(
            DayOfWeek.FRIDAY, LocalTime.of(8, 0), zone, now = onTheDot,
        )

        assertEquals(Duration.ofDays(7).toMillis(), delay)
    }

    @Test
    fun `the delay is never zero or negative`() {
        // Whatever the moment, WorkManager must get a delay that points
        // forward — a zero delay would fire immediately and then re-enqueue
        // immediately, in a loop.
        DayOfWeek.entries.forEach { day ->
            var now = ZonedDateTime.of(2026, 9, 1, 0, 0, 0, 0, zone)
            repeat(24 * 8) {
                val delay = DateTimes.millisUntilNextWeekly(day, LocalTime.of(8, 0), zone, now)
                assert(delay > 0) { "$day at $now produced $delay" }
                now = now.plusHours(1)
            }
        }
    }
}
