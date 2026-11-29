package com.supernova.launcher.ui

import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.RecyclerView
import com.supernova.launcher.data.LauncherPrefs

// The item animator takes its steps in turn: rows leave, then the rest
// move, then new rows fade in. At its own times (120, 250 and 120 ms) a
// section took 370 ms to open or close. At these it takes under 200.
private const val REMOVE_MS = 60L
private const val MOVE_MS = 120L
private const val ADD_MS = 70L

// A list's row animations (an Advanced section opening or closing, rows
// added or moved) follow the launcher's own switch and speed, like its
// other motion.
//
// They can't be left to the item animator alone: with the animator scale at
// 0 it ends removes and moves at once, but still holds the rows that slide in
// at alpha 0 for its unscaled remove + move delay, so they sat blank for a
// third of a second and then popped in (#312). With animations off, the list
// just lays its rows out where they go.
fun RecyclerView.followLauncherAnimations(prefs: LauncherPrefs) {
    if (!Animations.enabled(prefs)) {
        if (itemAnimator != null) itemAnimator = null
        return
    }
    val animator = itemAnimator ?: DefaultItemAnimator().also { itemAnimator = it }
    animator.removeDuration = Animations.duration(prefs, REMOVE_MS)
    animator.moveDuration = Animations.duration(prefs, MOVE_MS)
    animator.changeDuration = Animations.duration(prefs, MOVE_MS)
    animator.addDuration = Animations.duration(prefs, ADD_MS)
}
