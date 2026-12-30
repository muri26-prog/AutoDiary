@file:UseSerializers(LocalDateSerializer::class)

package com.muri.carlog.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import javax.net.SocketFactory
import java.time.LocalDate
import java.util.Locale
import java.util.zip.GZIPInputStream

// --- Data the app keeps ------------------------------------------------------------------

/** One trouble code with its description from the OBDex database (English, CC0). */
@Serializable
data class ObdCode(
    val code: String,
    val title: String = "",
    val description: String = "",
    val causes: List<String> = emptyList(),
    /** Turns on the engine warning light. */
    val mil: Boolean = false,
    /** Matters for the emissions part of the roadworthiness test. */
    val emissions: Boolean = false,
    val costFrom: Int? = null,
    val costTo: Int? = null,
) {
    /** "Motor in menjalnik", "Karoserija", … from the first letter. */
    val system: String
        get() = when (code.firstOrNull()) {
            'P' -> tr("Motor in menjalnik")
            'B' -> tr("Karoserija")
            'C' -> tr("Podvozje")
            'U' -> tr("Komunikacija med enotami")
            else -> ""
        }
}

/** Readiness of one emission self-test: needed for the roadworthiness test (tehnični pregled). */
@Serializable
data class ObdMonitor(val name: String, val ready: Boolean)

/** Everything read from the car in one session. */
@Serializable
data class ObdReport(
    val id: String = newId(),
    val vehicleId: String = "",
    val date: LocalDate,
    val adapter: String = "",
    val protocol: String = "",
    val vin: String = "",
    val milOn: Boolean? = null,
    val stored: List<ObdCode> = emptyList(),
    val pending: List<ObdCode> = emptyList(),
    val permanent: List<ObdCode> = emptyList(),
    val monitors: List<ObdMonitor> = emptyList(),
    val odometerKm: Int? = null,
    val distanceSinceClearedKm: Int? = null,
    val distanceWithMilKm: Int? = null,
    val minutesSinceCleared: Int? = null,
    val warmupsSinceCleared: Int? = null,
    val batteryVolts: Double? = null,
    val engineRunning: Boolean? = null,
    val fuelType: String = "",
    val obdStandard: String = "",
    /** Software of the control units (mode 09): calibration IDs, check numbers, unit names. */
    val calibrationIds: List<String> = emptyList(),
    val calibrationNumbers: List<String> = emptyList(),
    val ecuNames: List<String> = emptyList(),
    /** Values the engine unit saved when the code in [freezeCode] was set. */
    val freezeCode: String = "",
    val freezeFrame: List<Spec> = emptyList(),
    /** Live values at the time of reading ("Temperatura hladilne tekočine" to "88 °C"). */
    val live: List<Spec> = emptyList(),
    val supportedPids: Int = 0,
    /** Self-test results (mode 06), CAN cars only. */
    val tests: List<ObdTestResult> = emptyList(),
    /** How often each self-test finished (mode 09, in-use performance). */
    val iupr: List<ObdIupr> = emptyList(),
    /** Fault memory of the engine and gearbox units (UDS 19 02), with maker codes and history. */
    val udsCodes: List<UdsDtc> = emptyList(),
    /** Units that answered the UDS request ("Motor", "Menjalnik"). */
    val udsUnits: List<String> = emptyList(),
    /** Ignition cycles counted by the engine unit (mode 09); not reset by clearing codes. */
    val ignitionCycles: Int? = null,
    val notes: List<String> = emptyList(),
) {
    val allCodes: List<ObdCode> get() = (stored + pending + permanent).distinctBy { it.code }
    val codeCount: Int get() = allCodes.size
    val monitorsReady: Int get() = monitors.count { it.ready }

    /** Short verdict for the roadworthiness test. */
    val inspectionVerdict: String
        get() = when {
            milOn == true -> tr("Lučka motorja sveti: tehnični pregled ne bo uspešen.")
            stored.isNotEmpty() -> tr("Shranjene napake: priporočljivo jih je odpraviti pred tehničnim pregledom.")
            monitors.isNotEmpty() && monitorsReady < monitors.size ->
                tr("Pripravljenih {0} od {1} sistemov. Po brisanju napak ali odklopu akumulatorja zapeljite nekaj deset km po mestu in avtocesti, da se testi zaključijo.", monitorsReady, monitors.size)
            monitors.isNotEmpty() -> tr("Vsi sistemi so pripravljeni, napak ni.")
            else -> tr("Ni podatka o pripravljenosti.")
        }
}

// --- Byte pipe to the adapter --------------------------------------------------------------

/** Connection to an adapter: Bluetooth Classic, Bluetooth LE or Wi-Fi. */
interface ObdTransport {
    suspend fun send(bytes: ByteArray)

    /** Next chunk of bytes from the adapter, or null if nothing came within [timeoutMs] (0: do not wait). */
    suspend fun receive(timeoutMs: Long): ByteArray?

    fun close()
}

class ObdException(message: String) : Exception(message)

/**
 * A transport over a pair of streams (Bluetooth Classic RFCOMM socket, Wi-Fi TCP socket). A
 * background thread reads the input, so [receive] can wait with a timeout.
 */
open class StreamObdTransport(
    private val input: InputStream,
    private val output: OutputStream,
    private val onClose: () -> Unit,
) : ObdTransport {
    private val chunks = Channel<ByteArray>(Channel.UNLIMITED)

    @Volatile private var closed = false

    init {
        Thread({
            val buffer = ByteArray(512)
            try {
                while (!closed) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n > 0) chunks.trySend(buffer.copyOf(n))
                }
            } catch (_: Exception) {
                // Socket closed.
            } finally {
                chunks.close()
            }
        }, "obd-reader").apply { isDaemon = true; start() }
    }

    override suspend fun send(bytes: ByteArray) = withContext(Dispatchers.IO) {
        if (closed) throw ObdException(tr("Povezava z vmesnikom je prekinjena."))
        try {
            output.write(bytes)
            output.flush()
        } catch (e: Exception) {
            throw ObdException(tr("Povezava z vmesnikom je prekinjena."))
        }
    }

    override suspend fun receive(timeoutMs: Long): ByteArray? {
        if (timeoutMs <= 0) return chunks.tryReceive().getOrNull()
        return withTimeoutOrNull(timeoutMs) { chunks.receiveCatching().getOrNull() }
    }

    override fun close() {
        closed = true
        runCatching { onClose() }
    }
}

/** Wi-Fi adapters: a TCP socket, usually 192.168.0.10:35000. */
object WifiObd {
    const val DEFAULT_HOST = "192.168.0.10"
    const val DEFAULT_PORT = 35000

    /** [sockets] lets Android open the socket on the Wi-Fi network, which has no internet. */
    suspend fun open(host: String = DEFAULT_HOST, port: Int = DEFAULT_PORT, sockets: SocketFactory = SocketFactory.getDefault()): ObdTransport = withContext(Dispatchers.IO) {
        val socket = sockets.createSocket()
        try {
            socket.connect(InetSocketAddress(host, port), 6_000)
            socket.tcpNoDelay = true
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw ObdException(tr("Vmesnika na {0}:{1} ni mogoče doseči. Ali je telefon povezan v Wi-Fi omrežje vmesnika?", host, port))
        }
        StreamObdTransport(socket.getInputStream(), socket.getOutputStream()) { socket.close() }
    }

    /** "192.168.0.10:35000" or "192.168.0.10" to host and port. */
    fun parse(text: String): Pair<String, Int> {
        val t = text.trim().ifBlank { "$DEFAULT_HOST:$DEFAULT_PORT" }
        val host = t.substringBefore(':').trim().ifBlank { DEFAULT_HOST }
        val port = t.substringAfter(':', "").trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: DEFAULT_PORT
        return host to port
    }
}

/**
 * Talks to ELM327 compatible adapters (also STN chips in OBDLink, vLinker, and clones): sends an
 * AT or OBD command and collects the reply up to the '>' prompt. Only reads; it never clears codes.
 */
class Elm327(private val transport: ObdTransport) {
    var identity: String = ""
        private set
    var protocol: String = ""
        private set

    /** The last reply that held no data ("NO DATA", "CAN ERROR", "no answer"), for messages. */
    var lastProblem: String = ""
        private set

    /**
     * Replies carry the sender's address (ATH1). Then a value is taken from the engine (7E8) when
     * several units answer, not from whichever answered first.
     */
    var headers = false
        private set

    /** Turns sender addresses in replies on or off; only for 11 bit CAN, where they are parsed. */
    suspend fun useHeaders(on: Boolean): Boolean {
        if (on && !protocol.contains("CAN 11")) return false
        val ok = runCatching { command(if (on) "ATH1" else "ATH0", 3_000) }.getOrDefault(emptyList()).none { it.contains("?") }
        if (ok) headers = on
        return ok
    }

    private val log = ArrayDeque<String>()
    private val started = System.nanoTime()

    /** The last commands and replies, for the communication log. VIN answers are left out. */
    fun logText(): String = synchronized(log) { log.joinToString("\n") }

    private fun note(line: String) {
        val t = (System.nanoTime() - started) / 1_000_000
        synchronized(log) {
            log.addLast("%6d.%03d %s".format(Locale.ROOT, t / 1000, t % 1000, line))
            while (log.size > 500) log.removeFirst()
        }
    }

    private fun shown(text: String) = text.replace('\r', ' ').replace('\n', ' ').replace(Regex(" +"), " ").trim()

    /**
     * Sends one command and returns the reply lines, without echo and prompt. Each reply ends with
     * ">". With [expect] (for example "410C"), a reply to an earlier command that came too late is
     * skipped, so one slow answer does not shift all later answers by one.
     */
    suspend fun command(cmd: String, timeoutMs: Long = 5_000, expect: String? = null): List<String> {
        // Throw away anything left over from an earlier reply that came too late.
        for (i in 0 until 50) {
            val late = transport.receive(0) ?: break
            note("  (late) " + shown(String(late, Charsets.US_ASCII)))
        }
        transport.send("$cmd\r".toByteArray(Charsets.US_ASCII))
        note("> $cmd")
        val text = StringBuilder()
        var reply: String? = null
        var received = false
        withTimeoutOrNull(timeoutMs) {
            while (reply == null) {
                val chunk = transport.receive(250) ?: continue
                received = true
                text.append(String(chunk, Charsets.US_ASCII))
                while (reply == null && text.contains('>')) {
                    val end = text.indexOf(">")
                    val part = text.substring(0, end)
                    text.delete(0, end + 1)
                    if (expect == null || fits(part, cmd, expect)) reply = part
                    else note("  (skipped, late) " + shown(part))
                }
            }
        }
        val answer = reply
        if (answer == null) {
            note("  (no prompt after ${timeoutMs} ms) " + shown(text.toString()))
            if (!received) {
                lastProblem = "—"
                throw ObdException(tr("Vmesnik ne odgovarja ({0}).", cmd))
            }
        } else {
            note("  " + if (cmd == "0902") tr("(VIN, skrit)") else shown(answer))
        }
        val lines = ObdParse.lines(answer ?: text.toString(), cmd)
        if (expect != null && ObdParse.isError(lines)) lastProblem = lines.joinToString(" ").ifBlank { "—" }
        return lines
    }

    /** Whether [part] answers [cmd]: it holds the expected data or an adapter message. */
    private fun fits(part: String, cmd: String, expect: String): Boolean {
        val lines = ObdParse.lines(part, cmd)
        if (lines.isEmpty()) return false
        val negative = "7F%02X".format(Locale.ROOT, expect.take(2).toInt(16) - 0x40)
        if (lines.any { it.contains(expect) || it.startsWith(negative) }) return true
        // "NO DATA", "CAN ERROR" and the like belong to this command; data of another PID does not.
        return lines.none { it.matches(Regex("[0-9A-F:]+")) }
    }

    /** Protocol number from ATDPN ("6" for CAN 11 bit 500 kbit/s), to set it again after a reset. */
    private var protocolNumber = ""

    private suspend fun carAnswers(): Boolean =
        runCatching { ObdParse.pidData(command("0100", 10_000, "4100"), 0) != null }.getOrDefault(false)

    /**
     * Back to the address all units listen to (7DF) after asking one unit (ATSH 7E0). Many
     * ELM327 copies keep listening only to that unit after ATSH 7DF, so the receive filter is
     * reset too, and if the car still does not answer, the adapter is set up again from defaults.
     * Returns whether the car answers.
     */
    suspend fun broadcast(): Boolean {
        runCatching { command("ATSH7DF", 3_000) }
        runCatching { command("ATCRA", 3_000) }
        if (carAnswers()) return true
        return reset()
    }

    /** Adapter defaults, our settings and the car's protocol again. Returns whether the car answers. */
    private suspend fun reset(): Boolean {
        note("  (reset to defaults)")
        runCatching { command("ATD", 4_000) }
        for (setup in SETUP) runCatching { command(setup, 3_000) }
        if (headers) runCatching { command("ATH1", 3_000) }
        runCatching { command("ATSP" + protocolNumber.ifBlank { "0" }, 3_000) }
        return carAnswers()
    }

    /**
     * Brings a stuck connection back: closes the car protocol, so the next request opens it again,
     * and if that does not help, sets the adapter up again. Returns whether the car answers again.
     */
    suspend fun recover(): Boolean {
        note("  (recovering)")
        runCatching { command("ATPC", 2_000) }
        if (carAnswers()) return true
        return broadcast()
    }

    private companion object {
        /** No echo, no line feeds, no spaces, no headers, adaptive timing. */
        val SETUP = listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1")
    }

    /**
     * Resets the adapter and finds the car's protocol. Throws [ObdException] with a message for the
     * user when the device is not an ELM327 or the car does not answer.
     */
    suspend fun start(progress: (String) -> Unit = {}) {
        progress(tr("Ponastavljam vmesnik …"))
        // Some adapters ignore the first command after connecting.
        val first = runCatching { command("ATZ", 4_000) }.getOrDefault(emptyList())
        val reset = runCatching { command("ATZ", 4_000) }.getOrDefault(emptyList())
        val id = (reset + first).firstOrNull { it.contains("ELM", true) || it.contains("STN", true) || it.contains("OBD", true) }
            ?: runCatching { command("ATI", 3_000) }.getOrDefault(emptyList()).firstOrNull()
        if (id.isNullOrBlank() || id == "?") {
            throw ObdException(
                tr("Naprava se ne odziva kot vmesnik ELM327. Nekateri vmesniki (npr. Carly) uradno delujejo samo v svoji aplikaciji. Preverite, da je izbrana prava naprava in da je vmesnik vklopljen."),
            )
        }
        identity = id.trim()
        for (setup in SETUP + "ATSP0") runCatching { command(setup, 3_000) }
        progress(tr("Vmesnik: {0}. Iščem protokol avta …", identity))
        val probe = command("0100", 15_000)
        if (ObdParse.pidData(probe, 0) == null) {
            throw ObdException(
                tr("Avto ne odgovarja ({0}). Vžgite kontakt ali zaženite motor in poskusite znova.", probe.joinToString(" ").ifBlank { tr("ni odgovora") }),
            )
        }
        val number = runCatching { command("ATDPN", 3_000) }.getOrDefault(emptyList()).firstOrNull()
        protocolNumber = number?.trim()?.removePrefix("A")?.takeIf { it.length == 1 }.orEmpty()
        protocol = number?.let { ObdParse.protocolName(it) }.orEmpty()
    }

    /** Raw data bytes of a mode 01 answer for [pid], or null if the car does not have it. */
    suspend fun pid(pid: Int, timeoutMs: Long = 4_000): ByteArray? {
        val lines = command("01%02X".format(Locale.ROOT, pid), timeoutMs, "41%02X".format(Locale.ROOT, pid))
        return if (headers) ObdParse.engineData(lines, "41%02X".format(Locale.ROOT, pid)) ?: ObdParse.pidData(lines, pid)
        else ObdParse.pidData(lines, pid)
    }

    /** Raw data of a mode 02 (freeze frame 0) answer for [pid]. */
    suspend fun freeze(pid: Int, timeoutMs: Long = 4_000): ByteArray? =
        ObdParse.freezeData(command("02%02X00".format(Locale.ROOT, pid), timeoutMs, "42%02X".format(Locale.ROOT, pid)), pid)
}

// --- Parsing the adapter's text -------------------------------------------------------------

object ObdParse {
    private val ERRORS = listOf("NO DATA", "UNABLE TO CONNECT", "CAN ERROR", "BUS ERROR", "BUS INIT", "BUFFER FULL", "STOPPED", "ERROR", "?")

    /** Reply lines without echo, spaces, "SEARCHING..." and empty lines. */
    fun lines(text: String, cmd: String = ""): List<String> =
        text.split('\r', '\n').map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(cmd, true) && !it.startsWith("SEARCHING", true) && it != "OK" }
            .map { if (it.matches(Regex("[0-9A-Fa-f: ]+"))) it.replace(" ", "").uppercase() else it }

    fun isError(lines: List<String>): Boolean = lines.isEmpty() || lines.all { l -> ERRORS.any { l.contains(it, true) } }

    /**
     * Joins the frames of each answer. CAN multi-frame answers come as a length line ("014") and
     * numbered lines ("0:490201…"); other answers are one line each.
     */
    fun messages(lines: List<String>): List<String> {
        val out = mutableListOf<String>()
        var current: StringBuilder? = null
        for (l in lines) {
            when {
                l.matches(Regex("[0-9A-F]{3}")) -> { current?.let { out += it.toString() }; current = StringBuilder() }
                l.matches(Regex("[0-9A-F]:[0-9A-F]*")) -> {
                    if (current == null || l.startsWith("0:")) { current?.let { out += it.toString() }; current = StringBuilder() }
                    current!!.append(l.substringAfter(':'))
                }
                l.matches(Regex("[0-9A-F]+")) -> { current?.let { out += it.toString() }; current = null; out += l }
            }
        }
        current?.let { out += it.toString() }
        return out.filter { it.isNotEmpty() }
    }

    fun bytes(hex: String): ByteArray = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /**
     * With sender addresses on (11 bit CAN, ATH1 ATS0), single-frame replies look like
     * "7E803410D32": address, length, data. Returns the data after [head] from the engine (7E8),
     * or from the first unit when the engine did not answer.
     */
    fun engineData(lines: List<String>, head: String): ByteArray? {
        if (isError(lines)) return null
        val byUnit = linkedMapOf<String, String>()
        for (l in lines) {
            val m = CAN11_FRAME.matchEntire(l) ?: continue
            val length = m.groupValues[2].toInt(16)
            if (length !in 1..7) continue
            val data = m.groupValues[3].take(length * 2)
            if (data.startsWith(head) && data.length % 2 == 0) byUnit.putIfAbsent(m.groupValues[1], data)
        }
        val data = byUnit["7E8"] ?: byUnit.values.firstOrNull() ?: return null
        return bytes(data.substring(head.length)).takeIf { it.isNotEmpty() }
    }

    private val CAN11_FRAME = Regex("(7E[8-F])([0-9A-F]{2})([0-9A-F]+)")

    /** Data bytes of "41 <pid> …" from the first ECU that answered. */
    fun pidData(lines: List<String>, pid: Int): ByteArray? {
        if (isError(lines)) return null
        val head = "41%02X".format(pid)
        return messages(lines).firstOrNull { it.startsWith(head) && it.length % 2 == 0 }
            ?.let { bytes(it.substring(4)) }?.takeIf { it.isNotEmpty() }
    }

    /** Data bytes of "42 <pid> 00 …" (freeze frame 0). */
    fun freezeData(lines: List<String>, pid: Int): ByteArray? {
        if (isError(lines)) return null
        val head = "42%02X".format(pid)
        return messages(lines).firstOrNull { it.startsWith(head) && it.length % 2 == 0 }
            ?.let { bytes(it.substring(6)) }?.takeIf { it.isNotEmpty() }
    }

    fun word(data: ByteArray): Int? = if (data.size >= 2) ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF) else null

    /** PID A6: odometer in 0.1 km (cars from about 2019 on, not all). */
    fun odometerKm(data: ByteArray): Int? {
        if (data.size < 4) return null
        val raw = data.take(4).fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }
        return (raw / 10).toInt().takeIf { it in 1..3_000_000 }
    }

    fun supported(base: Int, data: ByteArray): Set<Int> = buildSet {
        data.take(4).forEachIndexed { i, b -> for (bit in 0..7) if ((b.toInt() shr (7 - bit)) and 1 == 1) add(base + i * 8 + bit + 1) }
    }

    /** "12.6V" from ATRV. */
    fun atrv(line: String): Double? = Regex("(\\d+[.,]\\d+)").find(line)?.value?.replace(',', '.')?.toDoubleOrNull()

    /**
     * Data of each mode 09 answer, without the "49 <pid>" head and the count byte. CAN answers
     * are one message per ECU; older protocols send numbered lines of 4 bytes ("49 02 01 …").
     */
    internal fun mode09Payloads(lines: List<String>, pid: Int, itemLength: Int): List<ByteArray> {
        if (isError(lines)) return emptyList()
        val head = "49%02X".format(pid)
        val msgs = messages(lines).filter { it.startsWith(head) && it.length % 2 == 0 }
        if (msgs.isEmpty()) return emptyList()
        val payloads = if (msgs.size > 1 && msgs.all { it.length == 14 }) {
            listOf(msgs.sortedBy { it.substring(4, 6) }.joinToString("") { it.substring(6) })
        } else {
            msgs.map { m -> m.substring(4).let { data -> if ((data.length / 2) % itemLength != 0) data.substring(2) else data } }
        }
        return payloads.map { bytes(it) }
    }

    /** Text items of a mode 09 answer (calibration IDs are 16 characters, ECU names 20). */
    fun mode09Text(lines: List<String>, pid: Int, itemLength: Int): List<String> =
        mode09Payloads(lines, pid, itemLength).flatMap { data ->
            data.toList().chunked(itemLength).map { chunk ->
                String(chunk.toByteArray(), Charsets.US_ASCII).filter { it.code in 32..126 }.trim()
            }
        }.filter { it.isNotBlank() }.distinct()

    /** VIN from a mode 09 PID 02 answer; some cars pad it, so the last 17 letters and digits count. */
    fun vin(lines: List<String>): String {
        if (isError(lines)) return ""
        val msgs = messages(lines).filter { it.startsWith("4902") && it.length % 2 == 0 }
        val data = if (msgs.size > 1 && msgs.all { it.length == 14 }) {
            msgs.sortedBy { it.substring(4, 6) }.joinToString("") { it.substring(6) }
        } else {
            msgs.firstOrNull()?.substring(4).orEmpty()
        }
        val text = String(bytes(data), Charsets.US_ASCII).filter { it.isLetterOrDigit() }.uppercase()
        return text.takeLast(17).takeIf { it.length == 17 && VinDecoder.normalize(it).length == 17 }.orEmpty()
    }

    /** Calibration verification numbers (mode 09 PID 06): 4 bytes each, shown as hex. */
    fun cvn(lines: List<String>): List<String> =
        mode09Payloads(lines, 0x06, 4).flatMap { data ->
            data.toList().chunked(4).filter { it.size == 4 }.map { c -> c.joinToString("") { "%02X".format(it) } }
        }.distinct()

    /** Trouble codes in a mode 03 / 07 / 0A answer; [service] is 0x43, 0x47 or 0x4A. */
    fun dtcs(lines: List<String>, service: Int): List<String> {
        if (isError(lines)) return emptyList()
        val head = "%02X".format(service)
        val out = linkedSetOf<String>()
        for (m in messages(lines).filter { it.startsWith(head) }) {
            var data = m.substring(2)
            // CAN answers start with the number of codes, so the byte count is odd.
            if ((data.length / 2) % 2 == 1) data = data.substring(2)
            data.chunked(4).filter { it.length == 4 && it != "0000" }.forEach { out += dtc(it) }
        }
        return out.toList()
    }

    /** "0133" → "P0133", "C123" style per SAE J2012. */
    fun dtc(hex: String): String {
        val a = hex.substring(0, 2).toInt(16)
        val letter = "PCBU"[(a shr 6) and 3]
        return "$letter${(a shr 4) and 3}${"%X".format(a and 0xF)}${hex.substring(2, 4)}"
    }

    data class Status(val milOn: Boolean, val codeCount: Int, val monitors: List<ObdMonitor>)

    /** PID 01: warning light, number of codes and the readiness of each supported self-test. */
    fun monitorStatus(d: ByteArray): Status? {
        if (d.size < 4) return null
        val a = d[0].toInt() and 0xFF
        val b = d[1].toInt() and 0xFF
        val c = d[2].toInt() and 0xFF
        val e = d[3].toInt() and 0xFF
        val monitors = mutableListOf<ObdMonitor>()
        listOf(N("Izpadi vžiga"), N("Sistem goriva"), N("Ostali sestavni deli")).forEachIndexed { i, name ->
            if ((b shr i) and 1 == 1) monitors += ObdMonitor(name, (b shr (i + 4)) and 1 == 0)
        }
        val diesel = (b shr 3) and 1 == 1
        val names = if (diesel) {
            listOf(N("Katalizator NMHC"), N("Katalizator NOx / SCR"), "", N("Tlak polnjenja"), "", N("Senzor izpušnih plinov"), N("Filter trdnih delcev (DPF)"), N("EGR / VVT"))
        } else {
            listOf(N("Katalizator"), N("Ogrevani katalizator"), N("Sistem hlapov goriva (EVAP)"), N("Sekundarni zrak"), "", N("Lambda sonda"), N("Grelec lambda sonde"), N("EGR / VVT"))
        }
        names.forEachIndexed { i, name ->
            if (name.isNotEmpty() && (c shr i) and 1 == 1) monitors += ObdMonitor(name, (e shr i) and 1 == 0)
        }
        return Status(milOn = (a shr 7) and 1 == 1, codeCount = a and 0x7F, monitors = monitors)
    }

    fun protocolName(dpn: String): String = when (dpn.trim().removePrefix("A").takeLast(1)) {
        "1" -> N("SAE J1850 PWM")
        "2" -> N("SAE J1850 VPW")
        "3" -> N("ISO 9141-2")
        "4" -> N("ISO 14230-4 KWP (5 baud)")
        "5" -> N("ISO 14230-4 KWP (hitri)")
        "6" -> N("CAN 11 bit, 500 kbit/s")
        "7" -> N("CAN 29 bit, 500 kbit/s")
        "8" -> N("CAN 11 bit, 250 kbit/s")
        "9" -> N("CAN 29 bit, 250 kbit/s")
        "A" -> N("SAE J1939 CAN")
        else -> dpn.trim()
    }

    /** PID 51. */
    fun fuelType(value: Int): String = when (value) {
        1 -> N("Bencin")
        2 -> N("Metanol")
        3 -> N("Etanol")
        4 -> N("Dizel")
        5 -> N("Avtoplin (LPG)")
        6 -> N("Zemeljski plin (CNG)")
        7 -> N("Propan")
        8 -> N("Električni")
        in 9..16, 23 -> N("Dvogorivni")
        17 -> N("Hibrid: bencin")
        18 -> N("Hibrid: etanol")
        19 -> N("Hibrid: dizel")
        20 -> N("Hibrid: električni")
        21 -> N("Hibrid")
        22 -> N("Hibrid: regenerativni")
        else -> ""
    }

    /** PID 1C. */
    fun obdStandard(value: Int): String = when (value) {
        1 -> N("OBD-II (CARB, ZDA)")
        2 -> N("OBD (EPA, ZDA)")
        3 -> N("OBD in OBD-II")
        4 -> N("OBD-I")
        6 -> N("EOBD (Evropa)")
        7 -> N("EOBD in OBD-II")
        8 -> N("EOBD in OBD")
        9 -> N("EOBD, OBD in OBD-II")
        10 -> N("JOBD (Japonska)")
        11 -> N("JOBD in OBD-II")
        12 -> N("JOBD in EOBD")
        13 -> N("JOBD, EOBD in OBD-II")
        17 -> N("EMD")
        18 -> N("EMD+")
        21 -> N("WWH OBD")
        in 19..33 -> N("OBD za težka vozila")
        else -> ""
    }
}

// --- Descriptions of the codes ---------------------------------------------------------------

/** The 9,533 generic codes of OBDex (CC0-1.0, https://github.com/foerbsnavi/OBDex), shipped with the app. */
object DtcDatabase {
    private val codes: Map<String, ObdCode> by lazy { load() }

    fun describe(code: String): ObdCode = codes[code] ?: ObdCode(
        code = code,
        title = if (code.length == 5 && code[1] in "123") N("Koda proizvajalca") else N("Neznana koda"),
        description = if (code.length == 5 && code[1] in "123") {
            N("To kodo določi proizvajalec vozila. Pomen poiščite v servisni dokumentaciji ali pri servisu za to znamko.")
        } else {
            ""
        },
    )

    val size: Int get() = codes.size

    private fun load(): Map<String, ObdCode> {
        val stream = DtcDatabase::class.java.getResourceAsStream("/obd/dtc.tsv.gz") ?: return emptyMap()
        return GZIPInputStream(stream).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith("#") }.mapNotNull { line ->
                val c = line.split('\t')
                if (c.size < 8) return@mapNotNull null
                c[0] to ObdCode(
                    code = c[0], title = c[1], description = c[2],
                    causes = c[3].split(" | ").filter { it.isNotBlank() },
                    mil = c[4] == "1", emissions = c[5] == "1",
                    costFrom = c[6].toDoubleOrNull()?.toInt(), costTo = c[7].toDoubleOrNull()?.toInt(),
                )
            }.toMap()
        }
    }
}
