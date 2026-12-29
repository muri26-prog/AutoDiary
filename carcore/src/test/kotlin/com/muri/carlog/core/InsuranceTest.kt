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
        assertTrue(grawe.product, "Kasko elite" in grawe.product)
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

    @Test
    fun readsSavaPolicyAsPrinted() {
        // Layout of a real Zavarovalnica Sava car policy (2026); personal data, numbers and VIN are made up.
        val text = """
            SAVA
            ZAVAROVALNICA
            POLICA Št.:000123-4567890
            Zavarovanec, Zavarovalec: NOVAK JANEZ, GLAVNA ULICA 1, 1000 LJUBLJANA, (DR)01.01.1980, (DŠ)12345678, (Tel)040 000 000
            Veljavnost police: od 19.11.2026 do 19.11.2027 od 24:00h
            Predpolice in dokazila: 001/000124-1234567(AO, AK)
            Reg. št. / mrvl ID : LJAB123 / 1234567   Ekoda: 363699 (35.010,00 EUR z ddv)   Letnik / prva reg.: 2018 / 29.01.2018
            Vrsta vozila: Osebna vozila   kW / ccm: 110 / 1997   Št. reg. mest: 1+6
            Znamka vozila: Ford   Št. šasije: WF0JXXWPCJJL12345   Št. vrat: 5
            Tip vozila: S-MAX Diesel   Stanje št. km: 139000
            Model: S-MAX 2,0 TDCi Titanium Powershift
            Osnova za izračun kasko premije: 47.500,00 EUR   Vrednost dodatne opreme: 12.490,00 EUR
            Dodatna oprema: Aktivna pomoč pri parkiranju: aktivna pomoč pri bočnem parkiranju 310,00 EUR, Alu platišča -18 920,00 EUR
            stekla) 1.080,00 EUR, Močneje tonirana stranska in zadnje steklo 200,00 EUR
            ogrevana prednja sedeža, ogrevan volanski obroč 150,00 EUR, 453000 - Kovinska barva 640,00 EUR
            ZAVAROVANJE AVTOMOBILSKE ODGOVORNOSTI z vključeno pravno zaščito vozniškega   Za osebe: 6.450.000,00   854,41
            dovoljenja (z ZV 100.000 EUR po škodnem dogodku). Tel. iz R Slovenije 080 19 20; tel iz   Za stvari: 1.300.000,00
            tujine +386 1 236 41 85, POGOJI: SD SP PZ 01/24; SP AO 01/26; PPPZ 22 ZS-AO
            P-PR3 45 % premije (-469,93)   -469,93
            ZAVAROVANJE AO - PLUS, POGOJI: SD SP PZ 01/24; AO-PLUS 02/16   51.000,00   159,76
            P-PR3 45 % premije (-87,87)   -87,87
            Odkup 1. škode AO, POGOJI: SD SP PZ 01/24; SP AO 01/26   68,35
            Odkup 1. škode AO Plus   12,78
            ZAVAROVANJE AVTOMOBILSKEGA KASKA - FLEKSI AK V2 (-5%) (fr. 0%), POGOJI: SD SP   47.500,00   221,35
            PZ 01/24; PP AK-OV 01/26; SP AK 01/26
            vključuje točo (fr. 0%), poškodovanje vozila (fr. 0%)
            D- dod.oprema pavšal za Polni/Fleksi AK (4,67)   4,67
            DELNA ZAVAROVANJA AK KOMBINACIJ V2 (-5%)
            D brez franšize, POGOJI: SD SP PZ 01/24; SP AK 01/26; PP AK-OV 01/26   110,15
            H brez franšize, POGOJI: SD SP PZ 01/24; PP AK-OV 01/26; SP AK 01/26   104,57
            J brez franšize, POGOJI: SD SP PZ 01/24; SP AK 01/26; PP AK-OV 01/26   168,84
            Asistenca Premium - obnova - 24 urna asistenca na cesti (klic v R Sloveniji 080 19 21, iz   68,00
            tujine +386 2 618 05 20), POGOJI: SD SP PZ 01/24; SP ASIST 01/26; PP ASIST-PREM 01/26
            Drugi pop/dop: P-popust Mini (-31,84); popust/doplačilo AO, AO+ (-121,28); P-takojšnje plačilo   -595,61
            Skupna premija za obdobje od 19.11.2026 do 19.11.2027 znaša:   574,85 EUR
            DDV ni obračunan (1. tč. 44. člen ZDDV-1) DPZP = 8,50 %   48,86 EUR
            Skupaj premija za plačilo   623,71 EUR
            Elektronski bančni nalog   valuta: 17.11.2026 - 623,71 EUR
            KL1027: V2 (-5%) - popravilo z originalnimi nadomestnimi deli, izvajalca izbere zavarovalnica
            KL2512: V premiji AO je obračunana tudi vnaprejšnja pavšalna odškodnina za ZZZS
            Stran: 1 od 2, št. 000123-4567890
            Zavarovalnica SAVA, d.d., zavarovalna družba, d.d., Ulica Eve Lovše 7, 2000 Maribor
        """.trimIndent()
        val p = InsuranceParser.parse(text, null, LocalDate.of(2026, 11, 20))
        assertEquals("Zavarovalnica Sava, d.d.", p.insurer)
        assertEquals("000123-4567890", p.policyNumber)
        assertEquals(LocalDate.of(2026, 11, 19), p.validFrom)
        assertEquals(LocalDate.of(2027, 11, 19), p.validTo)
        assertEquals(623.71, p.premium!!, 0.001)
        assertEquals("LJAB123", p.plate)
        assertEquals("WF0JXXWPCJJL12345", p.vin)
        assertTrue(p.bonus, "3" in p.bonus && "45" in p.bonus)
        assertEquals("080 19 20", p.claimsPhone)
        assertEquals("080 19 21", p.assistancePhone)
        assertTrue(p.product, "Fleksi AK" in p.product && "Asistenca Premium" in p.product)
        assertTrue(p.notes, "139" in p.notes)
        val covers = p.covers.associateBy { it.cover }
        assertEquals(
            setOf(Cover.LIABILITY, Cover.LEGAL, Cover.LIABILITY_PLUS, Cover.BONUS_PROTECTION, Cover.FULL_CASCO, Cover.NATURAL,
                Cover.ANIMALS, Cover.PARKING, Cover.GLASS, Cover.ASSISTANCE),
            covers.keys,
        )
        assertEquals("6.450.000,00 EUR", covers.getValue(Cover.LIABILITY).sumInsured)
        assertEquals("51.000,00 EUR", covers.getValue(Cover.LIABILITY_PLUS).sumInsured)
        assertEquals("47.500,00 EUR", covers.getValue(Cover.FULL_CASCO).sumInsured)
        assertEquals("0%", covers.getValue(Cover.FULL_CASCO).deductible)
        assertEquals("0%", covers.getValue(Cover.NATURAL).deductible)
        assertEquals("brez franšize", covers.getValue(Cover.GLASS).deductible)
        // What the check says for hail and for a broken windscreen on this policy.
        assertEquals(Verdict.COVERED, InsuranceCheck.check(p, Damage.NATURAL, LocalDate.of(2026, 12, 1)).verdict)
        assertEquals(Verdict.COVERED, InsuranceCheck.check(p, Damage.GLASS, LocalDate.of(2026, 12, 1)).verdict)
    }
}
