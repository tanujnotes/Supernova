package com.supernova.launcher.feed

import android.media.session.MediaController
import android.media.session.PlaybackState
import android.view.KeyEvent

internal enum class MediaCommand(private val action: Long, private val key: Int) {
    PLAY(PlaybackState.ACTION_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY),
    PAUSE(PlaybackState.ACTION_PAUSE, KeyEvent.KEYCODE_MEDIA_PAUSE),
    NEXT(PlaybackState.ACTION_SKIP_TO_NEXT, KeyEvent.KEYCODE_MEDIA_NEXT),
    PREVIOUS(PlaybackState.ACTION_SKIP_TO_PREVIOUS, KeyEvent.KEYCODE_MEDIA_PREVIOUS);

    // A player can expose a toggle without separate play and pause actions.
    // Use the session's own media keys so another player never receives them.
    fun fallbackKey(actions: Long): Int? = when {
        actions and action != 0L -> null
        (this == PLAY || this == PAUSE) && actions and PlaybackState.ACTION_PLAY_PAUSE != 0L ->
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        else -> key
    }

    fun send(controller: MediaController) {
        val fallback = fallbackKey(controller.playbackState?.actions ?: 0L)
        if (fallback != null) {
            controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, fallback))
            controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, fallback))
            return
        }
        val controls = controller.transportControls
        when (this) {
            PLAY -> controls.play()
            PAUSE -> controls.pause()
            NEXT -> controls.skipToNext()
            PREVIOUS -> controls.skipToPrevious()
        }
    }
}
