package com.yousser.clock.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class AlarmMathTest {
    private val riyadh = ZoneId.of("Asia/Riyadh")
    private val newYork = ZoneId.of("America/New_York")

    @Test
    fun dailyAlarmLaterTodayRingsToday() {
        val now = ZonedDateTime.of(2026, 12, 19, 6, 0, 0, 0, riyadh)
        val next = AlarmMath.nextTrigger(7, 0, AlarmMath.ALL_DAYS, now)
        assertEquals(LocalDate.of(2026, 12, 19), next.toLocalDate())
        assertEquals(LocalTime.of(7, 0), next.toLocalTime())
    }

    @Test
    fun dailyAlarmPassedTodayRingsTomorrow() {
        val now = ZonedDateTime.of(2026, 12, 19, 8, 0, 0, 0, riyadh)
        val next = AlarmMath.nextTrigger(7, 0, AlarmMath.ALL_DAYS, now)
        assertEquals(LocalDate.of(2026, 12, 20), next.toLocalDate())
    }

    @Test
    fun oneTimeAlarmWithZeroMaskUsesNextOccurrence() {
        val now = ZonedDateTime.of(2026, 12, 19, 8, 0, 0, 0, riyadh)
        val next = AlarmMath.nextTrigger(9, 30, 0, now)
        assertEquals(LocalDate.of(2026, 12, 19), next.toLocalDate())
        assertEquals(LocalTime.of(9, 30), next.toLocalTime())
    }

    @Test
    fun weekdaysMaskSkipsWeekend() {
        // 2026-12-19 is a Saturday, so the next weekday alarm is on Monday.
        val now = ZonedDateTime.of(2026, 12, 19, 12, 0, 0, 0, riyadh)
        val next = AlarmMath.nextTrigger(7, 0, AlarmMath.WEEKDAYS, now)
        assertEquals(DayOfWeek.MONDAY, next.dayOfWeek)
        assertEquals(LocalDate.of(2026, 12, 21), next.toLocalDate())
    }

    @Test
    fun singleDayMaskOnlyRingsThatDay() {
        val now = ZonedDateTime.of(2026, 12, 19, 12, 0, 0, 0, riyadh)
        val mask = AlarmMath.dayBit(DayOfWeek.WEDNESDAY)
        val next = AlarmMath.nextTrigger(7, 0, mask, now)
        assertEquals(DayOfWeek.WEDNESDAY, next.dayOfWeek)
    }

    @Test
    fun springForwardGapMovesAlarmForward() {
        // 2027-03-14 02:30 does not exist in New York; the alarm rings at 03:30 EDT.
        val now = ZonedDateTime.of(2027, 3, 13, 12, 0, 0, 0, newYork)
        val next = AlarmMath.nextTrigger(2, 30, AlarmMath.ALL_DAYS, now)
        assertEquals(LocalDate.of(2027, 3, 14), next.toLocalDate())
        assertEquals(LocalTime.of(3, 30), next.toLocalTime())
        assertEquals(ZoneOffset.ofHours(-4), next.offset)
    }

    @Test
    fun fallBackOverlapUsesEarlierOffset() {
        // 2026-11-01 01:30 happens twice in New York; the first occurrence (EDT) is used.
        val now = ZonedDateTime.of(2026, 10, 31, 12, 0, 0, 0, newYork)
        val next = AlarmMath.nextTrigger(1, 30, AlarmMath.ALL_DAYS, now)
        assertEquals(LocalDate.of(2026, 11, 1), next.toLocalDate())
        assertEquals(ZoneOffset.ofHours(-4), next.offset)
        assertTrue(next.isAfter(now))
    }

    @Test
    fun wholeMinutesNeverNegative() {
        val now = ZonedDateTime.of(2026, 12, 19, 10, 0, 0, 0, riyadh)
        assertEquals(30L, AlarmMath.wholeMinutesUntil(now, now.plusMinutes(30).plusSeconds(45)))
        assertEquals(0L, AlarmMath.wholeMinutesUntil(now, now.minusMinutes(5)))
    }
}
