package com.yousser.clock.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopwatchMathTest {
    private val bootWall = StopwatchMath.bootWall(wallMs = 1_000_000L, elapsedMs = 5_000L)

    private fun running(startedAtElapsed: Long, accumulated: Long = 0L) = StopwatchState(
        running = true,
        accumulatedMs = accumulated,
        startedAtElapsed = startedAtElapsed,
        bootWallAtStart = bootWall
    )

    @Test
    fun stoppedWatchShowsAccumulated() {
        assertEquals(4_000L, StopwatchMath.elapsed(StopwatchState(accumulatedMs = 4_000L), 99_999L, 99_999_999L))
    }

    @Test
    fun runningWatchAddsElapsedDelta() {
        val s = running(startedAtElapsed = 5_000L, accumulated = 2_000L)
        assertEquals(2_000L + 3_000L, StopwatchMath.elapsed(s, nowElapsed = 8_000L, nowWall = 1_003_000L))
    }

    @Test
    fun rebootInterruptsRunAndShowsSavedTime() {
        val s = running(startedAtElapsed = 5_000L, accumulated = 2_000L)
        // After a reboot elapsed time restarts near zero, while wall time moved on.
        val nowWall = 1_500_000L
        val nowElapsed = 200L
        assertTrue(StopwatchMath.interrupted(s, nowWall, nowElapsed))
        assertEquals(2_000L, StopwatchMath.elapsed(s, nowElapsed, nowWall))
    }

    @Test
    fun negativeDeltaNeverGoesBackwards() {
        val s = running(startedAtElapsed = 9_000L, accumulated = 1_000L)
        assertEquals(1_000L, StopwatchMath.elapsed(s, nowElapsed = 4_000L, nowWall = 1_000_000L))
    }

    @Test
    fun unknownBootMarkerIsNeverInterrupted() {
        val s = StopwatchState(running = true, startedAtElapsed = 5_000L, bootWallAtStart = 0L)
        assertFalse(StopwatchMath.interrupted(s, nowWall = 9_000_000_000L, nowElapsed = 1L))
    }
}
