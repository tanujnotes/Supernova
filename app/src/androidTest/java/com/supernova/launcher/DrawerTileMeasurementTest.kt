package com.supernova.launcher

import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.DrawerGroupType
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.search.SearchResult
import com.supernova.launcher.ui.AppDrawerAdapter
import com.supernova.launcher.ui.SearchResultsAdapter
import com.supernova.launcher.ui.dp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrawerTileMeasurementTest {
    @Test
    fun searchMatchesDrawerIconSizeAndAlignsShortcutAndProviderLeftEdges() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Supernova)
            val catalog = context.appGraph.catalog
            val parent = RecyclerView(context).apply { layoutManager = GridLayoutManager(context, 4) }
            val drawer = AppDrawerAdapter(
                appCatalog = catalog, decorateIcon = { icon, _ -> icon },
                onClick = { _, _ -> }, onLongPress = { _, _ -> }, onWebSearch = {}
            )
            val prefs = LauncherPrefs(drawerPaddingH = 12)
            val cell = context.dp(80)
            val side = context.dp(prefs.drawerPaddingH)
            val app = LaunchableApp(context.packageName, LauncherActivity::class.java.name, "Test")
            drawer.tileWidthPx = cell
            drawer.setDisplay(1.25f, true, prefs)
            drawer.submit(listOf(app))
            val tile = drawer.createViewHolder(parent, drawer.getItemViewType(0))
            drawer.bindViewHolder(tile, 0)
            val expected = tile.itemView.findViewById<View>(R.id.appIcon).layoutParams.width
            val callbacks = SearchResultsAdapter.Callbacks(
                onApp = { _, _ -> }, onShortcut = { _, _ -> }, onContact = {},
                onContactCall = {}, onContactMessage = {}, onChip = { _, _ -> }, onWeb = {},
                onCopyCalculation = {}, onFrequentApp = { _, _ -> }, onFolder = {}, onAppInfo = {}
            )
            val search = SearchResultsAdapter(catalog, callbacks)
            search.tileLook = drawer.tileLook(context)
            val shortcut = SearchResult.Shortcut(app.packageName, "id", "Test", 0L, null)
            val second = shortcut.copy(shortcutId = "second")
            search.submitResults(listOf(SearchResult.App(app), shortcut, second), "Te", null, prefs)
            fun row(index: Int): View {
                val holder = search.createViewHolder(parent, search.getItemViewType(index))
                search.bindViewHolder(holder, index)
                return holder.itemView.apply {
                    measure(View.MeasureSpec.makeMeasureSpec(4 * cell + 2 * side, View.MeasureSpec.EXACTLY), 0)
                    layout(0, 0, measuredWidth, measuredHeight)
                }
            }
            val icon = row(0).findViewById<View>(R.id.appIcon)
            val action = row(1).findViewById<View>(R.id.resultIcon)
            assertEquals(expected, icon.width)
            assertEquals(expected, icon.height)
            val left = (icon.parent as View).left + icon.left
            assertEquals(side + (cell - expected) / 2, left)
            assertEquals(left, action.left)
            // Only the first shortcut gets a gap, even when the row is reused.
            val holder = search.createViewHolder(parent, search.getItemViewType(1))
            fun topMargin(index: Int): Int {
                search.onBindViewHolder(holder, index)
                return (holder.itemView.layoutParams as RecyclerView.LayoutParams).topMargin
            }
            assertEquals(context.resources.getDimensionPixelSize(R.dimen.space_ms), topMargin(1))
            assertEquals(0, topMargin(2))
            val recentTop = context.dp(12) + context.dp(6)
            search.drawerIconTop = recentTop
            val result = row(0).findViewById<View>(R.id.appIcon)
            assertEquals(recentTop, (result.parent as View).top + result.top)
            search.drawerIconTop = null
            val normal = row(0).findViewById<View>(R.id.appIcon)
            assertEquals(context.dp(12), (normal.parent as View).top + normal.top)
            val providers = row(search.itemCount - 1) as android.view.ViewGroup
            val first = providers.getChildAt(0)
            val last = providers.getChildAt(providers.childCount - 1)
            assertEquals(action.width, first.width - first.paddingLeft - first.paddingRight)
            assertEquals(action.height, first.height - first.paddingTop - first.paddingBottom)
            assertEquals(left, first.left + first.paddingLeft)
            assertEquals(left, providers.width - last.right + last.paddingRight)
            for (index in 1 until providers.childCount) {
                assertTrue(providers.getChildAt(index).left >= providers.getChildAt(index - 1).right)
            }
        }
    }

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
