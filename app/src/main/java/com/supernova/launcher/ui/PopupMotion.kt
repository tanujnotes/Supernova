package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.transition.TransitionValues
import android.transition.Visibility
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.view.doOnPreDraw
import com.supernova.launcher.R

// How a popup window leaves: its exit transition, playing [animator].
// PopupWindow counts as closed as soon as it is dismissed, whatever closed
// it - its listener has run, and its window takes no more touches or keys -
// so only the picture is left on screen until the animation ends. It runs on
// the main thread: where something slow to build follows, skip it
// (dismiss, below).
//
// The animator starts from where the views are, which may be half way
// through opening, or hidden under a drag that left the window.
class PopupExit(
    // A view in the window under the popup's. That window going away (a
    // recreate) ends the animation, or the popup's would
    // leak. Its content is what is watched: a recreate keeps the rest.
    below: View,
    private val animator: () -> Animator
) : Visibility() {

    private val host: View = below.rootView.let { it.findViewById(android.R.id.content) ?: it }

    init {
        mode = MODE_OUT
    }

    override fun onDisappear(
        sceneRoot: ViewGroup,
        view: View,
        startValues: TransitionValues?,
        endValues: TransitionValues?
    ): Animator = animator().also(::endWithHost)

    private fun endWithHost(animator: Animator) {
        val gone = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = animator.end()
        }
        host.addOnAttachStateChangeListener(gone)
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) = host.removeOnAttachStateChangeListener(gone)
        })
    }
}

// A menu grows out of the point it was opened from and goes back into it.
//
// It grows in its own views, and leaves as a window animation, which the
// system runs: a row's action often builds a whole sheet or screen, and an
// exit on this thread (PopupExit) kept the menu up, untouched, until that
// was done. A window animation can't be given a point, so it goes to the
// corner nearest it, which at this scale is a few pixels off.
object MenuMotion {

    private const val FROM = 0.95f
    private const val OPEN_MS = 150L

    // show: puts the window up. Its size is set by then. pivotX and pivotY:
    // the point, in the menu's content. speed: Animations.factor; 0 and the
    // menu is just there, and just gone.
    fun show(popup: PopupWindow, pivotX: Float, pivotY: Float, speed: Float, show: () -> Unit) {
        val animate = speed > 0f
        // 0, not the -1 default, keeps the system's own popup animation out.
        popup.animationStyle = if (animate) exitStyle(pivotX < popup.width / 2f, pivotY < popup.height / 2f) else 0
        show()
        if (!animate) return
        val content = popup.contentView
        content.pivotX = pivotX
        content.pivotY = pivotY
        content.alpha = 0f
        content.scaleX = FROM
        content.scaleY = FROM
        // With its first frame: a new window takes a few to come up, and
        // started with it, most of the growth was over before it showed.
        content.doOnPreDraw {
            content.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration((OPEN_MS * speed).toLong())
                .setInterpolator(Motion.OUT)
                .start()
        }
    }

    private fun exitStyle(left: Boolean, top: Boolean): Int = when {
        top && left -> R.style.Animation_Supernova_Menu_TopLeft
        top -> R.style.Animation_Supernova_Menu_TopRight
        left -> R.style.Animation_Supernova_Menu_BottomLeft
        else -> R.style.Animation_Supernova_Menu_BottomRight
    }
}

// animate = false: no exit, the window is gone by the time this returns. For one
// that isn't being drawn, which can't play its exit and would still be there
// when the screen came back, and for one a slow screen takes over from.
fun PopupWindow.dismiss(animate: Boolean) {
    if (!animate) exitTransition = null
    dismiss()
}
