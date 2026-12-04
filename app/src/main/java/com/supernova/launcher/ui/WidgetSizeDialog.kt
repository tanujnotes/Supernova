package com.supernova.launcher.ui

import android.content.Context
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.R
import com.supernova.launcher.data.WorkspaceGeometry.CellRect
import com.supernova.launcher.data.WorkspaceGeometry.ResizeRoom
import java.text.NumberFormat

internal object WidgetSizeDialog {
    private const val DIALOG_INSET_DP = 24

    fun show(
        context: Context,
        initial: CellRect,
        step: Float,
        room: (CellRect) -> ResizeRoom,
        onApply: (CellRect) -> Unit
    ) {
        val size = SizeControls(context, initial, step, room)
        val content = ScrollView(context).apply { addView(size.view) }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.widget_resize_controls)
            .setView(content)
            .setPositiveButton(R.string.ok) { _, _ ->
                if (size.rect != initial) onApply(size.rect)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private class SizeControls(
        private val context: Context,
        initial: CellRect,
        private val step: Float,
        private val room: (CellRect) -> ResizeRoom
    ) {
        var rect = initial
            private set

        private val dimensions = TextView(context).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        private val smallerWidth = button(R.string.widget_decrease_width) { rect.copy(right = rect.right - step) }
        private val largerWidth = button(R.string.widget_increase_width) {
            if (room(rect).right > 0) rect.copy(right = rect.right + step) else rect.copy(left = rect.left - step)
        }
        private val smallerHeight = button(R.string.widget_decrease_height) { rect.copy(bottom = rect.bottom - step) }
        private val largerHeight = button(R.string.widget_increase_height) {
            if (room(rect).bottom > 0) rect.copy(bottom = rect.bottom + step) else rect.copy(top = rect.top - step)
        }

        val view = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val inset = (DIALOG_INSET_DP * resources.displayMetrics.density).toInt()
            setPaddingRelative(inset, inset / 2, inset, 0)
            addView(dimensions)
            addView(smallerWidth)
            addView(largerWidth)
            addView(smallerHeight)
            addView(largerHeight)
        }

        init {
            update()
        }

        private fun button(label: Int, change: () -> CellRect) = Button(context).apply {
            setText(label)
            setOnClickListener {
                if (isEnabled) {
                    rect = change()
                    update()
                }
            }
        }

        private fun update() {
            val space = room(rect)
            val width = rect.right - rect.left
            val height = rect.bottom - rect.top
            smallerWidth.isEnabled = width - step >= step
            largerWidth.isEnabled = space.left > 0 || space.right > 0
            smallerHeight.isEnabled = height - step >= step
            largerHeight.isEnabled = space.top > 0 || space.bottom > 0
            val format = NumberFormat.getNumberInstance(context.resources.configuration.locales[0])
            dimensions.text = context.getString(R.string.widget_size_cells, format.format(width), format.format(height))
        }
    }
}
