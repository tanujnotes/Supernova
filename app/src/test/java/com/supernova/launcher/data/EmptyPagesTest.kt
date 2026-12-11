package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

// Remove empty pages: one empty page may stay, never more; the home page and
// the page in view are never taken; the pages after move down.
class EmptyPagesTest {

    private fun app(id: String, page: Int, container: ContainerType = ContainerType.WORKSPACE) =
        LauncherItem(
            id = id, itemType = ItemType.APP, container = container, page = page,
            packageName = "p.$id", className = "c.$id"
        )

    private fun LauncherModel.pageOf(id: String) = items.first { it.id == id }.page

    @Test
    fun emptyPagesPastOneGoAndTheRestMoveDown() {
        val model = LauncherModel(
            items = listOf(app("a", 0), app("b", 2), app("c", 4)),
            pageCount = 6
        )
        // Pages 1, 3 and 5 are empty: the last of them stays.
        val removed = LauncherRepository.emptyPagesToRemove(model, keep = emptySet())
        assertEquals(listOf(1, 3), removed)
        val after = LauncherRepository.withoutPages(model, removed)
        assertEquals(4, after.pageCount)
        assertEquals(listOf(0, 1, 2), listOf("a", "b", "c").map { after.pageOf(it) })
    }

    @Test
    fun oneEmptyPageMayStay() {
        val model = LauncherModel(items = listOf(app("a", 0), app("b", 2)), pageCount = 3)
        assertEquals(emptyList<Int>(), LauncherRepository.emptyPagesToRemove(model, keep = emptySet()))
    }

    @Test
    fun anEmptyHomePageIsTheOne() {
        val model = LauncherModel(items = listOf(app("a", 1)), pageCount = 4, defaultPage = 0)
        assertEquals(listOf(2, 3), LauncherRepository.emptyPagesToRemove(model, keep = emptySet()))
    }

    @Test
    fun theHomePageAndThePageInViewStay() {
        val model = LauncherModel(
            items = listOf(app("a", 0)),
            pageCount = 4,
            defaultPage = 2
        )
        val removed = LauncherRepository.emptyPagesToRemove(model, keep = setOf(3))
        assertEquals(listOf(1), removed)
        val after = LauncherRepository.withoutPages(model, removed)
        assertEquals(3, after.pageCount)
        assertEquals(1, after.defaultPage)
    }

    @Test
    fun oneEmptyPageAlwaysStays() {
        val model = LauncherModel(pageCount = 3, defaultPage = 5)
        assertEquals(listOf(0, 1), LauncherRepository.emptyPagesToRemove(model, keep = emptySet()))
        val after = LauncherRepository.withoutPages(model, listOf(0, 1))
        assertEquals(1, after.pageCount)
        assertEquals(0, after.defaultPage)
    }

    @Test
    fun dockAndFolderItemsDontHoldAPage() {
        val model = LauncherModel(
            items = listOf(app("a", 0), app("d", 1, ContainerType.DOCK), app("f", 2, ContainerType.FOLDER)),
            pageCount = 3
        )
        val removed = LauncherRepository.emptyPagesToRemove(model, keep = emptySet())
        assertEquals(listOf(1), removed)
        val after = LauncherRepository.withoutPages(model, removed)
        // Only the workspace's pages are renumbered.
        assertEquals(1, after.pageOf("d"))
        assertEquals(2, after.pageOf("f"))
    }

    @Test
    fun anItemPastThePageCountCountsItsPage() {
        val model = LauncherModel(items = listOf(app("a", 0), app("b", 4)), pageCount = 2)
        // Pages 1 to 3 are empty, counted though past pageCount: 3 stays.
        val removed = LauncherRepository.emptyPagesToRemove(model, keep = emptySet())
        assertEquals(listOf(1, 2), removed)
        val after = LauncherRepository.withoutPages(model, removed)
        assertEquals(3, after.pageCount)
        assertEquals(2, after.pageOf("b"))
    }

    @Test
    fun nothingToRemoveLeavesTheModel() {
        val model = LauncherModel(items = listOf(app("a", 0), app("b", 1)), pageCount = 2)
        val removed = LauncherRepository.emptyPagesToRemove(model, emptySet())
        assertSame(model, LauncherRepository.withoutPages(model, removed))
    }
}
