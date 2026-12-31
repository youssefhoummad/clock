package com.temzit.clock.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.temzit.clock.R
import com.temzit.clock.data.Store
import com.temzit.clock.data.TimerMath
import com.temzit.clock.data.TimerMode
import com.temzit.clock.data.TimerState
import com.temzit.clock.alarm.Scheduler
import com.temzit.clock.alarm.RunService
import com.temzit.clock.util.Fmt
import kotlinx.coroutines.delay

@Composable
fun TimerTab(onMenu: () -> Unit) {
    val ctx = LocalContext.current
    var t by remember { mutableStateOf(Store.timer(ctx)) }
    var recents by remember { mutableStateOf(Store.recentTimers(ctx)) }
    var hours by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(5) }
    var seconds by remember { mutableIntStateOf(0) }
    // The timer runs on the elapsed clock, which the system clock cannot move (see TimerMath).
    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    // Pause whatever is playing when the timer ends (a timer is often set to stop a podcast or a track).
    var stopMedia by remember { mutableStateOf(Store.stopMediaOnTimerEnd(ctx)) }

    // Tick while running; reload from the store shortly after the end so a ring that cleared the state is picked up.
    val started = rememberStarted()
    LaunchedEffect(t.mode, t.endAtElapsed, t.endAtWall, started) {
        // Back from the background: read the state again, since the ring may have cleared it. The
        // state is not reset here: a timer whose alarm has not fired yet must keep running.
        if (started) {
            t = Store.timer(ctx)
            if (t.mode == TimerMode.RUNNING) RunService.start(ctx, RunService.KIND_TIMER)
        }
        while (started && t.mode == TimerMode.RUNNING) {
            nowElapsed = SystemClock.elapsedRealtime()
            if (TimerMath.remaining(t, nowElapsed) <= 0L) {
                delay(1000)
                t = Store.timer(ctx)
            } else {
                delay(200)
            }
        }
        nowElapsed = SystemClock.elapsedRealtime()
    }

    val selectedMs = (hours * 3600L + minutes * 60L + seconds) * 1000L

    fun save(s: TimerState) {
        Store.saveTimer(ctx, s)
        t = s
    }

    /** Starts (or resumes) a run of [ms], counted from the elapsed clock, and arms its ring. */
    fun run(ms: Long) {
        val nowE = SystemClock.elapsedRealtime()
        val nowW = System.currentTimeMillis()
        val state = TimerState(
            mode = TimerMode.RUNNING,
            endAtElapsed = nowE + ms,
            remainingMs = 0L,
            endAtWall = nowW + ms
        )
        save(state)
        Scheduler.scheduleTimer(ctx, state)
        RunService.start(ctx, RunService.KIND_TIMER)
    }

    fun pick(ms: Long) {
        val total = ms / 1000
        hours = (total / 3600).toInt().coerceIn(0, 23)
        minutes = ((total % 3600) / 60).toInt()
        seconds = (total % 60).toInt()
    }

    Column(Modifier.fillMaxSize()) {
        Header(stringResource(R.string.tab_timer), onMenu) {}

        if (t.mode == TimerMode.RUNNING || t.mode == TimerMode.PAUSED) {
            val remainingMs = TimerMath.remaining(t, nowElapsed)
            val shown = (remainingMs + 999) / 1000
            Column(
                Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = Fmt.hms(shown),
                    fontSize = 72.sp,
                    fontWeight = FontWeight.Light,
                    color = Ink
                )
                Text(
                    text = stringResource(
                        if (t.mode == TimerMode.PAUSED) R.string.timer_paused else R.string.timer_running
                    ),
                    fontSize = 16.sp,
                    color = Muted
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoundButton(onClick = {
                    Scheduler.cancelTimer(ctx)
                    save(TimerState())
                    RunService.stop(ctx)
                }, description = stringResource(R.string.timer_cancel)) { Glyph("close", Ink, Modifier.size(22.dp)) }
                if (t.mode == TimerMode.RUNNING) {
                    PillButton(onClick = {
                        val left = TimerMath.remaining(t, SystemClock.elapsedRealtime())
                        Scheduler.cancelTimer(ctx)
                        save(TimerState(mode = TimerMode.PAUSED, remainingMs = left))
                        RunService.stop(ctx)
                    }, description = stringResource(R.string.stopwatch_pause)) { Glyph("pause", Blue, Modifier.size(28.dp)) }
                } else {
                    PillButton(onClick = {
                        run(t.remainingMs)
                    }, description = stringResource(R.string.timer_resume)) { Glyph("play", Blue, Modifier.size(28.dp)) }
                }
                Spacer(Modifier.size(64.dp))
            }
            StopMediaRow(stopMedia, bottomPadding = 8.dp) {
                stopMedia = it
                Store.setStopMediaOnTimerEnd(ctx, it)
            }
        } else {
            // Wheels run left to right: hours, minutes, seconds.
            Column(
                Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(horizontalArrangement = Arrangement.Center) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WheelPicker(
                                items = (0..23).map { Fmt.two(it) },
                                selected = hours,
                                onSelected = { hours = it },
                                modifier = Modifier.width(96.dp)
                            )
                            Text(":", fontSize = 36.sp, color = Ink, modifier = Modifier.padding(horizontal = 6.dp))
                            WheelPicker(
                                items = (0..59).map { Fmt.two(it) },
                                selected = minutes,
                                onSelected = { minutes = it },
                                modifier = Modifier.width(96.dp)
                            )
                            Text(":", fontSize = 36.sp, color = Ink, modifier = Modifier.padding(horizontal = 6.dp))
                            WheelPicker(
                                items = (0..59).map { Fmt.two(it) },
                                selected = seconds,
                                onSelected = { seconds = it },
                                modifier = Modifier.width(96.dp)
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 20.dp)) {
                    Text(
                        stringResource(R.string.timer_hours),
                        modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = Muted, fontSize = 14.sp
                    )
                    Text(
                        stringResource(R.string.timer_minutes),
                        modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = Muted, fontSize = 14.sp
                    )
                    Text(
                        stringResource(R.string.timer_seconds),
                        modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = Muted, fontSize = 14.sp
                    )
                }
            }

            StopMediaRow(stopMedia) {
                stopMedia = it
                Store.setStopMediaOnTimerEnd(ctx, it)
            }

            // Recent durations, three per row.
            val chips = recents.take(6)
            if (chips.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    chips.chunked(3).forEach { rowItems ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowItems.forEach { ms ->
                                val selected = ms == selectedMs
                                // A suggestion he used before: outlined when it matches the wheels, so
                                // the round start button stays the only filled blue control.
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .background(CardBg, RoundedCornerShape(22.dp))
                                        .then(
                                            if (selected) {
                                                Modifier.border(1.5.dp, Blue, RoundedCornerShape(22.dp))
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable { pick(ms) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = Fmt.hms(ms / 1000),
                                        fontSize = 17.sp,
                                        color = if (selected) Blue else Ink
                                    )
                                }
                            }
                            // Keep a short last row aligned to the grid.
                            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PillButton(onClick = {
                    if (selectedMs <= 0L) return@PillButton
                    Store.addRecentTimer(ctx, selectedMs)
                    recents = Store.recentTimers(ctx)
                    run(selectedMs)
                }, description = stringResource(R.string.timer_start)) { Glyph("play", Blue, Modifier.size(28.dp)) }
            }
        }
    }
}

/**
 * The switch that stops the media when the timer ends. It is shown in every timer state, so the
 * member always sees whether it is on, and it says in words what the switch does.
 */
@Composable
private fun StopMediaRow(
    on: Boolean,
    bottomPadding: Dp = 0.dp,
    onChange: (Boolean) -> Unit
) {
    val label = stringResource(R.string.timer_stop_media)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 10.dp)
            .padding(bottom = 10.dp + bottomPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp).clickable { onChange(!on) }) {
            Text(
                text = label,
                fontSize = 16.sp,
                color = Ink,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = stringResource(
                    if (on) R.string.timer_stop_media_on else R.string.timer_stop_media_off
                ),
                fontSize = 13.sp,
                color = if (on) Blue else Muted,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
        ClockSwitch(checked = on, onChange = onChange, description = label)
    }
}
