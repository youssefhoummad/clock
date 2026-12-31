package com.yousser.clock.data

/**
 * Stopwatch arithmetic without Android classes, so it can be unit tested.
 *
 * The run is measured only with elapsedRealtime(), which counts from the boot and cannot be moved
 * from the system clock screen: changing the time of day neither stops the run nor changes what it
 * shows. That clock restarts from zero at every boot, so a run whose start lies ahead of the elapsed
 * clock can only have been cut by a reboot.
 */
object StopwatchMath {

    /** True when the run was going before a reboot. Only the elapsed clock can tell. */
    fun interrupted(s: StopwatchState, nowElapsed: Long): Boolean =
        s.running && s.startedAtElapsed > 0L && nowElapsed < s.startedAtElapsed

    /**
     * Time to show now. A run cut by a reboot, or one whose start was never recorded, shows the time
     * saved before it started instead of a wrong number.
     */
    fun elapsed(s: StopwatchState, nowElapsed: Long): Long {
        if (!s.running) return s.accumulatedMs
        if (s.startedAtElapsed <= 0L || nowElapsed < s.startedAtElapsed) return s.accumulatedMs
        return s.accumulatedMs + (nowElapsed - s.startedAtElapsed)
    }
}
