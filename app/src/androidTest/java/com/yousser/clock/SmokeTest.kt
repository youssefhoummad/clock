package com.yousser.clock

import android.content.Context
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.yousser.clock.data.Alarm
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
    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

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
        val rang = device.wait(Until.hasObject(By.textContains(ctx.getString(R.string.ring_alarm_ringing))), 150_000L)
        assertTrue("Alarm did not ring within 150 seconds", rang)
        device.pressBack()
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
        val rang = device.wait(Until.hasObject(By.textContains(ctx.getString(R.string.ring_timer_finished))), 40_000L)
        assertTrue("Timer did not ring within 40 seconds", rang)
        device.pressBack()
        Scheduler.cancelTimer(ctx)
        Store.saveTimer(ctx, TimerState())
    }
}
