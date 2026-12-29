package com.muri.carlog.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OcrParserTest {
    private val today = LocalDate.of(2026, 12, 8)

    @Test
    fun readsRegistrationCertificate() {
        val text = """
            REPUBLIKA SLOVENIJA
            PROMETNO DOVOLJENJE
            A KR AB-123
            B 14.05.2019
            D.1 FORD
            D.2 DXA/CWS
            D.3 FOCUS
            E
            WF0NXXGCHNKA12345
            P.1 1499
            P.2 88
            P.3 DIZEL
            Velja do: 14.05.2027
        """.trimIndent()
        val v = OcrParser.parseVehicle(text, today)
        assertEquals("WF0NXXGCHNKA12345", v.vin)
        assertEquals("Ford", v.make)
        assertEquals("Focus", v.model)
        assertEquals("KR AB-123", v.plate)
        assertEquals(LocalDate.of(2019, 5, 14), v.firstRegistration)
        assertEquals(2019, v.year)
        assertEquals(1499, v.displacementCcm)
        assertEquals(88, v.powerKw)
        assertEquals("dizel", v.fuel)
        assertEquals(LocalDate.of(2027, 5, 14), v.registrationExpiry)
    }

    @Test
    fun findsVinWithOcrNoise() {
        // Spaces and a letter O instead of zero, as OCR often reads a VIN plate.
        assertEquals("WVWZZZ1KZ6W000001", OcrParser.findVin("Fahrzeug-Ident.-Nr.\nWVW ZZZ 1KZ 6W OOO OO1\n1650 kg"))
        assertNull(OcrParser.findVin("Telefon 041 123 456 Račun 2025-000123 Skupaj 412,80"))
    }

    @Test
    fun readsServiceInvoice() {
        val text = """
            AVTOSERVIS NOVAK d.o.o.
            Cesta 1, 4000 Kranj
            RAČUN št. 2025-0412
            Datum: 12.03.2025
            Stanje km: 98.450
            Motorno olje 5W-30 4,5 l      62,10
            Oljni filter W 712/95          12,40
            Zračni filter C 30 005         18,90
            Zavorne ploščice spredaj       79,00
            Delo                           85,00
            Priporočamo menjavo zadnjih zavornih diskov.
            Naslednji servis: 12.03.2026 ali 113.450 km
            ZA PLAČILO EUR 412,80
        """.trimIndent()
        val r = OcrParser.parseService(text, "car", today).record
        assertEquals(LocalDate.of(2025, 3, 12), r.date)
        assertEquals(98450, r.km)
        assertEquals(412.80, r.totalCost!!, 0.001)
        assertEquals("AVTOSERVIS NOVAK d.o.o.", r.workshop)
        assertEquals("2025-0412", r.documentNumber)
        assertEquals(listOf(Category.OIL, Category.OIL, Category.AIR_FILTER, Category.BRAKES_FRONT, Category.LABOUR), r.items.map { it.category })
        assertEquals("Motorno olje 5W-30 4,5 l", r.items.first().description)
        assertEquals(62.10, r.items.first().cost!!, 0.001)
        assertEquals(1, r.recommendations.size)
        assertEquals(LocalDate.of(2026, 3, 12), r.nextServiceDate)
        assertEquals(113450, r.nextServiceKm)
    }

    /** A parts invoice as ML Kit returns it: table rows joined with wide gaps, a handwritten line at the end. */
    @Test
    fun readsEveryInvoiceRow() {
        val text = """
            *
            Številka:   2026-1341
            Kraj:   Markovci
            Referenca:   SI00 20261341
            Datum:   08.12.2026
            Zapade:   08.12.2026
            Osnova za predračun:
            Vrsta blaga oz.storitev   Količina   Cena   DDV   Cena z DDV   Popust   Vrednost EUR
            VILICA, D+L   2,00 KOM   183,59   40,39 (22 %)   223,9798   10,00 %   403,16
            SMAX
            ZAVORNE PLOŠČICE, ZAD.   1,00 GRT   67,41   14,83 (22 %)   82,2402   10,00 %   74,02
            KOLUT ZAVORNI, ZAD.   2,00 KOM   86,37   19,00 (22 %)   105,3714   10,00 %   189,67
            POTROŠNI MATERIAL 1   1,00 KOM   5,737705   1,26 (22 %)   7,00   7,00
            Skupaj:   (Popust 60,73)
            DDV: 22,00%   od: 552,34   121,51
            Skupaj EUR:   673,85
            Za plačilo EUR:   673,85
            delo (3h) 105,00
            750
        """.trimIndent()
        val scan = OcrParser.parseService(text, "car", today)
        val r = scan.record
        assertEquals("2026-1341", r.documentNumber)
        assertEquals(LocalDate.of(2026, 12, 8), r.date)
        assertEquals(673.85, r.totalCost!!, 0.001)
        assertEquals(
            listOf("VILICA, D+L (SMAX)", "ZAVORNE PLOŠČICE, ZAD.", "KOLUT ZAVORNI, ZAD.", "POTROŠNI MATERIAL 1", "delo (3h)"),
            r.items.map { it.description },
        )
        assertEquals(listOf(403.16, 74.02, 189.67, 7.00, 105.00), r.items.map { it.cost })
        assertEquals(listOf("2 kom", "1 grt", "2 kom", "1 kom", ""), r.items.map { it.quantity })
        assertEquals(
            listOf(Category.SUSPENSION, Category.BRAKES_REAR, Category.BRAKES_REAR, Category.OTHER, Category.LABOUR),
            r.items.map { it.category },
        )
        assertEquals(OcrParser.PHONE, scan.readBy)
        assertTrue(scan.warnings.joinToString(), scan.warnings.any { "778" in it && "673" in it })
    }

    @Test
    fun totalWhenLabelsAndValuesAreReadAsColumns() {
        // What the phone returned for the same invoice: labels in one block, values in another.
        val text = """
            Številka:   2026-1341
            Datum:   08.12.2026
            VILICA, D+L   2,00 KOM   183,59   40,39 (22 %)   223,9798   10,00 %   403,16
            ZAVORNE PLOŠČICE, ZAD.   1,00 GRT   67,41   14,83 (22 %)   82,2402   10,00 %   74,02
            KOLUT ZAVORNI, ZAD.   2,00 KOM   86,37   19,00 (22 %)   105,3714   10,00 %   189,67
            POTROŠNI MATERIAL 1   1,00 KOM   5,737705   1,26 (22 %)   7,00   7,00
            Skupaj:
            DDV: 22,00%   od: 552,34
            Skupaj EUR:
            Za plačilo EUR:
            (Popust 60,73)
            121,51
            673,85
            673,85
        """.trimIndent()
        val r = OcrParser.parseService(text, "car", today).record
        assertEquals(673.85, r.totalCost!!, 0.001)
        assertEquals(4, r.items.size)
    }

    @Test
    fun datesAreNotAmounts() {
        assertEquals(emptyList<Double>(), OcrParser.amounts("Velja od 19.11.2025 do 19.11.2026"))
        assertEquals(listOf(19.11), OcrParser.amounts("Premija 19.11 EUR"))
    }

    @Test
    fun invoiceWithTwoRowsPerItemAndHandWrittenWork() {
        // A service invoice laid out like a real one (names changed): each item has a second row with
        // the part number, the price with VAT and the discount; labour is printed as "servisna ura",
        // and more work is written by hand under the total.
        val text = """
            AVTOSERVIS NOVAK D.O.O.
            Glavna cesta 1
            1000 Ljubljana
            Kontakt: 041-000-000
            ID za DDV: SI 12345678
            TRR: SI56 0000 0000 0000 000
            Račun
            Številka:   1-1-2024000123
            Kraj izdaje računa:   Ljubljana
            Referenca:   SI00 002024123
            Datum računa:   09.10.2024   16:57
            Datum opravljene storitve:   09.10.2024
            Zapade:   09.10.2024 (Dni: 0)
            ZŠ Vrsta blaga oz.storitev   Količina   Cena/Cena z DDV   DDV/Popust   Vrednost EUR
            1.   JERMEN MIKRO GRT.   1,00 KOM   67,63   14,88 (22 %)   78,38
            11177246   82,5086   5,00 %
            S-MAX
            2.   JERMENICA  ALTERNATORJA   1,00 KOM   158,77   34,93 (22 %)   184,01
            11062271   193,6994   5,00 %
            3.   FILTER AVTOM.MENJALNIK   1,00 KOM   39,49   8,69 (22 %)   45,77
            11093970   48,1778   5,00 %
            4.   ČISTILEC OLJA   1,00 KOM   6,86   1,51 (22 %)   7,95
            10274420   8,3692   5,00 %
            5.   ČISTILEC KABINE   1,00 KOM   14,85   3,27 (22 %)   17,21
            11399981   18,117   5,00 %
            6.   ČISTILEC GORIVA   1,00 KOM   24,96   5,49 (22 %)   28,93
            11144999   30,4512   5,00 %
            7.   ČISTILEC ZRAKA   1,00 KOM   19,37   4,26 (22 %)   22,45
            11145005   23,6314   5,00 %
            8.   JERMEN ZOBATI GARNITURA Z ČRP.   1,00 GRT   152,38   33,52 (22 %)   176,61
            VODE   185,9036   5,00 %
            11154526
            9.   OLJE CASTROL EDGE  5-30   5,00 L   10,081967   2,22 (22 %)   61,50
            10339670/10086177   12,30
            10.   WOLF OLJE ZA DSG MENJALNIK   5,00 L   14,754098   3,25 (22 %)   85,50
            10696584   18,00   5,00 %
            11.   ANTIFRIZ WOLF G - 12   4,00 L   5,327869   1,17 (22 %)   26,00
            11448781/10520563/11179799   6,50
            12.   POTROŠNI MATERIAL 2   1,00 KOM   8,196721   1,80 (22 %)   10,00
            10,00
            13.   ČEP OLJA   1,00 KOM   5,860656   1,29 (22 %)   7,15
            10067897/11123369   7,15
            14.   SERVISNA URA OSEBNA VOZILA   2,00 H   32,00   7,04 (22 %)   74,18
            39,04   5,00 %
            Skupaj:   (Popust -31,10)   825,64
            DDV: 22,00%   od: 676,75   148,89
            Skupaj EUR:   825,64
            Za plačilo EUR:   Gotovina preko blagajne   825,64
            ZOI a2bd4ad8dfed206c3214f88e998f27c2
            EOR f8093fc1-cc8c-4bf1-a55f-351abc56662a
            Blagajnik: (1) JANEZ NOVAK
            1/2
            DELO
            96
            921
        """.trimIndent()
        val r = OcrParser.parseService(text, "car", LocalDate.of(2026, 12, 29)).record
        assertEquals(LocalDate.of(2024, 10, 9), r.date)
        assertEquals("1-1-2024000123", r.documentNumber)
        assertEquals("AVTOSERVIS NOVAK D.O.O.", r.workshop)
        assertEquals(15, r.items.size)
        val first = r.items[0]
        assertEquals("JERMEN MIKRO GRT. (S-MAX)", first.description)
        assertEquals("11177246", first.partNumber)
        assertEquals("1 kom", first.quantity)
        assertEquals(78.38, first.cost!!, 0.001)
        assertEquals(Category.AUX_BELT, first.category)
        assertEquals("JERMEN ZOBATI GARNITURA Z ČRP. VODE", r.items[7].description)
        assertEquals("11154526", r.items[7].partNumber)
        assertEquals(
            listOf(Category.AUX_BELT, Category.AUX_BELT, Category.GEARBOX_OIL, Category.OIL, Category.CABIN_FILTER, Category.FUEL_FILTER,
                Category.AIR_FILTER, Category.TIMING_BELT, Category.OIL, Category.GEARBOX_OIL, Category.COOLANT, Category.OTHER,
                Category.REPAIR, Category.LABOUR, Category.LABOUR),
            r.items.map { it.category },
        )
        assertEquals(listOf("1 grt", "5 l", "5 l", "4 l", "2 h"), listOf(7, 8, 9, 10, 13).map { r.items[it].quantity })
        assertEquals("10339670/10086177", r.items[8].partNumber)
        assertEquals(listOf(78.38, 184.01, 45.77, 7.95, 17.21, 28.93, 22.45, 176.61, 61.50, 85.50, 26.00, 10.00, 7.15, 74.18, 96.0), r.items.map { it.cost })
        assertEquals("DELO", r.items.last().description)
        assertEquals(921.0, r.totalCost!!, 0.001)
    }

    @Test
    fun handWrittenWorkAndTotal() {
        // Invoice 2026-1188 as the rows come from the photo: one part, then "DELO 20" and "180" by hand.
        val text = """
            Številka:   2026-1188
            Datum:   02.11.2026
            Vrsta blaga oz.storitev   Količina   Cena   DDV   Cena z DDV   Vrednost EUR
            SENZOR TLAKA V PNEV.   4,00 KOM   32,786885   7,21 (22 %)   40,00   160,00
            SMAX
            DDV: 22,00%   od: 131,15   28,85
            Skupaj EUR:   160,00
            Za plačilo EUR:   160,00
            DELO   20
            180
        """.trimIndent()
        val r = OcrParser.parseService(text, "car", today).record
        assertEquals(listOf("SENZOR TLAKA V PNEV. (SMAX)", "DELO"), r.items.map { it.description })
        assertEquals(Category.LABOUR, r.items[1].category)
        assertEquals(listOf(160.0, 20.0), r.items.map { it.cost })
        assertEquals(180.0, r.totalCost!!, 0.001)
    }

    @Test
    fun rowsFromATiltedPhotoReadColumnByColumn() {
        // A table photographed 2.5° tilted; the recognizer returns the description column first,
        // then the numbers, as separate lines with their corners.
        val rows = listOf(
            listOf("VILICA, D+L" to 70f, "2,00 KOM" to 430f, "183,59" to 640f, "403,16" to 1340f),
            listOf("SMAX" to 70f),
            listOf("ZAVORNE PLOŠČICE, ZAD." to 70f, "1,00 GRT" to 430f, "67,41" to 640f, "74,02" to 1340f),
            listOf("KOLUT ZAVORNI, ZAD." to 70f, "2,00 KOM" to 430f, "86,37" to 640f, "189,67" to 1340f),
            listOf("POTROŠNI MATERIAL 1" to 70f, "1,00 KOM" to 430f, "5,737705" to 640f, "7,00" to 1340f),
        )
        val angle = Math.toRadians(2.5)
        fun rotate(x: Float, y: Float) = (x * kotlin.math.cos(angle) - y * kotlin.math.sin(angle)).toFloat() to (x * kotlin.math.sin(angle) + y * kotlin.math.cos(angle)).toFloat()
        val lines = mutableListOf<OcrLayout.Line>()
        val ys = listOf(800f, 840f, 870f, 910f, 948f)
        for (column in 0 until 4) for ((r, row) in rows.withIndex()) {
            val (text, x) = row.getOrNull(column) ?: continue
            val h = if (text == "SMAX") 18f else 24f
            val w = text.length * 14f
            val y = ys[r]
            lines += OcrLayout.Line(text, listOf(rotate(x, y), rotate(x + w, y), rotate(x + w, y + h), rotate(x, y + h)))
        }
        val out = OcrLayout.rows(lines).lines()
        assertEquals("VILICA, D+L   2,00 KOM   183,59   403,16", out[0])
        assertEquals("SMAX", out[1])
        assertEquals("POTROŠNI MATERIAL 1   1,00 KOM   5,737705   7,00", out[4])
        val record = OcrParser.parseService("Datum: 08.12.2026\n" + out.joinToString("\n"), "car", today).record
        assertEquals(listOf(403.16, 74.02, 189.67, 7.00), record.items.map { it.cost })
    }

    @Test
    fun tyreChangeSeasonFromDate() {
        assertEquals(Category.TYRES_WINTER, OcrParser.categoryOf("menjava pnevmatik in centriranje", LocalDate.of(2025, 11, 3)))
        assertEquals(Category.TYRES_SUMMER, OcrParser.categoryOf("menjava pnevmatik", LocalDate.of(2025, 4, 3)))
        assertEquals(Category.TYRES_WINTER, OcrParser.categoryOf("montaža zimskih pnevmatik"))
        assertEquals(Category.TYRES_NEW, OcrParser.categoryOf("pnevmatika michelin 205/55 r16 91h"))
        assertEquals(Category.GLOW_PLUGS, OcrParser.categoryOf("grelne svečke bosch"))
        assertEquals(Category.BRAKES_REAR, OcrParser.categoryOf("zavorni diski zadaj"))
    }

    @Test
    fun odometerFromDashboardPhoto() {
        assertEquals(123456, OcrParser.odometer("ODO 123456 km\nTRIP 345.6"))
        assertTrue(OcrParser.amounts("Skupaj 1.234,56 €").contains(1234.56))
    }
}
