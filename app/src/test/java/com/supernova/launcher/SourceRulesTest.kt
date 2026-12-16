package com.supernova.launcher

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

// House rules that the code itself can't express, checked over the sources.
// Each one names where a new case should go instead. An allowlist entry is
// an existing case: adding one is a deliberate choice, not a fix.
class SourceRulesTest {

    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
    private val java = File(main, "java/com/supernova/launcher")
    private val layouts = File(main, "res/layout")

    private val kotlin: List<File> by lazy { java.walk().filter { it.extension == "kt" }.toList() }

    private fun File.rel() = relativeTo(java).path

    private fun filesMatching(regex: Regex) =
        kotlin.filter { regex.containsMatchIn(it.readText()) }.map { it.rel() }.sorted()

    @Test
    fun `dialogs use MaterialAlertDialogBuilder`() {
        // The AppCompat and framework builders ignore the theme's dialog shape.
        // (AlertDialog itself is fine: it is what the Material builder makes.)
        val plain = Regex("""(?<!Material)AlertDialog\.Builder\(""")
        assertEquals("use MaterialAlertDialogBuilder", emptyList<String>(), filesMatching(plain))
    }

    @Test
    fun `editor sheets open through Sheets`() {
        // Sheets.open starts a sheet expanded; the widget picker tints its own plate.
        val allowed = listOf("ui/Dialogs.kt", "ui/WidgetPickerSheet.kt")
        val callers = filesMatching(Regex("""\bBottomSheetDialog\("""))
        assertEquals("open sheets with Sheets.open (ui/Dialogs.kt)", allowed, callers)
    }

    @Test
    fun `one owner sets gesture exclusion rects`() {
        // Android allows 200dp of exclusion per edge per window: a second
        // owner takes it from the home edge swipes.
        val owners = filesMatching(Regex("""[sS]ystemGestureExclusionRects"""))
        assertEquals("add exclusion strips in ui/HomeEdgeSwipes.kt", listOf("ui/HomeEdgeSwipes.kt"), owners)
    }

    @Test
    fun `every view tree listener added is removed`() {
        // The tree observer belongs to the window, which can outlive the
        // activity that added the listener. Pair adds with removes, or use
        // View.watchTreeWhileInWindow (ui/ViewTreeWatch.kt).
        val kinds = "GlobalLayout|PreDraw|Draw|ScrollChanged|GlobalFocusChange|TouchMode|WindowFocusChange|WindowAttach"
        val add = Regex("""\baddOn($kinds)Listener\(""")
        val unpaired = kotlin.flatMap { file ->
            val text = file.readText()
            add.findAll(text).map { it.groupValues[1] }.distinct()
                .filterNot { text.contains("removeOn${it}Listener(") }
                .map { "${file.rel()}: addOn${it}Listener" }
                .toList()
        }
        assertEquals("remove each tree listener, or use watchTreeWhileInWindow", emptyList<String>(), unpaired)
    }

    @Test
    fun `lazy members come before the first init block`() {
        // A delegate declared below init is still null while init runs, and
        // so is it for a coroutine init starts on another thread: the startup
        // scan crashed that way. Declare it above the first init.
        val init = Regex("""^ {4}init \{""", RegexOption.MULTILINE)
        val lazy = Regex("""^ {4}(?:private |internal |protected )?va[lr] (\w+)[^\n]* by lazy""", RegexOption.MULTILINE)
        val late = kotlin.flatMap { file ->
            val text = file.readText()
            val firstInit = init.find(text)?.range?.first ?: return@flatMap emptyList()
            lazy.findAll(text).filter { it.range.first > firstInit }
                .map { "${file.rel()}: ${it.groupValues[1]}" }.toList()
        }
        // Reached only from runnables posted to the main thread, after construction.
        val allowed = listOf("ui/DrawerController.kt: homeViews", "ui/DrawerController.kt: pagerAdapter")
        assertEquals("declare lazy members above the first init block", allowed, late)
    }

    @Test
    fun `label sorts go through LabelOrder`() {
        // Lowercase code-point order puts accented names after Z; LabelOrder
        // uses the locale's collator.
        val sorts = listOf("sortedBy", "sortBy", "compareBy", "thenBy").joinToString("|") { "$it|${it}Descending" }
        val sortCall = Regex("""\b($sorts)\b[^\n]*\.lowercase\(""")
        val allowed = listOf("search/ShortcutSearchProvider.kt")
        assertEquals("sort labels with data/LabelOrder", allowed, filesMatching(sortCall))
    }

    @Test
    fun `action tiles stay where they are drawn as tiles`() {
        // ic_action_* drawables are whole home-screen tiles (plate and glyph):
        // tinted as an icon they become a solid square. Use a text button.
        val allowed = listOf(
            "LauncherActivity.kt",
            "ui/ActionIcons.kt",
            "ui/SearchResultsAdapter.kt",
            "ui/WidgetPickerGroups.kt",
            "ui/settings/preview/SettingsPreviewView.kt"
        )
        val users = filesMatching(Regex("""\bic_action_"""))
        assertEquals("no new ic_action_* uses outside launcher actions", allowed, users)
    }

    @Test
    fun `full screen overlays consume taps`() {
        // A tap on bare overlay background otherwise falls through to the
        // workspace and opens whatever icon is under it. Edit mode stays
        // see-through so page swipes reach the pager.
        val overlays = mapOf(
            "drawerSheet" to "activity_launcher.xml",
            "editWidgetSheet" to "activity_launcher.xml",
            "feedPane" to "view_feed_pane.xml",
            "searchOverlay" to "view_search_overlay.xml"
        )
        overlays.forEach { (id, layout) ->
            assertEquals("$id in $layout must be clickable", "true", viewWithId(layout, id).androidAttr("clickable"))
        }
        val editMode = viewWithId("view_edit_mode.xml", "editModeRoot")
        assertTrue("editModeRoot must stay unclickable", editMode.androidAttr("clickable") != "true")
    }

    @Test
    fun `edit page buttons take taps above the shadowed top search bar`() {
        // Touch order compares the bar with the overlay root, not its buttons.
        val searchShadowDp = 4 // SearchBarView.apply
        val overlay = viewWithId("view_edit_mode.xml", "editModeRoot")
        val sheet = viewWithId("activity_launcher.xml", "editWidgetSheet")
        fun Element.elevationDp() = androidAttr("elevation").removeSuffix("dp").toFloatOrNull() ?: 0f
        assertTrue(overlay.elevationDp() > searchShadowDp)
        assertTrue(overlay.elevationDp() < sheet.elevationDp())
    }

    private fun viewWithId(layout: String, id: String): Element {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(File(layouts, layout))
        val all = doc.getElementsByTagName("*")
        return (0 until all.length).map { all.item(it) as Element }
            .first { it.androidAttr("id") == "@+id/$id" }
    }

    private fun Element.androidAttr(name: String): String = getAttributeNS(ANDROID_NS, name)

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
