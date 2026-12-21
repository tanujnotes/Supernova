package com.supernova.launcher

import java.io.File
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// #485: the process default locale stays the phone's for other apps'
// widgets, so what Super Launcher formats itself names its own language.
class AppFormatTest {

    private val saved = Locale.getDefault()

    @After
    fun restore() = Locale.setDefault(saved)

    // Saturday 2025-12-06 14:05 UTC.
    private val millis = 1_765_029_900_000L
    private val utc = TimeZone.getTimeZone("UTC")

    @Test
    fun `a date comes in the language passed, whatever the process default`() {
        Locale.setDefault(Locale.GERMAN)
        val english = AppFormat.format(millis, AppFormat.WEEKDAY, Locale.US, utc) { _, _ -> "EEE, MMM d" }
        assertEquals("Sat, Dec 6", english)
        Locale.setDefault(Locale.US)
        val german = AppFormat.format(millis, AppFormat.WEEKDAY, Locale.GERMAN, utc) { _, _ -> "EEEE" }
        assertEquals("Samstag", german)
    }

    @Test
    fun `the pattern is asked for in the language passed`() {
        Locale.setDefault(Locale.GERMAN)
        var asked: Pair<Locale, String>? = null
        AppFormat.format(millis, AppFormat.MONTH_DAY, Locale.FRENCH, utc) { locale, skeleton ->
            asked = locale to skeleton
            "d MMM"
        }
        assertEquals(Locale.FRENCH to AppFormat.MONTH_DAY, asked)
    }

    @Test
    fun `times follow the phone's 12 or 24 hour setting`() {
        assertEquals("Hm", AppFormat.timeSkeleton(is24Hour = true))
        assertEquals("hm", AppFormat.timeSkeleton(is24Hour = false))
    }

    // Formatters that read the process default would show the phone's
    // language beside Super Launcher's own: they go through AppFormat instead.
    @Test
    fun `no own formatting reads the process default locale`() {
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val banned = listOf(
            "DateUtils.formatDateTime(",
            "DateUtils.formatDateRange(",
            "DateFormat.getDateTimeInstance()",
            "DateFormat.getDateInstance()",
            "DateFormat.getTimeInstance()",
            "DateFormat.getTimeFormat(",
            "DateFormat.getDateFormat(",
            "DateFormat.getMediumDateFormat(",
            "DateFormat.getLongDateFormat(",
            "NumberFormat.getInstance()",
            "NumberFormat.getIntegerInstance()",
            "NumberFormat.getPercentInstance()"
        )
        val found = src.walk().filter { it.isFile && it.extension == "kt" && it.name != "AppFormat.kt" }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> banned.any(line::contains) }
                    .map { (i, line) -> "${file.name}:${i + 1}: ${line.trim()}" }
            }.toList()
        assertTrue(found.joinToString("\n"), found.isEmpty())
    }
}
