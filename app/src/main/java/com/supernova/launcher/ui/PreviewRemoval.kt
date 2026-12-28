package com.supernova.launcher.ui

// After removing a page every following preview points at the wrong page
// until the strip is rebuilt. Even a fast rebuild can put the next page's
// remove button under the second tap of a double tap (#778).
internal class PreviewRemoval(private val doubleTapMs: Long) {
    var pending = false
        private set
    private var nextAllowed = 0L

    fun remainingMs(now: Long): Long = (nextAllowed - now).coerceAtLeast(0L)

    fun request(now: Long, remove: () -> Boolean) {
        if (pending || now < nextAllowed) return
        if (remove()) {
            pending = true
            nextAllowed = now + doubleTapMs
        }
    }

    fun rebuilt() {
        pending = false
    }
}
