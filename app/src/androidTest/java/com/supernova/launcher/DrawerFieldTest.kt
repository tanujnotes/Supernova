package com.supernova.launcher

import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.ui.DrawerSearchField
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerFieldTest {
    @Test
    fun homeImageCannotActivateDrawerButtonsAndSettlingRestoresTheField() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val home = View(context).apply { layout(20, 0, 120, 50) }
            val field = DrawerSearchField(context, null)
            FrameLayout(context).addView(field)
            var presses = 0
            val button = View(context).apply {
                setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) presses++
                    true
                }
            }
            field.addView(button)
            field.layout(0, 0, 200, 50)
            button.layout(0, 0, 100, 50)
            fun tap() {
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(0, 0, action, 40f, 20f, 0)
                    field.dispatchTouchEvent(event)
                    event.recycle()
                }
            }
            field.morphFrom(home, 0.2f)
            tap()
            assertEquals(0, presses)
            field.morphFrom(home, 1f)
            tap()
            assertEquals(1, presses)
            assertEquals(1f, field.scaleX, 0f)
            assertEquals(0f, field.translationX, 0f)
        }
    }
}
