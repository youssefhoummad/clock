package com.yousser.clock.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.os.UserManager
import org.json.JSONArray
import org.json.JSONObject

data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true,
    /** Bit 0 = Monday ... bit 6 = Sunday. 0 means a one-time alarm. */
    val daysMask: Int = 0,
    val ringtone: String? = null,
    val vibrate: Boolean = true,
    val deleteAfterRing: Boolean = false,
    val label: String = ""
) {
    /** Only one-time alarms can delete themselves; the switch is ignored for repeating ones. */
    val deletesAfterRing: Boolean get() = daysMask == 0 && deleteAfterRing

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("h", hour)
        .put("m", minute)
        .put("on", enabled)
        .put("days", daysMask)
        .put("ring", ringtone ?: "")
        .put("vib", vibrate)
        .put("del", deleteAfterRing)
        .put("label", label)

    companion object {
        fun fromJson(o: JSONObject) = Alarm(
            id = o.getInt("id"),
            hour = o.getInt("h"),
            minute = o.getInt("m"),
            enabled = o.optBoolean("on", true),
            daysMask = o.optInt("days", 0),
            ringtone = o.optString("ring", "").ifEmpty { null },
            vibrate = o.optBoolean("vib", true),
            deleteAfterRing = o.optBoolean("del", false),
            label = o.optString("label", "")
        )
    }
}

data class StopwatchState(
    val running: Boolean = false,
    val accumulatedMs: Long = 0L,
    /** SystemClock.elapsedRealtime() when the current run started. */
    val startedAtElapsed: Long = 0L,
    val laps: List<Long> = emptyList(),
    /** Wall time minus elapsed time at the start of the run (see StopwatchMath); 0 when unknown. */
    val bootWallAtStart: Long = 0L
)

enum class TimerMode { IDLE, RUNNING, PAUSED }

data class TimerState(
    val mode: TimerMode = TimerMode.IDLE,
    /**
     * SystemClock.elapsedRealtime() when a running timer ends. It counts from the boot, so changing
     * the system clock neither advances nor delays the timer (see TimerMath).
     */
    val endAtElapsed: Long = 0L,
    val remainingMs: Long = 0L,
    /** Wall deadline recorded at the start; the only reference that survives a reboot (see TimerMath). */
    val endAtWall: Long = 0L
)

object Store {
    private const val PREFS = "clock_store"
    const val DEFAULT_SILENCE_MINUTES = 10
    const val DEFAULT_SNOOZE_MINUTES = 10
    const val DEFAULT_SNOOZE_LIMIT = 3
    const val VOLUME_SNOOZE = "snooze"
    const val VOLUME_STOP = "stop"
    const val VOLUME_MUTE = "mute"
    const val VOLUME_NONE = "none"
    val SILENCE_CHOICES = listOf(1, 5, 10, 15, 20, 25, 30)
    val SNOOZE_CHOICES = listOf(5, 10, 15, 20, 25, 30)
    val SNOOZE_LIMIT_CHOICES = listOf(1, 2, 3, 5, 10)
    private val DEFAULT_CITIES = listOf("Asia/Riyadh", "Africa/Casablanca")

    @Volatile private var migrated = false

    /**
     * The settings live in device-protected storage so alarms can be re-armed after a reboot even
     * before the member unlocks the phone for the first time. Data from older versions (stored in
     * credential-protected storage) is moved over the first time the phone is unlocked.
     */
    private fun prefs(ctx: Context): SharedPreferences {
        val app = ctx.applicationContext
        val device = app.createDeviceProtectedStorageContext()
        if (!migrated && app.getSystemService(UserManager::class.java)?.isUserUnlocked == true) {
            device.moveSharedPreferencesFrom(app, PREFS)
            migrated = true
        }
        return device.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    // ---- alarms ----

    /** Result of reading the stored alarm list. [damaged] is true when some entries could not be read. */
    data class AlarmRead(val alarms: List<Alarm>, val damaged: Boolean)

    /**
     * Reads the alarm list from its stored JSON. A broken entry is skipped and the others are kept,
     * so one bad entry never wipes the whole list.
     */
    fun parseAlarms(raw: String?): AlarmRead {
        if (raw == null) return AlarmRead(emptyList(), false)
        val arr = try {
            JSONArray(raw)
        } catch (e: Exception) {
            return AlarmRead(emptyList(), true)
        }
        var damaged = false
        val list = ArrayList<Alarm>(arr.length())
        for (i in 0 until arr.length()) {
            try {
                list.add(Alarm.fromJson(arr.getJSONObject(i)))
            } catch (e: Exception) {
                damaged = true
            }
        }
        return AlarmRead(list, damaged)
    }

    fun alarms(ctx: Context): List<Alarm> {
        val raw = prefs(ctx).getString("alarms", null) ?: return emptyList()
        val read = parseAlarms(raw)
        if (read.damaged) {
            // Keep the original text so nothing is lost when the list is saved again.
            prefs(ctx).edit().putString("alarms_backup", raw).apply()
        }
        return read.alarms
    }

    fun saveAlarms(ctx: Context, list: List<Alarm>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(ctx).edit().putString("alarms", arr.toString()).apply()
    }

    fun alarm(ctx: Context, id: Int): Alarm? = alarms(ctx).firstOrNull { it.id == id }

    fun upsertAlarm(ctx: Context, alarm: Alarm) {
        val list = alarms(ctx).filter { it.id != alarm.id } + alarm
        saveAlarms(ctx, list.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id })))
    }

    fun deleteAlarm(ctx: Context, id: Int) {
        saveAlarms(ctx, alarms(ctx).filter { it.id != id })
        prefs(ctx).edit().remove("skip_$id").apply()
    }

    /**
     * Called when a ring is over without a snooze (stopped, or silenced after the delay): a
     * one-time alarm marked "delete after ring" is removed now. It is kept while ringing so its
     * tone, vibration and label are still known, and so a snooze still has an alarm to ring.
     */
    fun finishRing(ctx: Context, id: Int) {
        val a = alarm(ctx, id) ?: return
        if (a.deletesAfterRing && !a.enabled) deleteAlarm(ctx, id)
    }

    fun newAlarmId(ctx: Context): Int {
        val p = prefs(ctx)
        val id = p.getInt("next_alarm_id", 1)
        p.edit().putInt("next_alarm_id", id + 1).apply()
        return id
    }

    // ---- world clock ----

    fun cities(ctx: Context): List<String> {
        val raw = prefs(ctx).getString("cities", null) ?: return DEFAULT_CITIES
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (e: Exception) {
            DEFAULT_CITIES
        }
    }

    fun saveCities(ctx: Context, zones: List<String>) {
        val arr = JSONArray()
        zones.forEach { arr.put(it) }
        prefs(ctx).edit().putString("cities", arr.toString()).apply()
    }

    // ---- stopwatch ----

    fun stopwatch(ctx: Context): StopwatchState {
        val raw = prefs(ctx).getString("stopwatch", null) ?: return StopwatchState()
        return try {
            val o = JSONObject(raw)
            val laps = o.optJSONArray("laps")
            val list = if (laps == null) emptyList() else (0 until laps.length()).map { laps.getLong(it) }
            StopwatchState(
                running = o.optBoolean("running", false),
                accumulatedMs = o.optLong("acc", 0L),
                startedAtElapsed = o.optLong("start", 0L),
                laps = list,
                bootWallAtStart = o.optLong("boot", 0L)
            )
        } catch (e: Exception) {
            StopwatchState()
        }
    }

    fun saveStopwatch(ctx: Context, s: StopwatchState) {
        val laps = JSONArray()
        s.laps.forEach { laps.put(it) }
        val o = JSONObject()
            .put("running", s.running)
            .put("acc", s.accumulatedMs)
            .put("start", s.startedAtElapsed)
            .put("boot", s.bootWallAtStart)
            .put("laps", laps)
        prefs(ctx).edit().putString("stopwatch", o.toString()).apply()
    }

    // ---- timer ----

    fun timer(ctx: Context): TimerState {
        val raw = prefs(ctx).getString("timer", null) ?: return TimerState()
        return try {
            val o = JSONObject(raw)
            val mode = TimerMode.valueOf(o.optString("mode", "IDLE"))
            val endAtWall = o.optLong("end", 0L)
            val endAtElapsed = o.optLong("endElapsed", 0L)
            // A timer saved by an older version has only the wall deadline: turn it into an elapsed one.
            val older = endAtElapsed == 0L && mode == TimerMode.RUNNING && endAtWall > 0L
            TimerState(
                mode = mode,
                endAtElapsed = if (older) {
                    SystemClock.elapsedRealtime() + (endAtWall - System.currentTimeMillis())
                } else {
                    endAtElapsed
                },
                remainingMs = o.optLong("rem", 0L),
                endAtWall = endAtWall
            )
        } catch (e: Exception) {
            TimerState()
        }
    }

    fun saveTimer(ctx: Context, t: TimerState) {
        val o = JSONObject()
            .put("mode", t.mode.name)
            .put("end", t.endAtWall)
            .put("endElapsed", t.endAtElapsed)
            .put("rem", t.remainingMs)
        prefs(ctx).edit().putString("timer", o.toString()).apply()
    }

    fun recentTimers(ctx: Context): List<Long> {
        val raw = prefs(ctx).getString("recent_timers", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getLong(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun addRecentTimer(ctx: Context, durationMs: Long) {
        val list = (listOf(durationMs) + recentTimers(ctx).filter { it != durationMs }).take(6)
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs(ctx).edit().putString("recent_timers", arr.toString()).apply()
    }

    // ---- settings ----

    fun silenceMinutes(ctx: Context): Int = prefs(ctx).getInt("silence_minutes", DEFAULT_SILENCE_MINUTES)

    fun setSilenceMinutes(ctx: Context, minutes: Int) {
        prefs(ctx).edit().putInt("silence_minutes", minutes).apply()
    }

    fun snoozeMinutes(ctx: Context): Int = prefs(ctx).getInt("snooze_minutes", DEFAULT_SNOOZE_MINUTES)

    /** How many times the member may snooze one ring before the snooze button disappears. */
    fun snoozeLimit(ctx: Context): Int = prefs(ctx).getInt("snooze_limit", DEFAULT_SNOOZE_LIMIT)

    fun setSnoozeLimit(ctx: Context, n: Int) {
        prefs(ctx).edit().putInt("snooze_limit", n).apply()
    }

    /** Snoozes used in the current ring; reset each time a new alarm fires. */
    fun snoozesUsed(ctx: Context): Int = prefs(ctx).getInt("snoozes_used", 0)

    fun setSnoozesUsed(ctx: Context, n: Int) {
        prefs(ctx).edit().putInt("snoozes_used", n).apply()
    }

    fun ringVolumePercent(ctx: Context): Int = prefs(ctx).getInt("ring_volume", 100)

    fun setRingVolumePercent(ctx: Context, percent: Int) {
        prefs(ctx).edit().putInt("ring_volume", percent.coerceIn(0, 100)).apply()
    }

    /** Ring volume climbs slowly from quiet to the chosen level. */
    fun risingVolumeOn(ctx: Context): Boolean = prefs(ctx).getBoolean("rising_volume", true)

    fun setRisingVolumeOn(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("rising_volume", on).apply()
    }

    /** Global vibration switch; an alarm vibrates only when this and its own switch are on. */
    fun vibrateOn(ctx: Context): Boolean = prefs(ctx).getBoolean("vibrate_on", true)

    fun setVibrateOn(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("vibrate_on", on).apply()
    }

    /** Notification shown a few minutes before an alarm rings, with a skip button. */
    fun preRingOn(ctx: Context): Boolean = prefs(ctx).getBoolean("pre_ring_on", true)

    fun setPreRingOn(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("pre_ring_on", on).apply()
    }

    /** Whether ring screen and ring notification may show on the lock screen. */
    fun lockScreenOn(ctx: Context): Boolean = prefs(ctx).getBoolean("lock_screen_on", true)

    fun setLockScreenOn(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("lock_screen_on", on).apply()
    }

    /** What the volume keys do while an alarm rings: VOLUME_SNOOZE, VOLUME_STOP, VOLUME_MUTE or VOLUME_NONE. */
    fun volumeKeyAction(ctx: Context): String = prefs(ctx).getString("volume_key_action", VOLUME_SNOOZE) ?: VOLUME_SNOOZE

    fun setVolumeKeyAction(ctx: Context, action: String) {
        prefs(ctx).edit().putString("volume_key_action", action).apply()
    }

    /** Default alarm tone for alarms without their own tone; null means the system alarm tone. */
    fun alarmRingtone(ctx: Context): String? = prefs(ctx).getString("alarm_ringtone", null)

    fun setAlarmRingtone(ctx: Context, uri: String?) {
        prefs(ctx).edit().putString("alarm_ringtone", uri).apply()
    }

    fun timerRingtone(ctx: Context): String? = prefs(ctx).getString("timer_ringtone", null)

    fun setTimerRingtone(ctx: Context, uri: String?) {
        prefs(ctx).edit().putString("timer_ringtone", uri).apply()
    }

    /** Trigger time (epoch ms) of the occurrence the member skipped from the pre-ring notification; 0 when none. */
    fun skippedTrigger(ctx: Context, alarmId: Int): Long = prefs(ctx).getLong("skip_$alarmId", 0L)

    fun setSkippedTrigger(ctx: Context, alarmId: Int, triggerMs: Long) {
        prefs(ctx).edit().putLong("skip_$alarmId", triggerMs).apply()
    }

    fun setSnoozeMinutes(ctx: Context, minutes: Int) {
        prefs(ctx).edit().putInt("snooze_minutes", minutes).apply()
    }

    /** Pauses whatever is playing when the timer ends. On by default: a timer is often set to stop it. */
    fun stopMediaOnTimerEnd(ctx: Context): Boolean = prefs(ctx).getBoolean("timer_stop_media", true)

    fun setStopMediaOnTimerEnd(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("timer_stop_media", on).apply()
    }

    /**
     * True once the member hid a notice on the alarm screen. The same guidance stays in
     * «البطارية والتنبيهات» in settings, with its state, so hiding the row never hides the setting.
     */
    fun overlayNoticeHidden(ctx: Context): Boolean = prefs(ctx).getBoolean("overlay_notice_hidden", false)

    fun setOverlayNoticeHidden(ctx: Context, hidden: Boolean) {
        prefs(ctx).edit().putBoolean("overlay_notice_hidden", hidden).apply()
    }

    fun fullScreenNoticeHidden(ctx: Context): Boolean = prefs(ctx).getBoolean("full_screen_notice_hidden", false)

    fun setFullScreenNoticeHidden(ctx: Context, hidden: Boolean) {
        prefs(ctx).edit().putBoolean("full_screen_notice_hidden", hidden).apply()
    }

    /** Sound and haptic tick while the member turns a wheel. On by default. */
    fun wheelSoundOn(ctx: Context): Boolean = prefs(ctx).getBoolean("wheel_sound", true)

    fun setWheelSoundOn(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("wheel_sound", on).apply()
    }
}
