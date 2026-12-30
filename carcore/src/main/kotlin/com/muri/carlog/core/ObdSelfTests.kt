package com.muri.carlog.core

import kotlinx.serialization.Serializable
import java.util.Locale

// --- Mode 06: results of the on-board self-tests -------------------------------------------

/**
 * One self-test result from mode 06 (CAN cars): the value the engine unit measured and the
 * limits it compares it with. A value outside the limits sets a code; a value close to a limit
 * often shows a part that is wearing out before the warning light comes on.
 */
@Serializable
data class ObdTestResult(
    /** Monitor ("OBDMID"), e.g. 0x21 catalyst bank 1, 0xA2 misfire cylinder 1. */
    val mid: Int,
    /** Test within the monitor ("TID"); 0x80 and above are the maker's own. */
    val tid: Int,
    /** Unit and scaling ("UASID"); 0x80 and above are signed. */
    val uas: Int,
    val raw: Int,
    val rawMin: Int,
    val rawMax: Int,
) {
    private val signed get() = uas >= 0x80

    /** A limit of 0 (unsigned) or the smallest value (signed) means there is no lower limit. */
    val hasMin: Boolean get() = if (signed) rawMin > Short.MIN_VALUE else rawMin > 0
    val hasMax: Boolean get() = if (signed) rawMax < Short.MAX_VALUE else rawMax < 0xFFFF

    /** All zero: the test has not run since the codes were cleared. */
    val notRun: Boolean get() = raw == 0 && rawMin == 0 && rawMax == 0

    val failed: Boolean get() = !notRun && ((hasMin && raw < rawMin) || (hasMax && raw > rawMax))

    /** Passed, but within about a tenth of the limit. */
    val nearLimit: Boolean
        get() {
            if (notRun || failed) return false
            return when {
                hasMin && hasMax && rawMax > rawMin -> minOf(raw - rawMin, rawMax - raw).toDouble() / (rawMax - rawMin) < 0.1
                hasMax && rawMax > 0 -> raw >= rawMax * 0.85
                hasMin && rawMin > 0 -> raw <= rawMin * 1.15
                else -> false
            }
        }

    val value: Double get() = ObdSelfTests.scale(uas, raw)
    val min: Double get() = ObdSelfTests.scale(uas, rawMin)
    val max: Double get() = ObdSelfTests.scale(uas, rawMax)
    val unit: String get() = ObdSelfTests.unit(uas)

    /** "450 (meja največ 500)" in the current language. */
    val text: String
        get() {
            val v = ObdSelfTests.number(value) + unit.let { if (it.isEmpty()) "" else " $it" }
            val limits = when {
                hasMin && hasMax -> tr("meja {0} do {1}", ObdSelfTests.number(min), ObdSelfTests.number(max))
                hasMax -> tr("meja največ {0}", ObdSelfTests.number(max))
                hasMin -> tr("meja najmanj {0}", ObdSelfTests.number(min))
                else -> ""
            }
            return if (limits.isEmpty()) v else "$v ($limits)"
        }
}

/** In-use performance (mode 09, PID 08 or 0B): how often a self-test finished compared with how often it could run. */
@Serializable
data class ObdIupr(val name: String, val completed: Int, val conditions: Int) {
    val ratio: Double? get() = if (conditions > 0) completed.toDouble() / conditions else null
}

object ObdSelfTests {
    /** Mode 06 answer for one monitor: records of 9 bytes (MID TID UAS value min max). */
    fun parse(lines: List<String>, mid: Int): List<ObdTestResult> {
        if (ObdParse.isError(lines)) return emptyList()
        val head = "46%02X".format(mid)
        return ObdParse.messages(lines).filter { it.startsWith(head) && it.length % 2 == 0 }.flatMap { msg ->
            val data = ObdParse.bytes(msg.substring(2)).map { it.toInt() and 0xFF }
            data.chunked(9).filter { it.size == 9 && it[0] == mid }.map { r ->
                val uas = r[2]
                fun word(i: Int): Int = ((r[i] shl 8) or r[i + 1]).let { if (uas >= 0x80) it.toShort().toInt() else it }
                ObdTestResult(mid, r[1], uas, word(3), word(5), word(7))
            }
        }.distinct()
    }

    /** Supported monitors from "46 00 …", "46 20 …" bitmasks. */
    fun supported(lines: List<String>, base: Int): Set<Int> {
        if (ObdParse.isError(lines)) return emptySet()
        val head = "46%02X".format(base)
        val data = ObdParse.messages(lines).firstOrNull { it.startsWith(head) && it.length >= 12 } ?: return emptySet()
        return ObdParse.supported(base, ObdParse.bytes(data.substring(4, 12)))
    }

    private data class Scale(val factor: Double, val unit: String, val offset: Double = 0.0)

    /** Units and scaling of SAE J1979 (the common ones; others show the raw number). */
    private val scales: Map<Int, Scale> = mapOf(
        0x01 to Scale(1.0, ""), 0x02 to Scale(0.1, ""), 0x03 to Scale(0.01, ""), 0x04 to Scale(0.001, ""),
        0x05 to Scale(0.0000305, ""), 0x06 to Scale(0.000305, ""),
        0x07 to Scale(0.25, "rpm"), 0x08 to Scale(0.01, "km/h"), 0x09 to Scale(1.0, "km/h"),
        0x0A to Scale(0.122, "mV"), 0x0B to Scale(0.001, "V"), 0x0C to Scale(0.01, "V"),
        0x0D to Scale(0.00390625, "mA"), 0x0E to Scale(0.001, "A"), 0x0F to Scale(0.01, "A"),
        0x10 to Scale(1.0, "ms"), 0x11 to Scale(100.0, "ms"), 0x12 to Scale(1.0, "s"),
        0x13 to Scale(1.0, "mΩ"), 0x14 to Scale(1.0, "Ω"), 0x15 to Scale(1.0, "kΩ"),
        0x16 to Scale(0.1, "°C", -40.0), 0x17 to Scale(0.01, "kPa"), 0x18 to Scale(0.0117, "kPa"),
        0x19 to Scale(0.079, "kPa"), 0x1A to Scale(1.0, "kPa"), 0x1B to Scale(10.0, "kPa"),
        0x1C to Scale(0.01, "°"), 0x1D to Scale(0.5, "°"), 0x1E to Scale(0.0000305, "λ"),
        0x1F to Scale(0.05, "AFR"), 0x20 to Scale(0.0039062, ""), 0x22 to Scale(0.01, "Hz"),
        0x24 to Scale(1.0, ""), 0x25 to Scale(1.0, "km"), 0x27 to Scale(0.01, "g/s"), 0x28 to Scale(1.0, "g/s"),
        0x29 to Scale(0.25, "Pa/s"), 0x2B to Scale(1.0, ""), 0x2F to Scale(0.01, "%"), 0x30 to Scale(0.001526, "%"),
        0x31 to Scale(0.001, "L"), 0x34 to Scale(1.0, "min"),
        0x81 to Scale(1.0, ""), 0x82 to Scale(0.1, ""), 0x83 to Scale(0.01, ""), 0x84 to Scale(0.001, ""),
        0x85 to Scale(0.0000305, ""), 0x86 to Scale(0.000305, ""),
        0x8A to Scale(0.122, "mV"), 0x8B to Scale(0.001, "V"), 0x8C to Scale(0.01, "V"),
        0x8E to Scale(0.001, "A"), 0x90 to Scale(1.0, "ms"), 0x96 to Scale(0.1, "°C"),
        0x9C to Scale(0.01, "°"), 0x9D to Scale(0.5, "°"), 0xA8 to Scale(1.0, "g/s"), 0xA9 to Scale(0.25, "Pa/s"),
        0xAF to Scale(0.01, "%"), 0xB0 to Scale(0.003052, "%"),
        0xFC to Scale(0.01, "kPa"), 0xFD to Scale(0.001, "kPa"), 0xFE to Scale(0.25, "Pa"),
    )

    fun scale(uas: Int, raw: Int): Double = scales[uas]?.let { raw * it.factor + it.offset } ?: raw.toDouble()
    fun unit(uas: Int): String = scales[uas]?.unit.orEmpty()

    fun number(v: Double): String = when {
        v == Math.rint(v) && kotlin.math.abs(v) < 1e7 -> "%.0f".format(I18n.locale, v)
        kotlin.math.abs(v) >= 100 -> "%.0f".format(I18n.locale, v)
        kotlin.math.abs(v) >= 1 -> "%.2f".format(I18n.locale, v).trimEnd('0').trimEnd(',', '.')
        else -> "%.3f".format(I18n.locale, v).trimEnd('0').trimEnd(',', '.')
    }

    /** Misfire monitors of cylinders 1 to 12. */
    fun cylinder(mid: Int): Int? = if (mid in 0xA2..0xAD) mid - 0xA1 else null

    private fun bankSensor(mid: Int, first: Int): Pair<Int, Int> = ((mid - first) / 4 + 1) to ((mid - first) % 4 + 1)

    /** Name of a monitor in the current language. */
    fun name(mid: Int): String = when (mid) {
        in 0x01..0x10 -> bankSensor(mid, 0x01).let { (b, s) -> tr("Lambda sonda, banka {0} senzor {1}", b, s) }
        in 0x21..0x24 -> tr("Katalizator, banka {0}", mid - 0x20)
        in 0x31..0x34 -> tr("Sistem EGR, banka {0}", mid - 0x30)
        in 0x35..0x38 -> tr("Spremenljivo krmiljenje ventilov, banka {0}", mid - 0x34)
        0x39 -> tr("Hlapi goriva: odprt pokrov rezervoarja")
        0x3A, 0x3B, 0x3C -> tr("Hlapi goriva: tesnost sistema")
        0x3D -> tr("Hlapi goriva: ventil za odzračevanje")
        in 0x41..0x50 -> bankSensor(mid, 0x41).let { (b, s) -> tr("Grelec lambda sonde, banka {0} senzor {1}", b, s) }
        in 0x61..0x64 -> tr("Ogrevani katalizator, banka {0}", mid - 0x60)
        in 0x71..0x74 -> tr("Sekundarni zrak {0}", mid - 0x70)
        in 0x81..0x84 -> tr("Sistem goriva, banka {0}", mid - 0x80)
        0x85, 0x86 -> tr("Tlak polnjenja turbine, banka {0}", mid - 0x84)
        0x90, 0x91 -> tr("Lovilnik NOx, banka {0}", mid - 0x8F)
        0x98, 0x99 -> tr("Katalizator NOx (SCR), banka {0}", mid - 0x97)
        0xA1 -> tr("Izpadi vžiga, skupno")
        in 0xA2..0xAD -> tr("Izpadi vžiga, cilinder {0}", mid - 0xA1)
        0xB0, 0xB1 -> tr("Filter trdnih delcev, banka {0}", mid - 0xAF)
        else -> tr("Test {0}", "%02X".format(mid))
    }

    /** What a monitor close to or over its limit usually means. */
    fun advice(mid: Int): String = when (mid) {
        in 0x01..0x10 -> tr("Lambda sonda se odziva počasi ali se stara. Ko preseže mejo, se prižge lučka motorja (npr. P0133); sonda je obrabni del.")
        in 0x21..0x24 -> tr("Učinkovitost katalizatorja upada. Ko preseže mejo, se prižge lučka (P0420/P0430). Pogosti vzroki: star katalizator, izpadi vžiga, poraba olja ali lambda sonda za katalizatorjem.")
        in 0x31..0x34 -> tr("Pretok EGR ni, kot bi moral biti: ventil ali hladilnik EGR sta pogosto zamašena s sajami.")
        in 0x35..0x38 -> tr("Odmik odmične gredi: preverite nivo in starost olja ter elektromagnetni ventil krmiljenja ventilov.")
        in 0x39..0x3D -> tr("Sistem hlapov goriva: najpogosteje slabo zaprt ali dotrajan pokrov rezervoarja, sicer ventil za odzračevanje ali cev.")
        in 0x41..0x50 -> tr("Grelec lambda sonde: električna okvara sonde, konektorja ali varovalke.")
        in 0x61..0x74 -> tr("Ogrevanje katalizatorja ali črpalka sekundarnega zraka (pogosto zamašen ventil ali črpalka).")
        in 0x81..0x84 -> tr("Sistem goriva težko drži pravo mešanico: puščanje zraka, tlak goriva, šobe ali senzor pretoka zraka.")
        0x85, 0x86 -> tr("Tlak polnjenja: puščanje cevi polnilnega zraka, regulacija turbine (VGT, wastegate) ali senzor tlaka.")
        0x90, 0x91, 0x98, 0x99 -> tr("Čiščenje NOx: kakovost ali dovod AdBlue, senzor NOx ali katalizator SCR.")
        in 0xA1..0xAD -> tr("Izpadi vžiga: svečka, vžigalna tuljava, šoba ali kompresija v cilindru.")
        0xB0, 0xB1 -> tr("Filter trdnih delcev se maši ali senzor diferenčnega tlaka ne meri pravilno. Daljša vožnja po avtocesti omogoči regeneracijo.")
        else -> tr("Test proizvajalca; pomen je opisan v servisni dokumentaciji vozila.")
    }

    /** Conclusions from the self-tests: failed tests, tests close to the limit, misfires per cylinder. */
    fun findings(tests: List<ObdTestResult>): List<ObdFinding> {
        if (tests.isEmpty()) return emptyList()
        val out = mutableListOf<ObdFinding>()
        val general = tests.filter { cylinder(it.mid) == null && it.mid != 0xA1 }
        for ((mid, group) in general.groupBy { it.mid }) {
            val failed = group.filter { it.failed }
            val near = group.filter { it.nearLimit }
            when {
                failed.isNotEmpty() -> out += ObdFinding(
                    Status.DUE_SOON, tr("Samotest ni uspel: {0}", name(mid)),
                    advice(mid) + " " + tr("Izmerjeno: {0}.", failed.joinToString("; ") { it.text }),
                )
                near.isNotEmpty() -> out += ObdFinding(
                    Status.CHECK, tr("Blizu meje: {0}", name(mid)),
                    advice(mid) + " " + tr("Izmerjeno: {0}.", near.joinToString("; ") { it.text }),
                )
            }
        }
        out += misfires(tests)
        val run = tests.filterNot { it.notRun }
        if (out.isEmpty() && run.isNotEmpty()) {
            out += ObdFinding(Status.OK, tr("Samotesti komponent v mejah"), tr("{0} rezultatov je daleč od mej, pri katerih avto prijavi napako.", run.size))
        }
        return out
    }

    /** Misfires per cylinder over the last ten drives (TID 0B), or the last drive (TID 0C). */
    fun misfireCounts(tests: List<ObdTestResult>): Map<Int, Int> {
        val byCyl = tests.filter { cylinder(it.mid) != null }.groupBy { cylinder(it.mid)!! }
        return byCyl.mapValues { (_, t) -> (t.firstOrNull { it.tid == 0x0B } ?: t.firstOrNull { it.tid == 0x0C })?.raw ?: 0 }
            .toSortedMap()
    }

    private fun misfires(tests: List<ObdTestResult>): List<ObdFinding> {
        val counts = misfireCounts(tests)
        if (counts.size < 2) return emptyList()
        val sorted = counts.values.sorted()
        val lowest = sorted.first()
        val list = counts.entries.joinToString(", ") { "${it.key}: ${it.value}" }
        // Clearly more than the best cylinder, or every cylinder misfiring.
        val bad = counts.filter { it.value >= 10 && (it.value >= 3 * (lowest + 1) || lowest >= 10) }
        return when {
            bad.size == 1 -> {
                val cyl = bad.keys.first()
                listOf(
                    ObdFinding(
                        Status.CHECK, tr("Več izpadov vžiga na cilindru {0}", cyl),
                        tr("Izpadi po cilindrih (zadnjih 10 voženj): {0}. Zamenjajte vžigalno tuljavo s sosednjim cilindrom: če se izpadi preselijo, je kriva tuljava ali svečka, sicer šoba ali kompresija.", list),
                    ),
                )
            }
            bad.size > 1 -> listOf(
                ObdFinding(
                    Status.CHECK, tr("Izpadi vžiga na več cilindrih"),
                    tr("Izpadi po cilindrih (zadnjih 10 voženj): {0}. Ko se izpadi pojavljajo na več cilindrih, so pogosti vzroki puščanje zraka, tlak goriva, EGR ali dotrajane svečke.", list),
                ),
            )
            sorted.last() == 0 -> listOf(ObdFinding(Status.OK, tr("Brez izpadov vžiga"), tr("Noben cilinder v zadnjih vožnjah nima izpadov vžiga.")))
            else -> listOf(ObdFinding(Status.OK, tr("Izpadi vžiga v mejah"), tr("Izpadi po cilindrih (zadnjih 10 voženj): {0}. Posamezni izpadi so običajni.", list)))
        }
    }

    // --- In-use performance (IUPR) -------------------------------------------------------

    private val sparkNames = listOf(
        N("Katalizator, banka 1"), N("Katalizator, banka 2"), N("Lambda sonde, banka 1"), N("Lambda sonde, banka 2"),
        N("Sistem EGR in krmiljenje ventilov"), N("Sekundarni zrak"), N("Hlapi goriva"),
        N("Lambda sonde za katalizatorjem, banka 1"), N("Lambda sonde za katalizatorjem, banka 2"),
    )
    private val dieselNames = listOf(
        N("Oksidacijski katalizator"), N("Katalizator NOx (SCR)"), N("Lovilnik NOx"), N("Filter trdnih delcev"),
        N("Senzorji izpušnih plinov"), N("Sistem EGR in krmiljenje ventilov"), N("Tlak polnjenja turbine"), N("Sistem goriva"),
    )

    /** Mode 09 PID 08 (petrol) or 0B (diesel): counters as pairs of 2 bytes. */
    data class Iupr(val drives: Int?, val ignitions: Int?, val monitors: List<ObdIupr>)

    fun iupr(lines: List<String>, pid: Int): Iupr? {
        val data = ObdParse.mode09Payloads(lines, pid, 2).firstOrNull() ?: return null
        val words = data.toList().chunked(2).filter { it.size == 2 }.map { ((it[0].toInt() and 0xFF) shl 8) or (it[1].toInt() and 0xFF) }
        if (words.size < 4) return null
        val names = if (pid == 0x0B) dieselNames else sparkNames
        val monitors = words.drop(2).chunked(2).filter { it.size == 2 }.mapIndexedNotNull { i, (done, cond) ->
            val name = names.getOrNull(i) ?: return@mapIndexedNotNull null
            if (done == 0 && cond == 0) null else ObdIupr(name, done, cond)
        }
        return Iupr(words[0], words[1], monitors)
    }

    /** Self-tests that rarely finish: usually only short drives. */
    fun iuprFindings(monitors: List<ObdIupr>): List<ObdFinding> {
        val rare = monitors.filter { (it.ratio ?: 1.0) < 0.1 && it.conditions >= 30 }
        if (rare.isEmpty()) return emptyList()
        return listOf(
            ObdFinding(
                Status.CHECK, tr("Nekateri samotesti se redko zaključijo"),
                tr("{0}. To je običajno pri pretežno kratkih vožnjah; napake se zato lahko pokažejo pozno. Pri dizlu kratke vožnje pomenijo tudi redke regeneracije filtra trdnih delcev.",
                    rare.joinToString(", ") { tr(it.name) + " " + "%.0f %%".format(Locale.ROOT, (it.ratio ?: 0.0) * 100) }),
            ),
        )
    }
}

// --- Earlier readings ----------------------------------------------------------------------

object ObdHistory {
    /**
     * Conclusions from earlier readings of the same car: codes that came back, codes that are
     * gone, codes cleared between readings, a battery that is losing charge.
     * [older] are earlier readings, newest first; the current one is left out.
     */
    fun findings(current: ObdReport, older: List<ObdReport>): List<ObdFinding> {
        val earlier = older.filter { it.id != current.id && !it.date.isAfter(current.date) }.sortedByDescending { it.date }
        if (earlier.isEmpty()) return emptyList()
        val out = mutableListOf<ObdFinding>()
        val now = current.allCodes.map { it.code }.toSet()

        // Codes seen before, by code: dates of the readings.
        val seen = linkedMapOf<String, MutableList<ObdReport>>()
        for (r in earlier) for (c in r.allCodes) seen.getOrPut(c.code) { mutableListOf() } += r

        for (code in now) {
            val before = seen[code] ?: continue
            out += ObdFinding(
                Status.CHECK, tr("{0} se ponavlja", code),
                tr("Koda je bila zaznana že {0} (v {1} od {2} prejšnjih branj). Ponavljajoča se napaka običajno pomeni, da vzrok ni bil odpravljen.",
                    fmt(before.minOf { it.date }), before.size, earlier.size),
            )
        }

        val gone = seen.filterKeys { it !in now }
        if (gone.isNotEmpty()) {
            val list = gone.entries.joinToString(", ") { (code, reports) -> "$code (${fmt(reports.maxOf { it.date })})" }
            val repeated = gone.values.any { it.size >= 2 }
            out += ObdFinding(
                if (repeated) Status.CHECK else Status.UNKNOWN, tr("Starejše napake, ki jih zdaj ni"),
                tr("{0}. Če se katera vrne, gre za ponavljajočo se okvaro; povejte jo serviserju.", list),
            )
        }

        // Cleared between the last reading and this one (the app never clears codes itself).
        val prev = earlier.first()
        val distanceBack = current.distanceSinceClearedKm != null && prev.distanceSinceClearedKm != null &&
            current.distanceSinceClearedKm < prev.distanceSinceClearedKm - 5
        val warmupsBack = current.warmupsSinceCleared != null && prev.warmupsSinceCleared != null &&
            current.warmupsSinceCleared < prev.warmupsSinceCleared && prev.warmupsSinceCleared < 255
        if (distanceBack || warmupsBack) {
            val codes = prev.allCodes.map { it.code }
            out += ObdFinding(
                Status.CHECK, tr("Napake so bile izbrisane po branju {0}", fmt(prev.date)),
                (if (codes.isEmpty()) tr("Takrat ni bilo kod napak.") else tr("Takrat so bile kode: {0}.", codes.joinToString(", "))) + " " +
                    tr("Aplikacija napak ne briše: izbrisal jih je servis, druga diagnostična naprava ali odklop akumulatorja."),
            )
        }

        // Battery with the engine off, over the last three readings.
        val rest = (listOf(current) + earlier).filter { it.engineRunning == false && it.batteryVolts != null }.take(3)
        if (rest.size == 3) {
            val v = rest.map { it.batteryVolts!! }
            if (v[0] < v[1] && v[1] < v[2] && v[2] - v[0] >= 0.3 && v[0] < 12.5) {
                out += ObdFinding(
                    Status.DUE_SOON, tr("Napetost akumulatorja upada"),
                    tr("Pri izklopljenem motorju: {0}. Akumulator se morda izrablja ali ga nekaj prazni, ko avto stoji.",
                        rest.reversed().joinToString(" → ") { "%.1f V (%s)".format(I18n.locale, it.batteryVolts!!, fmt(it.date)) }),
                )
            }
        }

        // Self-tests that moved towards their limit since the oldest reading that has them.
        val oldTests = earlier.lastOrNull { it.tests.isNotEmpty() }?.tests.orEmpty()
        for (t in current.tests.filter { it.hasMax && !it.hasMin && !it.failed && ObdSelfTests.cylinder(it.mid) == null }) {
            val o = oldTests.firstOrNull { it.mid == t.mid && it.tid == t.tid && it.uas == t.uas && !it.notRun } ?: continue
            if (t.rawMax > 0 && o.raw > 0 && t.raw >= o.raw * 1.3 && t.raw >= t.rawMax * 0.6 && !t.nearLimit) {
                out += ObdFinding(
                    Status.CHECK, tr("Se približuje meji: {0}", ObdSelfTests.name(t.mid)),
                    tr("Prej {0}, zdaj {1}.", ObdSelfTests.number(o.value), t.text) + " " + ObdSelfTests.advice(t.mid),
                )
            }
        }
        return out
    }
}
