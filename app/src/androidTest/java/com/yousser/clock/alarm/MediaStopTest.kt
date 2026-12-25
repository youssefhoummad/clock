package com.yousser.clock.alarm

import android.content.Context
import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.yousser.clock.data.Store
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The timer's stop-media switch, measured on the emulator: the pause key reaches the app that is
 * playing when the option is on, and nothing is sent when it is off.
 */
class MediaStopTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private var session: MediaSession? = null

    /** A playing media session, standing in for the podcast or the track the member is listening to. */
    private fun playingSession(latch: CountDownLatch) {
        val s = MediaSession(ctx, "timer-end-test")
        s.setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                @Suppress("DEPRECATION")
                val event = mediaButtonIntent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                if (event?.keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE && event.action == KeyEvent.ACTION_DOWN) {
                    latch.countDown()
                    return true
                }
                return super.onMediaButtonEvent(mediaButtonIntent)
            }
        })
        s.setPlaybackState(
            PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
                .setActions(PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY)
                .build()
        )
        s.isActive = true
        session = s
    }

    @After
    fun tearDown() {
        session?.isActive = false
        session?.release()
        session = null
        Store.setStopMediaOnTimerEnd(ctx, true)
    }

    @Test
    fun thePauseKeyReachesThePlayerWhenTheOptionIsOn() {
        Store.setStopMediaOnTimerEnd(ctx, true)
        val latch = CountDownLatch(1)
        playingSession(latch)
        MediaStop.onTimerEnd(ctx)
        assertTrue("the pause key did not reach the playing session", latch.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun nothingIsSentWhenTheOptionIsOff() {
        Store.setStopMediaOnTimerEnd(ctx, false)
        val latch = CountDownLatch(1)
        playingSession(latch)
        MediaStop.onTimerEnd(ctx)
        assertFalse("a pause key was sent while the option was off", latch.await(3, TimeUnit.SECONDS))
    }
}
