package com.supernova.launcher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.util.TypedValue
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.snackbar.Snackbar
import com.supernova.launcher.ui.FadingButton
import com.supernova.launcher.ui.FadingCheckedTextView
import com.supernova.launcher.ui.FadingTextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFadeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun activityInflaterCoversLabelsChecksButtonsAndSnackbarMessages() {
        val context = instrumentation.targetContext
        val activity = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        try {
            instrumentation.runOnMainSync {
                val inflater = activity.layoutInflater
                val row = inflater.inflate(R.layout.row_folder_check, null)
                val dialog = inflater.inflate(R.layout.dialog_move_to_drawer, null)
                assertTrue(row.findViewById<View>(R.id.folderCheckLabel) is FadingCheckedTextView)
                assertTrue(dialog.findViewById<View>(R.id.moveFolderSummary) is FadingTextView)
                val button = dialog.findViewById<TextView>(R.id.moveAsTab)
                assertTrue(button is FadingButton)
                assertNull(button.ellipsize)
                val bar = Snackbar.make(activity.findViewById(android.R.id.content), "Test", Snackbar.LENGTH_LONG)
                val message = bar.view.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)
                assertTrue(message is FadingTextView)
                assertNull(message.ellipsize)
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun fadeFollowsTheLastLineAndKeepsIconsAndFullText() = instrumentation.runOnMainSync {
        val label = FadingTextView(instrumentation.targetContext).apply {
            layoutParams = LayoutParams(200, LayoutParams.WRAP_CONTENT)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 32f)
            setPadding(0, 0, 0, 0)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setCompoundDrawables(ColorDrawable(Color.RED).apply { setBounds(0, 0, 20, 20) }, null, null, null)
        }
        // An opaque span makes alpha independent of individual letter shapes.
        for (rtl in listOf(false, true)) {
            label.textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            val value = (if (rtl) "א" else "M").repeat(60)
            label.text = SpannableString(value).apply { setSpan(BackgroundColorSpan(Color.WHITE), 0, length, 0) }
            val image = render(label)
            val y = label.totalPaddingTop + label.layout.getLineBaseline(1) - 5
            val trailing = if (rtl) 21 else image.width - 2
            val leading = if (rtl) image.width - 2 else 21
            assertTrue(Color.alpha(image.getPixel(trailing, y)) in 1..50)
            assertEquals(255, Color.alpha(image.getPixel(leading, y)))
            assertEquals(Color.RED, image.getPixel(10, image.height / 2))
            assertEquals(value, label.text.toString())
        }
    }

    @Test
    fun singleLineAndHeightLimitedTextFadeOnlyOnOverflow() = instrumentation.runOnMainSync {
        val label = FadingTextView(instrumentation.targetContext).apply {
            layoutParams = LayoutParams(200, LayoutParams.WRAP_CONTENT)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 32f)
            setPadding(0, 0, 0, 0)
            text = SpannableString("M".repeat(60)).apply {
                setSpan(BackgroundColorSpan(Color.WHITE), 0, length, 0)
            }
        }
        val rowHeight = label.lineHeight + 10
        val fixed = render(label, MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY))
        assertTrue(Color.alpha(fixed.getPixel(198, label.baseline - 5)) in 1..50)
        label.setSingleLine()
        val single = render(label, scroll = 80)
        assertTrue(Color.alpha(single.getPixel(198, label.baseline - 5)) in 1..50)
        label.text = "Short"
        assertEquals(0, Color.alpha(render(label).getPixel(198, label.baseline - 5)))
    }

    private fun render(
        view: View,
        heightSpec: Int = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        scroll: Int = 0
    ): Bitmap {
        view.measure(MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY), heightSpec)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        view.scrollTo(scroll, 0)
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.translate(-scroll.toFloat(), 0f)
        view.draw(canvas)
        return image
    }
}
