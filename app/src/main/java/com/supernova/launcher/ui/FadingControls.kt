package com.supernova.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.text.TextUtils
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatCheckedTextView
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.chip.Chip
import com.google.android.material.radiobutton.MaterialRadioButton

// Keep each control's native interaction, accessibility and decorations.
// Only the text drawing is shared with FadingTextView.

internal class FadingButton(context: Context, attrs: AttributeSet? = null) :
    MaterialButton(context, attrs) {
    private val fade = TextFade(this)
    override fun setEllipsize(where: TextUtils.TruncateAt?) = super.setEllipsize(where.withoutEnd())
    override fun onDraw(canvas: Canvas) = fade.draw(canvas) { super.onDraw(canvas) }
}

internal class FadingCheckedTextView(context: Context, attrs: AttributeSet? = null) :
    AppCompatCheckedTextView(context, attrs) {
    private val fade = TextFade(this)
    override fun setEllipsize(where: TextUtils.TruncateAt?) = super.setEllipsize(where.withoutEnd())
    override fun onDraw(canvas: Canvas) = fade.draw(canvas) { super.onDraw(canvas) }
}

internal class FadingCheckBox(context: Context, attrs: AttributeSet? = null) :
    MaterialCheckBox(context, attrs) {
    private val fade = TextFade(this)
    override fun setEllipsize(where: TextUtils.TruncateAt?) = super.setEllipsize(where.withoutEnd())
    override fun onDraw(canvas: Canvas) = fade.draw(canvas) { super.onDraw(canvas) }
}

internal class FadingRadioButton(context: Context, attrs: AttributeSet? = null) :
    MaterialRadioButton(context, attrs) {
    private val fade = TextFade(this)
    override fun setEllipsize(where: TextUtils.TruncateAt?) = super.setEllipsize(where.withoutEnd())
    override fun onDraw(canvas: Canvas) = fade.draw(canvas) { super.onDraw(canvas) }
}

internal class FadingSwitch(context: Context, attrs: AttributeSet? = null) :
    SwitchCompat(context, attrs) {
    private val fade = TextFade(this)
    override fun setEllipsize(where: TextUtils.TruncateAt?) = super.setEllipsize(where.withoutEnd())
    override fun onDraw(canvas: Canvas) = fade.draw(canvas) { super.onDraw(canvas) }
}

internal class FadingChip @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    Chip(context, attrs) {
    private val fade = TextFade(this)
    override fun setEllipsize(where: TextUtils.TruncateAt?) = super.setEllipsize(where.withoutEnd())
    override fun onDraw(canvas: Canvas) = fade.draw(canvas) { super.onDraw(canvas) }
}
