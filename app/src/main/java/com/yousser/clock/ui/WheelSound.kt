package com.yousser.clock.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import com.yousser.clock.R
import com.yousser.clock.data.Store

/**
 * Lets at most one tick through per [minGapMs], so a fast drag gives a light
 * ticking rather than a buzz. Only the clock thread calls it, so no locking.
 */
class TickThrottle(private val minGapMs: Long = DEFAULT_GAP_MS) {
    private var lastMs: Long = NEVER

    fun allow(nowMs: Long): Boolean {
        if (lastMs != NEVER && nowMs - lastMs < minGapMs) return false
        lastMs = nowMs
        return true
    }

    companion object {
        const val DEFAULT_GAP_MS = 25L
        private const val NEVER = Long.MIN_VALUE
    }
}

/** Short tick sound for the wheels. One pool for the whole app, created on first use. */
class WheelSoundPlayer private constructor(context: Context) {
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private var soundId = 0
    @Volatile private var ready = false

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            // One sound only. Comparing with soundId could miss the callback if it fires before load() returns.
            if (status == 0) ready = true
        }
        soundId = pool.load(context, R.raw.wheel_tick, 1)
    }

    fun play() {
        if (ready) pool.play(soundId, VOLUME, VOLUME, 1, 0, 1f)
    }

    companion object {
        private const val VOLUME = 0.35f
        @Volatile private var instance: WheelSoundPlayer? = null

        fun get(context: Context): WheelSoundPlayer =
            instance ?: synchronized(this) {
                instance ?: WheelSoundPlayer(context.applicationContext).also { instance = it }
            }
    }
}

/** One tick for a wheel step: sound plus a short clock-tick haptic, both only when the setting is on. */
class WheelTicker(private val view: View, private val context: Context) {
    private val throttle = TickThrottle()

    // uptimeMillis never jumps, unlike the wall clock (the settings screen can change the system time).
    fun tick(nowMs: Long = SystemClock.uptimeMillis()) {
        if (!Store.wheelSoundOn(context)) return
        if (!throttle.allow(nowMs)) return
        WheelSoundPlayer.get(context).play()
        if (Build.VERSION.SDK_INT >= 30) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }
}
