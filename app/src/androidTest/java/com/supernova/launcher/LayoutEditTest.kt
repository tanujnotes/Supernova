package com.supernova.launcher

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Point
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.supernova.launcher.data.PlacementSpots
import com.supernova.launcher.data.BackupPayload
import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.FolderCopy
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.ui.DesktopSearchBarConfig
import com.supernova.launcher.ui.DockBar
import com.supernova.launcher.ui.DrawerStyle
import com.supernova.launcher.ui.HomeOrientation
import com.supernova.launcher.ui.SearchBarConfig
import com.supernova.launcher.ui.ExternalActions
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.viewpager2.widget.ViewPager2
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.Pref
import com.supernova.launcher.data.WorkspaceGeometry
import com.supernova.launcher.data.supernovaStore
import com.supernova.launcher.widget.SupernovaWidgetHost
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// The edits a user makes to the home screen, made for real on a device: an
// icon dragged to a free cell, an icon moved by its screen reader action,
// and a backup restored over a changed layout.
//
// Unlike SmokeTest these change the layout and the settings. Each test
// starts by remembering the store that holds both, key for key, and ends by
// putting exactly that back, along with the automatic backups folder,
// whether it passed or not: the phone is left as it was found. Run them the
// way SmokeTest's header says, never with Gradle's connected tests.
@RunWith(AndroidJUnit4::class)
class LayoutEditTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val context = instrumentation.targetContext
    private val appId = context.packageName
    private val graph = context.appGraph

    private lateinit var backup: String
    private lateinit var storeBefore: Preferences
    private lateinit var modelBefore: LauncherModel
    private lateinit var prefsBefore: LauncherPrefs
    private val autoBackups = File(context.filesDir, "auto_backups")
    private val autoBackupsKept = File(context.cacheDir, "layout-edit-test-auto-backups")

    @Before
    fun rememberTheLayout() {
        runBlocking {
            storeBefore = context.supernovaStore.data.first()
            prefsBefore = graph.preferences.snapshot()
            modelBefore = graph.repository.modelFlow.first()
            backup = graph.repository.exportBackup()
        }
        autoBackupsKept.deleteRecursively()
        if (autoBackups.exists()) autoBackups.copyRecursively(autoBackupsKept, overwrite = true)

        // By class: this build needn't be the default home app.
        context.startActivity(
            Intent(context, LauncherActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        assertTrue("the home screen didn't draw", shows("workspacePager"))
        // The page is there before its icons are: a fresh process binds
        // them once they have been rendered.
        modelBefore.items.firstOrNull { it.container == ContainerType.WORKSPACE && it.label.isNotBlank() }
            ?.let { device.wait(Until.hasObject(By.desc(it.label)), WAIT_MS) }
        device.waitForIdle()
        // Started while already in front, the launcher takes this as the
        // home button pressed again, which may be set to open the drawer.
        if (device.hasObject(By.res(appId, "drawerSheet"))) {
            device.pressBack()
            device.wait(Until.gone(By.res(appId, "drawerSheet")), WAIT_MS)
        }
    }

    // The store as it was, key for key: not a backup import, which would
    // leave every setting stored where before only the changed ones were.
    @After
    fun putTheLayoutBack() {
        runBlocking {
            context.supernovaStore.edit { store ->
                store.clear()
                store += storeBefore
            }
            assertEquals("the layout wasn't restored", modelBefore, graph.repository.modelFlow.first())
            assertEquals("the settings weren't restored", prefsBefore, graph.preferences.snapshot())
        }
        autoBackups.deleteRecursively()
        if (autoBackupsKept.exists()) autoBackupsKept.copyRecursively(autoBackups, overwrite = true)
        autoBackupsKept.deleteRecursively()
    }

    @Test
    fun landscapePhoneMovesDockAndSearchToTheSideAndBack() {
        assumeFalse(com.supernova.launcher.data.DeviceProfile.isWide(context))
        runBlocking {
            graph.preferences.set(Pref.dockEnabled, true)
            graph.preferences.set(Pref.dockOverlay, false)
            graph.preferences.set(Pref.dockCount, 5)
            graph.preferences.set(Pref.searchBarWidgetId, -1)
            graph.preferences.set(Pref.searchBarConfig, SearchBarConfig(DesktopSearchBarConfig.FRESH).encode())
        }
        fun rotate(orientation: HomeOrientation) {
            runBlocking { graph.preferences.set(Pref.homeOrientation, orientation.name) }
            val landscape = orientation == HomeOrientation.LANDSCAPE
            val until = android.os.SystemClock.uptimeMillis() + WAIT_MS
            while ((device.displayWidth > device.displayHeight) != landscape &&
                android.os.SystemClock.uptimeMillis() < until) Thread.sleep(50)
            device.waitForIdle()
        }
        rotate(HomeOrientation.LANDSCAPE)
        onLauncher { activity ->
            val dock = activity.findViewById<DockBar>(R.id.dockBar)
            val search = activity.findViewById<View>(R.id.desktopSearchBar)
            val pager = activity.findViewById<View>(R.id.workspacePager)
            assertTrue(dock.vertical && dock.height > dock.width)
            assertTrue(search.isShown && search.height > search.width)
            assertTrue(pager.height > pager.rootView.height * 0.65f)
            val last = dock.slots.getChildAt(4)
            assertEquals(0, (last.getTag(R.id.tag_dock_rank) as Int) % 5)
            assertTrue(last.top > dock.slots.getChildAt(0).bottom)
            val widget = dock.axis(5).widget(slot = 0, span = 2, inset = 0)
            assertEquals(3f, widget.cellY, 0f)
            assertEquals(2f, widget.spanY, 0f)
            assertEquals(1, widget.cols)
            if (dock.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                assertTrue(search.right <= dock.left && dock.right <= pager.left)
            } else {
                assertTrue(pager.right <= dock.left && dock.right <= search.left)
            }
        }
        rotate(HomeOrientation.PORTRAIT)
        onLauncher { activity ->
            val dock = activity.findViewById<DockBar>(R.id.dockBar)
            val search = activity.findViewById<View>(R.id.desktopSearchBar)
            assertFalse(dock.vertical)
            val widget = dock.axis(5).widget(slot = 0, span = 2, inset = 0)
            assertEquals(2f, widget.spanX, 0f)
            assertEquals(1, widget.rows)
            assertTrue(dock.width > dock.height && dock.height > 0)
            assertTrue(search.width > search.height && search.top >= dock.bottom)
            assertEquals(0, (dock.slots.getChildAt(0).getTag(R.id.tag_dock_rank) as Int) % 5)
        }
    }

    @Test
    fun doubleTapRemoveInEditHomeKeepsTheFirstPageUndoable() {
        val icons = List(3) { page ->
            LauncherItem(
                id = "page-$page", itemType = ItemType.APP, page = page, label = "Page $page",
                packageName = appId, className = "com.supernova.launcher.SettingsLauncherAlias"
            )
        }
        val prefs = prefsBefore.copy(desktopLocked = false, undoRemove = true, infiniteScroll = false)
        val raw = Json.encodeToString(BackupPayload(1, 0L, LauncherModel(items = icons, pageCount = 3), prefs))
        runBlocking { graph.repository.importBackup(raw, { _, _ -> true }, { _, _ -> false }) }
        device.waitForIdle()
        onLauncher { it.findViewById<ViewPager2>(R.id.workspacePager).setCurrentItem(0, false) }
        device.waitForIdle()
        fun bounds(id: Int) = android.graphics.Rect().also { rect ->
            onLauncher { assertTrue(it.findViewById<View>(id).getGlobalVisibleRect(rect)) }
        }
        val pager = bounds(R.id.workspacePager)
        val x = pager.centerX()
        val y = pager.centerY()
        device.swipe(x, y, x, y, 160)
        assertTrue("Edit Home did not open", shows("editRemovePage"))
        device.waitForIdle()
        // Input injection can take longer than the double-tap window on CI.
        // Deliver both clicks together. PageRemovalTest covers the timing boundary.
        onLauncher { activity ->
            val remove = activity.findViewById<View>(R.id.editRemovePage)
            assertTrue(remove.isShown && remove.isEnabled)
            repeat(2) { assertTrue(remove.performClick()) }
        }
        assertTrue("Undo did not appear", shows("snackbar_action"))
        fun checkPages(expected: List<LauncherItem>) {
            val model = runBlocking { graph.repository.modelFlow.first() }
            assertEquals(expected.size, model.pageCount)
            assertEquals(expected, model.items.sortedBy { it.page })
        }
        checkPages(listOf(icons[1].copy(page = 0), icons[2].copy(page = 1)))
        val undo = bounds(com.google.android.material.R.id.snackbar_action)
        device.click(undo.centerX(), undo.centerY())
        assertNotNull(awaitItem(icons.first().id) { it.page == 0 })
        checkPages(icons)
    }

    @Test
    fun anIconDragsToAFreeCell() {
        assumeFalse("the desktop is locked", prefsBefore.desktopLocked)
        val cols = prefsBefore.gridCols
        val rows = prefsBefore.gridRows
        val page = modelBefore.defaultPage
        val icon = iconsOnPage(page).firstOrNull()
        val free = WorkspaceGeometry.findFreeCell(modelBefore, page, 1, 1, cols, rows)
        assumeNotNull("no icon to drag on the main page", icon)
        assumeNotNull("no free cell on the main page", free)
        val view = device.findObject(By.desc(icon!!.label))

        // The grid as the page lays it out, checked against where the icon
        // itself sits before anything is dragged by it.
        val pager = device.findObject(By.res(appId, "workspacePager")).visibleBounds
        val density = context.resources.displayMetrics.density
        val padH = (prefsBefore.desktopPaddingH * density).toInt()
        val padV = (prefsBefore.desktopPaddingV * density).toInt()
        val cellW = (pager.width() - padH * 2) / cols.toFloat()
        val cellH = (pager.height() - padV * 2) / rows.toFloat()
        fun onScreen(cellX: Float, cellY: Float) =
            Point((pager.left + padH + cellX * cellW).toInt(), (pager.top + padV + cellY * cellH).toInt())
        val expected = cellOf(icon).let { (cellX, cellY) -> onScreen(cellX + HALF, cellY + HALF) }
        val actual = view.visibleCenter
        assumeTrue(
            "the page's cells aren't where this test works them out to be",
            abs(actual.x - expected.x) < cellW / 2 && abs(actual.y - expected.y) < cellH / 2
        )

        view.drag(onScreen(free!!.first + HALF, free.second + HALF), DRAG_SPEED)

        val moved = awaitItem(icon.id) { it.page == page && sitsOn(it, free.first, free.second) }
        assertNotNull("the icon didn't land on the free cell ${free.first},${free.second}", moved)
        assertEquals(ContainerType.WORKSPACE, moved!!.container)
    }

    @Test
    fun savingMembersReturnsToTheUpdatedFolder() {
        assumeFalse(prefsBefore.desktopLocked)
        val cols = prefsBefore.gridCols
        val rows = prefsBefore.gridRows
        val page = modelBefore.defaultPage
        val free = WorkspaceGeometry.findFreeCell(modelBefore, page, 1, 1, cols, rows)
        assumeNotNull("no free cell for the folder", free)
        // The disposable home has one icon. Use the apps available to the checklist.
        val apps = graph.catalog.listLaunchableApps()
        assertTrue("need two folder members and a third app to select", apps.size >= 3)
        val name = "Test checklist"
        runBlocking {
            graph.preferences.set(Pref.folderShowName, true)
            graph.repository.addFolderToWorkspace(
                DrawerGroup(name, emptySet()), apps.take(2).map { FolderCopy.App(it) },
                page, free!!.first, free.second, cols, rows
            )
        }
        val folder = runBlocking { graph.repository.modelFlow.first() }.items.single { it.label == name }
        // Rendering the member icons can replace the first folder view.
        val folderIcon = By.descContains(name)
        assertTrue("the folder didn't appear", device.wait(Until.hasObject(folderIcon), WAIT_MS))
        device.waitForIdle()
        device.findObject(folderIcon).click()
        device.wait(Until.findObject(By.res(appId, "folderEditButton")), WAIT_MS).click()
        device.wait(Until.findObject(By.text(context.getString(R.string.select_apps))), WAIT_MS).click()
        device.wait(Until.findObject(By.clazz(android.widget.CheckedTextView::class.java).checked(false)), WAIT_MS)
            .click()
        device.findObject(By.text(context.getString(R.string.save))).click()
        assertTrue("the card did not reopen", shows("folderGrid"))
        val after = runBlocking { graph.repository.modelFlow.first() }
        assertEquals(3, after.items.count { it.folderId == folder.id })
        device.pressBack()
    }

    @Test
    fun movingAWidgetKeepsResizeActionsAndItsSize() {
        assumeFalse(prefsBefore.desktopLocked)
        val cols = prefsBefore.gridCols
        val rows = prefsBefore.gridRows
        val page = modelBefore.defaultPage
        val free = WorkspaceGeometry.findFreeCell(modelBefore, page, 2, 2, cols, rows)
        assumeNotNull(free)
        val label = "Test widget"
        // An unbound widget uses the launcher's placeholder. No host id is allocated.
        val model = runBlocking {
            graph.repository.addWidget(
                page, free!!.first, free.second, cols, rows, AppWidgetManager.INVALID_APPWIDGET_ID,
                "test.invalid/.Widget", label, 2, 2
            )
            graph.repository.modelFlow.first()
        }
        val widget = model.items.single { it.label == label }
        val spot = PlacementSpots.page(model, widget, page, cols, rows)
            .filterIsInstance<PlacementSpots.Cell>().firstOrNull { !PlacementSpots.isWhere(it, widget) }
        assumeNotNull(spot)
        assertTrue(device.wait(Until.hasObject(By.text(label)), WAIT_MS))
        val node = checkNotNull(findNode(instrumentation.uiAutomation.rootInActiveWindow) { it.text == label })
        val actions = node.actionList.map { it.id }
        assertTrue(R.id.a11y_narrower in actions && R.id.a11y_shorter in actions && R.id.a11y_remove in actions)
        assertFalse(R.id.a11y_move_right in actions)
        assertTrue(node.performAction(R.id.a11y_move_item))
        val said = context.getString(R.string.a11y_spot_cell, spot!!.row, spot.column)
        device.wait(Until.findObject(By.desc(said)), WAIT_MS)
        val target = checkNotNull(findNode(instrumentation.uiAutomation.rootInActiveWindow) {
            it.contentDescription == said
        })
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        val moved = checkNotNull(awaitItem(widget.id) { sitsOn(it, spot.cellX, spot.cellY) })
        assertEquals(2 to 2, WorkspaceGeometry.wholeSpans(WorkspaceGeometry.itemRect(moved, cols, rows)))
    }

    private fun onLauncher(block: (LauncherActivity) -> Unit) {
        instrumentation.runOnMainSync {
            block(ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<LauncherActivity>().single())
        }
    }

    @Test
    fun pullingDownAtDrawerTopOpensSearchOverTheDrawer() =
        pullForSearch(DrawerStyle.VERTICAL_GRID, "drawerRecycler", down = true)

    @Test
    fun pullingDownOnADrawerPageOpensSearch() =
        pullForSearch(DrawerStyle.PAGED_GRID, "drawerPager", down = true)

    @Test
    fun pullingUpOnADrawerPageStillOpensSearch() =
        pullForSearch(DrawerStyle.PAGED_GRID, "drawerPager", down = false)

    private fun pullForSearch(style: DrawerStyle, id: String, down: Boolean) {
        runBlocking {
            graph.preferences.set(Pref.drawerStyle, style)
            graph.preferences.set(Pref.drawerAutoKeyboard, false)
            graph.preferences.set(Pref.drawerRememberPosition, false)
            graph.preferences.set(Pref.drawerPullToSearch, true)
            graph.preferences.set(Pref.drawerBgOpacity, 0f)
        }
        device.waitForIdle()
        context.startActivity(ExternalActions.intentFor(context, GestureBinding(GestureAction.OPEN_DRAWER)))
        assertTrue(shows(id))
        device.waitForIdle()
        val area = checkNotNull(device.findObject(By.res(appId, id))).visibleBounds
        val x = area.centerX()
        val distance = area.height() / 4 * if (down) 1 else -1
        device.swipe(x, area.centerY() - distance, x, area.centerY() + distance, 24)
        assertTrue("Search did not open", shows("searchInput"))
        device.waitForIdle()
        onLauncher { activity ->
            assertEquals(0f, activity.findViewById<View>(R.id.drawerSheet).alpha, 0f)
        }
        device.pressBack()
        device.waitForIdle()
        if (device.hasObject(By.res(appId, "searchInput"))) device.pressBack()
        assertTrue("The pull dismissed the drawer", shows(id))
        device.pressBack()
    }

    @Test
    fun windowSearchMatchesPillInsetsAndKeepsTabsUntilTyping() {
        runBlocking {
            graph.preferences.set(Pref.searchWindowMode, com.supernova.launcher.data.SearchWindowMode.WINDOW)
            graph.preferences.set(Pref.searchRecentApps, true)
        }
        device.waitForIdle()
        context.startActivity(ExternalActions.intentFor(context, GestureBinding(GestureAction.OPEN_SEARCH)))
        assertTrue(shows("searchInput"))
        device.waitForIdle()
        val tab = By.text(context.getString(R.string.search_tab_recent))
        assertTrue(device.wait(Until.hasObject(tab), WAIT_MS))
        onLauncher { activity ->
            val panel = activity.findViewById<View>(R.id.searchOverlay)
            val field = activity.findViewById<View>(R.id.searchPill)
            assertTrue(panel.clipToOutline)
            assertEquals(field.left - panel.paddingLeft, field.top)
            assertEquals(panel.width - panel.paddingRight - field.right, field.top)
            activity.findViewById<android.widget.EditText>(R.id.searchInput).setText("ma")
        }
        assertTrue(device.wait(Until.gone(tab), WAIT_MS))
        device.pressBack()
        device.waitForIdle()
        if (device.hasObject(By.res(appId, "searchInput"))) device.pressBack()
    }

    @Test
    fun reopeningSearchUsesTheNewDrawerOpacity() {
        runBlocking {
            graph.preferences.set(Pref.searchWindowMode, com.supernova.launcher.data.SearchWindowMode.IMMERSIVE)
        }
        for (opacity in listOf(0f, 1f)) {
            runBlocking { graph.preferences.set(Pref.drawerBgOpacity, opacity) }
            device.waitForIdle()
            context.startActivity(ExternalActions.intentFor(context, GestureBinding(GestureAction.OPEN_SEARCH)))
            assertTrue(shows("searchInput"))
            device.waitForIdle()
            onLauncher { activity ->
                val panel = activity.findViewById<View>(R.id.searchOverlay)
                assertEquals((255 * opacity).toInt(), panel.background.alpha)
            }
            device.pressBack()
            device.waitForIdle()
            if (device.hasObject(By.res(appId, "searchInput"))) device.pressBack()
            device.waitForIdle()
        }
    }

    @Test
    fun zoomReturnsToAVisibleDefaultPage() {
        runBlocking {
            graph.preferences.set(Pref.removeEmptyPages, false)
            graph.preferences.set(Pref.infiniteScroll, false)
            graph.preferences.set(Pref.homeReturnToDefaultPage, true)
            graph.preferences.set(Pref.disableAnimations, false)
            graph.preferences.set(Pref.scrollEffect, com.supernova.launcher.ui.ScrollEffect.ZOOM)
            if (modelBefore.pageCount == 1) graph.repository.addPage()
        }
        device.waitForIdle()
        onLauncher { activity ->
            val pager = activity.findViewById<ViewPager2>(R.id.workspacePager)
            pager.setCurrentItem(if (modelBefore.defaultPage == 0) 1 else 0, false)
        }
        device.waitForIdle()
        context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings")), WAIT_MS))
        device.waitForIdle()
        context.startActivity(Intent(context, LauncherActivity::class.java).setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue(shows("workspacePager"))
        device.waitForIdle()
        onLauncher { activity ->
            val pager = activity.findViewById<ViewPager2>(R.id.workspacePager)
            assertEquals(modelBefore.defaultPage, pager.currentItem)
            val list = pager.getChildAt(0) as androidx.recyclerview.widget.RecyclerView
            val page = checkNotNull(list.layoutManager?.findViewByPosition(pager.currentItem))
            assertEquals(1f, page.alpha, 0.01f)
            assertEquals(1f, page.scaleX, 0.01f)
        }
    }

    @Test
    fun twoQuickHomeFlicksAdvanceTwiceWithAnimationsOff() {
        runBlocking {
            graph.preferences.set(Pref.removeEmptyPages, false)
            graph.preferences.set(Pref.infiniteScroll, false)
            graph.preferences.set(Pref.disableAnimations, true)
            repeat((3 - modelBefore.pageCount).coerceAtLeast(0)) { graph.repository.addPage() }
        }
        device.waitForIdle()
        onLauncher { it.findViewById<ViewPager2>(R.id.workspacePager).setCurrentItem(0, false) }
        device.waitForIdle()
        fun pair(from: Int, to: Int, first: Int, second: Int) {
            onLauncher { activity ->
                val pager = activity.findViewById<ViewPager2>(R.id.workspacePager)
                assertEquals(from, pager.currentItem)
                val rtl = pager.layoutDirection == View.LAYOUT_DIRECTION_RTL
                val y = pager.top + pager.height * 0.48f
                val start = android.os.SystemClock.uptimeMillis() - 240
                // Both releases in one frame: the second press can arrive
                // before ViewPager2 has published the first destination.
                listOf(first, second).forEachIndexed { index, direction ->
                    val sign = if (rtl) direction else -direction
                    val down = start + index * 120
                    fun touch(action: Int, time: Long, fraction: Float) {
                        val x = pager.left + pager.width * (0.5f + sign * fraction)
                        val event = MotionEvent.obtain(down, down + time, action, x, y, 0)
                        activity.dispatchTouchEvent(event)
                        event.recycle()
                    }
                    touch(MotionEvent.ACTION_DOWN, 0, -0.23f)
                    touch(MotionEvent.ACTION_MOVE, 22, -0.13f)
                    touch(MotionEvent.ACTION_MOVE, 50, 0f)
                    touch(MotionEvent.ACTION_MOVE, 76, 0.12f)
                    touch(MotionEvent.ACTION_UP, 100, 0.23f)
                }
            }
            device.waitForIdle()
            onLauncher { activity ->
                val pager = activity.findViewById<ViewPager2>(R.id.workspacePager)
                assertEquals(to, pager.currentItem)
                assertEquals(ViewPager2.SCROLL_STATE_IDLE, pager.scrollState)
            }
        }
        pair(0, 2, 1, 1)
        pair(2, 0, -1, -1)
        pair(0, 0, 1, -1)
        pair(0, 0, -1, -1)
    }

    @Test
    fun downwardFlickWithASmallReversalClosesTheDrawer() = flickDrawer(sidewaysStart = false)

    @Test
    fun downwardFlickWithASidewaysStartClosesTheDrawer() = flickDrawer(sidewaysStart = true)

    private fun flickDrawer(sidewaysStart: Boolean) {
        runBlocking {
            graph.preferences.set(Pref.drawerStyle, DrawerStyle.VERTICAL_GRID)
            graph.preferences.set(Pref.drawerTransition, com.supernova.launcher.ui.DrawerTransition.ZOOM)
            graph.preferences.set(Pref.drawerAutoKeyboard, false)
            graph.preferences.set(Pref.drawerRememberPosition, false)
            graph.preferences.set(Pref.drawerPullToSearch, false)
            graph.preferences.set(Pref.drawerTabBar, com.supernova.launcher.ui.DrawerTabBar.TOP)
            graph.preferences.set(Pref.drawerGroups, setOf(DrawerGroup("Other", emptySet()).encode()))
        }
        device.waitForIdle()
        context.startActivity(ExternalActions.intentFor(context, GestureBinding(GestureAction.OPEN_DRAWER)))
        assertTrue(shows("drawerRecycler"))
        device.waitForIdle()
        onLauncher { activity ->
            val area = android.graphics.Rect()
            assertTrue(activity.findViewById<View>(R.id.drawerRecycler).getGlobalVisibleRect(area))
            val start = android.os.SystemClock.uptimeMillis() - 100
            fun touch(action: Int, ms: Long, offset: Float) {
                val x = if (sidewaysStart && ms > 0) area.centerX() - area.width() * 0.12f else area.centerX().toFloat()
                val event = MotionEvent.obtain(start, start + ms, action, x, area.centerY() + area.height() * offset, 0)
                activity.dispatchTouchEvent(event)
                event.recycle()
            }
            touch(MotionEvent.ACTION_DOWN, 0, 0f)
            touch(MotionEvent.ACTION_MOVE, 20, if (sidewaysStart) 0.01f else 0.05f)
            touch(MotionEvent.ACTION_MOVE, 50, 0.15f)
            touch(MotionEvent.ACTION_MOVE, 70, 0.23f)
            touch(MotionEvent.ACTION_MOVE, 90, 0.22f)
            touch(MotionEvent.ACTION_UP, 100, 0.22f)
        }
        device.waitForIdle()
        assertFalse(device.hasObject(By.res(appId, "drawerSheet")))
    }

    @Test
    fun rememberingDrawerPositionRestoresTheRowAfterATabSwitch() {
        runBlocking {
            graph.preferences.set(Pref.drawerStyle, DrawerStyle.VERTICAL_GRID)
            graph.preferences.set(Pref.drawerColumns, 2)
            graph.preferences.set(Pref.drawerRows, 3)
            graph.preferences.set(Pref.drawerAutoKeyboard, false)
            graph.preferences.set(Pref.drawerRememberPosition, true)
            graph.preferences.set(Pref.drawerTabBar, com.supernova.launcher.ui.DrawerTabBar.TOP)
            graph.preferences.set(Pref.drawerHideAllTab, false)
            graph.preferences.set(Pref.drawerDefaultTab, "")
            graph.preferences.set(Pref.drawerGroups, setOf(DrawerGroup("Other", emptySet()).encode()))
        }
        device.waitForIdle()
        context.startActivity(ExternalActions.intentFor(context, GestureBinding(GestureAction.OPEN_DRAWER)))
        assertTrue(shows("drawerRecycler"))
        device.waitForIdle()
        lateinit var list: androidx.recyclerview.widget.RecyclerView
        lateinit var tabs: com.google.android.material.tabs.TabLayout
        onLauncher {
            list = it.findViewById(R.id.drawerRecycler)
            tabs = it.findViewById(R.id.drawerTabs)
            assertEquals(2, (list.layoutManager as androidx.recyclerview.widget.GridLayoutManager).spanCount)
            list.scrollBy(0, list.height)
        }
        device.waitForIdle()
        // The scrollbar estimates unmeasured rows (including the header).
        // Compare the actual first visible tile and its position on screen.
        fun anchor(): Pair<Int, Int> {
            val layout = list.layoutManager as androidx.recyclerview.widget.GridLayoutManager
            val position = layout.findFirstVisibleItemPosition()
            return position to checkNotNull(layout.findViewByPosition(position)).top
        }
        lateinit var before: Pair<Int, Int>
        onLauncher {
            before = anchor()
            assertTrue(before.first > 0)
            checkNotNull(tabs.getTabAt(1)).select()
        }
        device.waitForIdle()
        onLauncher { checkNotNull(tabs.getTabAt(0)).select() }
        device.waitForIdle()
        onLauncher { assertEquals(before, anchor()) }
        device.pressBack()
    }

    @Test
    fun pagedDrawerCrossesTabsAtPageBoundaries() {
        val members = graph.catalog.listLaunchableApps().filterNot { it.work || it.privateSpace }
            .take(8).map { "${it.userSerial}/${it.packageName}/${it.className}" }.toSet()
        runBlocking {
            graph.preferences.set(Pref.drawerStyle, DrawerStyle.PAGED_GRID)
            graph.preferences.set(Pref.drawerColumns, 2)
            graph.preferences.set(Pref.drawerRows, 2)
            graph.preferences.set(Pref.drawerInfiniteScroll, false)
            graph.preferences.set(Pref.drawerAutoKeyboard, false)
            graph.preferences.set(Pref.drawerRememberPosition, false)
            graph.preferences.set(Pref.drawerTabBar, com.supernova.launcher.ui.DrawerTabBar.TOP)
            graph.preferences.set(Pref.drawerHideAllTab, false)
            graph.preferences.set(Pref.drawerDefaultTab, "")
            graph.preferences.set(Pref.drawerTabsNoSwipe, false)
            graph.preferences.set(Pref.drawerTabsLoop, false)
            graph.preferences.set(Pref.drawerGroups, setOf(DrawerGroup("Other", members, keepInMain = true).encode()))
        }
        device.waitForIdle()
        context.startActivity(ExternalActions.intentFor(context, GestureBinding(GestureAction.OPEN_DRAWER)))
        assertTrue(shows("drawerPager"))
        device.waitForIdle()
        lateinit var pager: ViewPager2
        lateinit var tabs: com.google.android.material.tabs.TabLayout
        var last = 0
        onLauncher {
            pager = it.findViewById(R.id.drawerPager)
            tabs = it.findViewById(R.id.drawerTabs)
            last = checkNotNull(pager.adapter).itemCount - 1
            assertTrue(last > 0)
            pager.setCurrentItem(last, false)
        }
        device.waitForIdle()
        val area = checkNotNull(device.findObject(By.res(appId, "drawerPager"))).visibleBounds
        val quarter = area.width() / 4
        val dx = if (pager.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) -quarter else quarter
        fun swipe(distance: Int) {
            device.swipe(area.centerX() + distance, area.centerY(), area.centerX() - distance, area.centerY(), 22)
            device.waitForIdle()
        }
        swipe(dx)
        onLauncher {
            assertEquals(1, tabs.selectedTabPosition)
            assertEquals(0, pager.currentItem)
        }
        swipe(-dx)
        onLauncher {
            assertEquals(0, tabs.selectedTabPosition)
            assertEquals(last, pager.currentItem)
        }
        device.pressBack()
    }

    @Test
    fun pageTurnsUseShortPaneTitlesAndLeaveTheWindowTitleAlone() {
        runBlocking {
            graph.preferences.set(Pref.removeEmptyPages, false)
            graph.preferences.set(Pref.infiniteScroll, false)
            graph.preferences.set(Pref.drawerStyle, DrawerStyle.PAGED_GRID)
            // The automatic grid can fit every app on a fresh emulator on one page.
            graph.preferences.set(Pref.drawerColumns, 2)
            graph.preferences.set(Pref.drawerRows, 2)
            graph.preferences.set(Pref.drawerInfiniteScroll, false)
            graph.preferences.set(Pref.drawerAutoKeyboard, false)
            if (modelBefore.pageCount == 1) graph.repository.addPage()
        }
        device.waitForIdle()
        fun turn(pagerId: Int, paneId: Int) {
            instrumentation.runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<LauncherActivity>().single()
                val pager = activity.findViewById<ViewPager2>(pagerId)
                val count = checkNotNull(pager.adapter).itemCount
                assertTrue("${context.resources.getResourceEntryName(pagerId)} needs two pages, got $count", count > 1)
                val title = activity.title
                val target = if (pager.currentItem == 0) 1 else 0
                pager.setCurrentItem(target, false)
                val pane = activity.findViewById<android.view.View>(paneId)
                assertEquals(activity.getString(R.string.page_desc, target + 1, count), pane.accessibilityPaneTitle)
                assertEquals(title, activity.title)
            }
        }
        turn(R.id.workspacePager, R.id.workspacePager)
        context.startActivity(ExternalActions.intentFor(context, GestureBinding(GestureAction.OPEN_DRAWER)))
        assertTrue(shows("drawerPager"))
        device.waitForIdle()
        turn(R.id.drawerPager, R.id.drawerSheet)
        device.pressBack()
    }

    @Test
    fun feedAndHomeReturnNameTheirPanes() {
        runBlocking { graph.preferences.set(Pref.feedEnabled, true) }
        device.waitForIdle()
        context.startActivity(ExternalActions.intentFor(context, GestureBinding(GestureAction.OPEN_FEED)))
        assertTrue(shows("feedPane"))
        device.waitForIdle()
        val feed = findNode(instrumentation.uiAutomation.rootInActiveWindow) {
            it.paneTitle == context.getString(R.string.settings_section_feed)
        }
        assertNotNull(feed)
        device.pressBack()
        device.waitForIdle()
        val home = findNode(instrumentation.uiAutomation.rootInActiveWindow) {
            it.paneTitle == context.getString(
                R.string.home_page_pane_title, modelBefore.defaultPage + 1, modelBefore.pageCount
            )
        }
        assertNotNull(home)
    }

    @Test
    fun launcherActionsOpenTheDrawerAndSettings() {
        val home = awaitNode("Home icon") { node ->
            node.actionList.any { it.id == R.id.a11y_open_drawer }
        }
        assertTrue(home.actionList.any { it.id == R.id.a11y_launcher_settings })
        assertTrue(home.performAction(R.id.a11y_open_drawer))
        assertTrue(shows("drawerSheet"))
        val app = awaitNode("drawer app") { node -> node.actionList.any { it.id == R.id.a11y_app_info } }
        assertFalse(app.actionList.any { it.id == R.id.a11y_open_drawer })
        assertTrue(app.performAction(R.id.a11y_launcher_settings))
        assertTrue(shows("settingsTabs"))
        device.pressBack()
    }

    private fun openDrawerFromPage(groups: Set<String>, locked: Boolean) {
        runBlocking {
            graph.preferences.set(Pref.desktopLocked, locked)
            graph.preferences.set(Pref.drawerStyle, DrawerStyle.VERTICAL_GRID)
            graph.preferences.set(Pref.drawerAutoKeyboard, false)
            graph.preferences.set(Pref.drawerRememberPosition, false)
            graph.preferences.set(Pref.drawerFrequentRow, false)
            graph.preferences.set(Pref.drawerFoldersFirst, true)
            graph.preferences.set(Pref.drawerTabBar, com.supernova.launcher.ui.DrawerTabBar.TOP)
            graph.preferences.set(Pref.drawerHideAllTab, false)
            graph.preferences.set(Pref.drawerDefaultTab, "")
            graph.preferences.set(Pref.drawerGroups, groups)
        }
        device.waitForIdle()
        val open = context.getString(R.string.action_open_drawer)
        val pager = awaitNode("Home page") { it.viewIdResourceName == "$appId:id/workspacePager" }
        assertTrue(pager.actionList.any { it.label == context.getString(R.string.settings_title) })
        assertTrue(pager.performAction(pager.actionList.single { it.label == open }.id))
        assertTrue(shows("drawerRecycler"))
    }

    private fun moveDrawerApp(addToHome: Boolean) {
        device.waitForIdle()
        val app = awaitNode("Move to tab or folder") { node ->
            node.actionList.any { it.label == context.getString(R.string.a11y_move_to_group) }
        }
        assertEquals(addToHome, app.actionList.any { it.id == R.id.a11y_add_to_home })
        assertTrue(app.performAction(R.id.a11y_move_to_group))
    }

    private fun pickGroup(name: String, confirm: Boolean) {
        val row = awaitNode("group checkbox") { it.isCheckable && it.text?.startsWith(name) == true }
        assertFalse(row.isChecked)
        assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        awaitNode("checked group") { it.isChecked && it.text?.startsWith(name) == true }
        val button = if (confirm) "android:id/button1" else "android:id/button2"
        assertTrue(awaitNode(button) { it.viewIdResourceName == button }.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        assertTrue(device.wait(Until.gone(By.res("android", "button1")), WAIT_MS))
        device.waitForIdle()
    }

    private fun savedGroup() = runBlocking {
        graph.preferences.snapshot().drawerGroups.mapNotNull(DrawerGroup::decode).single()
    }

    @Test
    fun lockedHomeStillAllowsMovingToADrawerTabAndCancelling() {
        val tab = DrawerGroup("Test tab", emptySet())
        openDrawerFromPage(setOf(tab.encode()), locked = true)
        moveDrawerApp(addToHome = false)
        pickGroup(tab.name, confirm = false)
        assertTrue(savedGroup().members.isEmpty())
        moveDrawerApp(addToHome = false)
        pickGroup(tab.name, confirm = true)
        assertEquals(1, savedGroup().members.size)
        device.pressBack()
    }

    @Test
    fun drawerActionsCreateFillAndReorderAFolder() {
        openDrawerFromPage(emptySet(), locked = false)
        moveDrawerApp(addToHome = true)
        assertTrue(shows("newGroupName"))
        val name = "Test folder"
        device.findObject(By.res(appId, "newGroupName")).text = name
        device.findObject(By.res(appId, "newGroupCreate")).click()
        assertTrue(device.wait(Until.hasObject(By.descContains(name)), WAIT_MS))
        assertEquals(1, savedGroup().members.size)

        moveDrawerApp(addToHome = true)
        pickGroup(name, confirm = true)
        assertEquals(2, savedGroup().members.size)
        device.findObject(By.descContains(name)).click()
        assertTrue(shows("folderGrid"))
        device.waitForIdle()
        val first = awaitNode("folder member") { node ->
            node.actionList.any { it.id == R.id.a11y_move_item }
        }
        assertTrue(first.performAction(R.id.a11y_move_item))
        val second = context.getString(R.string.a11y_spot_position, 2, 2)
        val spot = awaitNode(second) { it.contentDescription == second }
        assertTrue(spot.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        device.waitForIdle()
        assertEquals(2, savedGroup().memberOrder.size)
        val moved = awaitNode("first app at position two") { it.contentDescription == first.contentDescription }
        val before = android.graphics.Rect().also(first::getBoundsInScreen)
        val after = android.graphics.Rect().also(moved::getBoundsInScreen)
        assertNotEquals(before, after)
        device.pressBack()
        device.pressBack()
    }

    private fun awaitNode(description: String, matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        repeat(POLLS) {
            findNode(instrumentation.uiAutomation.rootInActiveWindow, matches)?.let { return it }
            Thread.sleep(POLL_MS)
        }
        error("Missing accessibility node for $description")
    }

    @Test
    fun aScreenReaderMovesAnIconWithMoveItem() {
        assumeFalse("the desktop is locked", prefsBefore.desktopLocked)
        val page = modelBefore.defaultPage
        // An icon, and a free cell on its page other than its own.
        val choice = iconsOnPage(page).firstNotNullOfOrNull { icon ->
            PlacementSpots.page(modelBefore, icon, page, prefsBefore.gridCols, prefsBefore.gridRows)
                .filterIsInstance<PlacementSpots.Cell>()
                .firstOrNull { it.cellX != icon.cellX || it.cellY != icon.cellY }
                ?.let { icon to it }
        }
        assumeNotNull("no icon on the main page has a free cell to go to", choice)
        val (icon, spot) = choice!!

        // The way a screen reader reaches it: the icon's Move item, then the
        // spot that says the cell, double tapped.
        val node = findNode(instrumentation.uiAutomation.rootInActiveWindow) { it.contentDescription == icon.label }
        assertNotNull("the icon has no accessibility node", node)
        val moveItem = context.getString(R.string.a11y_move_item)
        val action = node!!.actionList.firstOrNull { it.label == moveItem }
        assertNotNull("the icon doesn't offer \"$moveItem\"", action)
        assertTrue("Move item wasn't taken", node.performAction(action!!.id))

        val said = context.getString(R.string.a11y_spot_cell, spot.row, spot.column)
        var target: android.view.accessibility.AccessibilityNodeInfo? = null
        val deadline = android.os.SystemClock.uptimeMillis() + WAIT_MS
        while (target == null && android.os.SystemClock.uptimeMillis() < deadline) {
            target = findNode(instrumentation.uiAutomation.rootInActiveWindow) { it.contentDescription == said }
            if (target == null) Thread.sleep(POLL_MS)
        }
        assertNotNull("no spot says \"$said\"", target)
        val click = android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK
        assertTrue("the spot wasn't taken", target!!.performAction(click))

        val moved = awaitItem(icon.id) { sitsOn(it, spot.cellX, spot.cellY) }
        assertNotNull("the icon didn't move to ${spot.cellX},${spot.cellY}", moved)
    }

    @Test
    fun importPreviewWritesNothingAndDropsMissingAppsAndEmptyFolders() = runBlocking {
        // No package, so nothing to find missing: it stays.
        val kept = LauncherItem(
            id = "kept-fixture", itemType = ItemType.SHORTCUT, label = "Kept", intentUri = "https://example.com"
        )
        // A folder whose only app is gone goes with it.
        val folder = LauncherItem(id = "folder-fixture", itemType = ItemType.FOLDER, label = "Folder", cellX = 1)
        val missing = LauncherItem(
            id = "missing-fixture", itemType = ItemType.APP, packageName = "fixture.missing.app",
            className = "fixture.missing.app.Main", label = "Missing app",
            container = ContainerType.FOLDER, folderId = folder.id
        )
        // As another launcher's folder of only folders arrives.
        val emptyFolder = LauncherItem(
            id = "empty-folder-fixture", itemType = ItemType.FOLDER, label = "Empty", cellX = 2
        )
        val raw = Json.encodeToString(
            BackupPayload(1, 0L, LauncherModel(items = listOf(kept, folder, missing, emptyFolder)), prefsBefore)
        )
        val installed = { pkg: String, _: Long -> pkg != missing.packageName }
        val files = graph.repository.autoBackups()
        val preview = graph.repository.importBackup(raw, installed, { _, _ -> false }, preview = true)
        assertEquals(1, preview.restored)
        assertEquals(1, preview.droppedMissingApps)
        assertEquals(modelBefore, graph.repository.modelFlow.first())
        assertEquals(files, graph.repository.autoBackups())

        val applied = graph.repository.importBackup(raw, installed, { _, _ -> false })
        assertEquals(preview, applied)
        val restored = graph.repository.modelFlow.first().items.single()
        assertEquals(kept.id, restored.id)
        assertEquals(kept.intentUri, restored.intentUri)
    }

    @Test
    fun aBackupRestoresTheLayoutAndSettingsItWasTakenFrom() = runBlocking {
        // A change to each half of what a backup holds.
        graph.repository.setAppOverride(PROBE_APP) { it.copy(customLabel = "layout edit test") }
        graph.preferences.set(Pref.dockLabels, !prefsBefore.dockLabels)
        assertNotEquals(modelBefore, graph.repository.modelFlow.first())
        assertNotEquals(prefsBefore, graph.preferences.snapshot())

        // Restored the way Settings restores one: apps that are gone and
        // widgets no longer bound are judged for real.
        val manager = AppWidgetManager.getInstance(context)
        val hostIds = SupernovaWidgetHost(context.applicationContext, SupernovaWidgetHost.HOST_ID).appWidgetIds.toSet()
        val result = graph.repository.importBackup(
            backup,
            isInstalled = { pkg, serial -> graph.catalog.isInstalled(pkg, serial) },
            widgetBound = { id, provider ->
                id in hostIds && provider != null &&
                    manager.getAppWidgetInfo(id)?.provider?.flattenToString() == provider
            }
        )

        val restored = graph.repository.modelFlow.first()
        assertEquals(prefsBefore, graph.preferences.snapshot())
        assertEquals(null, restored.appOverrides[PROBE_APP])
        assertEquals(restored.items.size, result.restored)
        // With no app gone and no widget unbound since, which is the usual
        // case for a phone's own layout, it comes back whole.
        if (result.droppedMissingApps == 0 && result.widgetsNeedingRebind == 0) assertEquals(modelBefore, restored)
    }

    // The icons on the page that only one view on screen is called by.
    private fun iconsOnPage(page: Int): List<LauncherItem> = modelBefore.items.filter { item ->
        item.container == ContainerType.WORKSPACE && item.page == page &&
            (item.itemType == ItemType.APP || item.itemType == ItemType.SHORTCUT) &&
            item.label.isNotBlank() && device.findObjects(By.desc(item.label)).size == 1
    }

    // The cell an icon is shown in, by its top-left corner; whole numbers
    // for one sitting on the grid.
    private fun cellOf(item: LauncherItem): Pair<Float, Float> =
        WorkspaceGeometry.itemRect(item, prefsBefore.gridCols, prefsBefore.gridRows).let { it.left to it.top }

    private fun sitsOn(item: LauncherItem, cellX: Int, cellY: Int): Boolean =
        cellOf(item).let { (x, y) -> abs(x - cellX) < NEAR && abs(y - cellY) < NEAR }

    private fun awaitItem(id: String, landed: (LauncherItem) -> Boolean): LauncherItem? = runBlocking {
        repeat(POLLS) {
            val item = graph.repository.modelFlow.first().items.firstOrNull { it.id == id }
            if (item != null && landed(item)) return@runBlocking item
            delay(POLL_MS)
        }
        null
    }

    private fun findNode(
        root: AccessibilityNodeInfo?,
        matches: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        root ?: return null
        if (matches(root)) return root
        for (i in 0 until root.childCount) {
            findNode(root.getChild(i), matches)?.let { return it }
        }
        return null
    }

    private fun shows(viewId: String): Boolean =
        device.wait(Until.hasObject(By.res(appId, viewId)), WAIT_MS)

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 100L
        const val POLLS = 50
        const val DRAG_SPEED = 1_500
        const val HALF = 0.5f

        // A free-positioned icon's cell is worked out from a fraction.
        const val NEAR = 0.05f

        // An override under a key no app has: it changes the layout document
        // without showing anywhere.
        const val PROBE_APP = "0/com.supernova.launcher.test.probe/Probe"
    }
}
