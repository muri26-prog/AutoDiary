package com.muri.carlog.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.time.LocalDate

class ObdParseTest {
    @Test
    fun linesDropEchoSearchingAndSpaces() {
        val lines = ObdParse.lines("0100\rSEARCHING...\r41 00 BE 3F 80 13\r\r", "0100")
        assertEquals(listOf("4100BE3F8013"), lines)
    }

    @Test
    fun pidDataFromFirstEcu() {
        val data = ObdParse.pidData(listOf("410C0B40", "410C0B44"), 0x0C)
        assertNotNull(data)
        assertEquals(720.0, ObdPids.byPid.getValue(0x0C).decode(data!!)!!, 0.01)
        assertNull(ObdParse.pidData(listOf("NO DATA"), 0x0C))
        assertNull(ObdParse.pidData(listOf("7F0112"), 0x0C))
    }

    @Test
    fun supportedPidsFromBitmask() {
        val set = ObdParse.supported(0x00, ObdParse.bytes("BE3F8013"))
        assertTrue(0x01 in set && 0x0C in set && 0x20 in set && 0x1C in set)
        assertFalse(0x02 in set)
    }

    @Test
    fun dtcLetters() {
        assertEquals("P0133", ObdParse.dtc("0133"))
        assertEquals("C0035", ObdParse.dtc("4035"))
        assertEquals("B1234", ObdParse.dtc("9234"))
        assertEquals("U0100", ObdParse.dtc("C100"))
        assertEquals("P2A00", ObdParse.dtc("2A00"))
    }

    @Test
    fun dtcsCanAndOlderProtocols() {
        // CAN: count byte first.
        assertEquals(listOf("P0133", "P0420"), ObdParse.dtcs(listOf("430201330420"), 0x43))
        // ISO 9141 / KWP: three codes per line, padded with zeros, no count.
        assertEquals(listOf("P0301", "P0171"), ObdParse.dtcs(listOf("43030101710000"), 0x43))
        // Two ECUs answer.
        assertEquals(listOf("P0133", "U0100"), ObdParse.dtcs(listOf("43010133", "4301C100"), 0x43))
        assertEquals(emptyList<String>(), ObdParse.dtcs(listOf("4300"), 0x43))
        assertEquals(emptyList<String>(), ObdParse.dtcs(listOf("NO DATA"), 0x43))
    }

    @Test
    fun vinFromCanMultiFrame() {
        val lines = ObdParse.lines("014\r0:490201575657\r1:5A5A5A41555A46\r2:57313233343536\r")
        assertEquals("WVWZZZAUZFW123456", ObdParse.vin(lines))
    }

    @Test
    fun vinFromIso9141Lines() {
        val vin = "WVWZZZAUZFW123456".toByteArray()
        val padded = ByteArray(3) + vin
        val lines = (0 until 5).map { i -> "4902%02X".format(i + 1) + padded.copyOfRange(i * 4, i * 4 + 4).joinToString("") { "%02X".format(it) } }
        assertEquals("WVWZZZAUZFW123456", ObdParse.vin(lines))
    }

    @Test
    fun mode09TextAndCvn() {
        val cal = ObdParse.lines("013\r0:490401303445\r1:39303630323741\r2:420000000000\r")
        assertEquals(listOf("04E906027AB"), ObdParse.mode09Text(cal, 0x04, 16))
        assertEquals(listOf("12AB34CD"), ObdParse.cvn(listOf("49060112AB34CD")))
    }

    @Test
    fun monitorStatusPetrol() {
        val s = ObdParse.monitorStatus(ObdParse.bytes("0107E120"))!!
        assertFalse(s.milOn)
        assertEquals(1, s.codeCount)
        assertEquals(7, s.monitors.size)
        assertEquals(listOf("Lambda sonda"), s.monitors.filterNot { it.ready }.map { it.name })
    }

    @Test
    fun monitorStatusDieselAndMil() {
        // MIL on, 3 codes, diesel (B bit 3), DPF supported and not complete.
        val s = ObdParse.monitorStatus(ObdParse.bytes("830F4040"))!!
        assertTrue(s.milOn)
        assertEquals(3, s.codeCount)
        assertTrue(s.monitors.any { it.name.contains("DPF") && !it.ready })
    }

    @Test
    fun freezeFrameData() {
        assertEquals("0133", ObdParse.freezeData(listOf("4202000133"), 0x02)!!.joinToString("") { "%02X".format(it) })
        assertEquals(80.0, ObdPids.byPid.getValue(0x05).decode(ObdParse.freezeData(listOf("42050078"), 0x05)!!)!!, 0.01)
    }

    @Test
    fun odometerAndFormulas() {
        assertEquals(123_456, ObdParse.odometerKm(ObdParse.bytes("0012D687")))
        val p = ObdPids.byPid
        assertEquals(14.16, p.getValue(0x42).decode(ObdParse.bytes("3750"))!!, 0.001)
        assertEquals(3.125, p.getValue(0x06).decode(ObdParse.bytes("84"))!!, 0.001)
        assertEquals(660.0, p.getValue(0x3C).decode(ObdParse.bytes("1B58"))!!, 0.01)
        assertEquals("14,2 V", p.getValue(0x42).text(14.16))
        assertEquals("720 /min", p.getValue(0x0C).text(720.0))
    }

    @Test
    fun consumptionAndBoost() {
        // 50 km/h, 4 g/s of air on petrol: about 1.31 L/h, 2.6 L/100 km.
        val d = ObdPids.derived(mapOf(0x0D to 50.0, 0x10 to 4.0, 0x0B to 180.0, 0x33 to 100.0), diesel = false)
        assertEquals(2.63, d.getValue(ObdPids.CONSUMPTION), 0.01)
        assertEquals(0.8, d.getValue(ObdPids.BOOST), 0.001)
        // Fuel rate PID wins over air flow.
        assertEquals(6.0, ObdPids.derived(mapOf(0x0D to 100.0, 0x5E to 6.0, 0x10 to 40.0), false).getValue(ObdPids.CONSUMPTION), 0.001)
        // Standing still: no L/100 km.
        assertEquals(0.0, ObdPids.derived(mapOf(0x0D to 0.0, 0x10 to 4.0), false).getValue(ObdPids.CONSUMPTION), 0.001)
    }

    @Test
    fun scheduleKeepsHeadlineAndRotatesTheRest() {
        val supported = setOf(0x04, 0x05, 0x0C, 0x0D, 0x10, 0x0F, 0x11, 0x33, 0x0B, 0x46, 0x2F, 0x31)
        val available = ObdPids.available(supported)
        assertTrue(available.any { it.pid == ObdPids.CONSUMPTION } && available.any { it.pid == ObdPids.BOOST })
        val r0 = ObdPids.schedule(available, 0).map { it.pid }
        val r1 = ObdPids.schedule(available, 1).map { it.pid }
        assertTrue(listOf(0x0C, 0x0D, 0x05, 0x10, 0x0B, 0x33).all { it in r0 && it in r1 })
        assertTrue(r0.none { it < 0 })
        assertTrue(0x31 !in r0 + r1)
        assertTrue((r0 - r1.toSet()).isNotEmpty() || r0.size == r1.size)
    }

    @Test
    fun wifiAddress() {
        assertEquals("192.168.0.10" to 35000, WifiObd.parse(""))
        assertEquals("192.168.4.1" to 23, WifiObd.parse("192.168.4.1:23"))
        assertEquals("10.0.0.5" to 35000, WifiObd.parse("10.0.0.5"))
    }

    @Test
    fun dtcDatabaseHasGenericCodes() {
        assertTrue(DtcDatabase.size > 9000)
        val c = DtcDatabase.describe("P0420")
        assertTrue(c.title.contains("Catalyst", true))
        assertTrue(c.causes.isNotEmpty())
        assertEquals("Koda proizvajalca", DtcDatabase.describe("P1999").title)
    }
}

class ObdSessionTest {
    @Test
    fun readsFullReportFromDemoAdapter() = runBlocking {
        val session = ObdSession(DemoObdTransport(latencyMs = 0))
        val progress = mutableListOf<String>()
        session.start { progress += it }
        val report = session.report("car1", LocalDate.of(2026, 12, 29)) { progress += it }

        assertEquals("ELM327 v1.5", report.adapter)
        assertEquals("CAN 11 bit, 500 kbit/s", report.protocol)
        assertEquals("WVWZZZAUZFW123456", report.vin)
        assertEquals(false, report.milOn)
        assertEquals(listOf("P0133"), report.stored.map { it.code })
        assertEquals(listOf("P0420"), report.pending.map { it.code })
        assertTrue(report.stored[0].title.isNotBlank())
        assertEquals(7, report.monitors.size)
        assertEquals(1234, report.distanceSinceClearedKm)
        assertEquals(0, report.distanceWithMilKm)
        assertEquals(14.16, report.batteryVolts!!, 0.01)
        assertEquals(true, report.engineRunning)
        assertEquals("Bencin", report.fuelType)
        assertEquals("EOBD (Evropa)", report.obdStandard)
        assertEquals(listOf("04E906027AB"), report.calibrationIds)
        assertEquals(listOf("ECM-EngineControl"), report.ecuNames)
        assertEquals("P0133", report.freezeCode)
        assertTrue(report.freezeFrame.any { it.label == "Temperatura hladilne tekočine" && it.value == "80 °C" })
        assertNull(report.odometerKm)
        assertTrue(report.notes.any { it.contains("števca") })
        assertTrue(progress.any { it.startsWith("Vmesnik: ELM327") })

        val live = session.liveRound()
        assertTrue(live.getValue(0x0C) in 700.0..900.0)
        assertTrue(live.containsKey(ObdPids.CONSUMPTION))
        assertTrue(live.containsKey(ObdPids.BOOST))
        session.close()
    }

    @Test
    fun reportSurvivesJsonRoundTrip() = runBlocking {
        val session = ObdSession(DemoObdTransport(latencyMs = 0))
        session.start()
        val report = session.report("car1", LocalDate.of(2026, 12, 29))
        val data = AppData(obdReports = listOf(report))
        val back = AppData.decode(data.encode())
        assertEquals(report, back.obdReports.single())
        assertEquals(report, back.obdFor("car1").single())
    }

    @Test
    fun deviceThatIsNotElm327() = runBlocking {
        val silent = DemoObdTransport(replies = mapOf("ATZ" to "?", "ATI" to "?"), latencyMs = 0)
        try {
            Elm327(silent).start()
            fail("expected ObdException")
        } catch (e: ObdException) {
            assertTrue(e.message!!.contains("ELM327"))
        }
    }

    @Test
    fun carThatDoesNotAnswer() = runBlocking {
        val noCar = DemoObdTransport(replies = mapOf("ATZ" to "ELM327 v2.1", "0100" to "SEARCHING...\rUNABLE TO CONNECT"), latencyMs = 0)
        try {
            Elm327(noCar).start()
            fail("expected ObdException")
        } catch (e: ObdException) {
            assertTrue(e.message!!.contains("kontakt"))
        }
    }

    @Test
    fun streamTransportCollectsUntilPrompt() = runBlocking {
        // A fake adapter on the other end of a pipe: answers in two chunks, like Bluetooth does.
        val toCar = PipedOutputStream()
        val carIn = PipedInputStream(toCar)
        val fromCar = PipedOutputStream()
        val appIn = PipedInputStream(fromCar)
        val car = Thread {
            val buf = ByteArray(64)
            while (true) {
                val n = runCatching { carIn.read(buf) }.getOrDefault(-1)
                if (n <= 0) break
                fromCar.write("41 0C 0B".toByteArray()); fromCar.flush()
                Thread.sleep(30)
                fromCar.write(" 40\r\r>".toByteArray()); fromCar.flush()
            }
        }.apply { isDaemon = true; start() }
        val transport = StreamObdTransport(appIn, toCar) { appIn.close() }
        val lines = Elm327(transport).command("010C", 2_000)
        assertEquals(listOf("410C0B40"), lines)
        transport.close()
        car.interrupt()
    }
}

class ObdAnalysisTest {
    private val today = LocalDate.of(2026, 12, 29)

    @Test
    fun demoCarFindings() = runBlocking {
        val session = ObdSession(DemoObdTransport(latencyMs = 0))
        session.start()
        val report = session.report("car1", today)
        val vehicle = Vehicle(id = "car1", make = "Volkswagen", model = "Golf", vin = "WVWZZZAUZFW123456")
        val findings = ObdAnalysis.findings(report, vehicle, live = session.liveRound())
        assertTrue(findings.any { it.title.startsWith("P0133") })
        assertTrue(findings.any { it.title.startsWith("P0420") && it.status == Status.DUE_SOON })
        assertTrue(findings.any { it.title.startsWith("Nepripravljeni sistemi: 1 od 7") })
        assertTrue(findings.any { it.title.startsWith("Polnjenje akumulatorja v redu") })
        assertFalse(findings.any { it.title == "VIN se ne ujema" })
        assertEquals("2 kodi napak, pripravljenih 6/7 sistemov", ObdAnalysis.summary(report))
    }

    @Test
    fun usedCarWarnings() {
        val report = ObdReport(
            date = today, milOn = true, stored = listOf(DtcDatabase.describe("P0300")),
            monitors = listOf(ObdMonitor("Katalizator", false), ObdMonitor("Izpadi vžiga", true)),
            distanceSinceClearedKm = 12, warmupsSinceCleared = 2, distanceWithMilKm = 40,
            odometerKm = 98_000, vin = "WVWZZZAUZFW123456", batteryVolts = 11.6, engineRunning = false,
        )
        val vehicle = Vehicle(
            vin = "WVWZZZAUZFW999999", currentKm = 152_000,
            insights = VehicleInsights(updated = today, issues = listOf(KnownIssue("Izpadi vžiga zaradi vžigalnih tuljav", fix = "Pri P0300 zamenjajte tuljave."))),
        )
        val findings = ObdAnalysis.findings(report, vehicle)
        val titles = findings.map { it.title }
        assertEquals(Status.OVERDUE, findings.first().status)
        assertTrue(titles.contains("Lučka motorja sveti"))
        assertTrue(findings.first { it.title == "Lučka motorja sveti" }.detail.contains("40 km"))
        assertTrue(titles.contains("Napake so bile nedavno izbrisane"))
        assertTrue(titles.contains("Kilometri se ne ujemajo"))
        assertTrue(titles.contains("VIN se ne ujema"))
        assertTrue(titles.any { it.startsWith("Akumulator je skoraj prazen") })
        assertTrue(titles.any { it.startsWith("P0300 je znana težava tega modela") })
    }

    @Test
    fun mixtureAndCooling() {
        val report = ObdReport(date = today, engineRunning = true)
        val live = mapOf(0x0C to 2000.0, 0x06 to 9.0, 0x07 to 12.0, 0x05 to 62.0, 0x1F to 25.0, 0x0D to 80.0, 0x42 to 12.6)
        val titles = ObdAnalysis.findings(report, null, live = live).map { it.title }
        assertTrue(titles.any { it.startsWith("Mešanica je presiromašna") })
        assertTrue(titles.any { it.startsWith("Motor se ne ogreje") })
        assertTrue(titles.any { it.startsWith("Alternator ne polni") })
    }

    @Test
    fun adapterList() {
        assertNotNull(ObdAdapters.byId("carly"))
        assertTrue(ObdAdapters.matches(ObdAdapters.byId("obdlink-classic"), "OBDLink MX+ 12345"))
        assertTrue(ObdAdapters.looksLikeObd("OBDII"))
        assertFalse(ObdAdapters.looksLikeObd("JBL Flip 5"))
        assertEquals(ObdAdapters.all.size, ObdAdapters.all.map { it.id }.toSet().size)
    }
}

/** An adapter whose answer to the first RPM request comes too late. */
private class LateTransport(private val lateMs: Long) : ObdTransport {
    private val queue = mutableListOf<Pair<Long, ByteArray>>()
    private var rpmAsked = false
    private fun now() = System.nanoTime() / 1_000_000

    override suspend fun send(bytes: ByteArray) {
        val cmd = String(bytes, Charsets.US_ASCII).trim()
        val reply = when (cmd) {
            "010C" -> "41 0C 0B 40"
            "010D" -> "41 0D 32"
            "0902" -> "014\r0:490201575657\r1:5A5A5A314A5A33\r2:57333836313337"
            else -> "NO DATA"
        }
        val delay = when {
            cmd == "010C" && !rpmAsked -> lateMs
            cmd == "010D" -> 1_200L
            else -> 5L
        }
        if (cmd == "010C") rpmAsked = true
        synchronized(queue) { queue += now() + delay to "$reply\r\r>".toByteArray(Charsets.US_ASCII) }
    }

    override suspend fun receive(timeoutMs: Long): ByteArray? {
        val end = now() + timeoutMs
        while (true) {
            synchronized(queue) {
                val ready = queue.filter { it.first <= now() }.minByOrNull { it.first }
                if (ready != null) { queue.remove(ready); return ready.second }
            }
            if (now() >= end) return null
            kotlinx.coroutines.delay(5)
        }
    }

    override fun close() {}
}

class ElmSyncTest {
    @Test
    fun aLateAnswerDoesNotShiftTheNextOnes() = runBlocking {
        // Wide margins in time, so a slow build machine does not change the order.
        val elm = Elm327(LateTransport(lateMs = 1_000))
        assertNull(runCatching { elm.pid(0x0C, 200) }.getOrNull())
        // The late RPM answer arrives while the speed is asked: it is skipped, not taken as speed.
        val speed = elm.pid(0x0D, 3_000)
        assertNotNull(speed)
        assertEquals(50.0, ObdPids.byPid.getValue(0x0D).decode(speed!!)!!, 0.01)
        assertEquals(720.0, ObdPids.byPid.getValue(0x0C).decode(elm.pid(0x0C, 1_000)!!)!!, 0.01)
        assertTrue(elm.logText(), elm.logText().contains("skipped"))
    }

    @Test
    fun theLogHidesTheVin() = runBlocking {
        val elm = Elm327(LateTransport(lateMs = 0))
        elm.command("0902", 500)
        assertFalse(elm.logText().contains("575657"))
        assertTrue(elm.logText().contains("> 0902"))
    }
}


/** An ELM327 copy that after ATSH 7E0 keeps listening only to that unit, until ATCRA or ATD. */
private class StickyFilterTransport(private val clearedBy: String) : ObdTransport {
    private val queue = ArrayDeque<ByteArray>()
    private var oneUnit = false
    val sent = mutableListOf<String>()

    override suspend fun send(bytes: ByteArray) {
        val cmd = String(bytes, Charsets.US_ASCII).trim()
        sent += cmd
        when {
            cmd == "ATSH7E0" || cmd == "ATSH7E1" -> oneUnit = true
            cmd == clearedBy -> oneUnit = false
        }
        val reply = when {
            cmd.startsWith("AT") -> "OK"
            oneUnit -> "NO DATA"
            cmd == "0100" -> "41 00 BE 3F 80 13"
            cmd == "010C" -> "41 0C 0B 40"
            else -> "NO DATA"
        }
        queue.addLast("$reply\r\r>".toByteArray(Charsets.US_ASCII))
    }

    override suspend fun receive(timeoutMs: Long): ByteArray? = queue.removeFirstOrNull()

    override fun close() {}
}

class ElmBroadcastTest {
    @Test
    fun theReceiveFilterIsResetAfterAskingOneUnit() = runBlocking {
        val t = StickyFilterTransport(clearedBy = "ATCRA")
        val elm = Elm327(t)
        elm.command("ATSH7E0")
        assertNull(elm.pid(0x0C))
        assertTrue(elm.broadcast())
        assertNotNull(elm.pid(0x0C))
    }

    @Test
    fun adaptersWithoutCraAreSetUpAgain() = runBlocking {
        val t = StickyFilterTransport(clearedBy = "ATD")
        val elm = Elm327(t)
        elm.command("ATSH7E1")
        assertTrue(elm.broadcast())
        assertTrue("ATE0" in t.sent.dropWhile { it != "ATD" })
        assertNotNull(elm.pid(0x0C))
    }
}

class EngineFirstTest {
    @Test
    fun theEngineAnswerWinsOverTheGearbox() {
        // Engine load: the gearbox (7E9) answers first with 0, the engine (7E8) with 47 %.
        val lines = ObdParse.lines("7E9 03 41 04 00\r7E8 03 41 04 77\r\r", "0104")
        val load = ObdParse.engineData(lines, "4104")
        assertNotNull(load)
        assertEquals(0x77, load!![0].toInt() and 0xFF)
        // Without the engine, the first unit that answered.
        assertEquals(0x28, ObdParse.engineData(listOf("7EA03414928"), "4149")!![0].toInt() and 0xFF)
        assertNull(ObdParse.engineData(listOf("NO DATA"), "410C"))
        assertNull(ObdParse.engineData(listOf("7E803410D00"), "410C"))
    }
}
