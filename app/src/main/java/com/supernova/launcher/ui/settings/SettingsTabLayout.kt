package com.supernova.launcher.ui.settings

import android.content.Context
import android.util.AttributeSet
import com.google.android.material.tabs.TabLayout

class SettingsTabLayout(context: Context, attrs: AttributeSet) : TabLayout(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // AppBarLayout measures with no height limit. TabLayout then forces
        // a 48dp row, clipping the large titles. With an upper bound it
        // treats 48dp as a minimum and measures the labels and padding.
        val heightSpec = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            MeasureSpec.makeMeasureSpec(resources.displayMetrics.heightPixels, MeasureSpec.AT_MOST)
        } else {
            heightMeasureSpec
        }
        super.onMeasure(widthMeasureSpec, heightSpec)
    }
}
