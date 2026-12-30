package com.muri.carlog.core

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/**
 * One connection to the car: reads the full report once, then live values for the dashboard as
 * often as asked. Only reads; nothing in the car is changed.
 */
class ObdSession(private val transport: ObdTransport) {
    private val elm = Elm327(transport)

    /** Mode 01 PIDs the car reports; null when it does not say. */
    var supported: Set<Int>? = null
        private set

    val adapter: String get() = elm.identity
    var diesel: Boolean = false
        private set

    /** Values from the last live round, by PID (computed values under negative keys). */
    val latest = mutableMapOf<Int, Double>()
    private var round = 0

    suspend fun start(progress: (String) -> Unit = {}) {
        elm.start(progress)
        supported = readSupported()
    }

    private suspend fun readSupported(): Set<Int>? {
        val result = mutableSetOf<Int>()
        var base = 0x00
        while (base <= 0xC0) {
            val data = runCatching { elm.pid(base) }.getOrNull() ?: break
            result += ObdParse.supported(base, data)
            if (base + 0x20 !in result) break
            base += 0x20
        }
        return result.ifEmpty { null }
    }

    private fun has(pid: Int) = supported?.contains(pid) ?: true

    private suspend fun value(pid: Int): Double? {
        if (!has(pid)) return null
        val p = ObdPids.byPid[pid] ?: return null
        return runCatching { elm.pid(pid)?.let(p.decode) }.getOrNull()
    }

    private suspend fun raw(pid: Int): ByteArray? = if (has(pid)) runCatching { elm.pid(pid) }.getOrNull() else null

    /** Reads everything the car tells through standard OBD and returns the report. */
    suspend fun report(vehicleId: String, today: LocalDate, progress: (String) -> Unit = {}): ObdReport {
        val notes = mutableListOf<String>()

        progress(tr("Berem podatke o vozilu …"))
        val vin = runCatching { ObdParse.vin(elm.command("0902", 6_000)) }.getOrDefault("")
        if (vin.isBlank()) notes += N("Avto prek OBD ne sporoča VIN (pogosto pri vozilih pred letom 2005).")
        val calibration = runCatching { ObdParse.mode09Text(elm.command("0904", 6_000), 0x04, 16) }.getOrDefault(emptyList())
        val cvn = runCatching { ObdParse.cvn(elm.command("0906", 6_000)) }.getOrDefault(emptyList())
        val ecuNames = runCatching { ObdParse.mode09Text(elm.command("090A", 6_000), 0x0A, 20) }.getOrDefault(emptyList())
        val fuelCode = raw(0x51)?.firstOrNull()?.toInt()?.and(0xFF)
        val fuelType = fuelCode?.let(ObdParse::fuelType).orEmpty()
        diesel = fuelCode in listOf(4, 19, 23)
        val standard = raw(0x1C)?.firstOrNull()?.toInt()?.and(0xFF)?.let(ObdParse::obdStandard).orEmpty()

        progress(tr("Berem kode napak …"))
        val stored = runCatching { ObdParse.dtcs(elm.command("03", 8_000), 0x43) }.getOrDefault(emptyList())
        val pending = runCatching { ObdParse.dtcs(elm.command("07", 8_000), 0x47) }.getOrDefault(emptyList())
        val permanent = runCatching { ObdParse.dtcs(elm.command("0A", 8_000), 0x4A) }.getOrDefault(emptyList())

        // Fault memory of the engine and gearbox (UDS): maker codes and faults that are no longer active.
        val uds = mutableListOf<UdsDtc>()
        val udsUnits = mutableListOf<String>()
        if (elm.protocol.contains("CAN 11")) {
            progress(tr("Berem pomnilnik napak motorja in menjalnika …"))
            try {
                for ((header, unit) in ObdUds.units) {
                    runCatching { elm.command("ATSH$header", 3_000) }
                    val got = runCatching { ObdUds.parse(elm.command("1902FF", 6_000), unit) }.getOrNull()
                    if (got != null) {
                        udsUnits += unit
                        uds += got
                    }
                }
            } finally {
                // Back to the address all units listen to, for the standard requests that follow.
                runCatching { elm.broadcast() }
            }
        }

        progress(tr("Berem pripravljenost sistemov …"))
        val status = raw(0x01)?.let { ObdParse.monitorStatus(it) }
        // Without a fuel type (PID 51), diesel monitors in PID 01 tell the engine kind.
        if (fuelType.isEmpty()) diesel = status?.monitors.orEmpty().any { it.name.contains("DPF") || it.name.contains("NOx") }

        var freezeCode = ""
        val freeze = mutableListOf<Spec>()
        if (stored.isNotEmpty()) {
            progress(tr("Berem posnetek stanja ob napaki …"))
            runCatching { elm.freeze(0x02) }.getOrNull()?.takeIf { it.size >= 2 }?.let { d ->
                val hex = "%02X%02X".format(d[0].toInt() and 0xFF, d[1].toInt() and 0xFF)
                if (hex != "0000") freezeCode = ObdParse.dtc(hex)
            }
            if (freezeCode.isNotEmpty()) {
                for (pid in listOf(0x05, 0x0C, 0x0D, 0x04, 0x06, 0x07, 0x0B, 0x0F, 0x11, 0x42)) {
                    val p = ObdPids.byPid[pid] ?: continue
                    if (!has(pid)) continue
                    runCatching { elm.freeze(pid)?.let(p.decode) }.getOrNull()?.let { freeze += Spec(p.slName, p.text(it), "OBD") }
                }
            }
        }

        // Self-test results (mode 06) are standard only on CAN; older protocols use another layout.
        val tests = mutableListOf<ObdTestResult>()
        if (elm.protocol.contains("CAN")) {
            progress(tr("Berem rezultate samotestov …"))
            val mids = mutableSetOf<Int>()
            var base = 0x00
            while (base <= 0xE0) {
                val got = runCatching { ObdSelfTests.supported(elm.command("06%02X".format(base), 4_000), base) }.getOrDefault(emptySet())
                mids += got
                if (base + 0x20 !in got) break
                base += 0x20
            }
            for (mid in mids.filter { it % 0x20 != 0 }.sorted()) {
                tests += runCatching { ObdSelfTests.parse(elm.command("06%02X".format(mid), 4_000), mid) }.getOrDefault(emptyList())
            }
        }
        val iupr = runCatching { ObdSelfTests.iupr(elm.command(if (diesel) "090B" else "0908", 5_000), if (diesel) 0x0B else 0x08) }.getOrNull()

        progress(tr("Berem števce in podatke v živo …"))
        val odometer = raw(0xA6)?.let { ObdParse.odometerKm(it) }
        val sinceCleared = value(0x31)?.toInt()
        val withMil = value(0x21)?.toInt()
        val minutesCleared = value(0x4E)?.toInt()
        val warmups = value(0x30)?.toInt()
        val rpm = value(0x0C)
        val volts = value(0x42)
            ?: runCatching { elm.command("ATRV", 3_000).firstOrNull()?.let(ObdParse::atrv) }.getOrNull()

        val snapshot = listOf(0x05, 0x5C, 0x0C, 0x04, 0x0F, 0x46, 0x2F, 0x06, 0x07, 0x08, 0x09, 0x10, 0x0B, 0x33, 0x3C, 0x7A, 0x5B)
        val live = buildList {
            for (pid in snapshot) {
                val p = ObdPids.byPid[pid] ?: continue
                val v = if (pid == 0x0C) rpm else value(pid)
                if (v != null) {
                    latest[pid] = v
                    add(Spec(p.slName, p.text(v), "OBD"))
                }
            }
            volts?.let { add(Spec(N("Napetost akumulatorja"), "%.1f V".format(I18n.locale, it), "OBD")) }
        }
        rpm?.let { latest[0x0C] = it }
        volts?.let { latest[0x42] = it }
        if (odometer == null) notes += N("Stanja števca kilometrov avto prek standardnega OBD ne sporoča (večina vozil pred letom 2019).")
        progress(tr("Končano."))

        return ObdReport(
            vehicleId = vehicleId, date = today, adapter = elm.identity, protocol = elm.protocol, vin = vin,
            milOn = status?.milOn, stored = stored.map(DtcDatabase::describe), pending = pending.map(DtcDatabase::describe),
            permanent = permanent.map(DtcDatabase::describe), monitors = status?.monitors.orEmpty(),
            odometerKm = odometer, distanceSinceClearedKm = sinceCleared, distanceWithMilKm = withMil,
            minutesSinceCleared = minutesCleared, warmupsSinceCleared = warmups, batteryVolts = volts,
            engineRunning = rpm?.let { it > 300 }, fuelType = fuelType, obdStandard = standard,
            calibrationIds = calibration, calibrationNumbers = cvn, ecuNames = ecuNames,
            freezeCode = freezeCode, freezeFrame = freeze, live = live, supportedPids = supported?.size ?: 0,
            tests = tests, iupr = iupr?.monitors.orEmpty(), udsCodes = uds, udsUnits = udsUnits, ignitionCycles = iupr?.ignitions, notes = notes,
        )
    }

    /** Values the dashboard can show for this car. */
    val available: List<ObdPid> get() = ObdPids.available(supported)

    /** Rounds in a row in which the car answered nothing. */
    var silentRounds = 0
        private set

    /** The last reply without data, e.g. "NO DATA" or "CAN ERROR". */
    val lastProblem: String get() = elm.lastProblem

    /** Commands and replies of this connection, for the communication log. */
    fun logText(): String = elm.logText()

    /**
     * One round of live values; returns all latest values, computed ones included. [onValue] gets
     * them after each answer, so the dashboard fills in while the round goes on. When the car
     * stops answering, the car protocol is opened again after two silent rounds.
     */
    suspend fun liveRound(onValue: (Map<Int, Double>) -> Unit = {}): Map<Int, Double> {
        // Live values come from the engine; on 11 bit CAN the gearbox often answers the same requests.
        if (round == 0) elm.useHeaders(true)
        var answered = 0
        for (p in ObdPids.schedule(available, round++)) {
            val v = runCatching { elm.pid(p.pid, 2_500)?.let(p.decode) }.getOrNull()
            if (v != null) {
                answered++
                latest[p.pid] = v
                latest.putAll(ObdPids.derived(latest, diesel))
                onValue(latest.toMap())
            }
        }
        latest.putAll(ObdPids.derived(latest, diesel))
        silentRounds = if (answered > 0) 0 else silentRounds + 1
        if (silentRounds > 0 && silentRounds % 2 == 0) elm.recover()
        return latest.toMap()
    }

    /**
     * Keeps the link to the adapter in use while nothing else is asked (app in the background):
     * asks the adapter for the battery voltage, which does not wake the car's units.
     * Throws [ObdException] when the adapter no longer answers.
     */
    suspend fun keepAlive(): Double? = elm.command("ATRV", 4_000).firstOrNull()?.let(ObdParse::atrv)

    fun close() = transport.close()
}

/** One conclusion about the car for the diagnosis screen. */
data class ObdFinding(val status: Status, val title: String, val detail: String = "")

object ObdAnalysis {
    /**
     * Plain-language conclusions from a report: codes, readiness, self-test results, battery,
     * cooling, mixture, odometer and VIN checks against what the app knows about the car, known
     * faults of the model, and changes since the earlier readings in [history].
     */
    fun findings(
        report: ObdReport, vehicle: Vehicle?, estimatedKm: Int? = null, live: Map<Int, Double> = emptyMap(),
        history: List<ObdReport> = emptyList(),
    ): List<ObdFinding> {
        val out = mutableListOf<ObdFinding>()
        val running = report.engineRunning == true || (live[0x0C] ?: 0.0) > 300

        // Warning light and codes.
        when {
            report.milOn == true -> out += ObdFinding(
                Status.OVERDUE, tr("Lučka motorja sveti"),
                tr("Krmilna enota je zaznala napako, ki vpliva na emisije ali delovanje motorja.") +
                    (report.distanceWithMilKm?.takeIf { it > 0 }?.let { " " + tr("Z lučko ste prevozili {0} km.", it) } ?: ""),
            )
            report.stored.isEmpty() && report.pending.isEmpty() && report.permanent.isEmpty() ->
                out += ObdFinding(Status.OK, tr("Ni kod napak"), tr("Motor in menjalnik nimata shranjenih napak."))
        }
        for (c in report.stored) out += codeFinding(c, Status.OVERDUE.takeIf { report.milOn == true && c.mil } ?: Status.CHECK, tr("shranjena"))
        for (c in report.pending.filter { p -> report.stored.none { it.code == p.code } }) out += codeFinding(c, Status.DUE_SOON, tr("čakajoča (še ni potrjena)"))
        for (c in report.permanent.filter { p -> report.stored.none { it.code == p.code } }) {
            out += codeFinding(c, Status.CHECK, tr("trajna: izbriše se sama, ko avto preveri, da je napaka odpravljena"))
        }

        // Known faults of this model that mention one of the codes.
        val issues = vehicle?.insights?.issues.orEmpty()
        for (c in report.allCodes) {
            issues.firstOrNull { i -> listOf(i.title, i.description, i.component, i.fix).any { it.contains(c.code, true) } }?.let { i ->
                out += ObdFinding(Status.CHECK, tr("{0} je znana težava tega modela: {1}", c.code, i.title), i.fix.ifBlank { i.description }.take(300))
            }
        }

        // Readiness and recently cleared codes (important when buying a used car).
        if (report.monitors.isNotEmpty()) {
            val notReady = report.monitors.filterNot { it.ready }
            if (notReady.isEmpty()) {
                out += ObdFinding(Status.OK, tr("Vsi sistemi pripravljeni za tehnični pregled"), tr("{0} samodiagnostičnih testov je zaključenih.", report.monitors.size))
            } else {
                out += ObdFinding(
                    Status.DUE_SOON, tr("Nepripravljeni sistemi: {0} od {1}", notReady.size, report.monitors.size),
                    tr("{0}. Ti testi se zaključijo med običajno vožnjo (mesto, avtocesta, ohlajen motor).", notReady.joinToString(", ") { tr(it.name) }),
                )
            }
            val recent = report.distanceSinceClearedKm?.let { it < 100 } == true || report.warmupsSinceCleared?.let { it < 5 } == true
            if (recent && notReady.isNotEmpty()) {
                out += ObdFinding(
                    Status.CHECK, tr("Napake so bile nedavno izbrisane"),
                    tr("Od brisanja: {0}", report.distanceSinceClearedKm?.let { "$it km" } ?: "?") +
                        (report.warmupsSinceCleared?.let { ", " + trn(it, "{0} ogrevanje motorja|{0} ogrevanji motorja|{0} ogrevanja motorja|{0} ogrevanj motorja") } ?: "") +
                        ". " + tr("Pri nakupu rabljenega vozila je to lahko znak, da je bila napaka prikrita. Ponovite branje po nekaj dneh vožnje."),
                )
            }
        }

        // Self-tests (mode 06), how often they finish, and earlier readings.
        out += ObdUds.findings(report)
        out += ObdSelfTests.findings(report.tests)
        out += ObdSelfTests.iuprFindings(report.iupr)
        out += ObdHistory.findings(report, history)

        // Battery and charging.
        val volts = live[0x42] ?: report.batteryVolts
        if (volts != null) {
            val v = "%.1f V".format(I18n.locale, volts)
            out += if (running) {
                when {
                    volts < 13.0 -> ObdFinding(Status.OVERDUE, tr("Alternator ne polni ({0})", v), tr("Med delovanjem motorja mora biti napetost 13,5 do 14,8 V. Preverite alternator, jermen in kable."))
                    volts > 15.0 -> ObdFinding(Status.OVERDUE, tr("Previsoka napetost polnjenja ({0})", v), tr("Regulator alternatorja je morda okvarjen; to lahko poškoduje akumulator in elektroniko."))
                    else -> ObdFinding(Status.OK, tr("Polnjenje akumulatorja v redu ({0})", v))
                }
            } else {
                when {
                    volts < 11.9 -> ObdFinding(Status.OVERDUE, tr("Akumulator je skoraj prazen ({0})", v), tr("Pri izklopljenem motorju naj bo vsaj 12,4 V. Napolnite ga ali dajte preveriti; zagon je lahko težaven."))
                    volts < 12.4 -> ObdFinding(Status.DUE_SOON, tr("Akumulator je delno izpraznjen ({0})", v), tr("Pri izklopljenem motorju naj bo vsaj 12,4 V. Če se to ponavlja, je akumulator morda izrabljen."))
                    else -> ObdFinding(Status.OK, tr("Akumulator je napolnjen ({0})", v), tr("Za preverjanje polnjenja zaženite motor in ponovite branje."))
                }
            }
        }

        // Cooling: a warm engine that stays cold suggests a thermostat stuck open.
        val coolant = live[0x05]
        val runMinutes = live[0x1F]
        if (coolant != null && running) {
            when {
                coolant >= 112 -> out += ObdFinding(Status.OVERDUE, tr("Motor se pregreva ({0} °C)", coolant.toInt()), tr("Ustavite in preverite hladilno tekočino, ventilator in termostat."))
                runMinutes != null && runMinutes >= 15 && coolant < 70 && (live[0x0D] ?: 0.0) > 30 ->
                    out += ObdFinding(Status.DUE_SOON, tr("Motor se ne ogreje ({0} °C po {1} min)", coolant.toInt(), runMinutes.toInt()), tr("Termostat je morda ostal odprt; to poveča porabo in obrabo."))
                else -> {}
            }
        }

        // Mixture: fuel trims far from zero point to air leaks, sensors or injectors.
        for ((short, long, bank) in listOf(Triple(0x06, 0x07, 1), Triple(0x08, 0x09, 2))) {
            val total = (live[short] ?: continue) + (live[long] ?: 0.0)
            if (!running) continue
            when {
                total > 15 -> out += ObdFinding(Status.CHECK, tr("Mešanica je presiromašna (banka {0}: %+.0f %%)", bank).format(I18n.locale, total), tr("Motor dodaja gorivo: pogosto zaradi puščanja zraka, umazanega senzorja pretoka zraka ali šibke črpalke goriva."))
                total < -15 -> out += ObdFinding(Status.CHECK, tr("Mešanica je prebogata (banka {0}: %+.0f %%)", bank).format(I18n.locale, total), tr("Motor odvzema gorivo: pogosto zaradi puščajočih šob, tlaka goriva ali lambda sonde."))
                else -> {}
            }
        }

        // Diesel particulate filter pressure.
        live[0x7A]?.let { dp ->
            if (dp >= 15) out += ObdFinding(Status.CHECK, tr("Visok tlak na filtru trdnih delcev (%.1f kPa)").format(I18n.locale, dp), tr("Filter je morda zamašen. Daljša vožnja po avtocesti omogoči regeneracijo; če ostane visok, ga dajte preveriti."))
        }

        // Odometer and VIN checks against the app's data.
        report.odometerKm?.let { obdKm ->
            val known = vehicle?.currentKm ?: estimatedKm
            if (known != null && known > 0 && abs(obdKm - known) > maxOf(2_000, known / 20)) {
                out += ObdFinding(
                    Status.CHECK, tr("Kilometri se ne ujemajo"),
                    tr("Krmilna enota: {0}, v aplikaciji: {1}. Popravite stanje v aplikaciji ali preverite števec (pri rabljenem vozilu tudi zaradi možne manipulacije).", fmtKm(obdKm), fmtKm(known)),
                )
            }
        }
        if (report.vin.isNotBlank() && vehicle != null && vehicle.vin.isNotBlank() && VinDecoder.normalize(vehicle.vin) != report.vin) {
            out += ObdFinding(Status.CHECK, tr("VIN se ne ujema"), tr("Avto sporoča {0}, v aplikaciji je {1}. Ali ste priključeni na pravo vozilo?", report.vin, vehicle.vin))
        }

        return out.sortedBy { it.status.rank }
    }

    private fun codeFinding(c: ObdCode, status: Status, kind: String): ObdFinding {
        val cost = if (c.costFrom != null && c.costTo != null) " " + tr("Okvirna cena popravila: {0} do {1} €.", c.costFrom, c.costTo) else ""
        val causes = if (c.causes.isNotEmpty()) " " + tr("Pogosti vzroki: {0}.", c.causes.joinToString("; ")) else ""
        return ObdFinding(status, "${c.code}: ${c.title}", (tr("Koda je {0}.", kind) + " " + c.description + causes + cost).trim())
    }

    /** Short line for the vehicle screen, e.g. "2 kodi napak, 5/7 sistemov pripravljenih". */
    fun summary(report: ObdReport): String {
        val n = report.codeCount
        val codes = if (n == 0) tr("brez kod napak") else trn(n, "{0} koda napake|{0} kodi napak|{0} kode napak|{0} kod napak")
        val ready = if (report.monitors.isNotEmpty()) tr(", pripravljenih {0}/{1} sistemov", report.monitorsReady, report.monitors.size) else ""
        return codes + ready
    }
}
