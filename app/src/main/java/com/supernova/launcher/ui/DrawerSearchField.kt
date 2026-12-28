package com.supernova.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import androidx.core.graphics.withSave
import kotlin.math.roundToInt

private const val OPAQUE = 255

// The field stays in the drawer (and keeps its input connection). During a slide
// it draws the home bar in its own bounds, then blends in its hint and actions
// just after the apps appear. Both bars are 56dp high, but their side margins can differ.
class DrawerSearchField(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    private var source: View? = null
    private val blend = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }

    fun morphFrom(homeBar: View?, progress: Float) {
        val home = homeBar?.takeIf { progress < 1f }
        if (home == null && source == null) return
        source = home
        val remaining = if (home != null) 1f - progress else 0f
        val row = parent as View
        val center = row.left + left + width / 2f
        translationX = if (home == null) 0f else (home.left + home.width / 2f - center) * remaining
        scaleX = if (home == null || width == 0) 1f else 1f + (home.width.toFloat() / width - 1f) * remaining
        blend.alpha = (OPAQUE * DrawerOpenCurve.searchBarBlend(progress)).roundToInt()
        invalidate()
    }

    // The home bar can have different buttons in the same positions.
    // Never pass a down on that image to a drawer button underneath it.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && source != null && blend.alpha < OPAQUE) return true
        return super.dispatchTouchEvent(event)
    }

    override fun draw(canvas: Canvas) {
        val home = source
        if (home == null || blend.alpha == OPAQUE) {
            super.draw(canvas)
            return
        }
        // Add the two weighted images in an isolated layer. Ordinary overlapping
        // fades make even a solid pill translucent halfway through the gesture.
        val mixing = blend.alpha > 0
        val fieldWidth = width.toFloat()
        val fieldHeight = height.toFloat()
        canvas.withSave {
            if (mixing) {
                saveLayer(0f, 0f, fieldWidth, fieldHeight, null)
                saveLayerAlpha(0f, 0f, fieldWidth, fieldHeight, OPAQUE - blend.alpha)
            }
            scale(fieldWidth / home.width, fieldHeight / home.height)
            home.draw(this)
            if (mixing) {
                restore()
                saveLayer(0f, 0f, fieldWidth, fieldHeight, blend)
                super.draw(this)
            }
        }
    }
}
