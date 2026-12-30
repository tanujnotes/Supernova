package com.supernova.launcher.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout

// The leading edge of the first app in the measured results area.
internal data class SearchGridAlignment(val columns: Int, val side: Int, val appIconPx: Int) {
    fun inset(view: View, width: Int): Int {
        val cell = ((width - 2 * side) / columns).coerceAtLeast(1)
        val spare = cell - view.searchIconBox(cell, appIconPx)
        return side + if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) spare - spare / 2 else spare / 2
    }
}

class SearchResultRow(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val defaultStart = paddingStart
    internal var alignment: SearchGridAlignment? = null
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val start = alignment?.inset(this, MeasureSpec.getSize(widthMeasureSpec)) ?: defaultStart
        if (paddingStart != start) setPaddingRelative(start, paddingTop, paddingEnd, paddingBottom)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

// The provider heading and its icons follow the same grid after a resize.
class SearchHeaderView(context: Context, attrs: AttributeSet) :
    FadingTextView(context, attrs) {
    private val defaultStart = paddingStart
    internal var alignment: SearchGridAlignment? = null
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val start = alignment?.inset(this, MeasureSpec.getSize(widthMeasureSpec)) ?: defaultStart
        if (paddingStart != start) setPaddingRelative(start, paddingTop, paddingEnd, paddingBottom)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
