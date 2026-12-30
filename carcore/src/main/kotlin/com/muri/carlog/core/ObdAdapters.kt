package com.muri.carlog.core

import kotlinx.coroutines.delay

/** How the phone talks to an adapter. */
enum class ObdConnection(private val sl: String) {
    CLASSIC(N("Bluetooth (klasični)")),
    BLE("Bluetooth LE"),
    WIFI("Wi-Fi"),
    DEMO(N("Preizkus brez vmesnika"));

    val label: String get() = tr(sl)
}

/**
 * A kind of adapter the user can pick in Settings. [connections] lists what the model uses (the
 * first is tried first); [names] are the Bluetooth names it usually shows, to find it in the list.
 * BLE UUIDs are hints: any adapter with a notify and a write characteristic is found without them.
 */
data class ObdAdapter(
    val id: String,
    /** Slovenian name and note; [name] and [note] are in the app's language. */
    val slName: String,
    val connections: List<ObdConnection>,
    val names: List<String> = emptyList(),
    val bleService: String? = null,
    val bleNotify: String? = null,
    val bleWrite: String? = null,
    val slNote: String = "",
) {
    val name: String get() = tr(slName)
    val note: String get() = tr(slNote)
}

object ObdAdapters {
    val all: List<ObdAdapter> = listOf(
        ObdAdapter(
            "carly", "Carly (Universal Scanner)", listOf(ObdConnection.BLE, ObdConnection.CLASSIC), listOf("Carly"),
            slNote = N("Carly uradno podpira samo svojo aplikacijo. Deluje, če se vmesnik odzove kot ELM327; preizkus pokaže, ali je tako."),
        ),
        ObdAdapter(
            "vgate-ble", "Vgate iCar Pro BLE / vLinker MC+ / FS", listOf(ObdConnection.BLE),
            listOf("IOS-Vlink", "vLinker", "Vgate", "V-LINK"),
            bleService = "e7810a71-73ae-499d-8c15-faa9aef0c3f2", bleNotify = "bef8d6c9-9c21-4c9e-b632-bd58c1009f9f",
            bleWrite = "bef8d6c9-9c21-4c9e-b632-bd58c1009f9f",
        ),
        ObdAdapter(
            "vgate-classic", "Vgate iCar Pro / iCar 2 (Bluetooth 3.0)", listOf(ObdConnection.CLASSIC), listOf("V-LINK", "Vgate", "OBDII"),
            slNote = N("Najprej ga seznanite v Bluetooth nastavitvah telefona (PIN 1234 ali 0000)."),
        ),
        ObdAdapter(
            "obdlink-classic", "OBDLink MX+ / LX / MX", listOf(ObdConnection.CLASSIC), listOf("OBDLink"),
            slNote = N("Seznanite ga v Bluetooth nastavitvah telefona; pri MX+ prej pritisnite gumb na vmesniku."),
        ),
        ObdAdapter("obdlink-cx", "OBDLink CX", listOf(ObdConnection.BLE), listOf("OBDLink CX", "OBDLink")),
        ObdAdapter(
            "veepeak-ble", "Veepeak OBDCheck BLE / BLE+", listOf(ObdConnection.BLE), listOf("VEEPEAK", "OBDBLE", "OBDCheck"),
            bleService = "0000fff0-0000-1000-8000-00805f9b34fb", bleNotify = "0000fff1-0000-1000-8000-00805f9b34fb",
            bleWrite = "0000fff2-0000-1000-8000-00805f9b34fb",
        ),
        ObdAdapter(
            "veepeak-classic", "Veepeak Mini Bluetooth", listOf(ObdConnection.CLASSIC), listOf("VEEPEAK", "OBDII"),
            slNote = N("Najprej ga seznanite v Bluetooth nastavitvah telefona (PIN 1234 ali 0000)."),
        ),
        ObdAdapter(
            "konnwei", "Konnwei KW902 / KW903", listOf(ObdConnection.CLASSIC, ObdConnection.BLE), listOf("KONNWEI", "OBDII", "KW90"),
        ),
        ObdAdapter(
            "carista", "Carista OBD2", listOf(ObdConnection.BLE, ObdConnection.CLASSIC), listOf("Carista"),
            slNote = N("Deluje, če se vmesnik odzove kot ELM327; preizkus pokaže, ali je tako."),
        ),
        ObdAdapter(
            "elm-classic", N("Splošni ELM327 Bluetooth (klasični)"), listOf(ObdConnection.CLASSIC), listOf("OBDII", "OBD2", "OBD", "ELM327"),
            slNote = N("Najbolj pogost poceni vmesnik. Najprej ga seznanite v Bluetooth nastavitvah telefona (PIN 1234 ali 0000)."),
        ),
        ObdAdapter(
            "elm-ble", N("Splošni ELM327 Bluetooth LE"), listOf(ObdConnection.BLE), listOf("OBDII", "OBD2", "OBD", "ELM327", "IOS"),
            bleService = "0000fff0-0000-1000-8000-00805f9b34fb", bleNotify = "0000fff1-0000-1000-8000-00805f9b34fb",
            bleWrite = "0000fff2-0000-1000-8000-00805f9b34fb",
        ),
        ObdAdapter(
            "elm-wifi", N("Splošni ELM327 Wi-Fi"), listOf(ObdConnection.WIFI), listOf("WiFi_OBDII", "OBDII", "V-LINK"),
            slNote = N("Telefon povežite z Wi-Fi omrežjem vmesnika. Privzeti naslov je 192.168.0.10, vrata 35000."),
        ),
        ObdAdapter(
            "demo", N("Preizkus brez vmesnika (izmišljeni podatki)"), listOf(ObdConnection.DEMO),
            slNote = N("Pokaže, kako izgleda branje, z izmišljenimi podatki. V zgodovino se ne shrani."),
        ),
    )

    fun byId(id: String?): ObdAdapter? = all.firstOrNull { it.id == id }

    /** True if a Bluetooth name looks like this adapter (for sorting the device list). */
    fun matches(adapter: ObdAdapter?, deviceName: String?): Boolean {
        val n = deviceName?.lowercase() ?: return false
        return adapter?.names?.any { n.contains(it.lowercase()) } == true
    }

    /** True if the name looks like any OBD adapter at all. */
    fun looksLikeObd(deviceName: String?): Boolean = all.any { matches(it, deviceName) }
}

/** A pretend ELM327 on a petrol car idling with one stored and one pending code, for trying the screens and for tests. */
class DemoObdTransport(private val replies: Map<String, String> = DEMO_REPLIES, private val latencyMs: Long = 40) : ObdTransport {
    private val queue = ArrayDeque<ByteArray>()
    private var tick = 0

    /** Address set with ATSH; replies for one unit are keyed "7E0:1902FF". */
    private var header = "7DF"

    override suspend fun send(bytes: ByteArray) {
        val cmd = String(bytes, Charsets.US_ASCII).trim().uppercase()
        if (cmd.startsWith("ATSH")) header = cmd.removePrefix("ATSH").trim()
        val reply = replies["$header:$cmd"] ?: (if (header == "7DF") replies[cmd] ?: live(cmd) else null)
            ?: if (cmd.startsWith("AT")) "OK" else "NO DATA"
        queue.addLast("$reply\r\r>".toByteArray(Charsets.US_ASCII))
    }

    /** Values that move a little, so the dashboard looks alive. */
    private fun live(cmd: String): String? {
        tick++
        val wave = (tick % 20).let { if (it < 10) it else 20 - it }
        return when (cmd) {
            "010C" -> "410C%04X".format((720 + wave * 12) * 4)
            "0104" -> "4104%02X".format(56 + wave)
            "0111" -> "4111%02X".format(38 + wave / 2)
            "0110" -> "4110%04X".format(380 + wave * 6)
            "0106" -> "4106%02X".format(128 + wave - 4)
            else -> null
        }
    }

    override suspend fun receive(timeoutMs: Long): ByteArray? {
        val next = queue.removeFirstOrNull()
        if (next == null) {
            if (timeoutMs > 0) delay(minOf(timeoutMs, 50))
            return null
        }
        if (latencyMs > 0) delay(latencyMs)
        return next
    }

    override fun close() {}

    companion object {
        val DEMO_REPLIES = mapOf(
            "ATZ" to "\r\rELM327 v1.5",
            "ATI" to "ELM327 v1.5",
            "ATDPN" to "A6",
            "ATRV" to "14.1V",
            "0100" to "4100BE3F8013",
            "0120" to "41208003A011",
            "0140" to "414044848010",
            "0160" to "NO DATA",
            "0101" to "41010107E120",
            "0902" to "014\r0:490201575657\r1:5A5A5A41555A46\r2:57313233343536",
            "0904" to "013\r0:490401303445\r1:39303630323741\r2:420000000000",
            "0906" to "49060112AB34CD",
            "090A" to "017\r0:490A0145434D\r1:2D456E67696E65\r2:436F6E74726F6C\r3:000000",
            "03" to "43010133",
            "07" to "47010420",
            "0A" to "4A00",
            "011C" to "411C06",
            "0151" to "415101",
            "0105" to "41057B",
            "015C" to "415C82",
            "010B" to "410B23",
            "010D" to "410D00",
            "010E" to "410E8C",
            "010F" to "410F41",
            "011F" to "411F0384",
            "012F" to "412F8C",
            "0107" to "41077A",
            "0121" to "41210000",
            "0130" to "413032",
            "0131" to "413104D2",
            "0133" to "413363",
            "013C" to "413C1B58",
            "0142" to "41423750",
            "0146" to "41462E",
            "0149" to "414900",
            "014E" to "414E0F00",
            "020200" to "4202000133",
            "020500" to "42050078",
            "020C00" to "420C000E10",
            "020D00" to "420D0032",
            "020400" to "42040066",
            // Fault memory: the two OBD codes, a maker code from earlier and a code from the ABS link; gearbox history.
            "7E0:1902FF" to "5902FF0133002B0420002415450020C4150028",
            "7E1:1902FF" to "5902FF07150020",
            // Self-tests: oxygen sensor slow, catalyst over its limit, cylinder 3 misfiring a little.
            "0600" to "4600C0000001",
            "0620" to "462080000001",
            "0640" to "464000000001",
            "0660" to "466000000001",
            "0680" to "468000000001",
            "06A0" to "46A0F8000000",
            "0601" to "46010510017000000190010610008C00000190",
            "0602" to "4602070B005A00000190",
            "0621" to "462180010208000001F4",
            "06A1" to "46A10B2400040000FFFFA10C2400020000FFFF",
            "06A2" to "46A20B2400000000FFFFA20C2400000000FFFF",
            "06A3" to "46A30B2400010000FFFFA30C2400000000FFFF",
            "06A4" to "46A40B24000E0000FFFFA40C2400050000FFFF",
            "06A5" to "46A50B2400000000FFFFA50C2400010000FFFF",
            "0908" to "49081401900C35005001800000000000A0018000000000000F018000000000003001800090018000000000",
        )
    }
}
