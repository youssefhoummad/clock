package com.yousser.clock.ui

import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yousser.clock.data.Store
import com.yousser.clock.data.TimerMode
import com.yousser.clock.data.TimerState
import com.yousser.clock.alarm.Scheduler
import com.yousser.clock.util.Fmt
import kotlinx.coroutines.delay

@Composable
fun TimerTab(onMenu: () -> Unit) {
    val ctx = LocalContext.current
    var t by remember { mutableStateOf(Store.timer(ctx)) }
    var recents by remember { mutableStateOf(Store.recentTimers(ctx)) }
    var hours by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(5) }
    var seconds by remember { mutableIntStateOf(0) }
    var nowWall by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Tick while running; reload from the store shortly after the end so a ring that cleared the state is picked up.
    val started = rememberStarted()
    LaunchedEffect(t.mode, t.endAtWall, started) {
        // Back from the background: read the state again, since the ring may have cleared it. Not
        // timerSnapshot(): that one would reset a timer whose alarm has not fired yet.
        if (started) t = Store.timer(ctx)
        while (started && t.mode == TimerMode.RUNNING) {
            nowWall = System.currentTimeMillis()
            if (nowWall >= t.endAtWall) {
                delay(1000)
                t = Store.timer(ctx)
            } else {
                delay(200)
            }
        }
        nowWall = System.currentTimeMillis()
    }

    val selectedMs = (hours * 3600L + minutes * 60L + seconds) * 1000L

    fun save(s: TimerState) {
        Store.saveTimer(ctx, s)
        t = s
    }

    fun pick(ms: Long) {
        val total = ms / 1000
        hours = (total / 3600).toInt().coerceIn(0, 23)
        minutes = ((total % 3600) / 60).toInt()
        seconds = (total % 60).toInt()
    }

    Column(Modifier.fillMaxSize()) {
        Header("المؤقت", onMenu) {}

        if (t.mode == TimerMode.RUNNING || t.mode == TimerMode.PAUSED) {
            val remainingMs = if (t.mode == TimerMode.RUNNING) {
                (t.endAtWall - nowWall).coerceAtLeast(0L)
            } else t.remainingMs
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
                    text = if (t.mode == TimerMode.PAUSED) "متوقف مؤقتاً" else "يعمل المؤقت",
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
                }, description = "إلغاء المؤقت") { Glyph("close", Ink, Modifier.size(22.dp)) }
                if (t.mode == TimerMode.RUNNING) {
                    PillButton(onClick = {
                        val rem = (t.endAtWall - System.currentTimeMillis()).coerceAtLeast(0L)
                        Scheduler.cancelTimer(ctx)
                        save(TimerState(TimerMode.PAUSED, 0L, rem))
                    }, description = "إيقاف مؤقت") { Glyph("pause", Blue, Modifier.size(28.dp)) }
                } else {
                    PillButton(onClick = {
                        val end = System.currentTimeMillis() + t.remainingMs
                        save(TimerState(TimerMode.RUNNING, end, 0L))
                        Scheduler.scheduleTimer(ctx, end)
                    }, description = "متابعة") { Glyph("play", Blue, Modifier.size(28.dp)) }
                }
                Spacer(Modifier.size(64.dp))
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
                    Text("ساعات", modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = Muted, fontSize = 14.sp)
                    Text("دقائق", modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = Muted, fontSize = 14.sp)
                    Text("ثوانٍ", modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = Muted, fontSize = 14.sp)
                }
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
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .background(
                                            if (selected) Blue else CardBg,
                                            RoundedCornerShape(22.dp)
                                        )
                                        .clickable { pick(ms) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = Fmt.hms(ms / 1000),
                                        fontSize = 17.sp,
                                        color = if (selected) Color.White else Ink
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
                    val end = System.currentTimeMillis() + selectedMs
                    Store.addRecentTimer(ctx, selectedMs)
                    recents = Store.recentTimers(ctx)
                    save(TimerState(TimerMode.RUNNING, end, 0L))
                    Scheduler.scheduleTimer(ctx, end)
                }, description = "بدء المؤقت") { Glyph("play", Blue, Modifier.size(28.dp)) }
            }
        }
    }
}
