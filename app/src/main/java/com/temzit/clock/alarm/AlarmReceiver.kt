package com.temzit.clock.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.temzit.clock.data.Store
import com.temzit.clock.data.TimerMath
import com.temzit.clock.data.TimerMode
import com.temzit.clock.data.TimerState

/**
 * Receives AlarmManager fires for alarms and the timer, the pre-ring notification and its skip button.
 * Starts RingService in the foreground when something rings.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Scheduler.ACTION_FIRE -> {
                val id = intent.getIntExtra(Scheduler.EXTRA_ID, -1)
                val snooze = intent.getBooleanExtra(Scheduler.EXTRA_SNOOZE, false)
                val alarm = Store.alarm(context, id)
                // A snooze of an alarm deleted in the meantime does not ring.
                if (snooze && alarm == null) return
                if (!snooze) {
                    if (alarm == null || !alarm.enabled) return
                    // A fresh ring starts with all snoozes available again.
                    Store.setSnoozesUsed(context, 0)
                    Upcoming.cancel(context, id)
                    // Arm the next occurrence right away (repeating alarms), or switch a one-time alarm off.
                    if (alarm.daysMask == 0) {
                        Store.upsertAlarm(context, alarm.copy(enabled = false))
                        // Drop any copy armed again for tomorrow. "Delete after ring" is done when the
                        // ring ends (Store.finishRing), so a snooze of this alarm still works.
                        Scheduler.cancel(context, id)
                    } else {
                        Scheduler.schedule(context, alarm)
                    }
                }
                startRing(context, RingService.KIND_ALARM, id, snooze)
            }
            Scheduler.ACTION_TIMER -> {
                val t = Store.timer(context)
                if (t.mode != TimerMode.RUNNING) return
                // The timer is counted on the elapsed clock. If the system clock moved forward the
                // alarm fires early: arm it again for the time that is really left, and do not ring.
                val left = TimerMath.remaining(t, SystemClock.elapsedRealtime())
                if (left > 0L) {
                    Scheduler.scheduleTimer(context, t)
                    return
                }
                Store.saveTimer(context, TimerState())
                RunService.stop(context)
                // The member's own timer: stop what is playing before the ring takes over.
                MediaStop.onTimerEnd(context)
                startRing(context, RingService.KIND_TIMER, -1, false)
            }
            Upcoming.ACTION_PRE_RING -> {
                val id = intent.getIntExtra(Scheduler.EXTRA_ID, -1)
                val trigger = intent.getLongExtra(Upcoming.EXTRA_TRIGGER, 0L)
                val alarm = Store.alarm(context, id) ?: return
                if (!alarm.enabled || Store.skippedTrigger(context, id) == trigger) return
                Upcoming.show(context, alarm, trigger)
            }
            Upcoming.ACTION_SKIP -> {
                val id = intent.getIntExtra(Scheduler.EXTRA_ID, -1)
                val trigger = intent.getLongExtra(Upcoming.EXTRA_TRIGGER, 0L)
                Scheduler.skip(context, id, trigger)
            }
        }
    }

    private fun startRing(context: Context, kind: String, id: Int, snooze: Boolean) {
        val svc = Intent(context, RingService::class.java)
            .putExtra(RingService.EXTRA_KIND, kind)
            .putExtra(RingService.EXTRA_ID, id)
            .putExtra(Scheduler.EXTRA_SNOOZE, snooze)
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(svc) else context.startService(svc)
        } catch (e: Exception) {
            // Background start was refused: post a full-screen notification instead, which still opens the ring screen.
            RingService.postFallback(context, kind, id)
        }
    }
}
