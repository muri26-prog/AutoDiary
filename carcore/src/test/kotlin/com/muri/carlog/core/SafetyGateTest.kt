package com.muri.carlog.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SafetyGateTest {
    // Shortened from a real weekly report (week 10/2023), filtered to motor vehicles.
    private val report = """<?xml version="1.0" encoding="UTF-8"?><Safety-Gate><report_language>en</report_language>
        <notifications xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:type="webReportXmlWeeklyReportDetailMotorVehicleContentDto"> <order>2</order> <caseNumber>A12/00482/23</caseNumber> <publicationDate>08-03-2023</publicationDate> <reference><![CDATA[https://ec.europa.eu/safety-gate-alerts/screen/webReport/alertDetail/10008072]]></reference> <category><![CDATA[Motor vehicles]]></category> <product><![CDATA[Passenger car]]></product> <brand><![CDATA[Toyota]]></brand> <name><![CDATA[Aygo X, Yaris]]></name> <type_numberOfModel><![CDATA[e6*2018/858*00060*00, e6*2007/46*0437*04]]></type_numberOfModel> <batchNumber xsi:nil="true"/> <barcode xsi:nil="true"/> <riskType><![CDATA[Injuries]]></riskType> <danger><![CDATA[Transmission joints may not be properly tightened, which could cause the joints to loosen over time. This could cause a loss of vehicle control. The product does not comply with the Regulation on the approval of motor vehicles.]]></danger> <measures><![CDATA[Type of economic operator taking notified measure(s): ImporterCategory of measure(s): Recall of the product from end usersDate of entry into force: Unknown]]></measures> <URLrecall>https://www.toyota.de/rueckruf</URLrecall> <description><![CDATA[Passenger car]]></description> <productionDates>01.06.2021 - 30.11.2022</productionDates></notifications>
        <notifications xsi:type="webReportXmlWeeklyReportDetailMotorVehicleContentDto"><order>3</order><caseNumber>SR/01/23</caseNumber><publicationDate>09-03-2023</publicationDate><reference><![CDATA[https://ec.europa.eu/x/2]]></reference><category><![CDATA[Toys]]></category><brand><![CDATA[Toyota]]></brand><name><![CDATA[Yaris toy car]]></name></notifications>
        </Safety-Gate>"""

    private val yaris = Vehicle(make = "Toyota", model = "Yaris", year = 2022)

    @Test
    fun readsWeeklyReportAndSkipsOtherCategories() {
        val alerts = SafetyGate.parseReport(report)
        assertEquals(1, alerts.size)
        val a = alerts[0]
        assertEquals("A12/00482/23", a.id)
        assertEquals(LocalDate.of(2023, 3, 8), a.date)
        assertEquals("Aygo X, Yaris", a.name)
        assertEquals("01.06.2021 - 30.11.2022", a.production)
        assertEquals("https://www.toyota.de/rueckruf", a.recallUrl)
    }

    @Test
    fun readsReportList() {
        val xml = "<Safety-Gate><weeklyReport><reference>Report-2019-050</reference><year>2019</year>" +
            "<URL>https://ec.europa.eu/safety-gate-alerts/api/download/weeklyReport/detail/xml/3055?language=en&amp;search=x</URL></weeklyReport>" +
            "<weeklyReport><reference>Report-2026-51</reference><URL>https://e/detail/xml/10000337?language=en</URL></weeklyReport></Safety-Gate>"
        assertEquals(listOf(GateReport(2019, 50, 3055), GateReport(2026, 51, 10000337)), SafetyGate.parseList(xml))
    }

    @Test
    fun matchesByModelAndProductionYears() {
        val a = SafetyGate.parseReport(report)[0]
        assertNotNull(SafetyGate.matchReason(a, yaris))
        assertNull("built outside 2021-2022", SafetyGate.matchReason(a, yaris.copy(year = 2017)))
        assertNull("other model", SafetyGate.matchReason(a, yaris.copy(model = "Corolla")))
        assertNull("other make", SafetyGate.matchReason(a, Vehicle(make = "Ford", model = "Yaris", year = 2022)))
    }

    @Test
    fun matchesByTypeApprovalFromRegistration() {
        val a = SafetyGate.parseReport(report)[0]
        val v = Vehicle(make = "Toyota", model = "Neznan", year = 2015)
            .withSpecs("Prometno dovoljenje", listOf(Spec("Številka homologacije (K)", "e6*2007/46*0437*02")), LocalDate.of(2026, 1, 1))
        val why = SafetyGate.matchReason(a, v)
        assertNotNull(why)
        assertTrue(why!!.contains("homologacije"))
    }

    @Test
    fun modelNamesFromEuropeanLabels() {
        assertTrue(SafetyGate.modelPattern("Golf VII Variant")!!.containsMatchIn("GOLF, PASSAT"))
        assertTrue(SafetyGate.modelPattern("C-razred (204)")!!.containsMatchIn("C-CLASS, E-CLASS"))
        assertTrue(SafetyGate.modelPattern("C-razred")!!.containsMatchIn("C 200, C 220 D"))
        assertTrue(SafetyGate.modelPattern("Serija 3")!!.containsMatchIn("3 SERIES TOURING"))
        assertTrue(SafetyGate.modelPattern("Serija 3")!!.containsMatchIn("1, 2, 3, 4, 5, X1"))
        assertTrue(!SafetyGate.modelPattern("Serija 3")!!.containsMatchIn("ALPINA B3 3,3"))
        assertTrue(!SafetyGate.modelPattern("Focus")!!.containsMatchIn("FOCUSED BEAM"))
        assertTrue(SafetyGate.sameBrand("Mercedes-Benz", "Mercedes"))
        assertTrue(SafetyGate.sameBrand("Volkswagen, Audi", "VW"))
        assertTrue(!SafetyGate.sameBrand("Seat", "Skoda"))
    }

    @Test
    fun translatesMeasuresAndBuildsRecall() {
        val r = SafetyGate.toRecall(SafetyGate.parseReport(report)[0], "x")
        assertEquals("Odpoklic vozil pri lastnikih, izvaja: uvoznik.", r.remedy)
        assertEquals("Nevarnost poškodb", r.component)
        assertTrue(!r.summary.contains("does not comply"))
        assertTrue(r.affected.contains("izdelano 01.06.2021"))
        assertEquals(SafetyGate.SOURCE, r.source)
    }

    @Test
    fun nhtsaModelNames() {
        assertEquals(listOf("C-Class", "C Class", "C"), NhtsaSafety.modelCandidates("C-razred (204)"))
        assertTrue("Golf" in NhtsaSafety.modelCandidates("Golf VII Variant"))
    }
}
