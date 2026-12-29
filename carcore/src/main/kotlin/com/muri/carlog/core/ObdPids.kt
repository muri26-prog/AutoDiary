package com.muri.carlog.core

import java.util.Locale

/** Groups on the live dashboard. */
enum class PidGroup(private val sl: String) {
    ENGINE(N("Motor")),
    DRIVING(N("Vožnja")),
    FUEL(N("Gorivo")),
    AIR(N("Zrak in polnjenje")),
    EXHAUST(N("Izpuh in emisije")),
    ELECTRIC(N("Elektrika")),
    COUNTERS(N("Števci"));

    val label: String get() = tr(sl)
}

/**
 * One standard live value (SAE J1979 mode 01). Formulas follow the OBD-II PID tables
 * (OBDex data/pids/mode01.yaml, CC0, and Wikipedia "OBD-II PIDs").
 * [pid] below 0 marks a value the app computes from others (fuel consumption, boost).
 */
data class ObdPid(
    val pid: Int,
    /** Slovenian names; [name] and [short] are in the app's language. */
    val slName: String,
    val slShort: String,
    val unit: String,
    val group: PidGroup,
    val min: Double = 0.0,
    val max: Double = 100.0,
    val decimals: Int = 0,
    /** Values at which the gauge turns orange and red ("too hot", "too low"). */
    val warnAbove: Double? = null,
    val alarmAbove: Double? = null,
    val warnBelow: Double? = null,
    val decode: (ByteArray) -> Double? = { null },
) {
    val name: String get() = tr(slName)
    val short: String get() = tr(slShort)

    fun format(value: Double): String = when (decimals) {
        0 -> "%d".format(Locale.ROOT, Math.round(value))
        else -> "%.${decimals}f".format(I18n.locale, value)
    }

    fun text(value: Double): String = if (unit.isEmpty()) format(value) else "${format(value)} $unit"

    /** 0 to 1 for the gauge arc. */
    fun fraction(value: Double): Float = ((value - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()

    fun level(value: Double): Status = when {
        alarmAbove != null && value >= alarmAbove -> Status.OVERDUE
        warnAbove != null && value >= warnAbove -> Status.DUE_SOON
        warnBelow != null && value <= warnBelow -> Status.DUE_SOON
        else -> Status.OK
    }
}

object ObdPids {
    private fun ByteArray.a() = if (isNotEmpty()) (this[0].toInt() and 0xFF).toDouble() else null
    private fun ByteArray.b() = if (size > 1) (this[1].toInt() and 0xFF).toDouble() else null
    private fun ByteArray.ab() = if (size > 1) (((this[0].toInt() and 0xFF) shl 8) or (this[1].toInt() and 0xFF)).toDouble() else null
    private fun ByteArray.bc() = if (size > 2) (((this[1].toInt() and 0xFF) shl 8) or (this[2].toInt() and 0xFF)).toDouble() else null
    private fun ByteArray.cd() = if (size > 3) (((this[2].toInt() and 0xFF) shl 8) or (this[3].toInt() and 0xFF)).toDouble() else null

    const val CONSUMPTION = -1
    const val BOOST = -2

    private val temp: (ByteArray) -> Double? = { d -> d.a()?.minus(40) }
    private val percent: (ByteArray) -> Double? = { d -> d.a()?.times(100.0 / 255) }
    private val trim: (ByteArray) -> Double? = { d -> d.a()?.let { it * 100.0 / 128 - 100 } }
    private val catalyst: (ByteArray) -> Double? = { d -> d.ab()?.let { it / 10 - 40 } }

    val all: List<ObdPid> = listOf(
        // Engine
        ObdPid(0x0C, N("Vrtljaji motorja"), N("Vrtljaji"), "/min", PidGroup.ENGINE, 0.0, 7000.0, warnAbove = 5000.0, alarmAbove = 6200.0) { d -> d.ab()?.div(4) },
        ObdPid(0x05, N("Temperatura hladilne tekočine"), N("Hladilna tekočina"), "°C", PidGroup.ENGINE, -40.0, 130.0, warnAbove = 105.0, alarmAbove = 115.0, decode = temp),
        ObdPid(0x5C, N("Temperatura olja"), N("Olje"), "°C", PidGroup.ENGINE, -40.0, 160.0, warnAbove = 130.0, alarmAbove = 145.0, decode = temp),
        ObdPid(0x04, N("Obremenitev motorja"), N("Obremenitev"), "%", PidGroup.ENGINE, warnAbove = 90.0, decode = percent),
        ObdPid(0x43, N("Absolutna obremenitev"), N("Abs. obremenitev"), "%", PidGroup.ENGINE, 0.0, 200.0) { d -> d.ab()?.times(100.0 / 255) },
        ObdPid(0x0E, N("Predvžig (cilinder 1)"), N("Predvžig"), "°", PidGroup.ENGINE, -20.0, 60.0, 1) { d -> d.a()?.let { it / 2 - 64 } },
        ObdPid(0x62, N("Dejanski navor motorja"), N("Navor"), "%", PidGroup.ENGINE, -125.0, 130.0) { d -> d.a()?.minus(125) },
        ObdPid(0x61, N("Zahtevani navor (voznik)"), N("Zahtevani navor"), "%", PidGroup.ENGINE, -125.0, 130.0) { d -> d.a()?.minus(125) },
        ObdPid(0x63, N("Referenčni navor motorja"), N("Ref. navor"), "Nm", PidGroup.ENGINE, 0.0, 1000.0) { d -> d.ab() },
        ObdPid(0x8E, N("Navor trenja motorja"), N("Trenje"), "%", PidGroup.ENGINE, -125.0, 130.0) { d -> d.a()?.minus(125) },
        ObdPid(0x1F, N("Čas delovanja od zagona"), N("Od zagona"), "min", PidGroup.ENGINE, 0.0, 240.0, 1) { d -> d.ab()?.div(60) },
        ObdPid(0x84, N("Temperatura površine kolektorja"), N("Kolektor"), "°C", PidGroup.ENGINE, -40.0, 200.0, decode = temp),

        // Driving
        ObdPid(0x0D, N("Hitrost"), N("Hitrost"), "km/h", PidGroup.DRIVING, 0.0, 220.0) { d -> d.a() },
        ObdPid(0x11, N("Položaj lopute za plin"), N("Loputa"), "%", PidGroup.DRIVING, decode = percent),
        ObdPid(0x45, N("Relativni položaj lopute"), N("Rel. loputa"), "%", PidGroup.DRIVING, decode = percent),
        ObdPid(0x4C, N("Zahtevani položaj lopute"), N("Zaht. loputa"), "%", PidGroup.DRIVING, decode = percent),
        ObdPid(0x49, N("Položaj pedala za plin"), N("Pedal"), "%", PidGroup.DRIVING, decode = percent),
        ObdPid(0x5A, N("Relativni položaj pedala"), N("Rel. pedal"), "%", PidGroup.DRIVING, decode = percent),

        // Fuel
        ObdPid(CONSUMPTION, N("Trenutna poraba"), N("Poraba"), "L/100 km", PidGroup.FUEL, 0.0, 30.0, 1, warnAbove = 15.0),
        ObdPid(0x5E, N("Poraba goriva na uro"), N("Poraba na uro"), "L/h", PidGroup.FUEL, 0.0, 30.0, 1) { d -> d.ab()?.div(20) },
        ObdPid(0x2F, N("Gorivo v rezervoarju"), N("Rezervoar"), "%", PidGroup.FUEL, warnBelow = 12.0, decode = percent),
        ObdPid(0x06, N("Kratkoročna korekcija goriva, banka 1"), N("Korekcija kratka B1"), "%", PidGroup.FUEL, -25.0, 25.0, 1, decode = trim),
        ObdPid(0x07, N("Dolgoročna korekcija goriva, banka 1"), N("Korekcija dolga B1"), "%", PidGroup.FUEL, -25.0, 25.0, 1, decode = trim),
        ObdPid(0x08, N("Kratkoročna korekcija goriva, banka 2"), N("Korekcija kratka B2"), "%", PidGroup.FUEL, -25.0, 25.0, 1, decode = trim),
        ObdPid(0x09, N("Dolgoročna korekcija goriva, banka 2"), N("Korekcija dolga B2"), "%", PidGroup.FUEL, -25.0, 25.0, 1, decode = trim),
        ObdPid(0x0A, N("Tlak goriva"), N("Tlak goriva"), "bar", PidGroup.FUEL, 0.0, 8.0, 2) { d -> d.a()?.times(3)?.div(100) },
        ObdPid(0x22, N("Tlak goriva v razdelilniku (relativni)"), N("Tlak razdelilnika"), "bar", PidGroup.FUEL, 0.0, 60.0, 1) { d -> d.ab()?.times(0.079)?.div(100) },
        ObdPid(0x23, N("Tlak goriva v razdelilniku (common rail, direktni vbrizg)"), N("Tlak common rail"), "bar", PidGroup.FUEL, 0.0, 2500.0) { d -> d.ab()?.times(10)?.div(100) },
        ObdPid(0x59, N("Absolutni tlak goriva v razdelilniku"), N("Abs. tlak goriva"), "bar", PidGroup.FUEL, 0.0, 2500.0) { d -> d.ab()?.times(10)?.div(100) },
        ObdPid(0x44, N("Zahtevano razmerje zrak-gorivo (lambda)"), N("Lambda zahtevana"), "λ", PidGroup.FUEL, 0.5, 1.5, 3) { d -> d.ab()?.times(2.0 / 65536) },
        ObdPid(0x5D, N("Čas vbrizga goriva"), N("Vbrizg"), "°", PidGroup.FUEL, -210.0, 302.0, 1) { d -> d.ab()?.let { (it - 26880) / 128 } },
        ObdPid(0x52, N("Delež etanola v gorivu"), N("Etanol"), "%", PidGroup.FUEL, decode = percent),
        ObdPid(0xA2, N("Poraba goriva na cilinder"), N("Na cilinder"), "mg/takt", PidGroup.FUEL, 0.0, 100.0, 1) { d -> d.ab()?.div(32) },

        // Air and boost
        ObdPid(BOOST, N("Tlak polnjenja (turbo)"), N("Turbo"), "bar", PidGroup.AIR, -1.0, 2.5, 2, warnAbove = 2.0),
        ObdPid(0x0B, N("Tlak v sesalnem kolektorju"), N("Sesalni tlak"), "kPa", PidGroup.AIR, 0.0, 255.0) { d -> d.a() },
        ObdPid(0x10, N("Pretok zraka (MAF)"), N("Pretok zraka"), "g/s", PidGroup.AIR, 0.0, 200.0, 1) { d -> d.ab()?.div(100) },
        ObdPid(0x0F, N("Temperatura vsesanega zraka"), N("Vsesan zrak"), "°C", PidGroup.AIR, -40.0, 80.0, warnAbove = 60.0, decode = temp),
        ObdPid(0x46, N("Zunanja temperatura"), N("Zunaj"), "°C", PidGroup.AIR, -40.0, 50.0, decode = temp),
        ObdPid(0x33, N("Zračni tlak (barometer)"), N("Barometer"), "kPa", PidGroup.AIR, 70.0, 110.0) { d -> d.a() },

        // Exhaust
        ObdPid(0x3C, N("Temperatura katalizatorja, banka 1 senzor 1"), N("Katalizator B1"), "°C", PidGroup.EXHAUST, 0.0, 1000.0, warnAbove = 850.0, alarmAbove = 950.0, decode = catalyst),
        ObdPid(0x3D, N("Temperatura katalizatorja, banka 2 senzor 1"), N("Katalizator B2"), "°C", PidGroup.EXHAUST, 0.0, 1000.0, warnAbove = 850.0, alarmAbove = 950.0, decode = catalyst),
        ObdPid(0x3E, N("Temperatura katalizatorja, banka 1 senzor 2"), N("Katalizator B1S2"), "°C", PidGroup.EXHAUST, 0.0, 1000.0, decode = catalyst),
        ObdPid(0x14, N("Lambda sonda B1S1 (napetost)"), N("Lambda B1S1"), "V", PidGroup.EXHAUST, 0.0, 1.275, 2) { d -> d.a()?.div(200) },
        ObdPid(0x15, N("Lambda sonda B1S2 (napetost)"), N("Lambda B1S2"), "V", PidGroup.EXHAUST, 0.0, 1.275, 2) { d -> d.a()?.div(200) },
        ObdPid(0x24, N("Širokopasovna lambda B1S1 (napetostni tip)"), N("λ B1S1"), "λ", PidGroup.EXHAUST, 0.5, 1.5, 3) { d -> d.ab()?.times(2.0 / 65536) },
        ObdPid(0x34, N("Širokopasovna lambda B1S1 (tokovni tip)"), N("λ B1S1 (tok)"), "λ", PidGroup.EXHAUST, 0.5, 1.5, 3) { d -> d.ab()?.times(2.0 / 65536) },
        ObdPid(0x2C, N("Zahtevan EGR"), N("EGR"), "%", PidGroup.EXHAUST, decode = percent),
        ObdPid(0x2D, N("Napaka EGR"), N("EGR napaka"), "%", PidGroup.EXHAUST, -100.0, 100.0, decode = trim),
        ObdPid(0x2E, N("Zahtevano čiščenje posode z ogljem (EVAP)"), N("EVAP"), "%", PidGroup.EXHAUST, decode = percent),
        ObdPid(0x7A, N("Razlika tlaka na filtru trdnih delcev (DPF)"), N("Tlak DPF"), "kPa", PidGroup.EXHAUST, 0.0, 30.0, 2, warnAbove = 15.0, alarmAbove = 25.0) { d ->
            d.bc()?.let { v -> (if (v >= 32768) v - 65536 else v) / 100 }
        },
        ObdPid(0x7C, N("Temperatura filtra trdnih delcev (DPF, vstop)"), N("DPF"), "°C", PidGroup.EXHAUST, 0.0, 800.0) { d -> d.bc()?.let { it / 10 - 40 } },
        ObdPid(0x78, N("Temperatura izpušnih plinov, banka 1"), N("Izpuh B1"), "°C", PidGroup.EXHAUST, 0.0, 1000.0, warnAbove = 850.0) { d -> d.bc()?.let { it / 10 - 40 } },
        ObdPid(0x9E, N("Pretok izpušnih plinov"), N("Pretok izpuha"), "kg/h", PidGroup.EXHAUST, 0.0, 1000.0) { d -> d.ab()?.div(5)?.times(3.6) },

        // Electric
        ObdPid(0x42, N("Napetost akumulatorja (krmilna enota)"), N("Akumulator"), "V", PidGroup.ELECTRIC, 10.0, 16.0, 1, warnAbove = 15.0, alarmAbove = 15.5, warnBelow = 11.8) { d -> d.ab()?.div(1000) },
        ObdPid(0x5B, N("Preostala življenjska doba hibridne baterije"), N("Hibridna baterija"), "%", PidGroup.ELECTRIC, warnBelow = 20.0, decode = percent),

        // Counters
        ObdPid(0xA6, N("Stanje števca kilometrov"), N("Števec"), "km", PidGroup.COUNTERS, 0.0, 500_000.0) { d -> ObdParse.odometerKm(d)?.toDouble() },
        ObdPid(0x31, N("Prevoženo od brisanja napak"), N("Od brisanja"), "km", PidGroup.COUNTERS, 0.0, 65_535.0) { d -> d.ab() },
        ObdPid(0x21, N("Prevoženo s prižgano lučko motorja"), N("Z lučko"), "km", PidGroup.COUNTERS, 0.0, 65_535.0, warnAbove = 1.0) { d -> d.ab() },
        ObdPid(0x4E, N("Čas od brisanja napak"), N("Čas od brisanja"), "min", PidGroup.COUNTERS, 0.0, 65_535.0) { d -> d.ab() },
        ObdPid(0x4D, N("Čas s prižgano lučko motorja"), N("Čas z lučko"), "min", PidGroup.COUNTERS, 0.0, 65_535.0, warnAbove = 1.0) { d -> d.ab() },
        ObdPid(0x30, N("Ogrevanj motorja od brisanja napak"), N("Ogrevanj"), "", PidGroup.COUNTERS, 0.0, 255.0) { d -> d.a() },
    )

    val byPid: Map<Int, ObdPid> = all.associateBy { it.pid }

    /** The big gauges at the top of the dashboard, in this order when the car has them. */
    val headline = listOf(0x0C, 0x0D, 0x05, CONSUMPTION, 0x42, BOOST, 0x5C, 0x04)

    /** Live values the car can give: the ones it reports as supported, plus computed values whose inputs it has. */
    fun available(supported: Set<Int>?): List<ObdPid> {
        if (supported == null) return all.filter { it.pid in listOf(0x0C, 0x0D, 0x05, 0x04, 0x0F, 0x11, 0x42) }
        return all.filter { p ->
            when (p.pid) {
                CONSUMPTION -> 0x0D in supported && (0x5E in supported || 0x10 in supported)
                BOOST -> 0x0B in supported && 0x33 in supported
                else -> p.pid in supported
            }
        }
    }

    /**
     * Computed values from the latest readings. Consumption uses the fuel rate PID when the car has
     * it, otherwise air flow: petrol burns 14.7 g of air per g of fuel (745 g/L); a diesel's mixture
     * changes with load, so its estimate from air flow is rough.
     */
    fun derived(values: Map<Int, Double>, diesel: Boolean): Map<Int, Double> = buildMap {
        val speed = values[0x0D]
        val litresPerHour = values[0x5E] ?: values[0x10]?.let { maf ->
            if (diesel) maf * 3600 / (22.0 * 832) else maf * 3600 / (14.7 * 745)
        }
        if (speed != null && litresPerHour != null) {
            put(CONSUMPTION, if (speed >= 3) (litresPerHour / speed * 100).coerceAtMost(99.0) else 0.0)
        }
        val map = values[0x0B]
        val baro = values[0x33]
        if (map != null && baro != null) put(BOOST, (map - baro) / 100)
    }

    /** Polling order: headline values every round, the rest one after another. */
    fun schedule(available: List<ObdPid>, round: Int, extraPerRound: Int = 3): List<ObdPid> {
        val polled = available.filter { it.pid >= 0 }
        val inputs = buildSet {
            available.forEach { p ->
                when (p.pid) {
                    CONSUMPTION -> addAll(listOf(0x0D, 0x5E, 0x10))
                    BOOST -> addAll(listOf(0x0B, 0x33))
                    else -> {}
                }
            }
        }
        val main = polled.filter { it.pid in headline || it.pid in inputs }
        val rest = polled.filter { it !in main && it.group != PidGroup.COUNTERS }
        if (rest.isEmpty()) return main
        val start = (round * extraPerRound) % rest.size
        val extra = (0 until minOf(extraPerRound, rest.size)).map { rest[(start + it) % rest.size] }
        return main + extra
    }
}
