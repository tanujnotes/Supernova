package com.supernova.launcher

import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.feed.MediaCommand
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class FeedMediaTest {
    @Test
    fun controlsReachTheSelectedSessionExactlyOnce() {
        val events = LinkedBlockingQueue<String>()
        val session = MediaSession(InstrumentationRegistry.getInstrumentation().targetContext, "feed-test")
        try {
            session.setCallback(object : MediaSession.Callback() {
                override fun onPlay() { events.add("play") }
                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    @Suppress("DEPRECATION")
                    val key = requireNotNull(mediaButtonIntent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT))
                    events.add("${key.keyCode}/${key.action}")
                    return true
                }
            }, Handler(Looper.getMainLooper()))
            session.setPlaybackState(PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PLAY_PAUSE)
                .setState(PlaybackState.STATE_PAUSED, 0L, 0f).build())
            session.isActive = true
            MediaCommand.PLAY.send(session.controller)
            assertEquals("play", events.poll(3, TimeUnit.SECONDS))
            for ((command, code) in listOf(
                MediaCommand.PAUSE to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                MediaCommand.NEXT to KeyEvent.KEYCODE_MEDIA_NEXT,
                MediaCommand.PREVIOUS to KeyEvent.KEYCODE_MEDIA_PREVIOUS
            )) {
                command.send(session.controller)
                assertEquals("$code/${KeyEvent.ACTION_DOWN}", events.poll(3, TimeUnit.SECONDS))
                assertEquals("$code/${KeyEvent.ACTION_UP}", events.poll(3, TimeUnit.SECONDS))
            }
        } finally {
            session.release()
        }
    }
}
