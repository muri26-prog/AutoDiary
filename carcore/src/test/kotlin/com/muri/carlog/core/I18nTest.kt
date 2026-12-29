package com.muri.carlog.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class I18nTest {
    @After
    fun reset() {
        I18n.lang = Lang.SL
    }

    private val placeholder = Regex("\\{\\d}|%[-+,.0-9]*[sdf%]")

    @Test
    fun everyKeyIsTranslatedWithTheSamePlaceholders() {
        assertTrue("table loaded", I18n.keys.size > 500)
        val problems = mutableListOf<String>()
        for (key in I18n.keys) {
            val t = I18n.translations(key)!!
            val want = placeholder.findAll(key).map { it.value }.sorted().toList()
            val forms = key.count { it == '|' }
            Lang.entries.drop(1).forEachIndexed { i, lang ->
                val text = t[i]
                if (text.isBlank()) problems += "${lang.code} missing: $key"
                else {
                    // Plurals: Slovenian has four forms, the other languages two.
                    if (forms == 3 && text.count { it == '|' } != 1) problems += "${lang.code} plural needs 2 forms: $key"
                    if (forms != 3 && text.count { it == '|' } != forms) problems += "${lang.code} '|' count: $key"
                    val parts = if (forms == 3) text.split('|') else listOf(text)
                    val keyParts = if (forms == 3) key.split('|').take(1) else listOf(key)
                    val expected = placeholder.findAll(keyParts[0]).map { it.value }.sorted().toList()
                    parts.forEach { p ->
                        val got = placeholder.findAll(p).map { it.value }.sorted().toList()
                        if (got != expected && !(forms == 3 && got.toSet() == expected.toSet())) problems += "${lang.code} placeholders $got != $want: $key"
                    }
                }
            }
        }
        assertTrue(problems.take(40).joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun translatesAndFillsValues() {
        I18n.lang = Lang.EN
        assertEquals("Overdue", Status.OVERDUE.label)
        assertEquals("1 code", trn(1, "{0} koda|{0} kodi|{0} kode|{0} kod"))
        assertEquals("5 codes", trn(5, "{0} koda|{0} kodi|{0} kode|{0} kod"))
        assertEquals("Unknown text stays", tr("Unknown text stays"))
        I18n.lang = Lang.SL
        assertEquals("2 kodi", trn(2, "{0} koda|{0} kodi|{0} kode|{0} kod"))
        assertEquals("3 kode", trn(3, "{0} koda|{0} kodi|{0} kode|{0} kod"))
        assertEquals("101 koda", trn(101, "{0} koda|{0} kodi|{0} kode|{0} kod"))
        assertEquals("Prebrano 5", tr("Prebrano {0}", 5))
    }

    @Test
    fun formatsDatesAndNumbersPerLanguage() {
        val d = LocalDate.of(2026, 12, 29)
        val expected = mapOf(Lang.SL to "29. 12. 2026", Lang.EN to "29 Dec 2026", Lang.DE to "29.12.2026", Lang.ES to "29/12/2026")
        expected.forEach { (lang, text) -> I18n.lang = lang; assertEquals(text, fmt(d)) }
        I18n.lang = Lang.EN
        assertEquals("148,950 km", fmtKm(148_950))
        I18n.lang = Lang.DE
        assertEquals("148.950 km", fmtKm(148_950))
    }

    @Test
    fun followsThePhoneUnlessChosen() {
        assertEquals(Lang.DE, I18n.resolve("", Locale.GERMANY))
        assertEquals(Lang.EN, I18n.resolve("", Locale.JAPAN))
        assertEquals(Lang.ES, I18n.resolve("es", Locale.GERMANY))
        assertEquals(Lang.SL, I18n.resolve(null, Locale.forLanguageTag("sl-SI")))
    }
}
