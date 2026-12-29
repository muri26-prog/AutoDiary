package com.muri.carlog.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DecoderTextTest {
    @Test
    fun readsEnglishColonList() {
        val text = """
            Home  Decode VIN  Contact
            VIN: WF0XXXGCDXJR12345
            Make: Ford
            Model: Focus
            Model Year: 2018
            Body: Hatchback 5-door
            Engine: 1.5 EcoBlue 88 kW (120 HP)
            Engine code: XWDB
            Fuel type: Diesel
            Transmission: Manual 6-speed
            Plant: Saarlouis
            Emission standard: Euro 6
        """.trimIndent()
        val info = DecoderText.parse(text)
        assertEquals("WF0XXXGCDXJR12345", info.vin)
        assertEquals("Ford", info.make)
        assertEquals("Focus", info.model)
        assertEquals(2018, info.year)
        assertEquals("XWDB", info.engineCode)
        assertEquals("dizel", info.fuel)
        assertEquals("Manual 6-speed", info.transmission)
        val specs = info.specs.associate { it.label to it.value }
        assertEquals("Saarlouis", specs["Plant"])
        assertEquals("Euro 6", specs["Emission standard"])
        assertEquals(DecoderText.SOURCE, info.specsSource)
    }

    @Test
    fun readsPolishTableWithTabsAndUnitsInLabels() {
        val text = "Marka\tSkoda\nModel\tOctavia\nRok modelowy\t2016\nPojemność skokowa\t1 598 cm3\nMoc (kW)\t81\n" +
            "Rodzaj paliwa\tolej napędowy\nSkrzynia biegów\tmanualna\nKod silnika\tCXXB\nKolor\tszary"
        val info = DecoderText.parse(text)
        assertEquals("Skoda", info.make)
        assertEquals("Octavia", info.model)
        assertEquals(2016, info.year)
        assertEquals(1598, info.displacementCcm)
        assertEquals(81, info.powerKw)
        assertEquals("dizel", info.fuel)
        assertEquals("CXXB", info.engineCode)
        assertTrue(info.specs.any { it.label == "Kolor" && it.value == "szary" })
    }

    @Test
    fun readsGermanLabelOnOneLineValueOnNext() {
        val text = "Hersteller\nVolkswagen\nModell\nGolf\nLeistung\n110 PS\nHubraum\n1.4 l"
        val info = DecoderText.parse(text)
        assertEquals("Volkswagen", info.make)
        assertEquals("Golf", info.model)
        assertEquals(81, info.powerKw)
        assertEquals(1400, info.displacementCcm)
    }

    @Test
    fun convertsPowerAndDisplacement() {
        assertEquals(110, DecoderText.kw("150 KM / 110 kW"))
        assertEquals(110, DecoderText.kw("147 hp"))
        assertEquals(1968, DecoderText.ccm("1968 ccm"))
        assertEquals(2000, DecoderText.ccm("2.0 l"))
    }

    @Test
    fun readsWholeResultPageText() {
        // What document.body.innerText gives for a typical result page: menus, a table, a footer.
        val page = "VIN Decoder\nHome\nBlog\nContact\nDecoding result for WF0XXXGCDXJR12345\n" +
            "Make\tFord\nModel\tFocus\nModel year\t2018\nEngine displacement\t1499 ccm\nEngine power\t88 kW\n" +
            "Fuel type\tDiesel\nNumber of doors\t5\n\u00A9 2026 All rights reserved. Privacy policy\nAccept cookies"
        val info = DecoderText.parse(page)
        assertEquals("WF0XXXGCDXJR12345", info.vin)
        assertEquals(1499, info.displacementCcm)
        assertEquals(88, info.powerKw)
        assertEquals(6, DecoderText.basicFields(info))
        assertTrue(info.specs.none { it.label.contains("Privacy") || it.label == "Home" })
    }

    @Test
    fun ignoresPagesWithoutData() {
        val info = DecoderText.parse("Welcome to the best VIN decoder in Europe. Enter your VIN below and press decode.")
        assertTrue(info.specs.isEmpty())
    }

    @Test
    fun onlyFillsEmptyFields() {
        val v = Vehicle(make = "Ford", model = "Focus Karavan", vin = "WF0XXXGCDXJR12345")
        val info = DecoderText.parse("Model: Focus\nEngine code: XWDB\nPower: 88 kW")
        val out = info.fillMissing(v, LocalDate.of(2026, 12, 29))
        assertEquals("Focus Karavan", out.model)
        assertEquals("XWDB", out.engineCode)
        assertEquals(88, out.powerKw)
        assertEquals(3, out.profile!!.specs.size)
    }
}
