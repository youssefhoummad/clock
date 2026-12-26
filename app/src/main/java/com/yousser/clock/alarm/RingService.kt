package com.yousser.clock.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.yousser.clock.R
import com.yousser.clock.data.Store
import com.yousser.clock.ui.MainActivity
import com.yousser.clock.util.Fmt
import java.util.Date

/**
 * Plays the ringtone and vibrates while an alarm or timer rings. Runs in the foreground so the
 * sound keeps playing when the app is closed. Stops itself after the silence delay in settings.
 */
class RingService : Service() {
    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    private var ringKind = KIND_ALARM
    private var ringId = -1
    private val autoStop = Runnable {
        // Silenced after the delay: the ring is over, so a "delete after ring" alarm goes now.
        finishRing(this, ringKind, ringId)
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                // Used by the ring screen: it handles snooze and delete-after-ring itself.
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DISMISS -> {
                // The stop button of the notification.
                finishRing(
                    this,
                    intent.getStringExtra(EXTRA_KIND) ?: ringKind,
                    intent.getIntExtra(EXTRA_ID, ringId)
                )
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_MUTE -> {
                handler.removeCallbacks(riseRunnable)
                player?.setVolume(0f, 0f)
                return START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                // The snooze button of the notification, doing what the ring screen's does.
                snoozeFromNotification(
                    intent.getStringExtra(EXTRA_KIND) ?: ringKind,
                    intent.getIntExtra(EXTRA_ID, ringId)
                )
                return START_NOT_STICKY
            }
        }
        val kind = intent?.getStringExtra(EXTRA_KIND) ?: KIND_ALARM
        val id = intent?.getIntExtra(EXTRA_ID, -1) ?: -1
        ringKind = kind
        ringId = id

        // While the member is inside another app the alarm arrives as a notification with stop and
        // snooze, the way he asked for. The ring screen is opened only for the locked or screen-off
        // case, by the notification's full-screen intent.
        val inUse = deviceInUse()
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, buildNotification(kind, id, inApp = inUse),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            )
        } catch (e: Exception) {
            // The system refused a foreground service: a full-screen notification with sound takes over.
            postFallback(this, kind, id)
            stopSelf()
            return START_NOT_STICKY
        }

        ringing = true
        // Start the sound only once per ring; a snooze or repeat restarts it.
        startSound(kind, id)
        startVibration(kind, id)
        if (player == null) {
            // No tone could play at all: a notification with the system alarm sound takes over.
            postFallback(this, kind, id)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!inUse) {
            // The full-screen intent is the only thing opening the ring screen here, and a phone may
            // refuse it. Unless the ring screen reports that it is really up, the notification keeps
            // the stop and snooze buttons so the alarm can still be answered from the lock screen.
            handler.removeCallbacks(refusedCheck)
            handler.postDelayed(refusedCheck, SCREEN_CHECK_MS)
        }

        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, Store.silenceMinutes(this) * 60_000L)
        return START_NOT_STICKY
    }

    /** The ring screen never came to the front: the notification carries stop and snooze instead. */
    private val refusedCheck = Runnable {
        if (RingLauncher.screenShown) return@Runnable
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(ringKind, ringId, inApp = true))
    }

    private fun ringUri(kind: String, id: Int): Uri {
        if (kind == KIND_ALARM) {
            if (id >= 0) Store.alarm(this, id)?.ringtone?.let { return Uri.parse(it) }
            Store.alarmRingtone(this)?.let { return Uri.parse(it) }
        } else {
            Store.timerRingtone(this)?.let { return Uri.parse(it) }
        }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    }

    private var riseStep = 0
    private val riseRunnable = object : Runnable {
        override fun run() {
            val p = player ?: return
            val target = Store.ringVolumePercent(this@RingService) / 100f
            val v = AlarmMath.risingVolume(riseStep, RISE_STEPS, target)
            p.setVolume(v, v)
            if (riseStep < RISE_STEPS) {
                riseStep++
                handler.postDelayed(this, RISE_STEP_MS)
            }
        }
    }

    /**
     * Starts the looping tone. The chosen tone comes first; if it cannot be opened (for example a
     * file that was removed), the system alarm tone and then the system ringtone are tried.
     */
    private fun startSound(kind: String, id: Int) {
        stopSound()
        requestFocus()
        val candidates = listOf<Uri?>(
            ringUri(kind, id),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ).filterNotNull().distinct()
        for (uri in candidates) {
            val mp = openPlayer(uri) ?: continue
            player = mp
            handler.removeCallbacks(riseRunnable)
            riseStep = 0
            if (Store.risingVolumeOn(this)) {
                riseRunnable.run()
            } else {
                val v = Store.ringVolumePercent(this) / 100f
                mp.setVolume(v, v)
            }
            return
        }
        abandonFocus()
    }

    /** Returns a started player for [uri], or null (the player is released again). */
    private fun openPlayer(uri: Uri): MediaPlayer? {
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(ALARM_ATTRIBUTES)
            // Keeps the processor awake while the tone plays (WAKE_LOCK is declared in the manifest).
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setDataSource(this, uri)
            mp.isLooping = true
            mp.prepare()
            mp.start()
            mp
        } catch (e: Exception) {
            mp.release()
            null
        }
    }

    /** Other audio pauses while the alarm rings instead of playing on top of it. */
    private fun requestFocus() {
        val am = getSystemService(AudioManager::class.java) ?: return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(ALARM_ATTRIBUTES)
            .build()
        am.requestAudioFocus(request)
        focusRequest = request
    }

    private fun abandonFocus() {
        focusRequest?.let { getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private fun vibrator(): Vibrator =
        if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

    private fun startVibration(kind: String, id: Int) {
        if (!Store.vibrateOn(this)) return
        val vibrate = if (kind == KIND_ALARM && id >= 0) Store.alarm(this, id)?.vibrate ?: true else true
        if (!vibrate) return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0)
        // Marked as an alarm vibration, so Do Not Disturb and the touch-vibration setting do not mute it.
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator().vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator().vibrate(effect, ALARM_ATTRIBUTES)
        }
    }

    private fun stopSound() {
        handler.removeCallbacks(riseRunnable)
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        player?.release()
        player = null
        abandonFocus()
    }

    /** True while the member is looking at the phone, with no lock screen in the way. */
    private fun deviceInUse(): Boolean {
        val power = getSystemService(PowerManager::class.java)
        val keyguard = getSystemService(android.app.KeyguardManager::class.java)
        return power?.isInteractive == true && keyguard?.isKeyguardLocked != true
    }

    private fun buildNotification(
        kind: String,
        id: Int,
        inApp: Boolean = false
    ): Notification {
        val openIntent = Intent(this, RingActivity::class.java)
            .putExtra(EXTRA_KIND, kind)
            .putExtra(EXTRA_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(
            this, NOTIFICATION_ID, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, RingService::class.java)
                .setAction(ACTION_DISMISS)
                .putExtra(EXTRA_KIND, kind)
                .putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = if (kind == KIND_ALARM && id >= 0) Store.alarm(this, id) else null
        // The member's own name for the alarm, so the card says which alarm is ringing.
        val title = alarm?.label?.takeIf { it.isNotEmpty() }
            ?: getString(if (kind == KIND_TIMER) R.string.ring_timer_finished else R.string.ring_alarm_ringing)
        val muted = alarmStreamMuted(this)

        if (inApp) {
            // While he is inside another app: a heads-up card with the alarm's name and time and two
            // round buttons, stop first. Same colours as the ring screen's own buttons.
            val time = if (alarm != null) Fmt.two(alarm.hour) + ":" + Fmt.two(alarm.minute) else Fmt.clock(Date())
            val snoozeAllowed = kind == KIND_ALARM && id >= 0 &&
                AlarmMath.snoozeAllowed(Store.snoozesUsed(this), Store.snoozeLimit(this))
            val snooze = PendingIntent.getService(
                this, 2,
                Intent(this, RingService::class.java)
                    .setAction(ACTION_SNOOZE)
                    .putExtra(EXTRA_KIND, kind)
                    .putExtra(EXTRA_ID, id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            // The heads-up only has room for the short card; the shade shows the tall one.
            fun card(layout: Int) = RemoteViews(packageName, layout).apply {
                setTextViewText(R.id.ring_name, title)
                setTextViewText(R.id.ring_time, time)
                setTextViewText(
                    R.id.ring_note,
                    getString(if (muted) R.string.ring_volume_zero else R.string.ring_note)
                )
                setViewVisibility(R.id.ring_note, if (muted) android.view.View.VISIBLE else android.view.View.GONE)
                setViewVisibility(R.id.ring_snooze, if (snoozeAllowed) android.view.View.VISIBLE else android.view.View.GONE)
                setOnClickPendingIntent(R.id.ring_stop, stop)
                setOnClickPendingIntent(R.id.ring_snooze, snooze)
            }
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(time)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(
                    if (Store.lockScreenOn(this)) NotificationCompat.VISIBILITY_PUBLIC
                    else NotificationCompat.VISIBILITY_PRIVATE
                )
                .setOngoing(true)
                .setContentIntent(open)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(card(R.layout.notification_ring_compact))
                .setCustomBigContentView(card(R.layout.notification_ring))
                .build()
        }

        // Locked or screen off: the full-screen intent opens the ring screen, and this notification
        // stands behind it on the lock screen.
        val text = getString(if (muted) R.string.ring_volume_zero else R.string.ring_tap_to_stop)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(
                if (Store.lockScreenOn(this)) NotificationCompat.VISIBILITY_PUBLIC
                else NotificationCompat.VISIBILITY_PRIVATE
            )
            .setOngoing(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(0, getString(R.string.stop), stop)
            .build()
    }

    /** The snooze button of the notification: the same as the ring screen's snooze. */
    private fun snoozeFromNotification(kind: String, id: Int) {
        if (kind == KIND_ALARM && id >= 0 &&
            AlarmMath.snoozeAllowed(Store.snoozesUsed(this), Store.snoozeLimit(this))
        ) {
            Store.setSnoozesUsed(this, Store.snoozesUsed(this) + 1)
            Scheduler.snooze(this, id, Store.snoozeMinutes(this))
        }
        cancelRingNotifications(this)
        stopSelf()
    }

    override fun onDestroy() {
        ringing = false
        handler.removeCallbacks(autoStop)
        handler.removeCallbacks(refusedCheck)
        stopSound()
        vibrator().cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "ring"
        /** Used while the app opens the ring screen itself, so no banner covers the alarm screen. */
        const val CHANNEL_QUIET = "ring_screen"
        /** Channel for the fallback notification; it carries the system alarm sound. */
        const val CHANNEL_FALLBACK = "ring_fallback"
        /** Stop from the ring screen (snooze or stop): only stops the service. */
        const val ACTION_STOP = "com.yousser.clock.action.STOP_RING"
        /** Stop from the notification button: stops and finishes the ring. */
        const val ACTION_DISMISS = "com.yousser.clock.action.DISMISS_RING"
        /** Snooze from the notification button. */
        const val ACTION_SNOOZE = "com.yousser.clock.action.SNOOZE_RING"
        const val ACTION_MUTE = "com.yousser.clock.action.MUTE_RING"
        private const val RISE_STEPS = 10
        private const val RISE_STEP_MS = 3_000L
        /** How long the ring screen is given to come up before the notification takes over. */
        private const val SCREEN_CHECK_MS = 3_000L
        const val EXTRA_KIND = "kind"
        const val EXTRA_ID = "ring_id"
        const val KIND_ALARM = "alarm"
        const val KIND_TIMER = "timer"
        /** True while a ring is playing. The ring screen closes itself when the ring is over. */
        @Volatile var ringing: Boolean = false
            private set
        const val NOTIFICATION_ID = 77
        /** The fallback has its own id: the foreground notification (77) is removed when the service stops. */
        const val FALLBACK_NOTIFICATION_ID = 79

        private val ALARM_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        /**
         * True when the alarm stream is at zero. The ringtone then plays silently, so the ring screen
         * and the ring notification say so instead of leaving a silent alarm unexplained.
         */
        fun alarmStreamMuted(context: Context): Boolean =
            context.getSystemService(AudioManager::class.java)?.getStreamVolume(AudioManager.STREAM_ALARM) == 0

        /** A ring is over without a snooze: a one-time "delete after ring" alarm is removed. */
        fun finishRing(context: Context, kind: String, id: Int) {
            if (kind == KIND_ALARM && id >= 0) Store.finishRing(context, id)
        }

        /** Removes the ring notification and the fallback notification. */
        fun cancelRingNotifications(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.cancel(NOTIFICATION_ID)
            nm.cancel(FALLBACK_NOTIFICATION_ID)
        }

        /** Creates the notification channels. Call once when the app starts. */
        fun createChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.channel_ring_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.channel_ring_description)
                    setSound(null, null)
                    enableVibration(false)
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_QUIET,
                    context.getString(R.string.channel_quiet_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.channel_quiet_description)
                    setSound(null, null)
                    enableVibration(false)
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_FALLBACK,
                    context.getString(R.string.channel_fallback_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.channel_fallback_description)
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), ALARM_ATTRIBUTES)
                    enableVibration(true)
                }
            )
        }

        /** A timer that ended while its alarm was lost: a quiet notice that opens the app. */
        fun postTimerEnded(context: Context) {
            val open = PendingIntent.getActivity(
                context, NOTIFICATION_ID + 1, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, CHANNEL_FALLBACK)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.ring_timer_finished))
                .setContentText(context.getString(R.string.timer_finished_body))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID + 1, n)
        }

        /**
         * Used when a ring cannot play in the foreground service: a full-screen notification with
         * the system alarm sound, repeated until it is dismissed or the silence delay passes.
         */
        fun postFallback(context: Context, kind: String, id: Int) {
            val openIntent = Intent(context, RingActivity::class.java)
                .putExtra(EXTRA_KIND, kind)
                .putExtra(EXTRA_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(
                context, NOTIFICATION_ID, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val b = NotificationCompat.Builder(context, CHANNEL_FALLBACK)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(
                    context.getString(
                        if (kind == KIND_TIMER) R.string.ring_timer_finished else R.string.ring_alarm_ringing
                    )
                )
                .setContentText(
                    context.getString(
                        if (alarmStreamMuted(context)) R.string.ring_volume_zero else R.string.ring_tap_to_stop
                    )
                )
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setTimeoutAfter(Store.silenceMinutes(context) * 60_000L)
            val n = b.build()
            // Keeps repeating the channel's sound, as an alarm should, until the notification goes.
            n.flags = n.flags or Notification.FLAG_INSISTENT
            context.getSystemService(NotificationManager::class.java).notify(FALLBACK_NOTIFICATION_ID, n)
        }
    }
}
