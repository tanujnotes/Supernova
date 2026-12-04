package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.supernova.launcher.R
import com.supernova.launcher.data.LauncherPrefs

// What an icon does when its swipe up or down fires (#455), as the reference
// launcher plays it: the whole icon, label and shadow with it, moves 8dp the
// way the finger went, the action runs as it gets there, and the icon
// settles back. It doesn't follow the finger; the nudge is the feedback.
object IconSwipeNudge {
    const val OFFSET_DP = 8f
    const val OUT_MS = 125L
    const val BACK_MS = 100L

    // Up is toward the top of the screen.
    fun offsetPx(density: Float, up: Boolean): Float = OFFSET_DP * density * if (up) -1f else 1f

    // Plays the nudge on `view` and runs `then` once, as the out leg ends,
    // or with `atRest` once the icon is back: a folder opening from the icon
    // places itself by where the icon is on screen. With the launcher's
    // animations off, or the view gone from the window, `then` runs at once.
    fun play(view: View, up: Boolean, prefs: LauncherPrefs, atRest: Boolean = false, then: () -> Unit) {
        // A swipe still nudging from the last flick finishes first.
        (view.getTag(R.id.tag_swipe_nudge) as? Animator)?.end()
        if (!Animations.enabled(prefs) || !view.isAttachedToWindow) {
            then()
            return
        }
        var ran = false
        val runOnce = {
            if (!ran) {
                ran = true
                then()
            }
        }
        val offset = offsetPx(view.resources.displayMetrics.density, up)
        val out = ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, view.translationY, offset)
            .setDuration(Animations.duration(prefs, OUT_MS))
        out.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (!atRest) runOnce()
            }
        })
        val back = ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, offset, 0f)
            .setDuration(Animations.duration(prefs, BACK_MS))
        val set = AnimatorSet()
        set.play(out).before(back)
        set.interpolator = DecelerateInterpolator()
        set.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                view.translationY = 0f
                if (view.getTag(R.id.tag_swipe_nudge) === set) view.setTag(R.id.tag_swipe_nudge, null)
                runOnce()
            }
        })
        view.setTag(R.id.tag_swipe_nudge, set)
        set.start()
    }
}
