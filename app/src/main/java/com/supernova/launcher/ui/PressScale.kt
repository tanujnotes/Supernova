package com.supernova.launcher.ui

import android.animation.StateListAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.view.View
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatImageButton
import androidx.core.content.withStyledAttributes
import androidx.core.graphics.ColorUtils
import com.google.android.material.theme.MaterialComponentsViewInflater
import com.supernova.launcher.appGraph

// A press pushes a button or an icon in a little: on top of a button's
// ripple, and all there is on an app's or a folder's icon (focus_icon). It
// hangs off the view's pressed state, so whatever ends the press - a tap, a
// scroll, a drag taking the gesture - lets it back out.
//
// An icon's is on its image, not its tile: the press reaches the image from
// the tile, whose place and scale belong to the grid, drags and drops.
object PressScale {

    const val PRESSED = 0.97f

    // An icon goes in further: its press is all the feedback it gives.
    const val ICON_PRESSED = 0.92f
    private const val IN_MS = 100L
    private const val OUT_MS = 150L
    private const val RIPPLE_ALPHA = 0x33
    private const val ALPHA_SHIFT = 24
    private const val RGB = 0xFFFFFF
    private const val LIGHT_FILL = 0.4

    fun attach(view: View) = attach(view, PRESSED)

    // For an app's or a folder's icon image (see above).
    fun attachIcon(view: View) = attach(view, ICON_PRESSED)

    private fun attach(view: View, depth: Float) {
        val press = Press(view, depth)
        view.stateListAnimator = StateListAnimator().apply {
            addState(intArrayOf(android.R.attr.state_pressed, android.R.attr.state_enabled), press.Step(inward = true))
            addState(intArrayOf(), press.Step(inward = false))
        }
    }

    // Ends a press at once, on the view and all in it, for whatever is
    // about to measure it.
    fun release(view: View) {
        view.isPressed = false
        view.jumpDrawablesToCurrentState()
    }

    // The ripple for a tappable view that draws its own background, kept
    // to its corners. The scale alone would leave it with no feedback at all
    // once animations are off. color: what reads on the view; its alpha is
    // the ripple's own.
    fun ripple(color: Int, cornerRadius: Float): Drawable = RippleDrawable(
        ColorStateList.valueOf((RIPPLE_ALPHA shl ALPHA_SHIFT) or (color and RGB)),
        null,
        GradientDrawable().apply {
            this.cornerRadius = cornerRadius
            setColor(Color.WHITE)
        }
    )

    // Black or white, whichever shows on a fill of this colour.
    fun contrast(fill: Int): Int =
        if (ColorUtils.calculateLuminance(fill or Color.BLACK) > LIGHT_FILL) Color.BLACK else Color.WHITE

    fun borderlessRipple(context: Context): Drawable? {
        var ripple: Drawable? = null
        context.withStyledAttributes(attrs = intArrayOf(android.R.attr.selectableItemBackgroundBorderless)) {
            ripple = getDrawable(0)
        }
        return ripple
    }

    private class Press(private val view: View, private val depth: Float) {

        // Pushed in by a step here, so a step out has something to undo.
        private var pushed = false

        // One way of the press. The settings are read as it starts: views
        // outlive a change to them. A StateListAnimator starts the way out on
        // a view's first state, and ends its current step on every jump,
        // started or not: a step with nothing to do mustn't touch the view.
        inner class Step(private val inward: Boolean) : ValueAnimator() {
            init {
                interpolator = Motion.OUT
                addUpdateListener { scale(it.animatedValue as Float) }
            }

            override fun start() {
                if (!inward && !pushed) return
                val prefs = view.context.appGraph.preferences.latest
                val ms = if (prefs == null) 0L else Animations.duration(prefs, if (inward) IN_MS else OUT_MS)
                pushed = inward && ms > 0L
                if (ms > 0L) {
                    setFloatValues(view.scaleX, if (inward) depth else 1f)
                    duration = ms
                    super.start()
                } else if (!inward) {
                    // Animations went off with the press still in.
                    scale(1f)
                }
            }

            override fun end() {
                if (isStarted) super.end()
            }
        }

        private fun scale(value: Float) {
            view.scaleX = value
            view.scaleY = value
        }
    }
}

// The default for XML display text and button presses. A fully qualified
// platform tag opts out. Editable fields keep their native scrolling.
// Named by viewInflaterClass, so it keeps its name (proguard-rules.pro).
internal class PressViewInflater : MaterialComponentsViewInflater() {

    override fun createTextView(context: Context, attrs: AttributeSet) = FadingTextView(context, attrs)

    override fun createCheckedTextView(context: Context, attrs: AttributeSet) = FadingCheckedTextView(context, attrs)

    override fun createCheckBox(context: Context, attrs: AttributeSet) = FadingCheckBox(context, attrs)

    override fun createRadioButton(context: Context, attrs: AttributeSet) = FadingRadioButton(context, attrs)

    override fun createButton(context: Context, attrs: AttributeSet): AppCompatButton =
        FadingButton(context, attrs).also(PressScale::attach)

    override fun createImageButton(context: Context, attrs: AttributeSet): AppCompatImageButton =
        super.createImageButton(context, attrs).also(PressScale::attach)
}
