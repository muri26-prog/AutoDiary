package com.muri.carlog.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ObdSelfTestsTest {
    private val today = LocalDate.of(2026, 12, 29)

    @Test
    fun parsesRecordsAndSupportedMonitors() {
        val tests = ObdSelfTests.parse(listOf("46010510017000000190010610008C00000190"), 0x01)
        assertEquals(2, tests.size)
        val t = tests[0]
        assertEquals(0x05, t.tid)
        assertEquals(368.0, t.value, 0.001)
        assertEquals("ms", t.unit)
        assertFalse(t.hasMin)
        assertTrue(t.hasMax)
        assertTrue(t.nearLimit)
        assertFalse(tests[1].nearLimit)
        assertEquals(setOf(0x01, 0x02, 0x20), ObdSelfTests.supported(listOf("4600C0000001"), 0x00))
        assertTrue(ObdSelfTests.parse(listOf("NO DATA"), 0x01).isEmpty())
    }

    @Test
    fun canMultiFrameAndSignedValues() {
        // Signed unit 0x8C (0.01 V): value -2.00 V, limits -3.00 to 3.00 V.
        val lines = listOf("013", "0:4631318C", "1:FF38FED4012C", "2:000000000000")
        val t = ObdSelfTests.parse(lines, 0x31).single()
        assertEquals(-2.0, t.value, 0.001)
        assertTrue(t.hasMin && t.hasMax)
        assertFalse(t.failed)
        assertFalse(t.nearLimit)
    }

    @Test
    fun failedNearAndNotRun() {
        assertTrue(ObdTestResult(0x21, 0x80, 0x01, 520, 0, 500).failed)
        assertTrue(ObdTestResult(0x21, 0x80, 0x01, 0, 0, 0).notRun)
        assertFalse(ObdTestResult(0x21, 0x80, 0x01, 0, 0, 0).failed)
        assertTrue(ObdTestResult(0x31, 0x01, 0x01, 105, 100, 300).nearLimit)
        assertFalse(ObdTestResult(0x31, 0x01, 0x01, 200, 100, 300).nearLimit)
        assertTrue(ObdTestResult(0x31, 0x01, 0x01, 110, 100, 0xFFFF).nearLimit)
    }

    @Test
    fun misfiresOfOneCylinder() {
        fun cyl(n: Int, count: Int) = ObdTestResult(0xA1 + n, 0x0B, 0x24, count, 0, 0xFFFF)
        val one = ObdSelfTests.findings(listOf(cyl(1, 0), cyl(2, 1), cyl(3, 14), cyl(4, 0)))
        assertTrue(one.any { it.title == "Več izpadov vžiga na cilindru 3" })
        val many = ObdSelfTests.findings(listOf(cyl(1, 30), cyl(2, 25), cyl(3, 0), cyl(4, 0)))
        assertTrue(many.any { it.title == "Izpadi vžiga na več cilindrih" })
        val none = ObdSelfTests.findings(listOf(cyl(1, 0), cyl(2, 0), cyl(3, 0), cyl(4, 0)))
        assertTrue(none.any { it.title == "Brez izpadov vžiga" })
    }

    @Test
    fun inUsePerformance() {
        val w = listOf(400, 3125, 80, 384, 0, 0, 160, 384, 0, 0, 15, 384)
        val line = "4908%02X".format(w.size) + w.joinToString("") { "%04X".format(it) }
        val iupr = ObdSelfTests.iupr(listOf(line), 0x08)
        assertNotNull(iupr)
        assertEquals(3125, iupr!!.ignitions)
        assertEquals(listOf("Katalizator, banka 1", "Lambda sonde, banka 1", "Sistem EGR in krmiljenje ventilov"), iupr.monitors.map { it.name })
        val f = ObdSelfTests.iuprFindings(iupr.monitors)
        assertTrue(f.single().detail.contains("Sistem EGR"))
    }

    @Test
    fun demoReportHasSelfTests() = runBlocking {
        val session = ObdSession(DemoObdTransport(latencyMs = 0))
        session.start()
        val report = session.report("car1", today)
        assertTrue(report.tests.size >= 8)
        assertEquals(3125, report.ignitionCycles)
        val titles = ObdAnalysis.findings(report, null).map { it.title }
        assertTrue(titles.contains("Samotest ni uspel: Katalizator, banka 1"))
        assertTrue(titles.contains("Blizu meje: Lambda sonda, banka 1 senzor 1"))
        assertTrue(titles.contains("Več izpadov vžiga na cilindru 3"))
        assertTrue(titles.contains("Nekateri samotesti se redko zaključijo"))
    }

    @Test
    fun earlierReadings() {
        val p0133 = DtcDatabase.describe("P0133")
        val p0300 = DtcDatabase.describe("P0300")
        val old = ObdReport(id = "a", date = today.minusMonths(6), stored = listOf(p0133), distanceSinceClearedKm = 3_000, engineRunning = false, batteryVolts = 12.7)
        val mid = ObdReport(id = "b", date = today.minusMonths(3), stored = listOf(p0300), distanceSinceClearedKm = 6_000, engineRunning = false, batteryVolts = 12.5)
        val now = ObdReport(id = "c", date = today, stored = listOf(p0133), distanceSinceClearedKm = 150, engineRunning = false, batteryVolts = 12.2)
        val f = ObdHistory.findings(now, listOf(now, mid, old))
        val titles = f.map { it.title }
        assertTrue(titles.contains("P0133 se ponavlja"))
        assertTrue(f.first { it.title == "Starejše napake, ki jih zdaj ni" }.detail.startsWith("P0300"))
        assertTrue(titles.any { it.startsWith("Napake so bile izbrisane po branju") })
        assertTrue(titles.contains("Napetost akumulatorja upada"))
        assertTrue(ObdHistory.findings(now, emptyList()).isEmpty())
    }

    @Test
    fun selfTestsSurviveJson() {
        val report = ObdReport(date = today, tests = listOf(ObdTestResult(0x21, 0x80, 0x01, 450, 0, 500)), iupr = listOf(ObdIupr("Hlapi goriva", 4, 90)), ignitionCycles = 10)
        val back = AppData.decode(AppData(obdReports = listOf(report)).encode())
        assertEquals(report, back.obdReports.single())
    }
}
