package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

// Auto folder columns follow the folder's size (#517).
class FolderAutoColumnsTest {

    private fun columns(count: Int, fits: Int = 5) = FolderPopup.autoColumns(count, fits)

    @Test
    fun smallFoldersKeepTheirOldGrid() {
        assertEquals(2, columns(1))
        assertEquals(2, columns(4))
        assertEquals(3, columns(5))
        assertEquals(3, columns(9))
        assertEquals(4, columns(12))
        assertEquals(4, columns(16))
    }

    @Test
    fun bigFoldersGoSquareAsFarAsTheScreenFits() {
        assertEquals(5, columns(25))
        assertEquals(5, columns(36))
        assertEquals(6, columns(36, fits = 6))
        assertEquals(4, columns(25, fits = 3))
    }
}
