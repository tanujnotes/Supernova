package com.supernova.launcher

import java.io.File
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {

    private val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }

    // values-pt-rBR -> pt-BR; values-night and other qualifiers -> null.
    private fun tagOf(folder: String): String? =
        Regex("values-([a-z]{2,3})(?:-r([A-Z]{2}))?").matchEntire(folder)?.let { match ->
            val (language, region) = match.destructured
            if (region.isEmpty()) language else "$language-$region"
        }

    @Test
    fun `the picker offers every language the app ships, and only those`() {
        val base = Properties().apply { File(res, "resources.properties").inputStream().use(::load) }
            .getProperty("unqualifiedResLocale")
        val shipped = res.list().orEmpty().mapNotNull(::tagOf).filter {
            File(res, "values-${it.replace("-", "-r")}/strings.xml").exists()
        } + base
        assertEquals(shipped.sorted(), AppLanguage.LANGUAGES.map { it.tag }.sorted())
    }

    @Test
    fun `a tag finds its own language first, then one of the same language`() {
        assertEquals(0, AppLanguage.indexOf("cs-CZ"))
        assertEquals(2, AppLanguage.indexOf("en-US"))
        assertEquals(2, AppLanguage.indexOf("en-GB"))
        assertEquals(6, AppLanguage.indexOf("hu-HU"))
        assertEquals(7, AppLanguage.indexOf("nl-NL"))
        assertEquals(7, AppLanguage.indexOf("nl-BE"))
        assertEquals(9, AppLanguage.indexOf("pt-BR"))
        assertEquals(9, AppLanguage.indexOf("pt-PT"))
        assertEquals(10, AppLanguage.indexOf("tr-TR"))
        assertEquals(11, AppLanguage.indexOf("el-GR"))
        assertEquals(13, AppLanguage.indexOf("ja-JP"))
        assertEquals(14, AppLanguage.indexOf("zh-cn"))
        assertEquals(15, AppLanguage.indexOf("zh-TW"))
        assertEquals(1, AppLanguage.indexOf("de-AT"))
    }

    @Test
    fun `no language, or one not shipped, is none of them`() {
        assertEquals(-1, AppLanguage.indexOf(null))
        assertEquals(-1, AppLanguage.indexOf(""))
        assertEquals(-1, AppLanguage.indexOf("sv"))
    }

    @Test
    fun `a shipped language is named in itself, any other by Java`() {
        assertEquals("Čeština", AppLanguage.nameOf("cs-CZ"))
        assertEquals("English", AppLanguage.nameOf("en-GB"))
        assertEquals("Magyar", AppLanguage.nameOf("hu-HU"))
        assertEquals("Русский", AppLanguage.nameOf("ru"))
        assertEquals("繁體中文", AppLanguage.nameOf("zh-Hant-TW"))
        assertEquals("繁體中文", AppLanguage.nameOf("zh-HK"))
        assertEquals("简体中文", AppLanguage.nameOf("zh-Hans-CN"))
        assertEquals("日本語", AppLanguage.nameOf("ja"))
        assertEquals("Nederlands", AppLanguage.nameOf("nl"))
        assertEquals("Svenska", AppLanguage.nameOf("sv"))
    }

    @Test
    fun `the list is in name order`() {
        val names = AppLanguage.LANGUAGES.map { it.name }
        assertEquals(names.sortedWith(java.text.Collator.getInstance(java.util.Locale.ROOT)), names)
    }

    @Test
    fun `the process default goes back to the phone's only when it differs (#485)`() {
        val phone = java.util.Locale.forLanguageTag("nl-NL")
        assertEquals(true, AppLanguage.needsReset(java.util.Locale.GERMAN, phone))
        assertEquals(false, AppLanguage.needsReset(java.util.Locale.forLanguageTag("nl-NL"), phone))
        assertEquals(false, AppLanguage.needsReset(java.util.Locale.GERMAN, null))
    }
}
