package com.muri.carlog.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class InsuranceTest {
    private val today = LocalDate.of(2026, 12, 29)

    @Before
    fun slovenian() {
        I18n.lang = Lang.SL
    }

    /** A Slovenian policy page as the phone OCR returns it, followed by the start of the terms. */
    private val policyText = """
        ZAVAROVALNICA TRIGLAV, d.d.
        Miklošičeva 19, 1000 Ljubljana
        AVTOMOBILSKA POLICA
        Številka police:   0123456789
        Zavarovalna doba: od 15.03.2026 od 00:00 ure do 15.03.2027
        Registrska številka:   LJ AB-123
        Številka šasije (VIN):   WVWZZZ1KZAW000001
        Bonus razred: -50 %
        Obvezno zavarovanje AO   Zavarovalna vsota 6.450.000,00 EUR   189,40
        AO plus   24,00
        Kasko zavarovanje z odbitno franšizo   1 % min. 200 EUR   412,30
        Zavarovanje stekel   35,00
        Asistenca Evropa   19,90
        Skupaj za plačilo   680,60 EUR
        Prijava škode: 080 28 64
        Asistenca 24 ur: +386 1 530 53 05
        SPLOŠNI POGOJI ZA KASKO ZAVAROVANJE
        Člen 12: Izključitve. Zavarovalnica ni dolžna plačati škode, če je voznik vozil pod vplivom
        alkohola ali če je v vozilu pustil ključe.
        Delni kasko krije krajo, požar in točo.
        Člen 18: Škoda zaradi toče se krije brez odbitne franšize.
    """.trimIndent()

    @Test
    fun readsPolicyOnPhone() {
        val vehicle = Vehicle(make = "VW", model = "Golf", plate = "LJ AB-123")
        val p = InsuranceParser.parse(policyText, vehicle, today)
        assertEquals("Zavarovalnica Triglav, d.d.", p.insurer)
        assertEquals("0123456789", p.policyNumber)
        assertEquals(LocalDate.of(2026, 3, 15), p.validFrom)
        assertEquals(LocalDate.of(2027, 3, 15), p.validTo)
        assertEquals(680.60, p.premium!!, 0.001)
        assertEquals("LJ AB-123", p.plate)
        assertEquals("WVWZZZ1KZAW000001", p.vin)
        assertEquals("080 28 64", p.claimsPhone)
        assertEquals("+386 1 530 53 05", p.assistancePhone)
        assertTrue(p.bonus, p.bonus.contains("-50"))
        val covers = p.covers.map { it.cover }
        assertTrue(covers.toString(), covers.containsAll(listOf(Cover.LIABILITY, Cover.LIABILITY_PLUS, Cover.FULL_CASCO, Cover.GLASS, Cover.ASSISTANCE)))
        // The terms describe partial casco and fire, but the policy does not include them.
        assertFalse(covers.toString(), Cover.PARTIAL_CASCO in covers)
        assertFalse(covers.toString(), Cover.FIRE in covers)
        assertEquals("1 % min. 200 EUR", p.cover(Cover.FULL_CASCO)!!.deductible)
        assertTrue(p.isValid(today))
    }

    @Test
    fun checksDamageAgainstCovers() {
        val p = InsuranceParser.parse(policyText, null, today)
        assertEquals(Verdict.COVERED, InsuranceCheck.check(p, Damage.OWN_FAULT, today).verdict)
        assertEquals(Verdict.COVERED, InsuranceCheck.check(p, Damage.GLASS, today).verdict)
        assertEquals(Verdict.OTHER_PARTY, InsuranceCheck.check(p, Damage.OTHER_AT_FAULT, today).verdict)
        val tyres = InsuranceCheck.check(p, Damage.TYRES, today)
        assertEquals(Verdict.NOT_COVERED, tyres.verdict)
        assertTrue(tyres.notes.joinToString(), tyres.notes.any { "Pnevmatike" in it })
        val hail = InsuranceCheck.check(p, Damage.NATURAL, today)
        assertEquals(Verdict.COVERED, hail.verdict)
        assertTrue(hail.snippets.joinToString { it.text }, hail.snippets.any { "toče" in it.text })

        val noCasco = InsurancePolicy(covers = listOf(PolicyCover(Cover.LIABILITY)), validTo = today.minusDays(3))
        val own = InsuranceCheck.check(noCasco, Damage.OWN_FAULT, today)
        assertEquals(Verdict.NOT_COVERED, own.verdict)
        assertTrue(own.notes.joinToString(), own.notes.any { "potekla" in it })
        assertEquals(Verdict.NO_POLICY, InsuranceCheck.check(null, Damage.THEFT, today).verdict)
    }

    @Test
    fun searchIgnoresAccentsAndCase() {
        val hits = InsuranceCheck.search(policyText, "ALKOHOL ključi")
        assertTrue(hits.isNotEmpty())
        assertTrue(hits.first().text, hits.first().text.contains("alkohola"))
        assertTrue(InsuranceCheck.search(policyText, "toca").any { it.text.contains("toče") })
        assertTrue(InsuranceCheck.search(policyText, "xyzzy").isEmpty())
        assertEquals("toca glasbruch", InsuranceCheck.fold("Toča Glasbruch"))
    }

    @Test
    fun readsGermanAndSpanishLabels() {
        val de = """
            HUK-COBURG Versicherung
            Versicherungsschein-Nr. 123/456789-X
            Versicherungsdauer vom 01.01.2026 bis 01.01.2027
            Kfz-Haftpflicht   312,00
            Vollkasko Selbstbeteiligung 500 EUR   402,00
            Schutzbrief   12,00
        """.trimIndent()
        val p = InsuranceParser.parse(de, null, today)
        assertEquals("HUK-COBURG", p.insurer)
        assertEquals("123/456789-X", p.policyNumber)
        assertEquals(LocalDate.of(2027, 1, 1), p.validTo)
        assertEquals(listOf(Cover.LIABILITY, Cover.FULL_CASCO, Cover.ASSISTANCE), p.covers.map { it.cover })
        assertEquals("500 EUR", p.cover(Cover.FULL_CASCO)!!.deductible)

        val es = """
            MAPFRE
            Nº de póliza: 0961234567890
            Efecto desde 10/05/2026 hasta 10/05/2027
            Responsabilidad civil obligatoria
            Lunas
            Asistencia en viaje
        """.trimIndent()
        val e = InsuranceParser.parse(es, null, today)
        assertEquals("Mapfre", e.insurer)
        assertEquals("0961234567890", e.policyNumber)
        assertEquals(LocalDate.of(2026, 5, 10), e.validFrom)
        assertEquals(listOf(Cover.LIABILITY, Cover.GLASS, Cover.ASSISTANCE), e.covers.map { it.cover })
    }

    @Test
    fun parsesAiReplies() {
        val scan = CarAi.parseInsurance(
            """Here: {"document_type":"policy","insurer":"Generali","policy_number":"A-1","valid_from":"2026-02-01",
              "valid_to":"2027-02-01","premium":540.5,"covers":[{"type":"FULL_CASCO","name":"Kasko","deductible":"300 €"},
              {"type":"liability"},{"type":"SOMETHING"}],"exclusions":["Alcohol"],"warnings":["Page 3 blurry"]}""",
            today, "Claude",
        )
        assertEquals("Generali", scan.policy.insurer)
        assertEquals(listOf(Cover.FULL_CASCO, Cover.LIABILITY), scan.policy.covers.map { it.cover })
        assertEquals("300 €", scan.policy.cover(Cover.FULL_CASCO)!!.deductible)
        assertEquals(LocalDate.of(2027, 2, 1), scan.policy.validTo)
        assertEquals(listOf("Page 3 blurry"), scan.warnings)
        assertNull(scan.rawText)

        val answer = CarAi.parseCoverage(
            """{"verdict":"partly","cover":"Kasko","deductible":"300 €","explanation":"x","quotes":["čl. 5"],"steps":["a","b"]}""",
            "Hail on the roof",
        )
        assertEquals(Verdict.PARTLY, answer.verdict)
        assertEquals(listOf("a", "b"), answer.steps)
        assertEquals(Verdict.UNCLEAR, CarAi.parseCoverage("no json", "q").verdict)
    }

    @Test
    fun policyIsStoredWithTheVehicle() {
        val v = Vehicle(make = "VW", model = "Golf", insurance = InsurancePolicy(insurer = "Triglav", covers = listOf(PolicyCover(Cover.GLASS, deductible = "0"))))
        val json = AppData(vehicles = listOf(v)).encode()
        val back = AppData.decode(json).vehicles.single()
        assertEquals(v.insurance, back.insurance)
        assertNull(AppData.decode(AppData(vehicles = listOf(v.copy(insurance = null))).encode()).vehicles.single().insurance)
    }

    @Test
    fun logoOnTwoLinesAndValuesInColumns() {
        // Layout of a Sava policy as the phone reads it: the logo in two lines, labels and values apart.
        val text = """
            SAVA
            ZAVAROVALNICA
            AVTOMOBILSKA POLICA
            Številka police:
            Zavarovalna doba:
            50312345678
            od 19.11.2025 od 00:00 do 19.11.2026 do 24:00
            Datum izdaje: 19.11.2025
            Zavarovanja
            AO avtomobilska odgovornost   312,40
            Kasko zavarovanje z odbitno franšizo 300 EUR   402,10
            Premija skupaj
            19.11.2025
            714,50 EUR
        """.trimIndent()
        val p = InsuranceParser.parse(text, null, LocalDate.of(2025, 11, 20))
        assertEquals("Zavarovalnica Sava, d.d.", p.insurer)
        assertEquals("50312345678", p.policyNumber)
        assertEquals(LocalDate.of(2025, 11, 19), p.validFrom)
        assertEquals(LocalDate.of(2026, 11, 19), p.validTo)
        assertEquals(714.50, p.premium!!, 0.001)
    }

    @Test
    fun unknownInsurerFromLogoLines() {
        val p = InsuranceParser.parse("NOVA\nZAVAROVALNICA\nPolica št. 12345678\nod 01.02.2026 do 01.02.2027", null, LocalDate.of(2026, 2, 2))
        assertEquals("ZAVAROVALNICA NOVA", p.insurer)
        assertEquals("12345678", p.policyNumber)
    }

    @Test
    fun slovenianInsurersAndBrands() {
        fun insurer(text: String) = InsuranceParser.parse(text, null, LocalDate.of(2026, 1, 10)).insurer
        assertEquals("Generali zavarovalnica d.d.", insurer("ADRIATIC SLOVENICA d.d.\nPolica št. 1234567"))
        assertEquals("WIZ (Generali zavarovalnica d.d.)", insurer("WIZ Avto\nPolica št. 1234567"))
        assertEquals("GRAWE zavarovalnica d.d.", insurer("GRAWE\nGRAWE AVTO\nKasko elite"))
        assertEquals("Zavarovalnica Triglav, d.d.", insurer("Triglav\nAvtomobilska polica"))
        // Long names count in the footer too.
        assertEquals("Groupama zavarovalnica d.d.", insurer("POLICA\n" + "besedilo\n".repeat(50) + "Groupama zavarovalnica d.d., Ljubljana"))
        val grawe = InsuranceParser.parse("GRAWE zavarovalnica d.d.\nGRAWE AVTO Kasko elite\nAO", null, LocalDate.of(2026, 1, 10))
        assertEquals("Kasko Elite", grawe.product)
        assertTrue(grawe.has(Cover.FULL_CASCO))
    }

    @Test
    fun startAndEndOnSeparateLines() {
        val text = "Zavarovalnica Triglav, d.d.\nZačetek zavarovanja: 19.11.2025 ob 00.00\nIzdano: 18.11.2025\nPotek zavarovanja:\n19.11.2026 ob 24.00"
        val p = InsuranceParser.parse(text, null, LocalDate.of(2025, 11, 20))
        assertEquals(LocalDate.of(2025, 11, 19), p.validFrom)
        assertEquals(LocalDate.of(2026, 11, 19), p.validTo)
    }

    @Test
    fun browserPromptHasTheFactsButNoPersonalData() {
        val policy = InsurancePolicy(
            insurer = "Zavarovalnica Sava, d.d.", product = "Avto kasko", policyNumber = "50312345678",
            validFrom = LocalDate.of(2025, 11, 19), validTo = LocalDate.of(2026, 11, 19), premium = 714.5,
            plate = "MB IT 640", vin = "WF0SXXGBWSKA12345",
            covers = listOf(PolicyCover(Cover.FULL_CASCO, deductible = "300 EUR"), PolicyCover(Cover.LIABILITY)),
            text = "Zavarovalec: Janez Novak, Glavna cesta 1\nPolica 50312345678 za vozilo MB IT 640\n" +
                "Člen 12: Škoda zaradi toče je krita v okviru kasko zavarovanja z odbitno franšizo.",
        )
        val prompt = CoveragePrompt.build(policy, null, Damage.NATURAL, "toča na parkirišču", LocalDate.of(2026, 6, 1))
        assertTrue(prompt, "Zavarovalnica Sava" in prompt && "714" in prompt && "300 EUR" in prompt && "zav-sava.si" in prompt)
        assertTrue(prompt, "Člen 12" in prompt)
        for (secret in listOf("Janez", "Glavna", "50312345678", "MB IT 640", "WF0SXXGBWSKA12345")) assertFalse(secret, secret in prompt)
        val url = CoveragePrompt.chatUrl(CoveragePrompt.CHATGPT, prompt + "\n" + "x".repeat(9000))
        assertTrue(url.startsWith("https://chatgpt.com/?q=") && url.length <= CoveragePrompt.MAX_URL_CHARS + 30)
    }
}
