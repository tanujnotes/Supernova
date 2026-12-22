package com.supernova.launcher.ui

import android.graphics.Insets
import android.os.Build
import android.os.CancellationSignal
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsAnimationControlListener
import android.view.WindowInsetsAnimationController
import android.view.inputmethod.InputMethodManager
import androidx.annotation.RequiresApi
import kotlin.math.roundToInt

// One drawer transition, including any reversals before it settles.
@RequiresApi(Build.VERSION_CODES.R)
internal class DrawerImeAnimation(private val field: View) : WindowInsetsAnimationControlListener {
    private val signal = CancellationSignal()
    private var control: WindowInsetsAnimationController? = null
    private var fraction = 0f

    // Let focus reach the input method before requesting control. A short
    // swipe may already have ended by the time this runs.
    private val request = Runnable {
        if (field.hasFocus() && field.hasWindowFocus()) {
            field.context.getSystemService(InputMethodManager::class.java)?.isActive(field)
            field.windowInsetsController?.controlWindowInsetsAnimation(
                WindowInsets.Type.ime(), -1L, null, signal, this
            )
        }
    }

    fun start(opening: Boolean) {
        // On dismissal the connection already exists. Take control before
        // the next drag frame so the keyboard can immediately follow it.
        if (opening) field.post(request) else request.run()
    }

    override fun onReady(controller: WindowInsetsAnimationController, types: Int) {
        control = controller
        applyProgress()
    }

    override fun onFinished(controller: WindowInsetsAnimationController) {
        control = null
    }

    override fun onCancelled(controller: WindowInsetsAnimationController?) {
        control = null
    }

    fun move(drawerProgress: Float) {
        fraction = DrawerOpenCurve.keyboardProgress(drawerProgress)
        applyProgress()
    }

    private fun applyProgress() {
        val controller = control?.takeIf { it.isReady } ?: return
        val shown = controller.shownStateInsets
        val hidden = controller.hiddenStateInsets.bottom
        val travel = shown.bottom - hidden
        if (travel <= 0) return // Floating keyboard.
        val visible = (travel * fraction).roundToInt()
        val insets = Insets.of(shown.left, shown.top, shown.right, hidden + visible)
        controller.setInsetsAndAlpha(insets, 1f, fraction)
    }

    // Control is asynchronous and may be refused. Let the caller use the
    // ordinary show path if we couldn't finish the animation ourselves.
    fun finish(show: Boolean): Boolean {
        field.removeCallbacks(request)
        val controller = control
        if (controller == null || !controller.isReady) {
            signal.cancel()
            return false
        }
        controller.finish(show)
        return true
    }
}
