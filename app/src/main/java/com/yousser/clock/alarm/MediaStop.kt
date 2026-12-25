package com.yousser.clock.alarm

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import com.yousser.clock.data.Store

/**
 * Stops whatever is playing when a timer ends. A timer is usually set to stop a podcast, a track or
 * a recitation, so the sound must not keep going after the ring: it sends the same pause key a
 * headset sends, which every player answers, before the ring starts. Because the pause comes first,
 * the player is already stopped when the ring takes the audio focus, so it does not resume when the
 * ring ends.
 */
object MediaStop {
    /** Called when a timer reaches its end; does nothing when the member switched the option off. */
    fun onTimerEnd(ctx: Context) {
        if (!Store.stopMediaOnTimerEnd(ctx)) return
        pause(ctx)
    }

    /** Sends one pause key to the app that is playing. Harmless when nothing is playing. */
    fun pause(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        try {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        } catch (e: Exception) {
            // A device that refuses media keys must not stop the timer from ringing.
        }
    }
}
