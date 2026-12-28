package com.supernova.launcher

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

// XML goes through PressViewInflater. Constructors bypass it, so keep new
// display text on the same path. Mark deliberate exceptions on the line.
class TextOverflowTest {
    @Test
    fun displayTextUsesFadingControls() {
        val src = listOf(File("src"), File("app/src")).first { it.resolve("main").isDirectory }
        val constructor = Regex(
            """\b(?:AppCompat|Material)?(?:TextView|Button|CheckedTextView|""" +
                """CheckBox|RadioButton|Chip|SwitchCompat)\s*\("""
        )
        val bypasses = listOf("main", "offline", "online").flatMap { source ->
            src.resolve(source).walk().filter {
                it.extension == "kt" && it.name !in setOf("FadingTextView.kt", "FadingControls.kt")
            }.flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (constructor.containsMatchIn(line.substringBefore("//")) && "// no fade:" !in line) {
                        "${file.name}:${index + 1}"
                    } else null
                }
            }.toList()
        }
        assertTrue("Use FadingTextView or the matching fading control in $bypasses", bypasses.isEmpty())
    }
}
