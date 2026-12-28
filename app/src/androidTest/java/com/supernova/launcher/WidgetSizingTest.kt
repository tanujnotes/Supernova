package com.supernova.launcher

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.widget.WidgetSizing
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSizingTest {
    @Test
    fun measuredSizeMatchesInitialBoundsAndOnlySubtractsActualPadding() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val calls = mutableListOf<Bundle>()
            val host = object : AppWidgetHostView(instrumentation.targetContext) {
                override fun updateAppWidgetOptions(options: Bundle) {
                    calls.add(options)
                }
            }
            host.setPadding(0, 0, 0, 0)
            WidgetSizing.reportSize(host, 800, 500, 2f)
            val initial = WidgetSizing.initialBindOptions(4, 2, 200, 250, 2f)
            for (key in listOf(
                AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,
                AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
            )) assertEquals(initial.getInt(key), calls.single().getInt(key))
            host.setPadding(4, 8, 6, 12)
            WidgetSizing.reportSize(host, 811, 520, 2f)
            WidgetSizing.reportSize(host, 0, 0, 2f)
            assertEquals(2, calls.size)
            val last = calls.last()
            assertEquals(400, last.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH))
            assertEquals(250, last.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                val sizes = last.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                assertEquals(listOf(SizeF(400.5f, 250f)), sizes)
            }
        }
    }
}
