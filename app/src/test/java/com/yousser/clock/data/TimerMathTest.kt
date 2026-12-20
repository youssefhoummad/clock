package com.yousser.clock.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The timer counts real elapsed time, so changing the system clock neither advances nor delays it.
 * These tests move the wall clock and keep the elapsed clock honest.
 */
class TimerMathTest {
    private val bootWall = 1_000_000L
    private fun wall(elapsed: Long) = bootWall + elapsed

    private fun running(endAtElapsed: Long) = TimerState(
        mode = TimerMode.RUNNING,
        endAtElapsed = endAtElapsed,
        remainingMs = 0L,
        endAtWall = wall(endAtElapsed)
    )

    @Test
    fun remainingCountsElapsedTime() {
        val t = running(endAtElapsed = 60_000L)
        assertEquals(60_000L, TimerMath.remaining(t, 0L))
        assertEquals(10_000L, TimerMath.remaining(t, 50_000L))
    }

    @Test
    fun clockMovedForwardDoesNotShortenTheTimer() {
        val t = running(endAtElapsed = 60_000L)
        // The member moves the system clock one hour ahead; elapsed time stays at 10 seconds.
        assertEquals(50_000L, TimerMath.remaining(t, 10_000L))
    }

    @Test
    fun clockMovedBackwardDoesNotLengthenTheTimer() {
        val t = running(endAtElapsed = 60_000L)
        assertEquals(50_000L, TimerMath.remaining(t, 10_000L))
    }

    @Test
    fun remainingNeverGoesBelowZero() {
        val t = running(endAtElapsed = 60_000L)
        assertEquals(0L, TimerMath.remaining(t, 90_000L))
    }

    @Test
    fun pausedTimerKeepsItsSavedRemaining() {
        val t = TimerState(mode = TimerMode.PAUSED, remainingMs = 42_000L)
        assertEquals(42_000L, TimerMath.remaining(t, 5_000L))
    }

    @Test
    fun endWallIsTheDeadlineAlarmManagerGets() {
        val t = running(endAtElapsed = 60_000L)
        assertEquals(wall(60_000L), TimerMath.endWall(t, wall(20_000L), 20_000L))
        // A clock moved forward changes the wall deadline that is armed, not the time left.
        assertEquals(
            wall(20_000L) + 3_600_000L + 40_000L,
            TimerMath.endWall(t, wall(20_000L) + 3_600_000L, 20_000L)
        )
    }

    @Test
    fun afterRebootTheDeadlineIsRebuiltFromTheWallOne() {
        val t = running(endAtElapsed = 60_000L)
        // Rebooted: the elapsed clock starts again at zero, and the wall clock says 30 of the 60
        // seconds had passed, so 30 seconds are left.
        val rebuilt = TimerMath.afterReboot(t, wall(30_000L), 5_000L)
        assertEquals(30_000L, TimerMath.remaining(rebuilt, 5_000L))
    }

    @Test
    fun afterRebootPastTheDeadlineLeavesNothing() {
        val t = running(endAtElapsed = 60_000L)
        val rebuilt = TimerMath.afterReboot(t, wall(600_000L), 3_000L)
        assertEquals(0L, TimerMath.remaining(rebuilt, 3_000L))
    }
}
