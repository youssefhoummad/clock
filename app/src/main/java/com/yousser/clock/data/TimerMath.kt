package com.yousser.clock.data

/**
 * Timer arithmetic without Android classes, so it can be unit tested.
 *
 * A running timer is measured with elapsedRealtime(), which counts from the boot and cannot be
 * changed from the system clock screen: moving the clock neither shortens nor lengthens a timer.
 * The wall deadline is only a recovery reference for a reboot, which stops the elapsed clock.
 */
object TimerMath {

    /** Time left now. Counts elapsed time only, so a clock change cannot move it. */
    fun remaining(t: TimerState, nowElapsed: Long): Long =
        if (t.mode != TimerMode.RUNNING) t.remainingMs else (t.endAtElapsed - nowElapsed).coerceAtLeast(0L)

    /**
     * The wall time a running timer ends at. Only AlarmManager needs it: it counts in wall time, so
     * the deadline is converted from the elapsed clock every time the ring is armed.
     */
    fun endWall(t: TimerState, nowWall: Long, nowElapsed: Long): Long = nowWall + remaining(t, nowElapsed)

    /**
     * The same timer after a reboot. elapsedRealtime() starts again from zero, so the deadline is
     * rebuilt from the wall deadline, the only value that survives a reboot.
     */
    fun afterReboot(t: TimerState, nowWall: Long, nowElapsed: Long): TimerState =
        if (t.mode != TimerMode.RUNNING) {
            t
        } else {
            t.copy(endAtElapsed = nowElapsed + (t.endAtWall - nowWall).coerceAtLeast(0L))
        }
}
