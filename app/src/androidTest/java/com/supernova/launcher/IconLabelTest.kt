package com.supernova.launcher

import android.view.LayoutInflater
import android.view.View.MeasureSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.databinding.ItemDrawerAppBinding
import com.supernova.launcher.databinding.ItemIconBinding
import com.supernova.launcher.ui.FadingTextView
import com.supernova.launcher.ui.LabelContext
import com.supernova.launcher.ui.LabelStyler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.ceil

@RunWith(AndroidJUnit4::class)
class IconLabelTest {
    @Test
    fun homeAndDrawerGiveTheSecondLineRoomAfterSingleLineIsTurnedOff() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val inflater = LayoutInflater.from(instrumentation.targetContext)
            checkLabel(ItemIconBinding.inflate(inflater).label, LabelContext.DESKTOP)
            checkLabel(ItemDrawerAppBinding.inflate(inflater).appLabel, LabelContext.DRAWER)
        }
    }

    @Test
    fun fixedDrawerRowsKeepShortAndWrappedIconsLevel() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val parent = android.widget.FrameLayout(context)
            fun iconTop(name: String): Int {
                val tile = ItemDrawerAppBinding.inflate(LayoutInflater.from(context), parent, false)
                tile.appLabel.text = name
                LabelStyler.apply(tile.appLabel, LauncherPrefs(labelSingleLine = false), false, LabelContext.DRAWER)
                val fit = com.supernova.launcher.ui.DrawerTileFit(0, false, 1f)
                com.supernova.launcher.ui.DrawerTileFit.apply(tile, 500, 120, fit)
                tile.root.measure(MeasureSpec.makeMeasureSpec(220, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(500, MeasureSpec.EXACTLY))
                tile.root.layout(0, 0, 220, 500)
                return tile.appIcon.top
            }
            assertEquals(iconTop("A"), iconTop("A\nB"))
        }
    }

    private fun checkLabel(label: FadingTextView, surface: LabelContext) {
        label.text = "Proton VPN"
        fun measure(single: Boolean, height: Int = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)) {
            LabelStyler.apply(label, LauncherPrefs(labelSingleLine = single), surface == LabelContext.DESKTOP, surface)
            val width = ceil(label.paint.measureText("Proton ")).toInt() +
                label.compoundPaddingLeft + label.compoundPaddingRight
            label.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), height)
        }
        measure(true)
        val compact = label.measuredHeight
        measure(false)
        assertEquals(2, label.maxLines)
        assertEquals(2, label.lineCount)
        assertTrue(label.measuredHeight > compact)
        assertTrue(label.measuredHeight >= label.compoundPaddingTop + label.layout.getLineTop(2) +
            label.compoundPaddingBottom)
        measure(false, MeasureSpec.makeMeasureSpec(compact, MeasureSpec.AT_MOST))
        assertEquals(compact, label.measuredHeight)
        measure(true)
        assertEquals(1, label.maxLines)
        assertEquals(compact, label.measuredHeight)
    }
}
