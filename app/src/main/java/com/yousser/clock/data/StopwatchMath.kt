package com.yousser.clock.data

import kotlin.math.abs

/**
 * Stopwatch arithmetic without Android classes, so it can be unit tested.
 *
 * elapsedRealtime() restarts from zero after a reboot, so a run that was going during a reboot
 * would show a wrong time. The boot marker (wall time minus elapsed time) stays the same while the
 * device runs; a change of more than [REBOOT_TOLERANCE_MS] means the device rebooted.
 */
object StopwatchMath {
    const val REBOOT_TOLERANCE_MS = 5_000L

    fun bootWall(wallMs: Long, elapsedMs: Long): Long = wallMs - elapsedMs

    /** True when a running stopwatch was started before a reboot. Unknown marker (0) is never interrupted. */
    fun interrupted(s: StopwatchState, nowWall: Long, nowElapsed: Long): Boolean {
        if (!s.running || s.bootWallAtStart == 0L) return false
        return abs(bootWall(nowWall, nowElapsed) - s.bootWallAtStart) > REBOOT_TOLERANCE_MS
    }

    /** Time to show now. An interrupted or impossible (negative) run shows the time saved before it started. */
    fun elapsed(s: StopwatchState, nowElapsed: Long, nowWall: Long): Long {
        if (!s.running) return s.accumulatedMs
        if (interrupted(s, nowWall, nowElapsed)) return s.accumulatedMs
        val delta = nowElapsed - s.startedAtElapsed
        return if (delta < 0) s.accumulatedMs else s.accumulatedMs + delta
    }
}
