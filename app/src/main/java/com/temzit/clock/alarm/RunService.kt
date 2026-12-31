package com.temzit.clock.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.temzit.clock.R
import com.temzit.clock.data.StopwatchMath
import com.temzit.clock.data.Store
import com.temzit.clock.data.TimerMath
import com.temzit.clock.data.TimerMode
import com.temzit.clock.data.TimerState
import com.temzit.clock.util.Fmt

/**
 * The ongoing notification of a live timer or stopwatch: it shows the time and keeps counting while
 * the app is closed, and its two buttons pause or stop the run without opening the app.
 *
 * The run itself is not held here: the timer is still the AlarmManager alarm and the stopwatch is
 * still the saved state on the elapsed clock. This service only draws that state once a second, so
 * a killed service loses nothing but the notification, which the next start puts back.
 */
class RunService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var kind = KIND_TIMER

    private val tick = object : Runnable {
        override fun run() {
            val text = timeText() ?: run { stopSelf(); return }
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(text))
            handler.postDelayed(this, 1_000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_PAUSE_TIMER -> {
                val t = Store.timer(this)
                if (t.mode == TimerMode.RUNNING) {
                    val left = TimerMath.remaining(t, SystemClock.elapsedRealtime())
                    Scheduler.cancelTimer(this)
                    Store.saveTimer(this, TimerState(mode = TimerMode.PAUSED, remainingMs = left))
                }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CANCEL_TIMER -> {
                Scheduler.cancelTimer(this)
                Store.saveTimer(this, TimerState())
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_STOPWATCH -> {
                val s = Store.stopwatch(this)
                if (s.running) {
                    val exact = StopwatchMath.elapsed(s, SystemClock.elapsedRealtime())
                    Store.saveStopwatch(this, s.copy(running = false, accumulatedMs = exact))
                }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESET_STOPWATCH -> {
                Store.saveStopwatch(this, com.temzit.clock.data.StopwatchState())
                stopSelf()
                return START_NOT_STICKY
            }
        }
        kind = intent?.getStringExtra(EXTRA_KIND) ?: KIND_TIMER
        createChannel(this)
        if (timeText() == null) { stopSelf(); return START_NOT_STICKY }
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, build(timeText() ?: ""),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            )
        } catch (e: Exception) {
            // A phone that refuses the foreground service still gets the notification once.
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(timeText() ?: ""))
        }
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 1_000L)
        return START_NOT_STICKY
    }

    /** The line the notification shows, or null when there is no live run to show. */
    private fun timeText(): String? = when (kind) {
        KIND_STOPWATCH -> {
            val s = Store.stopwatch(this)
            if (s.running) Fmt.stopwatch(StopwatchMath.elapsed(s, SystemClock.elapsedRealtime())) else null
        }
        else -> {
            val t = Store.timer(this)
            if (t.mode == TimerMode.RUNNING) {
                val left = TimerMath.remaining(t, SystemClock.elapsedRealtime())
                if (left > 0L) Fmt.hms((left + 999) / 1000) else null
            } else {
                null
            }
        }
    }

    private fun action(action: String): PendingIntent = PendingIntent.getService(
        this, action.hashCode(), Intent(this, RunService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun build(text: String) = RemoteViews(packageName, R.layout.notification_run).let { v ->
        v.setTextViewText(
            R.id.run_title,
            getString(if (kind == KIND_STOPWATCH) R.string.run_stopwatch_title else R.string.run_timer_title)
        )
        v.setTextViewText(R.id.run_time, text)
        v.setOnClickPendingIntent(
            R.id.run_pause,
            action(if (kind == KIND_STOPWATCH) ACTION_PAUSE_STOPWATCH else ACTION_PAUSE_TIMER)
        )
        v.setOnClickPendingIntent(
            R.id.run_stop,
            action(if (kind == KIND_STOPWATCH) ACTION_RESET_STOPWATCH else ACTION_CANCEL_TIMER)
        )
        v.setContentDescription(
            R.id.run_pause,
            getString(if (kind == KIND_STOPWATCH) R.string.run_pause else R.string.run_pause)
        )
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(if (kind == KIND_STOPWATCH) R.string.run_stopwatch_title else R.string.run_timer_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(v)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "run"
        const val KIND_TIMER = "timer"
        const val KIND_STOPWATCH = "stopwatch"
        const val EXTRA_KIND = "run_kind"
        const val ACTION_STOP = "com.temzit.clock.action.RUN_STOP"
        const val ACTION_PAUSE_TIMER = "com.temzit.clock.action.RUN_PAUSE_TIMER"
        const val ACTION_CANCEL_TIMER = "com.temzit.clock.action.RUN_CANCEL_TIMER"
        const val ACTION_PAUSE_STOPWATCH = "com.temzit.clock.action.RUN_PAUSE_STOPWATCH"
        const val ACTION_RESET_STOPWATCH = "com.temzit.clock.action.RUN_RESET_STOPWATCH"
        private const val NOTIFICATION_ID = 78

        fun createChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.channel_run_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.channel_run_description)
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }

        /** Shows or refreshes the notification for a run that is live now. */
        fun start(context: Context, kind: String) {
            val intent = Intent(context, RunService::class.java).putExtra(EXTRA_KIND, kind)
            try {
                context.startForegroundService(intent)
            } catch (e: Exception) {
                // Nothing to show, or the phone refused: the run itself is unaffected.
            }
        }

        /** Takes the notification away when the run is no longer live. */
        fun stop(context: Context) {
            context.stopService(Intent(context, RunService::class.java))
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
    }
}
