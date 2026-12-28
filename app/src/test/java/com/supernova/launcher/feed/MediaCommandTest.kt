package com.supernova.launcher.feed

import android.media.session.PlaybackState
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaCommandTest {
    @Test
    fun directControlsTakePrecedenceOverToggle() {
        val actions = PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        MediaCommand.entries.forEach { assertNull(it.fallbackKey(actions)) }
    }

    @Test
    fun toggleOnlyAndKeyOnlySessions() {
        val toggle = PlaybackState.ACTION_PLAY_PAUSE
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, MediaCommand.PLAY.fallbackKey(toggle))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, MediaCommand.PAUSE.fallbackKey(toggle))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY, MediaCommand.PLAY.fallbackKey(0))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PAUSE, MediaCommand.PAUSE.fallbackKey(0))
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, MediaCommand.NEXT.fallbackKey(toggle))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PREVIOUS, MediaCommand.PREVIOUS.fallbackKey(toggle))
    }
}
