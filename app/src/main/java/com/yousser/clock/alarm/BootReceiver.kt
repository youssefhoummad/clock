package com.yousser.clock.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yousser.clock.data.Store
import com.yousser.clock.data.TimerMode
import com.yousser.clock.data.TimerState

/** AlarmManager alarms are cleared on reboot, so arm them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val restarted = action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!restarted && action != Intent.ACTION_TIME_CHANGED && action != Intent.ACTION_TIMEZONE_CHANGED) return

        Scheduler.rescheduleAll(context)
        val saved = Store.timer(context)
        if (saved.mode != TimerMode.RUNNING) return
        if (saved.endAtWall > System.currentTimeMillis()) {
            Scheduler.scheduleTimer(context, saved.endAtWall)
        } else if (restarted) {
            // The timer ended while its alarm was lost (reboot or update): say so once.
            Store.saveTimer(context, TimerState())
            RingService.postTimerEnded(context)
        }
        // Otherwise only the clock changed: the alarm that is still armed rings the timer by itself.
    }
}
