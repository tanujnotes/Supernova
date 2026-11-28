package com.supernova.launcher.feed

// The room a "Fullscreen" card has: the feed list's whole box and the
// padding inside it. Such a card is made exactly as tall as that box and
// reaches back over the padding, with no plate, no header and no gaps, so
// its widget alone is on the screen (ui/CardViewBinder.applyFill).
object CardFill {
    data class Box(
        val width: Int,
        val height: Int,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )
}
