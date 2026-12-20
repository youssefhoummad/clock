package com.yousser.clock.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewLogicTest {
    private val minute = 60_000L

    @Test
    fun snoozeStopsAtLimit() {
        assertTrue(AlarmMath.snoozeAllowed(used = 0, limit = 3))
        assertTrue(AlarmMath.snoozeAllowed(used = 2, limit = 3))
        assertFalse(AlarmMath.snoozeAllowed(used = 3, limit = 3))
        assertFalse(AlarmMath.snoozeAllowed(used = 4, limit = 3))
    }

    @Test
    fun oneSnoozeLimitAllowsOnlyOne() {
        assertTrue(AlarmMath.snoozeAllowed(0, 1))
        assertFalse(AlarmMath.snoozeAllowed(1, 1))
    }

    @Test
    fun preRingIsTenMinutesBeforeTrigger() {
        val trigger = 10_000 * minute
        assertEquals(trigger - 10 * minute, AlarmMath.preRingAt(trigger, nowMs = 0L))
    }

    @Test
    fun preRingIsSkippedWhenAlreadyPast() {
        val trigger = 10_000 * minute
        // Less than ten minutes to go: the notification would be late.
        assertNull(AlarmMath.preRingAt(trigger, nowMs = trigger - 5 * minute))
        // Exactly at the lead time is not in the future either.
        assertNull(AlarmMath.preRingAt(trigger, nowMs = trigger - 10 * minute))
    }

    @Test
    fun preRingLeadCanBeChanged() {
        val trigger = 100 * minute
        assertEquals(trigger - 3 * minute, AlarmMath.preRingAt(trigger, 0L, leadMinutes = 3))
    }

    @Test
    fun skipOnlyMatchesThatOccurrence() {
        val trigger = 500 * minute
        assertTrue(AlarmMath.isSkipped(trigger, trigger))
        assertFalse(AlarmMath.isSkipped(trigger, trigger + 24 * 60 * minute))
        assertFalse(AlarmMath.isSkipped(0L, 0L))
    }

    @Test
    fun risingVolumeStartsQuietAndEndsAtTarget() {
        assertEquals(0.1f, AlarmMath.risingVolume(0, 10, 1f), 0.0001f)
        assertEquals(1f, AlarmMath.risingVolume(10, 10, 1f), 0.0001f)
        assertEquals(0.5f, AlarmMath.risingVolume(10, 10, 0.5f), 0.0001f)
        assertTrue(AlarmMath.risingVolume(5, 10, 1f) in 0.1f..1f)
    }
}
