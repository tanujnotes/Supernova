package com.supernova.launcher

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import android.view.View
import android.view.View.MeasureSpec
import androidx.core.graphics.createBitmap
import androidx.recyclerview.widget.GridLayoutManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.ui.BadgeDrawable
import com.supernova.launcher.ui.BadgeSpec
import com.supernova.launcher.ui.BadgeStyle
import com.supernova.launcher.ui.FolderMemberAdapter
import com.supernova.launcher.ui.FolderParts
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FolderBadgeTest {
    @Test
    fun cornerCountsReachAboveBothTheGridAndTheNextRow() = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val context = ContextThemeWrapper(target, R.style.Theme_Supernova)
        val density = context.resources.displayMetrics.density
        val popup = FolderParts(context).takeCard()
        val grid = popup.folderGrid
        val width = (76 * density).toInt()
        val spec = BadgeSpec(BadgeStyle.NUMERIC, color = Color.RED, onCorner = true)
        val adapter = FolderMemberAdapter(context.appGraph.catalog, false, onClick = {}, onLongPress = { _, _ -> })
        adapter.cellWidthPx = width
        adapter.shortcutIcon = { ColorDrawable(Color.TRANSPARENT) }
        adapter.decorateIcon = { icon, _ -> BadgeDrawable(requireNotNull(icon), 1, spec, density) }
        adapter.submit(List(2) { LauncherItem(it.toString(), ItemType.SHORTCUT) })
        grid.layoutManager = GridLayoutManager(context, 1)
        grid.layoutParams.width = width
        grid.adapter = adapter

        val card = popup.folderCard
        val limit = MeasureSpec.makeMeasureSpec(width * 4, MeasureSpec.AT_MOST)
        card.measure(limit, limit)
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
        val image = createBitmap(card.width, card.height)
        card.draw(Canvas(image))
        for (row in 0..1) {
            val tile = grid.getChildAt(row)
            val bounds = Rect(0, 0, tile.width, tile.height)
            card.offsetDescendantRectToMyCoords(tile, bounds)
            val icon = tile.findViewById<View>(R.id.icon)
            // Inside the red cap, above the tile's top edge.
            val x = bounds.left + icon.right - (3 * density).toInt()
            assertEquals("Row $row", Color.RED, image.getPixel(x, bounds.top - 1))
        }
    }
}
