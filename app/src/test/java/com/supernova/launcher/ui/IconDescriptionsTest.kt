package com.supernova.launcher.ui

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class IconDescriptionsTest {

    // The English resources, spelled out.
    private val words = object : IconDescriptions.Words {
        override fun folder() = "Folder"
        override fun namedFolder(name: String) = "$name, folder"
        override fun withNotifications(name: String, count: Int) =
            if (count == 1) "$name, 1 notification" else "$name, $count notifications"
        override fun folderWithNotifications(name: String, count: Int) =
            if (count == 1) "$name, folder, 1 notification" else "$name, folder, $count notifications"
    }

    private fun describe(name: String, folder: Boolean, count: Int = 0) =
        IconDescriptions.describe(name, folder, count, words)

    @Test
    fun anAppIsItsNameAlone() {
        assertEquals("WhatsApp", describe("WhatsApp", folder = false))
    }

    @Test
    fun aFolderSaysItsNameBeforeTheWordFolder() {
        assertEquals("Social, folder", describe("Social", folder = true))
    }

    @Test
    fun anUnnamedFolderIsJustFolder() {
        assertEquals("Folder", describe("", folder = true))
        assertEquals("Folder", describe("  ", folder = true))
    }

    @Test
    fun aBadgedAppSaysItsCount() {
        assertEquals("WhatsApp, 3 notifications", describe("WhatsApp", folder = false, count = 3))
        assertEquals("WhatsApp, 1 notification", describe("WhatsApp", folder = false, count = 1))
    }

    @Test
    fun aBadgedFolderSaysItsCountAfterTheWordFolder() {
        assertEquals("Social, folder, 5 notifications", describe("Social", folder = true, count = 5))
        assertEquals("Folder, 2 notifications", describe("", folder = true, count = 2))
    }

    @Test
    fun noBadgeAddsNothing() {
        assertEquals("WhatsApp", describe("WhatsApp", folder = false, count = 0))
        assertEquals("Social, folder", describe("Social", folder = true, count = 0))
        assertEquals("WhatsApp", describe("WhatsApp", folder = false, count = -1))
    }

    @Test
    fun aCountOverWhatTheBadgeDrawsIsSaidInFull() {
        // The badge draws "99+"; the reader says the real number, as Launcher3.
        assertEquals("Chat, 250 notifications", describe("Chat", folder = false, count = 250))
    }

    @Test
    fun noIconOrAnUnbadgedOneCountsNothing() {
        assertEquals(0, BadgeDrawable.countOf(null))
    }

    // Each form of each language keeps the name and the number, so no
    // language says "notifications" without how many.
    @Test
    fun everyPluralFormKeepsTheNameAndTheNumber() {
        val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        val files = File(main, "res").listFiles { dir -> dir.name.startsWith("values") }.orEmpty()
            .map { File(it, "strings.xml") }.filter { it.isFile }
        var checked = 0
        for (file in files) {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val plurals = doc.getElementsByTagName("plurals")
            for (i in 0 until plurals.length) {
                val plural = plurals.item(i) as Element
                if (plural.getAttribute("name") !in DESCRIPTIONS) continue
                val items = plural.getElementsByTagName("item")
                for (j in 0 until items.length) {
                    val text = items.item(j).textContent
                    assertTrue("$file ${plural.getAttribute("name")}: $text", "%1\$s" in text && "%2\$d" in text)
                    checked++
                }
            }
        }
        assertTrue(checked >= 4)
    }

    private companion object {
        val DESCRIPTIONS = setOf("icon_notifications_desc", "folder_notifications_desc")
    }
}
