package com.yousser.clock.alarm

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import android.view.WindowManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yousser.clock.R
import com.yousser.clock.data.Store
import com.yousser.clock.util.Fmt
import kotlinx.coroutines.delay
import java.util.Date

/** Full-screen ring screen shown over the lock screen. */
class RingActivity : ComponentActivity() {
    // State, so a second ring that arrives while this screen is open (onNewIntent) updates it.
    private var kind by mutableStateOf(RingService.KIND_ALARM)
    private var alarmId by mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyLockScreenFlags()
        // An alarm must not go dark after the screen timeout while it is still ringing.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // A stray back gesture must not hide a ringing alarm: the screen has its own stop button.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {}
        })
        readIntent(intent)
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    RingScreen(
                        kind = kind,
                        alarmId = alarmId,
                        snoozeLeft = snoozeLeft(),
                        onSnooze = { snooze() },
                        onDismiss = { dismiss() },
                        onRingOver = { finish() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The ring screen is really on the screen: the ring service stops waiting for it.
        RingLauncher.noteScreenShown()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(i: Intent) {
        kind = i.getStringExtra(RingService.EXTRA_KIND) ?: RingService.KIND_ALARM
        alarmId = i.getIntExtra(RingService.EXTRA_ID, -1)
    }

    private fun applyLockScreenFlags() {
        // The screen wakes for every alarm, whatever the lock-screen setting says: a dozing phone
        // must not swallow the ring. The setting decides only whether the ring screen may appear over
        // the lock screen, so with it off the screen wakes to the keyguard and the ring shows after
        // he unlocks.
        val lock = Store.lockScreenOn(this)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(lock)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
            if (lock) {
                @Suppress("DEPRECATION")
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
        }
    }

    private fun snoozeLeft(): Boolean =
        kind == RingService.KIND_ALARM && alarmId >= 0 &&
            AlarmMath.snoozeAllowed(Store.snoozesUsed(this), Store.snoozeLimit(this))

    /** Volume keys do what the member chose in extra alarm settings while the ring screen is up. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            when (Store.volumeKeyAction(this)) {
                Store.VOLUME_SNOOZE -> { snooze(); return true }
                Store.VOLUME_STOP -> { dismiss(); return true }
                Store.VOLUME_MUTE -> {
                    startService(Intent(this, RingService::class.java).setAction(RingService.ACTION_MUTE))
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun stopService() {
        startService(Intent(this, RingService::class.java).setAction(RingService.ACTION_STOP))
        RingService.cancelRingNotifications(this)
    }

    private fun dismiss() {
        // Repeating alarms stay on; the next trigger is already armed.
        stopService()
        // The ring is over (no snooze): a one-time "delete after ring" alarm is removed now.
        RingService.finishRing(this, kind, alarmId)
        finish()
    }

    private fun snooze() {
        if (snoozeLeft()) {
            Store.setSnoozesUsed(this, Store.snoozesUsed(this) + 1)
            Scheduler.snooze(this, alarmId, Store.snoozeMinutes(this))
        }
        stopService()
        finish()
    }
}

@Composable
private fun RingScreen(
    kind: String,
    alarmId: Int,
    snoozeLeft: Boolean,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
    onRingOver: () -> Unit
) {
    val ctx = LocalContext.current
    val alarm = remember(alarmId) { Store.alarm(ctx, alarmId) }
    // The clock on the ring screen keeps ticking while the alarm rings.
    var now by remember { mutableStateOf(Date()) }
    // Re-read every second, so the warning goes away as soon as the member raises the volume.
    var muted by remember { mutableStateOf(RingService.alarmStreamMuted(ctx)) }
    // The ring stops by itself after the silence delay: the screen must not stay up showing a ring
    // that is no longer sounding.
    var wasRinging by remember { mutableStateOf(RingService.ringing) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            muted = RingService.alarmStreamMuted(ctx)
            if (RingService.ringing) {
                wasRinging = true
            } else if (wasRinging) {
                onRingOver()
                return@LaunchedEffect
            }
            delay(1000L - System.currentTimeMillis() % 1000L)
        }
    }
    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF1E1F24)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(
                        if (kind == RingService.KIND_TIMER) R.string.ring_timer_finished else R.string.ring_alarm_ringing
                    ),
                    color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium
                )
                Text(
                    text = Fmt.clock(now),
                    color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Light
                )
                val label = alarm?.label.orEmpty()
                if (label.isNotEmpty()) {
                    Text(text = label, color = Color(0xFFBDBDBD), fontSize = 18.sp)
                }
                // A ring the member cannot hear must say why, instead of looking like a broken alarm.
                if (muted) {
                    Text(
                        text = stringResource(R.string.ring_volume_zero),
                        color = Color(0xFFFFB4AB),
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 14.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (kind == RingService.KIND_ALARM && snoozeLeft) {
                    Button(
                        onClick = onSnooze,
                        modifier = Modifier.weight(1f).height(64.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A3D46))
                    ) {
                        Text(
                            stringResource(R.string.ring_snooze_for, Fmt.minutesPhrase(ctx.resources, Store.snoozeMinutes(ctx).toLong())),
                            fontSize = 18.sp
                        )
                    }
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(64.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2F7DF6))
                ) { Text(stringResource(R.string.stop), fontSize = 18.sp) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
