package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.LinearLayout

// An app's or a folder's tile. It shows its press as the finger lands.
//
// Every tile is in something that scrolls (the home pages, a list), where
// Android holds a press back for 100ms in case the touch becomes a scroll. A
// quick tap is over by then: its press began with the click, and what the
// click builds kept it from being drawn. A touch that does become a scroll
// lets the press out when the scroll takes it.
//
// Only how the tile looks is early: the tap and the long-press keep
// Android's own timing.
class IconTileLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    // A folder's: true as a finger lands on it, false as it lifts or a
    // scroll takes the touch. It gets the card's views ready (FolderParts).
    var onTouched: ((down: Boolean) -> Unit)? = null

    // The click stays View's own.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handled = super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (handled && isClickable) {
                isPressed = true
                onTouched?.invoke(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onTouched?.invoke(false)
        }
        return handled
    }
}
