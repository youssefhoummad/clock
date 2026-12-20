package com.yousser.clock.alarm

import com.yousser.clock.data.Alarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class NextRingTest {
    private val riyadh = ZoneId.of("Asia/Riyadh")
    private val now = ZonedDateTime.of(2026, 12, 19, 6, 0, 0, 0, riyadh)

    @Test
    fun withoutASkipItIsTheNextTrigger() {
        val next = AlarmMath.nextRing(7, 0, AlarmMath.ALL_DAYS, 0L, now)
        assertEquals(LocalDate.of(2026, 12, 19), next.toLocalDate())
    }

    @Test
    fun aSkippedOccurrenceIsPassedOver() {
        val skipped = AlarmMath.nextTrigger(7, 0, AlarmMath.ALL_DAYS, now).toInstant().toEpochMilli()
        val next = AlarmMath.nextRing(7, 0, AlarmMath.ALL_DAYS, skipped, now)
        assertEquals(LocalDate.of(2026, 12, 20), next.toLocalDate())
    }

    @Test
    fun aSkipOfAnEarlierDayDoesNotMoveTheRing() {
        val yesterday = now.minusDays(1).withHour(7).toInstant().toEpochMilli()
        val next = AlarmMath.nextRing(7, 0, AlarmMath.ALL_DAYS, yesterday, now)
        assertEquals(LocalDate.of(2026, 12, 19), next.toLocalDate())
    }

    @Test
    fun onlyOneTimeAlarmsDeleteThemselves() {
        assertTrue(Alarm(id = 1, hour = 7, minute = 0, daysMask = 0, deleteAfterRing = true).deletesAfterRing)
        assertFalse(Alarm(id = 1, hour = 7, minute = 0, daysMask = 0, deleteAfterRing = false).deletesAfterRing)
        assertFalse(Alarm(id = 1, hour = 7, minute = 0, daysMask = AlarmMath.ALL_DAYS, deleteAfterRing = true).deletesAfterRing)
    }
}
