package com.yousser.clock.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.yousser.clock.ui.MainActivity
import com.yousser.clock.data.Alarm
import com.yousser.clock.data.Store
import com.yousser.clock.data.TimerMath
import com.yousser.clock.data.TimerMode
import com.yousser.clock.data.TimerState
import java.time.ZonedDateTime

/**
 * Arms alarms with AlarmManager.setAlarmClock, which fires exactly and does not need
 * the exact-alarm permission. Each alarm has its own PendingIntent (request code = id).
 */
object Scheduler {
    const val ACTION_FIRE = "com.yousser.clock.action.FIRE"
    const val ACTION_TIMER = "com.yousser.clock.action.TIMER"
    const val EXTRA_ID = "alarm_id"
    const val EXTRA_SNOOZE = "snooze"
    private const val SNOOZE_REQUEST_OFFSET = 1_000_000
    private const val TIMER_REQUEST = 2_000_000
    private const val PRE_RING_REQUEST_OFFSET = 3_000_000

    private fun alarmManager(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    /** Request code of the snooze PendingIntent for an alarm. */
    fun snoozeRequestCode(id: Int): Int = SNOOZE_REQUEST_OFFSET + id

    /** Every request code an alarm can own: its ring, its snooze and its pre-ring notification. */
    fun pendingRequestCodes(id: Int): List<Int> =
        listOf(id, snoozeRequestCode(id), PRE_RING_REQUEST_OFFSET + id)

    private fun fireIntent(ctx: Context, id: Int, snooze: Boolean): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .setAction(ACTION_FIRE)
            .putExtra(EXTRA_ID, id)
            .putExtra(EXTRA_SNOOZE, snooze)
        val request = if (snooze) snoozeRequestCode(id) else id
        return PendingIntent.getBroadcast(
            ctx, request, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun showIntent(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun nextTrigger(alarm: Alarm, now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime =
        AlarmMath.nextTrigger(alarm.hour, alarm.minute, alarm.daysMask, now)

    /** The next ring of [alarm], with an occurrence skipped from the pre-ring notification passed over. */
    fun nextRing(ctx: Context, alarm: Alarm, now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime =
        AlarmMath.nextRing(alarm.hour, alarm.minute, alarm.daysMask, Store.skippedTrigger(ctx, alarm.id), now)

    private fun preRingIntent(ctx: Context, id: Int, triggerMs: Long): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .setAction(Upcoming.ACTION_PRE_RING)
            .putExtra(EXTRA_ID, id)
            .putExtra(Upcoming.EXTRA_TRIGGER, triggerMs)
        return PendingIntent.getBroadcast(
            ctx, PRE_RING_REQUEST_OFFSET + id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(ctx: Context, alarm: Alarm) {
        cancelPreRing(ctx, alarm.id)
        if (!alarm.enabled) {
            cancel(ctx, alarm.id)
            return
        }
        // A skipped occurrence is passed over: the next one after it rings instead.
        val at = nextRing(ctx, alarm).toInstant().toEpochMilli()
        alarmManager(ctx).setAlarmClock(
            AlarmManager.AlarmClockInfo(at, showIntent(ctx)),
            fireIntent(ctx, alarm.id, snooze = false)
        )
        if (Store.preRingOn(ctx)) {
            AlarmMath.preRingAt(at, System.currentTimeMillis())?.let { preAt ->
                try {
                    alarmManager(ctx).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, preAt, preRingIntent(ctx, alarm.id, at))
                } catch (e: SecurityException) {
                    alarmManager(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, preAt, preRingIntent(ctx, alarm.id, at))
                }
            }
        }
    }

    /** Cancels the alarm, its pre-ring notification and a pending snooze of it. */
    fun cancel(ctx: Context, id: Int) {
        cancelPreRing(ctx, id)
        alarmManager(ctx).cancel(fireIntent(ctx, id, snooze = false))
        alarmManager(ctx).cancel(fireIntent(ctx, id, snooze = true))
    }

    private fun cancelPreRing(ctx: Context, id: Int) {
        alarmManager(ctx).cancel(preRingIntent(ctx, id, 0L))
        Upcoming.cancel(ctx, id)
    }

    /**
     * The member tapped skip on the pre-ring notification. A repeating alarm passes over this
     * occurrence; a one-time alarm is switched off.
     */
    fun skip(ctx: Context, id: Int, triggerMs: Long) {
        Upcoming.cancel(ctx, id)
        val alarm = Store.alarm(ctx, id) ?: return
        if (alarm.daysMask == 0) {
            Store.upsertAlarm(ctx, alarm.copy(enabled = false))
            cancel(ctx, id)
        } else {
            Store.setSkippedTrigger(ctx, id, triggerMs)
            schedule(ctx, alarm)
        }
    }

    fun rescheduleAll(ctx: Context) {
        Store.alarms(ctx).forEach { schedule(ctx, it) }
    }

    /** The soonest enabled alarm, as epoch millis, or null when none is enabled. */
    fun soonestAlarm(ctx: Context): ZonedDateTime? =
        Store.alarms(ctx).filter { it.enabled }.map { nextRing(ctx, it) }.minOrNull()

    fun snooze(ctx: Context, id: Int, minutes: Int) {
        Upcoming.cancel(ctx, id)
        val at = System.currentTimeMillis() + minutes * 60_000L
        alarmManager(ctx).setAlarmClock(
            AlarmManager.AlarmClockInfo(at, showIntent(ctx)),
            fireIntent(ctx, id, snooze = true)
        )
    }

    private fun timerIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_TIMER)
        return PendingIntent.getBroadcast(
            ctx, TIMER_REQUEST, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Arms the timer for the time it has left. AlarmManager counts in wall time, so the deadline is
     * converted from the elapsed clock at the moment of arming; the timer itself keeps running on
     * elapsed time, and AlarmReceiver re-arms it if the system clock moves forward.
     */
    fun scheduleTimer(ctx: Context, t: TimerState) {
        val at = TimerMath.endWall(t, System.currentTimeMillis(), SystemClock.elapsedRealtime())
        alarmManager(ctx).setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(ctx)), timerIntent(ctx))
    }

    fun cancelTimer(ctx: Context) {
        alarmManager(ctx).cancel(timerIntent(ctx))
    }

    /** After a reboot the timer alarm is gone; re-arm it when the timer is still running. */
    fun rearmTimer(ctx: Context, t: TimerState) {
        val left = TimerMath.remaining(t, SystemClock.elapsedRealtime())
        if (t.mode == TimerMode.RUNNING && left > 0L) {
            scheduleTimer(ctx, t)
        }
    }
}
