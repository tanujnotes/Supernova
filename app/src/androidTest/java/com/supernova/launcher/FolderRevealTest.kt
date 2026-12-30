package com.supernova.launcher

import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.databinding.PopupFolderBinding
import com.supernova.launcher.ui.FolderReveal
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderRevealTest {
    @Test
    fun pressDuringOpeningHitsTheFinalPositionOfTheCard() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = android.view.ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Supernova)
            val popup = PopupFolderBinding.inflate(LayoutInflater.from(context))
            popup.root.layout(0, 0, 800, 1000)
            val anchor = View(context).apply { layout(0, 0, 60, 60) }
            val card = popup.folderCard
            card.layout(0, 0, 500, 500)
            card.translationX = 100f
            card.translationY = 200f
            val target = View(context)
            card.addView(target)
            target.layout(350, 350, 450, 450)
            var presses = 0
            target.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) presses++
                true
            }
            val reveal = FolderReveal(card, anchor, 20f)
            reveal.prepare()
            var opened = false
            reveal.open(340L) { opened = true }
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(0, 0, action, 500f, 600f, 0)
                popup.root.dispatchTouchEvent(event)
                event.recycle()
            }
            assertEquals(1, presses)
            org.junit.Assert.assertTrue(opened)
        }
    }
}
