package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.res.Resources
import android.graphics.Color
import android.os.Build
import android.os.IBinder
import android.util.TypedValue
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.annotation.RequiresApi
import androidx.core.graphics.drawable.toDrawable
import com.supernova.launcher.R
import kotlin.math.roundToInt

// The dim behind this activity's dialogs, drawn by the activity rather than
// by Android, so a dialog never touches the wallpaper blur (WindowBlur).
//
// Android draws one dim layer for the task, under the topmost window that
// asks for one, and the launcher window's blur is drawn on that layer. A
// dialog's own dim takes the layer over: it moves above the drawer, still
// blurring, then fades to the dialog's radius of 0, so the drawer's icons
// blur for a moment and the wallpaper behind them turns sharp.
//
// So the launcher's dialog and sheet themes ask Android for no dim
// (drawDims), and the same shade is laid over the activity's window
// instead, fading in and out with each dialog. A dialog on some other
// theme that still dims (the platform's time picker) is caught as it takes
// the focus and has its dim taken off, but only while the window blurs:
// by then Android may have dimmed for a frame or two.
class DialogDims(private val window: Window, private val blurring: () -> Boolean) {

    private val shade = Color.BLACK.toDrawable().apply { alpha = 0 }
    private var shown = false
    private var fade: ValueAnimator? = null

    // Each dialog whose dim this draws, by its window's root, and how dark.
    private val dims = HashMap<View, Float>()

    // One of this activity's windows lost the focus, likely to a dialog
    // that has only just been added.
    fun onFocusLost() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val token = window.attributes.token ?: return
        WindowInspector.getGlobalWindowViews()
            .filter { root -> root !in dims && isDialog(root, token) }
            .forEach(::adopt)
    }

    private fun isDialog(root: View, token: IBinder): Boolean {
        val params = root.layoutParams as? WindowManager.LayoutParams ?: return false
        return params.token == token && params.type == WindowManager.LayoutParams.TYPE_APPLICATION
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun adopt(root: View) {
        val params = root.layoutParams as WindowManager.LayoutParams
        val dimmed = params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0
        when {
            drawsOwnDim(root) -> track(root, themeDim(root, params), restoreFlag = false)
            dimmed && blurring() -> {
                // The root's layout params are the dialog window's own
                // attributes, so a later change to the window keeps the
                // dim off.
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
                window.windowManager.updateViewLayout(root, params)
                track(root, params.dimAmount, restoreFlag = true)
            }
        }
    }

    private fun track(root: View, dim: Float, restoreFlag: Boolean) {
        dims[root] = dim
        // A dialog opened over this one takes the focus from it, not from
        // the activity.
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused -> if (!focused) onFocusLost() }
        root.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) {
                view.removeOnAttachStateChangeListener(this)
                view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
                if (restoreFlag) {
                    // Shown again later, the dialog dims as it did.
                    val params = view.layoutParams as WindowManager.LayoutParams
                    params.flags = params.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
                }
                dims.remove(view)
                fadeTo(dims.values.maxOrNull() ?: 0f)
            }
        })
        fadeTo(dims.values.max())
    }

    private fun drawsOwnDim(root: View): Boolean {
        val value = TypedValue()
        return root.context.theme.resolveAttribute(R.attr.drawnDialogDim, value, true) &&
            value.data != 0
    }

    // How dark the theme says this dialog's dim is, unless the dialog set
    // its own (Window.setDimAmount). With the theme's dim off, Android
    // leaves a window's dim amount at its default of 1 until one is set.
    private fun themeDim(root: View, params: WindowManager.LayoutParams): Float {
        if (params.dimAmount < 1f) return params.dimAmount
        val value = TypedValue()
        val found = root.context.theme.resolveAttribute(android.R.attr.backgroundDimAmount, value, true)
        return if (found) value.float else DEFAULT_DIM
    }

    private fun fadeTo(dim: Float) {
        val decor = window.decorView
        if (!shown) {
            decor.overlay.add(shade)
            shown = true
        }
        shade.setBounds(0, 0, decor.width, decor.height)
        val target = (dim.coerceIn(0f, 1f) * OPAQUE).roundToInt()
        fade?.cancel()
        fade = ValueAnimator.ofInt(shade.alpha, target).apply {
            duration = FADE_MS
            addUpdateListener { shade.alpha = it.animatedValue as Int }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled && target == 0 && shown) {
                        decor.overlay.remove(shade)
                        shown = false
                    }
                }
            })
            start()
        }
    }

    companion object {
        private const val OPAQUE = 255
        private const val DEFAULT_DIM = 0.5f

        // About as long as Android's own dim takes to come and go.
        private const val FADE_MS = 200L

        // Gives the activity's dialogs and sheets the themes that ask
        // Android for no dim. Call in onCreate, before any dialog is made.
        // Before Android 12 there is no window blur to keep, and no
        // WindowInspector below 10 to find the dialogs with.
        fun drawDims(theme: Resources.Theme) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                theme.applyStyle(R.style.ThemeOverlay_Supernova_DrawnDialogDims, true)
            }
        }
    }
}
