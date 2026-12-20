package com.yousser.clock.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.yousser.clock.R
import com.yousser.clock.data.Alarm
import com.yousser.clock.data.Store
import com.yousser.clock.ui.MainActivity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The "ring soon" notification posted a few minutes before an alarm, with a skip button. */
object Upcoming {
    /** A new id: the importance of an existing channel cannot be lowered from code. */
    const val CHANNEL_ID = "upcoming_quiet"
    private const val OLD_CHANNEL_ID = "upcoming"
    const val ACTION_PRE_RING = "com.yousser.clock.action.PRE_RING"
    const val ACTION_SKIP = "com.yousser.clock.action.SKIP"
    const val EXTRA_TRIGGER = "trigger"
    private const val NOTIFICATION_BASE = 5_000

    fun notificationId(alarmId: Int): Int = NOTIFICATION_BASE + alarmId

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL_ID)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    ctx.getString(R.string.channel_upcoming_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = ctx.getString(R.string.channel_upcoming_description) }
            )
        }
    }

    fun show(ctx: Context, alarm: Alarm, triggerMs: Long) {
        ensureChannel(ctx)
        val time = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
            .format(Instant.ofEpochMilli(triggerMs).atZone(ZoneId.systemDefault()))
        val skip = PendingIntent.getBroadcast(
            ctx,
            notificationId(alarm.id) + 1,
            Intent(ctx, AlarmReceiver::class.java)
                .setAction(ACTION_SKIP)
                .putExtra(Scheduler.EXTRA_ID, alarm.id)
                .putExtra(EXTRA_TRIGGER, triggerMs),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            ctx, notificationId(alarm.id), Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(ctx.getString(R.string.upcoming_title, time))
            .setContentText(
                alarm.label.ifEmpty { ctx.getString(R.string.upcoming_in, AlarmMath.PRE_RING_MINUTES) }
            )
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(
                if (Store.lockScreenOn(ctx)) NotificationCompat.VISIBILITY_PUBLIC
                else NotificationCompat.VISIBILITY_PRIVATE
            )
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, ctx.getString(R.string.skip), skip)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(notificationId(alarm.id), n)
    }

    fun cancel(ctx: Context, alarmId: Int) {
        ctx.getSystemService(NotificationManager::class.java).cancel(notificationId(alarmId))
    }
}
