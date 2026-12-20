package com.yousser.clock.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TickThrottleTest {

    @Test
    fun firstTickAlwaysPlays() {
        val t = TickThrottle()
        assertTrue(t.allow(0L))
    }

    @Test
    fun ticksCloserThanTheGapAreDropped() {
        val t = TickThrottle(25L)
        assertTrue(t.allow(1_000L))
        assertFalse(t.allow(1_010L))
        assertFalse(t.allow(1_024L))
    }

    @Test
    fun tickAtTheGapBoundaryPlays() {
        val t = TickThrottle(25L)
        assertTrue(t.allow(1_000L))
        assertTrue(t.allow(1_025L))
    }

    @Test
    fun droppedTicksDoNotMoveTheWindow() {
        val t = TickThrottle(25L)
        assertTrue(t.allow(0L))
        assertFalse(t.allow(10L))
        assertFalse(t.allow(20L))
        // 25 ms after the last accepted tick, not after the dropped ones.
        assertTrue(t.allow(25L))
    }

    @Test
    fun fastDragGivesAboutOneTickPerGap() {
        val t = TickThrottle(25L)
        var played = 0
        for (ms in 0L..500L step 5L) if (t.allow(ms)) played++
        assertEquals(21, played)
    }
}
