package com.yousser.clock.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopwatchMathTest {
    private fun running(startedAtElapsed: Long, accumulated: Long = 0L) = StopwatchState(
        running = true,
        accumulatedMs = accumulated,
        startedAtElapsed = startedAtElapsed
    )

    @Test
    fun stoppedWatchShowsAccumulated() {
        assertEquals(4_000L, StopwatchMath.elapsed(StopwatchState(accumulatedMs = 4_000L), 99_999L))
    }

    @Test
    fun runningWatchAddsElapsedDelta() {
        val s = running(startedAtElapsed = 5_000L, accumulated = 2_000L)
        assertEquals(2_000L + 3_000L, StopwatchMath.elapsed(s, nowElapsed = 8_000L))
    }

    @Test
    fun rebootInterruptsRunAndShowsSavedTime() {
        val s = running(startedAtElapsed = 5_000L, accumulated = 2_000L)
        // After a reboot the elapsed clock restarts near zero, so the start is ahead of it.
        assertTrue(StopwatchMath.interrupted(s, nowElapsed = 200L))
        assertEquals(2_000L, StopwatchMath.elapsed(s, nowElapsed = 200L))
    }

    @Test
    fun negativeDeltaNeverGoesBackwards() {
        val s = running(startedAtElapsed = 9_000L, accumulated = 1_000L)
        assertEquals(1_000L, StopwatchMath.elapsed(s, nowElapsed = 4_000L))
    }

    /**
     * The old code compared a wall-clock marker and stopped the run when the time of day moved by
     * more than five seconds, so setting the clock (or a network correction) silently froze a run.
     * The wall clock is no longer an input, so a run cannot be cut by it.
     */
    @Test
    fun changingTheTimeOfDayCannotStopTheRun() {
        val s = running(startedAtElapsed = 5_000L, accumulated = 0L)
        assertFalse(StopwatchMath.interrupted(s, nowElapsed = 65_000L))
        assertEquals(60_000L, StopwatchMath.elapsed(s, nowElapsed = 65_000L))
    }

    @Test
    fun unknownStartIsNeverInterruptedAndShowsAccumulated() {
        val s = StopwatchState(running = true, startedAtElapsed = 0L, accumulatedMs = 700L)
        assertFalse(StopwatchMath.interrupted(s, nowElapsed = 1L))
        assertEquals(700L, StopwatchMath.elapsed(s, nowElapsed = 1L))
    }
}
