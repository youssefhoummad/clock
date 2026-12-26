package com.yousser.clock

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.yousser.clock.data.Alarm
import com.yousser.clock.alarm.RingService
import com.yousser.clock.alarm.Scheduler
import com.yousser.clock.data.Store
import com.yousser.clock.data.TimerMode
import com.yousser.clock.data.TimerState
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

/** Emulator smoke test: an alarm one minute ahead rings, and a 5 second timer rings. */
class SmokeTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * The ring is up when the service is playing it and its notification is posted. While the member
     * is inside another app the alarm is a card, not a screen, so the ring is not looked for on screen.
     */
    private fun waitForRing(limitMs: Long): Boolean {
        val end = SystemClock.elapsedRealtime() + limitMs
        while (SystemClock.elapsedRealtime() < end) {
            val posted = ctx.getSystemService(NotificationManager::class.java)
                .activeNotifications.any { it.id == RingService.NOTIFICATION_ID }
            if (RingService.ringing && posted) return true
            Thread.sleep(500L)
        }
        return false
    }

    private fun stopRing() {
        ctx.startService(
            Intent(ctx, RingService::class.java).setAction(RingService.ACTION_DISMISS)
        )
    }

    @Test
    fun alarmRingsOneMinuteAhead() {
        val target = ZonedDateTime.now().plusMinutes(1)
        val alarm = Alarm(
            id = 9001,
            hour = target.hour,
            minute = target.minute,
            enabled = true,
            daysMask = 0,
            label = "اختبار"
        )
        Store.upsertAlarm(ctx, alarm)
        Scheduler.schedule(ctx, alarm)
        val rang = waitForRing(150_000L)
        assertTrue("Alarm did not ring within 150 seconds", rang)
        stopRing()
        Scheduler.cancel(ctx, alarm.id)
        Store.deleteAlarm(ctx, alarm.id)
    }

    @Test
    fun fiveSecondTimerRings() {
        // Five seconds, counted on the elapsed clock like the app does.
        val nowW = System.currentTimeMillis()
        val nowE = SystemClock.elapsedRealtime()
        val state = TimerState(
            mode = TimerMode.RUNNING,
            endAtElapsed = nowE + 5_000L,
            remainingMs = 0L,
            endAtWall = nowW + 5_000L
        )
        Store.saveTimer(ctx, state)
        Scheduler.scheduleTimer(ctx, state)
        val rang = waitForRing(40_000L)
        assertTrue("Timer did not ring within 40 seconds", rang)
        stopRing()
        Scheduler.cancelTimer(ctx)
        Store.saveTimer(ctx, TimerState())
    }
}
