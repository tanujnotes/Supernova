package com.supernova.launcher.ui

// A removal can put another page under the same button. Wait for the
// controls to catch up and for the double-tap window to expire (#778, #800).
internal class PageRemoval(private val doubleTapMs: Long) {
    var pending = false
        private set
    private var nextAllowed = 0L

    fun remainingMs(now: Long): Long = (nextAllowed - now).coerceAtLeast(0L)

    fun request(now: Long, remove: () -> Boolean) {
        if (pending || now < nextAllowed) return
        // A completed write can call finished() before remove returns.
        pending = true
        if (remove()) nextAllowed = now + doubleTapMs else pending = false
    }

    fun finished() {
        pending = false
    }
}
