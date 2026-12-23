package com.yousser.clock.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.yousser.clock.data.Store
import com.yousser.clock.data.TimerMath
import com.yousser.clock.data.TimerMode
import com.yousser.clock.data.TimerState

/** AlarmManager alarms are cleared on reboot, so arm them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        // A real reboot restarts the elapsed clock; an app update does not, so the timer deadline
        // must only be rebuilt from the wall clock after a reboot (see TimerMath.afterReboot).
        val rebooted = action == Intent.ACTION_LOCKED_BOOT_COMPLETED || action == Intent.ACTION_BOOT_COMPLETED
        val restarted = rebooted || action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!restarted && action != Intent.ACTION_TIME_CHANGED && action != Intent.ACTION_TIMEZONE_CHANGED) return

        Scheduler.rescheduleAll(context)
        var saved = Store.timer(context)
        if (saved.mode != TimerMode.RUNNING) return
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        if (rebooted) {
            // A reboot stopped the elapsed clock, so the deadline is rebuilt from the wall one.
            saved = TimerMath.afterReboot(saved, nowWall, nowElapsed)
            Store.saveTimer(context, saved)
        }
        if (TimerMath.remaining(saved, nowElapsed) > 0L) {
            // Re-armed from the elapsed clock, so a clock change does not move it.
            Scheduler.scheduleTimer(context, saved)
        } else if (restarted) {
            // The timer ended while its alarm was lost (reboot or update): say so once.
            Store.saveTimer(context, TimerState())
            RingService.postTimerEnded(context)
        }
        // Otherwise only the clock changed: the alarm that is still armed rings the timer by itself.
    }
}
