package com.supernova.launcher.ui

import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Move item's page turns (#616): past the last page a new one is added and
// turned to, and one added for a move that didn't drop goes again.
class MovePagesTest {

    private class FakeHost(var model: LauncherModel, override var shownPage: Int = 0) : MovePages.Host {
        override val pageCount: Int get() = model.pageCount
        val added = mutableListOf<Int>()
        val removed = mutableListOf<Int>()
        override fun model() = model
        override fun showPage(page: Int) {
            shownPage = page
        }
        override fun addPage() {
            added += model.pageCount
        }
        override fun removePage(page: Int) {
            removed += page
        }
        // The model the added page arrives with.
        fun arrive(pages: MovePages) {
            model = model.copy(pageCount = model.pageCount + added.size)
            pages.pagesChanged()
        }
    }

    private fun app(id: String, page: Int) = LauncherItem(
        id = id, itemType = ItemType.APP, container = ContainerType.WORKSPACE, page = page,
        packageName = "p.$id", className = "c.$id"
    )

    private val twoPages = LauncherModel(items = listOf(app("a", 0), app("b", 1)), pageCount = 2)

    @Test
    fun `a page that is there is turned to at once`() {
        val host = FakeHost(twoPages)
        val shown = mutableListOf<Int>()
        assertTrue(MovePages(host).turn(forward = true) { shown += it })
        assertEquals(listOf(1), shown)
        assertEquals(1, host.shownPage)
        assertEquals(emptyList<Int>(), host.added)
    }

    @Test
    fun `past the last page a new one is added, then turned to once it arrives`() {
        val host = FakeHost(twoPages, shownPage = 1)
        val pages = MovePages(host)
        val shown = mutableListOf<Int>()
        assertTrue(pages.turn(forward = true) { shown += it })
        assertEquals(listOf(2), host.added)
        assertEquals(emptyList<Int>(), shown)
        // A second scroll while it is on its way asks for no other page.
        assertTrue(pages.turn(forward = true) { shown += it })
        assertEquals(listOf(2), host.added)
        host.arrive(pages)
        assertEquals(listOf(2), shown)
        assertEquals(2, host.shownPage)
    }

    @Test
    fun `no page before the first`() {
        val host = FakeHost(twoPages)
        assertFalse(MovePages(host).turn(forward = false) {})
        assertEquals(emptyList<Int>(), host.added)
    }

    @Test
    fun `no new page after an empty last page, where the item can already go`() {
        val host = FakeHost(LauncherModel(items = listOf(app("a", 0)), pageCount = 2), shownPage = 1)
        assertFalse(MovePages(host).turn(forward = true) {})
        assertEquals(emptyList<Int>(), host.added)
    }

    @Test
    fun `no new page at the page limit`() {
        val full = LauncherModel(
            items = (0 until LauncherRepository.MAX_PAGES).map { app("a$it", it) },
            pageCount = LauncherRepository.MAX_PAGES
        )
        val host = FakeHost(full, shownPage = LauncherRepository.MAX_PAGES - 1)
        assertFalse(MovePages(host).turn(forward = true) {})
        assertEquals(emptyList<Int>(), host.added)
    }

    @Test
    fun `a cancelled move takes away the page it added`() {
        val host = FakeHost(twoPages, shownPage = 1)
        val pages = MovePages(host)
        pages.turn(forward = true) {}
        host.arrive(pages)
        pages.ended(dropped = false)
        assertEquals(listOf(2), host.removed)
        // And only once.
        pages.ended(dropped = false)
        assertEquals(listOf(2), host.removed)
    }

    @Test
    fun `a dropped move leaves the page it added to the empty-page rule`() {
        val host = FakeHost(twoPages, shownPage = 1)
        val pages = MovePages(host)
        pages.turn(forward = true) {}
        host.arrive(pages)
        pages.ended(dropped = true)
        assertEquals(emptyList<Int>(), host.removed)
    }

    @Test
    fun `a move that added no page takes none away`() {
        val host = FakeHost(twoPages)
        val pages = MovePages(host)
        pages.turn(forward = true) {}
        pages.ended(dropped = false)
        assertEquals(emptyList<Int>(), host.removed)
    }

    @Test
    fun `a page that arrives after the move ended goes again, unshown`() {
        val host = FakeHost(twoPages, shownPage = 1)
        val pages = MovePages(host)
        val shown = mutableListOf<Int>()
        pages.turn(forward = true) { shown += it }
        pages.ended(dropped = false)
        host.arrive(pages)
        assertEquals(emptyList<Int>(), shown)
        assertEquals(1, host.shownPage)
        assertEquals(listOf(2), host.removed)
    }
}
