package com.supernova.launcher.ui

// Whether the drawer has room to raise the keyboard as it opens. A phone
// turned sideways is short enough that the keyboard covers the app list
// entirely, and the sheet does not resize under it (adjustNothing), so
// raising it there opens a drawer with nothing in it. A tablet or an
// unfolded foldable in landscape is a different window: hundreds of dp
// tall, with rows of apps left above the keyboard. Going by orientation
// alone kept the keyboard down there too (#472); the window's height is
// what decides.
object DrawerKeyboardRoom {

    // The shortest window, in dp, that still has rows of apps left above a
    // landscape keyboard. Phones in landscape stay under it (about 320-450dp
    // without the status bar); tablets and foldables are well over.
    const val MIN_LANDSCAPE_HEIGHT_DP = 480

    fun hasRoom(landscape: Boolean, windowHeightDp: Int): Boolean =
        !landscape || windowHeightDp >= MIN_LANDSCAPE_HEIGHT_DP
}
