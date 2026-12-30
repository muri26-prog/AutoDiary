package com.muri.carlog.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ObdUdsTest {
    @Test
    fun parsesCodesAndStatus() {
        val codes = ObdUds.parse(listOf("5902FF0133002B0420002415451C20C4150028000000500171005000"), "Motor")!!
        assertEquals(listOf("P0133", "P0420", "P1545-1C", "U0415"), codes.map { it.fullCode })
        assertEquals(UdsDtc.Kind.ACTIVE, codes[0].kind)
        assertEquals(UdsDtc.Kind.PENDING, codes[1].kind)
        assertEquals(UdsDtc.Kind.HISTORY, codes[2].kind)
        assertEquals(UdsDtc.Kind.STORED, codes[3].kind)
    }

    @Test
    fun multiFrameNoCodesAndNoUds() {
        val lines = listOf("00F", "0:5902FF0133002B", "1:04200024154500", "2:20000000000000")
        assertEquals(listOf("P0133", "P0420", "P1545"), ObdUds.parse(lines, "Motor")!!.map { it.code })
        assertTrue(ObdUds.parse(listOf("5902FF"), "Motor")!!.isEmpty())
        assertNull(ObdUds.parse(listOf("7F1911"), "Motor"))
        assertNull(ObdUds.parse(listOf("NO DATA"), "Motor"))
    }

    @Test
    fun demoReadsEngineAndGearbox() = runBlocking {
        val session = ObdSession(DemoObdTransport(latencyMs = 0))
        session.start()
        val report = session.report("car1", LocalDate.of(2026, 12, 29))
        assertEquals(listOf("Motor", "Menjalnik"), report.udsUnits)
        assertEquals(listOf("P0133", "P0420", "P1545", "U0415", "P0715"), report.udsCodes.map { it.code })
        // Standard requests after the UDS ones still go to all units.
        assertEquals(listOf("P0133"), report.stored.map { it.code })
        assertEquals(7, report.monitors.size)
        val f = ObdAnalysis.findings(report, null)
        val engine = f.first { it.title == "Dodatne kode v pomnilniku enote Motor: 2" }
        assertEquals(Status.CHECK, engine.status)
        assertTrue(engine.detail.startsWith("P1545 (zgodovina"))
        assertEquals(Status.UNKNOWN, f.first { it.title == "Dodatne kode v pomnilniku enote Menjalnik: 1" }.status)
    }

    @Test
    fun keepAliveAsksTheAdapterOnly() = runBlocking {
        val session = ObdSession(DemoObdTransport(latencyMs = 0))
        session.start()
        assertEquals(14.1, session.keepAlive()!!, 0.01)
    }
}
