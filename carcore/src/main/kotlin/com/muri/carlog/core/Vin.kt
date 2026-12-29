package com.muri.carlog.core

import java.time.LocalDate

/** What can be read from a VIN without any network access. */
data class VinInfo(
    val vin: String,
    val valid: Boolean,
    val problems: List<String>,
    val manufacturer: String?,
    val country: String?,
    val region: String?,
    /** Possible model years from character 10. Not every European maker encodes the year there. */
    val modelYearGuess: Int?,
    /** null when the check digit (character 9) is not a digit/X: normal for most European cars. */
    val checkDigitOk: Boolean?,
    /** Model from the maker's own code in the VIN (VW group, Mercedes-Benz), e.g. "Golf". */
    val model: String? = null,
    /** Generation / series for that model, e.g. "Golf VII (5G)". */
    val generation: String? = null,
) {
    fun summary(): String = buildString {
        append(manufacturer?.let { tr(it) } ?: tr("Neznan proizvajalec"))
        generation?.let { append(" ").append(it) }
        country?.let { append(" · ").append(tr(it)) }
        modelYearGuess?.let { append(" · ").append(tr("letnik verjetno {0}", it)) }
    }

    /**
     * European makers are not required to put the model year in character 10 (Ford EU, older Mercedes, ...).
     * The VW group (VW, Audi, Škoda, Seat) does so on its EU VINs ("ZZZ" in 4-6).
     */
    val yearUncertain: Boolean get() = region == "Evropa" && modelYearGuess != null && !VinDecoder.isVagEu(vin)
}

/**
 * Offline VIN (ISO 3779) decoder: structure check, manufacturer from the WMI (first 3 chars),
 * probable model year and the North American check digit. The exact model, engine and trim are
 * not encoded in a standard way, so those come from the registration document or Claude.
 */
object VinDecoder {
    private val ALLOWED = Regex("^[A-HJ-NPR-Z0-9]{17}$")

    fun normalize(raw: String): String =
        raw.uppercase().filter { it.isLetterOrDigit() }
            // I, O and Q are never used in a VIN; on photos and stickers they are 1 and 0.
            .replace('O', '0').replace('Q', '0').replace('I', '1')

    fun decode(raw: String, today: LocalDate = LocalDate.now()): VinInfo {
        val vin = normalize(raw)
        val problems = mutableListOf<String>()
        if (vin.length != 17) problems += tr("VIN mora imeti 17 znakov (ima {0}).", vin.length)
        if (vin.length == 17 && !ALLOWED.matches(vin)) problems += tr("VIN vsebuje nedovoljene znake.")
        val wmi = vin.take(3)
        val maker = WMI[wmi] ?: WMI[vin.take(2)]
        val checkOk = if (vin.length == 17) checkDigit(vin)?.let { it == vin[8] } else null
        return VinInfo(
            vin = vin,
            valid = problems.isEmpty(),
            problems = problems,
            manufacturer = maker?.first,
            country = maker?.second ?: country(vin),
            region = region(vin.firstOrNull()),
            modelYearGuess = if (vin.length >= 10) modelYear(vin[9], today.year + 1) else null,
            checkDigitOk = checkOk,
            model = modelCode(vin)?.first,
            generation = modelCode(vin)?.second,
        )
    }

    /**
     * Model from manufacturer-specific VIN positions, where the maker uses a fixed scheme:
     * VW group EU VINs (filler "ZZZ" in 4-6) carry the platform code in 7-8, Mercedes-Benz the
     * series number in 4-6. Returns (model, generation) or null.
     */
    private val VAG_WMI = setOf("WVW", "WVG", "WV1", "WV2", "VWV", "TMB", "TMP", "VSS", "WAU", "WA1", "TRU", "WUA")

    /** EU-market VIN of the VW group, which encodes the model year in character 10. */
    fun isVagEu(vin: String): Boolean = vin.length == 17 && vin.take(3) in VAG_WMI && vin.substring(3, 6) == "ZZZ"

    fun modelCode(vin: String): Pair<String, String>? {
        if (vin.length != 17) return null
        val wmi = vin.take(3)
        if (vin.substring(3, 6) == "ZZZ") {
            val table = when (wmi) {
                "WVW", "WVG", "WV1", "WV2", "VWV" -> VW
                "TMB", "TMP" -> SKODA
                "VSS" -> SEAT
                "WAU", "WA1", "TRU", "WUA" -> AUDI
                else -> null
            } ?: return null
            return table[vin.substring(6, 8)]
        }
        if (wmi in setOf("WDB", "WDD", "WDC", "WDF", "W1K", "W1N", "W1V")) {
            return MERCEDES[vin.substring(3, 6)]
        }
        return null
    }

    private fun gen(model: String, generation: String, code: String) = model to "$generation ($code)"

    private val VW: Map<String, Pair<String, String>> = listOf(
        Triple("1H", "Golf", "Golf III"), Triple("1J", "Golf", "Golf IV / Bora"), Triple("1K", "Golf", "Golf V / Jetta"),
        Triple("5K", "Golf", "Golf VI"), Triple("5G", "Golf", "Golf VII"), Triple("AU", "Golf", "Golf VII"),
        Triple("CD", "Golf", "Golf VIII"), Triple("5M", "Golf Plus", "Golf Plus"),
        Triple("6N", "Polo", "Polo III"), Triple("9N", "Polo", "Polo IV"), Triple("6R", "Polo", "Polo V"),
        Triple("6C", "Polo", "Polo V"), Triple("AW", "Polo", "Polo VI"),
        Triple("3B", "Passat", "Passat B5"), Triple("3C", "Passat", "Passat B6 / B7 / CC"), Triple("3G", "Passat", "Passat B8"),
        Triple("3H", "Arteon", "Arteon"), Triple("5N", "Tiguan", "Tiguan I"), Triple("AD", "Tiguan", "Tiguan II"),
        Triple("1T", "Touran", "Touran I"), Triple("5T", "Touran", "Touran II"), Triple("2K", "Caddy", "Caddy III / IV"),
        Triple("7H", "Transporter", "Transporter T5"), Triple("7L", "Touareg", "Touareg I"), Triple("7P", "Touareg", "Touareg II"),
        Triple("CR", "Touareg", "Touareg III"), Triple("7N", "Sharan", "Sharan II"), Triple("13", "Scirocco", "Scirocco III"),
        Triple("A1", "T-Roc", "T-Roc"), Triple("C1", "T-Cross", "T-Cross"), Triple("2H", "Amarok", "Amarok I"),
        Triple("1F", "Eos", "Eos"),
    ).associate { (code, model, g) -> code to gen(model, g, code) }

    private val SKODA: Map<String, Pair<String, String>> = listOf(
        Triple("1U", "Octavia", "Octavia I"), Triple("1Z", "Octavia", "Octavia II"), Triple("5E", "Octavia", "Octavia III"),
        Triple("NX", "Octavia", "Octavia IV"), Triple("6Y", "Fabia", "Fabia I"), Triple("5J", "Fabia", "Fabia II / Roomster"),
        Triple("NJ", "Fabia", "Fabia III"), Triple("PJ", "Fabia", "Fabia IV"), Triple("3U", "Superb", "Superb I"),
        Triple("3T", "Superb", "Superb II"), Triple("3V", "Superb", "Superb III"), Triple("5L", "Yeti", "Yeti"),
        Triple("NS", "Kodiaq", "Kodiaq I"), Triple("NU", "Karoq", "Karoq"), Triple("NH", "Rapid", "Rapid"),
        Triple("NW", "Scala / Kamiq", "Scala / Kamiq"),
    ).associate { (code, model, g) -> code to gen(model, g, code) }

    private val SEAT: Map<String, Pair<String, String>> = listOf(
        Triple("6L", "Ibiza", "Ibiza III"), Triple("6J", "Ibiza", "Ibiza IV"), Triple("KJ", "Ibiza / Arona", "Ibiza V / Arona"),
        Triple("1M", "Leon", "Leon I / Toledo II"), Triple("1P", "Leon", "Leon II"), Triple("5F", "Leon", "Leon III"),
        Triple("KL", "Leon", "Leon IV"), Triple("5P", "Altea / Toledo", "Altea / Toledo III"), Triple("7N", "Alhambra", "Alhambra II"),
    ).associate { (code, model, g) -> code to gen(model, g, code) }

    private val AUDI: Map<String, Pair<String, String>> = listOf(
        Triple("8L", "A3", "A3 8L"), Triple("8P", "A3", "A3 8P"), Triple("8V", "A3", "A3 8V"), Triple("8Y", "A3", "A3 8Y"),
        Triple("8E", "A4", "A4 B6 / B7"), Triple("8K", "A4", "A4 B8"), Triple("8W", "A4", "A4 B9"), Triple("8T", "A5", "A5 I"),
        Triple("F5", "A5", "A5 II"), Triple("4B", "A6", "A6 C5"), Triple("4F", "A6", "A6 C6"), Triple("4G", "A6 / A7", "A6 C7 / A7"),
        Triple("4A", "A6", "A6 C8"), Triple("4E", "A8", "A8 D3"), Triple("4H", "A8", "A8 D4"), Triple("8X", "A1", "A1 I"),
        Triple("GB", "A1", "A1 II"), Triple("8U", "Q3", "Q3 I"), Triple("F3", "Q3", "Q3 II"), Triple("8R", "Q5", "Q5 I"),
        Triple("FY", "Q5", "Q5 II"), Triple("4L", "Q7", "Q7 I"), Triple("4M", "Q7 / Q8", "Q7 II / Q8"), Triple("8N", "TT", "TT I"),
        Triple("8J", "TT", "TT II"), Triple("FV", "TT", "TT III"), Triple("GA", "Q2", "Q2"), Triple("8Z", "A2", "A2"),
    ).associate { (code, model, g) -> code to gen(model, g, code) }

    private val MERCEDES: Map<String, Pair<String, String>> = listOf(
        "168" to "A", "169" to "A", "176" to "A", "177" to "A", "245" to "B", "246" to "B", "247" to "B / GLA",
        "202" to "C", "203" to "C", "204" to "C", "205" to "C", "206" to "C", "210" to "E", "211" to "E", "212" to "E",
        "213" to "E", "214" to "E", "207" to "E Coupé / Cabrio", "220" to "S", "221" to "S", "222" to "S", "223" to "S",
        "117" to "CLA", "118" to "CLA", "156" to "GLA", "253" to "GLC", "254" to "GLC", "163" to "ML", "164" to "ML",
        "166" to "ML / GLE", "167" to "GLE", "251" to "R", "208" to "CLK", "209" to "CLK", "219" to "CLS", "218" to "CLS",
        "257" to "CLS", "639" to "Vito / Viano", "447" to "Vito / V", "906" to "Sprinter", "907" to "Sprinter",
        "415" to "Citan", "463" to "G", "171" to "SLK", "172" to "SLK / SLC",
    ).associate { (code, model) ->
        val name = if (model.length == 1) "$model-razred" else model
        code to (name to "$name ($code)")
    }

    /** Expected check digit, or null if the VIN uses position 9 for something else (most EU makers). */
    fun checkDigit(vin: String): Char? {
        if (vin.length != 17) return null
        val actual = vin[8]
        if (!actual.isDigit() && actual != 'X') return null
        var sum = 0
        for (i in vin.indices) {
            val value = transliterate(vin[i]) ?: return null
            sum += value * WEIGHTS[i]
        }
        val rem = sum % 11
        return if (rem == 10) 'X' else ('0' + rem)
    }

    /** The latest year matching character 10 that is not in the future (the code repeats every 30 years). */
    fun modelYear(code: Char, maxYear: Int): Int? {
        val index = YEAR_CODES.indexOf(code)
        if (index < 0) return null
        var year = 1980 + index
        while (year + 30 <= maxYear) year += 30
        return year
    }

    private fun transliterate(c: Char): Int? = when (c) {
        in '0'..'9' -> c - '0'
        'A', 'J' -> 1; 'B', 'K', 'S' -> 2; 'C', 'L', 'T' -> 3; 'D', 'M', 'U' -> 4
        'E', 'N', 'V' -> 5; 'F', 'W' -> 6; 'G', 'P', 'X' -> 7; 'H', 'Y' -> 8; 'R', 'Z' -> 9
        else -> null
    }

    private val WEIGHTS = intArrayOf(8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2)
    private const val YEAR_CODES = "ABCDEFGHJKLMNPRSTVWXY123456789"

    private fun region(c: Char?): String? = when (c) {
        null -> null
        in 'A'..'H' -> N("Afrika")
        in 'J'..'R' -> N("Azija")
        in 'S'..'Z' -> N("Evropa")
        in '1'..'5' -> N("Severna Amerika")
        '6', '7' -> N("Oceanija")
        '8', '9' -> N("Južna Amerika")
        else -> null
    }

    private fun country(vin: String): String? = when {
        vin.startsWith("W") -> N("Nemčija")
        vin.startsWith("Z") -> N("Italija")
        vin.startsWith("Y") -> N("Švedska / Finska")
        vin.length >= 2 && vin[0] == 'V' && vin[1] in 'F'..'R' -> N("Francija")
        vin.length >= 2 && vin[0] == 'V' && vin[1] in 'S'..'W' -> N("Španija")
        vin.startsWith("TM") || vin.startsWith("TN") -> N("Češka")
        vin.startsWith("TR") -> N("Madžarska")
        vin.startsWith("S") -> N("Velika Britanija")
        vin.startsWith("J") -> N("Japonska")
        vin.startsWith("K") -> N("Južna Koreja")
        vin.startsWith("L") -> N("Kitajska")
        vin.startsWith("1") || vin.startsWith("4") || vin.startsWith("5") -> N("ZDA")
        vin.startsWith("2") -> N("Kanada")
        vin.startsWith("3") -> N("Mehika")
        else -> null
    }

    /** World manufacturer identifiers common on European roads. Key: 3 chars (or 2 as a fallback). */
    private val WMI: Map<String, Pair<String, String?>> = mapOf(
        "WVW" to ("Volkswagen" to N("Nemčija")), "WVG" to ("Volkswagen (SUV)" to N("Nemčija")),
        "WV1" to (N("Volkswagen gospodarska vozila") to N("Nemčija")), "WV2" to (N("Volkswagen gospodarska vozila") to N("Nemčija")),
        "WAU" to ("Audi" to N("Nemčija")), "WA1" to ("Audi (SUV)" to N("Nemčija")), "TRU" to ("Audi" to N("Madžarska")),
        "WUA" to ("Audi Sport" to N("Nemčija")),
        "WBA" to ("BMW" to N("Nemčija")), "WBS" to ("BMW M" to N("Nemčija")), "WBY" to ("BMW i" to N("Nemčija")),
        "WBX" to ("BMW (SUV)" to null), "WMW" to ("MINI" to null), "WB1" to ("BMW Motorrad" to N("Nemčija")),
        "WDB" to ("Mercedes-Benz" to N("Nemčija")), "WDD" to ("Mercedes-Benz" to N("Nemčija")),
        "WDC" to ("Mercedes-Benz (SUV)" to N("Nemčija")), "WDF" to (N("Mercedes-Benz gospodarska vozila") to null),
        "W1K" to ("Mercedes-Benz" to N("Nemčija")), "W1N" to ("Mercedes-Benz (SUV)" to N("Nemčija")),
        "W1V" to (N("Mercedes-Benz gospodarska vozila") to null), "WME" to ("smart" to null),
        "WP0" to ("Porsche" to N("Nemčija")), "WP1" to ("Porsche (SUV)" to N("Nemčija")),
        "W0L" to ("Opel" to N("Nemčija")), "W0V" to ("Opel" to N("Nemčija")), "VXK" to ("Opel" to N("Francija")),
        "WF0" to ("Ford" to N("Nemčija")), "WF1" to ("Ford" to N("Nemčija")),
        "TMB" to ("Škoda" to N("Češka")), "TMP" to ("Škoda" to N("Češka")),
        "VSS" to ("SEAT / Cupra" to N("Španija")), "VWV" to ("Volkswagen" to N("Španija")),
        "VF1" to ("Renault" to N("Francija")), "VF2" to ("Renault" to N("Francija")), "VF6" to ("Renault Trucks" to N("Francija")),
        "UU1" to ("Dacia" to N("Romunija")), "UU3" to ("Dacia" to N("Romunija")),
        "VF3" to ("Peugeot" to N("Francija")), "VR3" to ("Peugeot" to N("Francija")),
        "VF7" to ("Citroën" to N("Francija")), "VR7" to ("Citroën" to N("Francija")), "VR1" to ("DS" to N("Francija")),
        "ZFA" to ("Fiat" to N("Italija")), "ZFF" to ("Ferrari" to N("Italija")), "ZAR" to ("Alfa Romeo" to N("Italija")),
        "ZLA" to ("Lancia" to N("Italija")), "ZAC" to ("Jeep / Fiat" to N("Italija")), "ZHW" to ("Lamborghini" to N("Italija")),
        "ZAM" to ("Maserati" to N("Italija")),
        "YV1" to ("Volvo" to N("Švedska")), "YV4" to ("Volvo (SUV)" to N("Švedska")), "LVY" to ("Volvo" to N("Kitajska")),
        "YS3" to ("Saab" to N("Švedska")), "YK1" to ("Saab" to N("Finska")),
        "SAL" to ("Land Rover" to N("Velika Britanija")), "SAJ" to ("Jaguar" to N("Velika Britanija")),
        "SCC" to ("Lotus" to N("Velika Britanija")), "SCF" to ("Aston Martin" to N("Velika Britanija")),
        "SB1" to ("Toyota" to N("Velika Britanija")), "VNK" to ("Toyota" to N("Francija")), "NMT" to ("Toyota" to N("Turčija")),
        "JTD" to ("Toyota" to N("Japonska")), "JTE" to ("Toyota" to N("Japonska")), "JTN" to ("Toyota" to N("Japonska")),
        "JTM" to ("Toyota (SUV)" to N("Japonska")), "JTH" to ("Lexus" to N("Japonska")), "JT" to ("Toyota" to N("Japonska")),
        "JHM" to ("Honda" to N("Japonska")), "SHH" to ("Honda" to N("Velika Britanija")), "SHS" to ("Honda" to N("Velika Britanija")),
        "JN1" to ("Nissan" to N("Japonska")), "SJN" to ("Nissan" to N("Velika Britanija")), "VSK" to ("Nissan" to N("Španija")),
        "JMZ" to ("Mazda" to N("Japonska")), "JM1" to ("Mazda" to N("Japonska")),
        "JMB" to ("Mitsubishi" to N("Japonska")), "JMY" to ("Mitsubishi" to N("Japonska")), "JA4" to ("Mitsubishi" to N("Japonska")),
        "JSA" to ("Suzuki" to N("Japonska")), "JS2" to ("Suzuki" to N("Japonska")), "TSM" to ("Suzuki" to N("Madžarska")),
        "JF1" to ("Subaru" to N("Japonska")), "JF2" to ("Subaru" to N("Japonska")),
        "KMH" to ("Hyundai" to N("Južna Koreja")), "TMA" to ("Hyundai" to N("Češka")), "NLH" to ("Hyundai" to N("Turčija")),
        "MAL" to ("Hyundai" to N("Indija")),
        "KNA" to ("Kia" to N("Južna Koreja")), "KNE" to ("Kia" to N("Južna Koreja")), "U5Y" to ("Kia" to N("Slovaška")),
        "U6Y" to ("Kia" to N("Slovaška")),
        "KL1" to ("Chevrolet" to N("Južna Koreja")), "KLA" to ("Chevrolet / Daewoo" to N("Južna Koreja")),
        "KPT" to ("SsangYong / KGM" to N("Južna Koreja")),
        "5YJ" to ("Tesla" to N("ZDA")), "7SA" to ("Tesla" to N("ZDA")), "LRW" to ("Tesla" to N("Kitajska")), "XP7" to ("Tesla" to N("Nemčija")),
        "LSJ" to ("MG (SAIC)" to N("Kitajska")), "LGX" to ("BYD" to N("Kitajska")), "LC0" to ("BYD" to N("Kitajska")),
        "1C4" to ("Jeep / Chrysler" to N("ZDA")), "1FA" to ("Ford" to N("ZDA")), "1G1" to ("Chevrolet" to N("ZDA")),
        "VBK" to ("KTM" to N("Avstrija")), "ZD4" to ("Aprilia" to N("Italija")), "ZAP" to ("Piaggio / Vespa" to N("Italija")),
    )
}
