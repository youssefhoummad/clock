package com.yousser.clock.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yousser.clock.R
import com.yousser.clock.data.Store
import com.yousser.clock.data.StopwatchMath
import com.yousser.clock.data.StopwatchState
import com.yousser.clock.util.Fmt
import kotlinx.coroutines.delay

@Composable
fun StopwatchTab(onMenu: () -> Unit) {
    val ctx = LocalContext.current
    var st by remember {
        mutableStateOf(
            Store.stopwatch(ctx).let { saved ->
                if (StopwatchMath.interrupted(saved, System.currentTimeMillis(), SystemClock.elapsedRealtime())) {
                    // The device rebooted during the run: keep the time saved before it started, stopped.
                    StopwatchState(running = false, accumulatedMs = saved.accumulatedMs, laps = saved.laps)
                        .also { Store.saveStopwatch(ctx, it) }
                } else {
                    saved
                }
            }
        )
    }
    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var nowWall by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val started = rememberStarted()
    // Redraws only while running and visible. The run itself keeps going in the background: it is
    // computed from elapsedRealtime, not counted by this loop.
    LaunchedEffect(st.running, started) {
        while (st.running && started) {
            nowElapsed = SystemClock.elapsedRealtime()
            nowWall = System.currentTimeMillis()
            delay(31)
        }
        nowElapsed = SystemClock.elapsedRealtime()
        nowWall = System.currentTimeMillis()
    }

    val elapsed = StopwatchMath.elapsed(st, nowElapsed, nowWall)

    fun save(s: StopwatchState) {
        Store.saveStopwatch(ctx, s)
        st = s
    }

    Column(Modifier.fillMaxSize()) {
        Header(stringResource(R.string.tab_stopwatch), onMenu) {}
        Text(
            text = Fmt.stopwatch(elapsed),
            modifier = Modifier.fillMaxWidth().padding(top = 56.dp, bottom = 36.dp),
            fontSize = 64.sp,
            fontWeight = FontWeight.Light,
            textAlign = TextAlign.Center,
            color = Ink
        )

        // Laps, newest first. Each row shows the split since the previous lap and the total.
        val laps = st.laps
        val lapsNewestFirst = remember(laps) { laps.reversed() }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp)
        ) {
            itemsIndexed(lapsNewestFirst) { index, total ->
                val number = laps.size - index
                val prev = laps.getOrNull(laps.size - index - 2) ?: 0L
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.stopwatch_lap_number, number), fontSize = 17.sp, color = Muted)
                    Spacer(Modifier.weight(1f))
                    Text(Fmt.stopwatch(total - prev), fontSize = 17.sp, color = Ink)
                    Spacer(Modifier.width(24.dp))
                    Text(Fmt.stopwatch(total), fontSize = 17.sp, color = Muted)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (st.running) {
                // The time is read at the tap: the value drawn on screen can be a frame old.
                RoundButton(onClick = {
                    val exact = StopwatchMath.elapsed(st, SystemClock.elapsedRealtime(), System.currentTimeMillis())
                    save(st.copy(laps = st.laps + exact))
                }, description = stringResource(R.string.stopwatch_lap)) {
                    Text(stringResource(R.string.stopwatch_lap), fontSize = 15.sp, color = Ink)
                }
                PillButton(onClick = {
                    val exact = StopwatchMath.elapsed(st, SystemClock.elapsedRealtime(), System.currentTimeMillis())
                    save(StopwatchState(running = false, accumulatedMs = exact, laps = st.laps))
                }, description = stringResource(R.string.stopwatch_pause)) { Glyph("pause", Blue, Modifier.size(28.dp)) }
            } else {
                if (elapsed > 0L) {
                    RoundButton(
                        onClick = { save(StopwatchState()) },
                        description = stringResource(R.string.stopwatch_reset)
                    ) {
                        Text(stringResource(R.string.stopwatch_reset), fontSize = 15.sp, color = Ink)
                    }
                } else {
                    Spacer(Modifier.size(64.dp))
                }
                PillButton(onClick = {
                    val nowE = SystemClock.elapsedRealtime()
                    val nowW = System.currentTimeMillis()
                    save(
                        st.copy(
                            running = true,
                            startedAtElapsed = nowE,
                            bootWallAtStart = StopwatchMath.bootWall(nowW, nowE)
                        )
                    )
                }, description = stringResource(R.string.stopwatch_start)) { Glyph("play", Blue, Modifier.size(28.dp)) }
                // No trailing spacer: the row holds two fixed slots in every state, so the wide
                // button keeps the same left edge whether the secondary button says لفة, إعادة or
                // nothing at all. A third slot here would slide it towards the middle.
            }
        }
    }
}
