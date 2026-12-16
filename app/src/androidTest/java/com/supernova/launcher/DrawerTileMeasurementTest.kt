package com.supernova.launcher

import android.graphics.drawable.ColorDrawable
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.DrawerGroupType
import com.supernova.launcher.ui.AppDrawerAdapter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrawerTileMeasurementTest {
    @Test
    fun folderOnlyTabMeasuresBeforeAnyAppsAndAfterRowFit() = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val parent = RecyclerView(context).apply { layoutManager = GridLayoutManager(context, 4) }
        val adapter = AppDrawerAdapter(
            appCatalog = context.appGraph.catalog,
            decorateIcon = { icon, _ -> icon },
            onClick = { _, _ -> },
            onLongPress = { _, _ -> },
            onWebSearch = {}
        )
        fun folder(name: String) = AppDrawerAdapter.FolderEntry(
            DrawerGroup(name, emptySet(), type = DrawerGroupType.FOLDER), ColorDrawable(), emptyList()
        )

        adapter.tileWidthPx = (80 * context.resources.displayMetrics.density).toInt()
        assertNull(adapter.measureTile(parent))
        adapter.submit(emptyList(), listOf(folder("A"), folder("A long folder name that wraps across lines")))
        val measured = requireNotNull(adapter.measureTile(parent))
        assertTrue(measured[0] > measured[1])
        assertTrue(measured[1] > 0)

        adapter.tileContentPx = measured[0]
        adapter.tileCompactPx = measured[1]
        adapter.tileHeightPx = measured[1]
        assertArrayEquals(measured, adapter.measureTile(parent))

        adapter.setDisplay(iconScale = 1f, showLabels = false)
        val iconOnly = requireNotNull(adapter.measureTile(parent))
        assertTrue(iconOnly[0] in 1 until measured[1])
        assertArrayEquals(intArrayOf(iconOnly[0], iconOnly[0]), iconOnly)
    }
}
