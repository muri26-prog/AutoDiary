package com.muri.carlog.core

import java.time.LocalDate

/**
 * Turns plain text recognised on the phone (ML Kit OCR) into vehicle data and service records,
 * without any AI service. Rule-based: good for VINs, registration certificate fields, dates and
 * odometer readings; classifying the work done is keyword matching and needs a human check.
 */
object OcrParser {

    // --- Vehicle: VIN plate, registration certificate, odometer ----------------------

    fun parseVehicle(text: String, today: LocalDate = LocalDate.now()): VehicleInfo {
        val lines = lines(text)
        val vin = findVin(text)
        val fuel = field(lines, "P\\.?\\s?3")?.let(::fuelOf).orEmpty()
        val kw = field(lines, "P\\.?\\s?2")?.let { firstInt(it) }?.takeIf { it in 5..1500 }
        val ccm = field(lines, "P\\.?\\s?1")?.let { firstInt(it) }?.takeIf { it in 40..10_000 }
        val firstReg = field(lines, "B")?.let { findDates(it).firstOrNull() }
        val expiry = Regex("(?iu)velja\\s*do[^0-9]{0,12}(\\d{1,2}\\s?[./-]\\s?\\d{1,2}\\s?[./-]\\s?\\d{4})")
            .find(text)?.groupValues?.get(1)?.let { findDates(it).firstOrNull() }
        val make = field(lines, "D\\.?\\s?1")?.let(::cleanValue).orEmpty()
        val type = field(lines, "D\\.?\\s?2")?.let(::cleanValue).orEmpty()
        val model = field(lines, "D\\.?\\s?3")?.let(::cleanValue).orEmpty()
        val plate = field(lines, "A")?.let(::cleanValue)?.takeIf { looksLikePlate(it) }.orEmpty()
        val found = listOf(vin, make, model, plate).count { !it.isNullOrBlank() }
        val specs = registrationSpecs(lines)
        return VehicleInfo(
            vin = vin.orEmpty(),
            make = make.titleCaseWords(),
            model = model.titleCaseWords(),
            variant = type,
            year = firstReg?.year,
            fuel = fuel,
            powerKw = kw,
            displacementCcm = ccm,
            plate = plate,
            firstRegistration = firstReg?.takeIf { !it.isAfter(today) },
            registrationExpiry = expiry,
            km = odometer(text),
            engineCode = specs.firstOrNull { it.label == ENGINE_LABEL }?.value?.let(::engineCodeOf).orEmpty(),
            specs = specs,
            specsSource = N("Prometno dovoljenje"),
            confidence = if (found >= 3) "medium" else "low",
            notes = if (found == 0 && vin == null) tr("Na sliki ni bilo mogoče najti VIN-a ali polj prometnega dovoljenja.") else
                tr("Prebrano brez AI (prepoznava besedila na telefonu). Preverite vsa polja."),
        )
    }

    const val ENGINE_LABEL = "Oznaka motorja (P.5)"

    /** A registration-certificate field: EU code, label, and a check that the value is plausible. */
    private class RegField(val code: String, val label: String, val valid: (String) -> String?)

    private fun number(min: Int, max: Int, unit: String) = { v: String ->
        // "1.395 kg" and "1 395" are thousands, as printed on Slovenian documents.
        Regex("\\d{1,6}").find(v.replace(Regex("(?<=\\d)[. ](?=\\d{3}\\b)"), ""))?.value?.toIntOrNull()
            ?.takeIf { it in min..max }?.let { "$it $unit".trim() }
    }

    /** Further EU-harmonised fields (Directive 1999/37/EC) as printed on the Slovenian "prometno dovoljenje". */
    private val REG_FIELDS = listOf(
        RegField("D\\.?\\s?2", N("Tip / različica / izvedenka (D.2)")) { it.takeIf { v -> v.length >= 2 } },
        RegField("F\\.?\\s?1", N("Največja tehnično dovoljena masa (F.1)"), number(400, 60_000, "kg")),
        RegField("F\\.?\\s?2", N("Največja dovoljena masa (F.2)"), number(400, 60_000, "kg")),
        RegField("G", N("Masa vozila (G)"), number(300, 40_000, "kg")),
        RegField("J", N("Kategorija vozila (J)")) { Regex("\\b([MNLOT][1-7]?[A-Z]{0,2})\\b").find(it.uppercase())?.value },
        RegField("K", N("Številka homologacije (K)")) { it.takeIf { v -> '*' in v || v.count(Char::isDigit) >= 4 } },
        RegField("L", N("Število osi (L)"), number(1, 6, "")),
        RegField("O\\.?\\s?1", N("Največja masa zavirane prikolice (O.1)"), number(0, 40_000, "kg")),
        RegField("O\\.?\\s?2", N("Največja masa nezavirane prikolice (O.2)"), number(0, 5_000, "kg")),
        RegField("P\\.?\\s?4", N("Nazivna vrtilna frekvenca (P.4)"), number(1_000, 12_000, "min⁻¹")),
        RegField("P\\.?\\s?5", ENGINE_LABEL) { v -> v.trim().takeIf { it.length in 2..30 && it.any(Char::isLetterOrDigit) } },
        RegField("Q", N("Razmerje moč/masa (Q)")) { v -> Regex("\\d+[.,]\\d+").find(v)?.value?.let { "$it kW/kg" } },
        RegField("R", N("Barva (R)")) { v -> v.trim().takeIf { it.length in 3..30 && it.none(Char::isDigit) }?.lowercase() },
        RegField("S\\.?\\s?1", N("Število sedežev (S.1)"), number(1, 90, "")),
        RegField("S\\.?\\s?2", N("Število stojišč (S.2)"), number(0, 200, "")),
        RegField("T", N("Največja hitrost (T)"), number(25, 450, "km/h")),
        RegField("U\\.?\\s?1", N("Hrup v mirovanju (U.1)"), number(40, 120, "dB(A)")),
        RegField("V\\.?\\s?7", N("CO2 (V.7)"), number(0, 600, "g/km")),
        RegField("V\\.?\\s?8", N("Poraba goriva (V.8)")) { v -> Regex("\\d{1,2}[.,]\\d").find(v)?.value?.let { "$it l/100 km" } },
        RegField("V\\.?\\s?9", N("Emisijski razred (V.9)")) { v ->
            Regex("(?iu)euro\\s?([1-7][A-Za-z\\-]{0,8}|[IV]{1,3}|VI)").find(v)?.value?.replace(Regex("(?iu)euro\\s?"), "Euro ")
                ?: v.trim().takeIf { it.length in 1..40 }
        },
        RegField("W", N("Prostornina rezervoarja (W)"), number(5, 1_500, "l")),
    )

    /** Every further field found on a registration certificate, with a plausible value. */
    fun registrationSpecs(lines: List<String>): List<Spec> = REG_FIELDS.mapNotNull { f ->
        val raw = field(lines, f.code)?.let(::cleanValue) ?: return@mapNotNull null
        f.valid(raw)?.let { Spec(f.label, it) }
    }

    /** Engine code from field P.5: VW-group style letter codes ("CRKB") or the first word of an engine number. */
    fun engineCodeOf(p5: String): String? {
        val token = p5.uppercase().split(Regex("[\\s/,;]+")).firstOrNull { it.isNotBlank() } ?: return null
        return token.takeIf { it.length in 3..8 && it.any(Char::isLetter) }
    }

    /** Best 17-character VIN candidate in the text, or null. Tolerates spaces and O/I/Q misreads. */
    fun findVin(text: String): String? {
        data class Candidate(val vin: String, val score: Int)
        val candidates = mutableListOf<Candidate>()
        val linesList = lines(text)
        for ((index, line) in linesList.withIndex()) {
            val labelledE = Regex("^\\(?E\\)?[.:]?\\s").containsMatchIn(line) ||
                (index > 0 && Regex("^\\(?E\\)?[.:]?$").matches(linesList[index - 1].trim())) ||
                line.contains("VIN", ignoreCase = true) || line.contains("šasij", ignoreCase = true)
            // A VIN may be split by spaces on a plate ("WVW ZZZ 1KZ ..."), but it starts and ends on a word
            // boundary: never take 17 characters out of the middle of longer words.
            val tokens = line.uppercase().split(Regex("[\\s\\-*.:]+")).filter { it.isNotEmpty() }
            val compact = tokens.joinToString("")
            val starts = mutableSetOf<Int>()
            val ends = mutableSetOf<Int>()
            var pos = 0
            for (t in tokens) { starts += pos; pos += t.length; ends += pos }
            for (start in starts) {
                if (start + 17 !in ends) continue
                val window = compact.substring(start, start + 17)
                if (!window.all { it.isLetterOrDigit() && it.code < 128 }) continue
                val vin = VinDecoder.normalize(window)
                val info = VinDecoder.decode(vin)
                if (!info.valid) continue
                var score = 0
                if (info.manufacturer != null) score += 3
                // A matching check digit is 1 in 11 by chance, so it only counts with other evidence.
                if (info.checkDigitOk == true && (info.manufacturer != null || labelledE)) score += 3
                if (labelledE) score += 2
                if (vin.takeLast(4).all { it.isDigit() }) score += 1
                if (vin.count { it.isDigit() } in 3..14) score += 1
                candidates += Candidate(vin, score)
            }
        }
        return candidates.filter { it.score >= 3 }.maxByOrNull { it.score }?.vin
    }

    // --- Service documents ----------------------------------------------------------

    fun parseService(text: String, vehicleId: String, today: LocalDate = LocalDate.now()): ScanResult {
        val lines = lines(text)
        val warnings = mutableListOf(tr("Prebrano brez AI: razvrstitev del, cene in priporočila so približni. Preverite vse."))

        val date = documentDate(text, today) ?: today.also { warnings += tr("Datum ni bil prepoznan, nastavljen je današnji.") }
        val km = odometer(text)
        if (km == null) warnings += tr("Stanje kilometrov ni bilo prepoznano.")

        val recommendations = mutableListOf<String>()
        val items = linkedMapOf<Category, ServiceItem>()
        var nextDate: LocalDate? = null
        var nextKm: Int? = null
        for ((i, raw) in lines.withIndex()) {
            val line = raw.trim()
            val lower = line.lowercase()
            if (NEXT_SERVICE.containsMatchIn(lower)) {
                val window = line + " " + lines.getOrElse(i + 1) { "" }
                nextDate = findDates(window).firstOrNull { it.isAfter(date) }
                nextKm = kmIn(window)
                continue
            }
            if (RECOMMEND.containsMatchIn(lower)) {
                recommendations += line.take(160)
                continue
            }
            val category = categoryOf(lower, date) ?: continue
            if (category in items) continue // one item per kind of work
            items[category] = ServiceItem(
                category = category,
                description = line.take(100),
                partNumber = partNumber(line).orEmpty(),
                cost = amounts(line).lastOrNull(),
                position = when (category) {
                    Category.BRAKES_FRONT -> tr("spredaj")
                    Category.BRAKES_REAR -> tr("zadaj")
                    else -> ""
                },
            )
        }
        if (items.isEmpty()) warnings += tr("Na dokumentu ni bilo prepoznanih znanih del. Dodajte jih ročno.")

        return ScanResult(
            record = ServiceRecord(
                vehicleId = vehicleId,
                date = date,
                km = km,
                workshop = workshop(lines).orEmpty(),
                documentNumber = documentNumber(text).orEmpty(),
                totalCost = total(lines),
                items = items.values.toList(),
                recommendations = recommendations,
                nextServiceDate = nextDate,
                nextServiceKm = nextKm,
                notes = "",
                scanned = true,
            ),
            documentType = if (items.isEmpty() && km == null) "other" else "invoice",
            vin = findVin(text).orEmpty(),
            plate = "",
            confidence = "low",
            warnings = warnings,
        )
    }

    /** Keyword rules in Slovenian, German and English. Order matters: specific before generic. */
    fun categoryOf(lower: String, date: LocalDate? = null): Category? {
        fun has(vararg words: String) = words.any { lower.contains(it) }
        return when {
            has("grelna sveč", "grelne sveč", "glühkerze", "gluhkerze", "glow plug") -> Category.GLOW_PLUGS
            has("vžigaln", "vzigaln", "svečk", "sveck", "zündkerze", "zundkerze", "spark plug") -> Category.SPARK_PLUGS
            has("zobati jermen", "zobni jermen", "jermen razvod", "komplet razvod", "veriga razvod", "zahnriemen", "steuerkette", "timing belt", "timing chain") -> Category.TIMING_BELT
            has("klinast", "rebrast", "jermen alternator", "pomožni jermen", "keilrippen", "poly-v", "drive belt") -> Category.AUX_BELT
            has("zračni filter", "zracni filter", "filter zraka", "luftfilter", "air filter") -> Category.AIR_FILTER
            has("filter kabin", "kabinski filter", "potniškega prostora", "cvetni prah", "pollen", "innenraum", "cabin filter", "klima filter") -> Category.CABIN_FILTER
            has("filter goriva", "gorivni filter", "filter dizl", "kraftstofffilter", "dieselfilter", "fuel filter") -> Category.FUEL_FILTER
            has("olje menjalnik", "menjalniško olje", "menjalnisko olje", "getriebeöl", "getriebeol", "atf", "dsg olje", "gearbox oil", "transmission fluid") -> Category.GEARBOX_OIL
            has("oljni filter", "filter olja", "ölfilter", "olfilter", "oil filter", "motorno olje", "motorolje", "motoröl", "motorol", "menjava olja", "engine oil") ||
                Regex("\\b(0|5|10|15)\\s?w\\s?-?\\s?(20|30|40|50)\\b").containsMatchIn(lower) -> Category.OIL
            has("zavorna tekočin", "zavorne tekočin", "zavorna tekocin", "bremsflüssigkeit", "bremsflussigkeit", "brake fluid", "dot 4", "dot4") -> Category.BRAKE_FLUID
            has("zavorn", "bremsbel", "bremsschei", "brake pad", "brake disc", "ploščic", "ploscic") ->
                if (has("zad", "hint", "rear", "zadnj")) Category.BRAKES_REAR else Category.BRAKES_FRONT
            has("hladilna tekočin", "hladilne tekočin", "hladilna tekocin", "antifriz", "kühlmittel", "kuhlmittel", "coolant") -> Category.COOLANT
            has("klima", "klimaanlage", "r1234", "r134", "a/c", "air condition") -> Category.AC_SERVICE
            has("akumulator", "batterie", "battery") -> Category.BATTERY
            has("metlic", "brisal", "wischer", "wiper") -> Category.WIPERS
            has("geometrij", "achsvermessung", "spureinstellung", "wheel alignment") -> Category.ALIGNMENT
            has("zimsk", "winterreifen", "winter tyre", "winter tire") && has("pnevmat", "gum", "reifen", "tyre", "tire", "menjav", "montaž") -> Category.TYRES_WINTER
            has("letn", "sommerreifen", "summer tyre", "summer tire") && has("pnevmat", "gum", "reifen", "tyre", "tire") -> Category.TYRES_SUMMER
            Regex("\\b\\d{3}/\\d{2}\\s?z?r\\s?\\d{2}\\b").containsMatchIn(lower) || has("nova pnevmatik", "nove pnevmatik", "neue reifen", "new tyre", "new tire") -> Category.TYRES_NEW
            has("menjava pnevmatik", "montaža pnevmatik", "montaza pnevmatik", "menjava gum", "reifenwechsel", "tyre change") -> seasonFor(date)
            has("amortizer", "blažilnik", "blazilnik", "vzmet", "stoßdämpfer", "stossdampfer", "shock absorber", "homokinet", "silent", "ležaj kolesa", "lezaj kolesa") -> Category.SUSPENSION
            has("izpuh", "katalizator", "dpf", "filter trdih delcev", "auspuff", "exhaust") -> Category.EXHAUST
            has("tehnični pregled", "tehnicni pregled", "hauptuntersuchung", "tüv", "roadworthiness") -> Category.INSPECTION
            has("redni servis", "mali servis", "veliki servis", "servisni pregled", "inšpekcij", "inspekcij", "inspektion", "longlife", "service package") -> Category.SERVICE
            else -> null
        }
    }

    private fun seasonFor(date: LocalDate?): Category = when (date?.monthValue) {
        9, 10, 11, 12, 1 -> Category.TYRES_WINTER
        2, 3, 4, 5, 6 -> Category.TYRES_SUMMER
        else -> Category.TYRES_NEW
    }

    // --- Field helpers ----------------------------------------------------------------

    private val NEXT_SERVICE = Regex("naslednj\\w* (servis|pregled|menjav)|nächste\\w* (inspektion|service|wartung)|next service")
    private val RECOMMEND = Regex("priporoč|priporoc|svetujemo|potrebn\\w* (je )?(menjav|zamenjav)|empfehl|recommend")

    private fun lines(text: String) = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Value of a registration-certificate field such as "D.1": the text after the code on the same
     * line, or the next line when the code stands alone.
     */
    fun field(lines: List<String>, code: String): String? {
        val sameLine = Regex("^\\(?$code\\)?[.:]?\\s+(.{1,60})$", setOf(RegexOption.IGNORE_CASE))
        val alone = Regex("^\\(?$code\\)?[.:]?$", setOf(RegexOption.IGNORE_CASE))
        for ((i, line) in lines.withIndex()) {
            sameLine.find(line)?.let { return it.groupValues[1].trim() }
            if (alone.matches(line)) lines.getOrNull(i + 1)?.let { return it.trim() }
        }
        return null
    }

    fun findDates(text: String): List<LocalDate> =
        Regex("(?<!\\d)(\\d{1,2})\\s?[./-]\\s?(\\d{1,2})\\s?[./-]\\s?(\\d{4}|\\d{2})(?!\\d)").findAll(text).mapNotNull { m ->
            val (d, mo, y) = m.destructured
            val year = if (y.length == 2) 2000 + y.toInt() else y.toInt()
            runCatching { LocalDate.of(year, mo.toInt(), d.toInt()) }.getOrNull()?.takeIf { it.year in 1950..2100 }
        }.toList()

    /** Date next to a "datum"/"date" label, else the first plausible date that is not in the future. */
    fun documentDate(text: String, today: LocalDate): LocalDate? {
        Regex("(?iu)(datum|date)[^\\n0-9]{0,25}([0-9][0-9 ./-]{6,12}[0-9])").findAll(text).forEach { m ->
            findDates(m.groupValues[2]).firstOrNull { !it.isAfter(today) }?.let { return it }
        }
        return findDates(text).firstOrNull { !it.isAfter(today) && it.year >= 1990 }
    }

    /** Odometer reading: a labelled value first ("stanje km", "Kilometerstand"), else any "123.456 km". */
    fun odometer(text: String): Int? {
        val labelled = Regex(
            "(?iu)(stanje\\s*(števca|stevca|km)?|prevoženi\\s*km|prevozeni\\s*km|kilometrina|kilometerstand|km[- ]?stand|odometer|mileage|kilometri)[^0-9\\n]{0,15}(\\d{1,3}(?:[. ]\\d{3})+|\\d{3,7})",
        )
        labelled.find(text)?.let { m -> plausibleKm(m.groupValues[3])?.let { return it } }
        return kmIn(text)
    }

    private fun kmIn(text: String): Int? =
        Regex("(?iu)(\\d{1,3}(?:[. ]\\d{3})+|\\d{3,7})\\s?km\\b").findAll(text)
            .mapNotNull { plausibleKm(it.groupValues[1]) }.maxOrNull()

    private fun plausibleKm(raw: String): Int? = raw.filter { it.isDigit() }.toIntOrNull()?.takeIf { it in 100..1_500_000 }

    /** Money amounts on a line: "1.234,56", "89,90", "89.90". */
    fun amounts(line: String): List<Double> =
        Regex("(?<![\\d.,])(\\d{1,3}(?:\\.\\d{3})+,\\d{2}|\\d+,\\d{2}|\\d+\\.\\d{2})(?![\\d])").findAll(line).mapNotNull { m ->
            val s = m.value
            (if (',' in s) s.replace(".", "").replace(',', '.') else s).toDoubleOrNull()
        }.toList()

    private fun total(lines: List<String>): Double? {
        val priority = listOf("za plačilo", "za placilo", "skupaj za", "gesamtbetrag", "zu zahlen", "total due", "skupaj", "gesamt", "total", "znesek")
        for (label in priority) {
            for ((i, line) in lines.withIndex()) {
                if (!line.lowercase().contains(label)) continue
                (amounts(line).lastOrNull() ?: amounts(lines.getOrElse(i + 1) { "" }).firstOrNull())?.let { return it }
            }
        }
        return null
    }

    private fun documentNumber(text: String): String? =
        Regex("(?iu)(račun|racun|delovni nalog|nalog|invoice|rechnung)\\s*(št\\.?|st\\.?|nr\\.?|no\\.?|#)?\\s*[:.]?\\s*([A-Z0-9][A-Z0-9/\\-]{2,20})")
            .find(text)?.groupValues?.get(3)?.takeIf { it.any(Char::isDigit) }

    /** First line that looks like a company name (d.o.o., s.p., GmbH ...). */
    private fun workshop(lines: List<String>): String? =
        lines.take(15).firstOrNull { Regex("(?iu)\\b(d\\.?\\s?o\\.?\\s?o|s\\.?\\s?p\\.|d\\.?\\s?d\\.|gmbh|servis|avtohiša|avtohisa|vulkanizer)").containsMatchIn(it) }
            ?.take(80)

    private fun partNumber(line: String): String? =
        Regex("\\b([A-Z]{1,4}[ -]?\\d{2,}[A-Z0-9/ -]{0,10}|\\d{2,}[A-Z]{1,3}\\d{2,})\\b").find(line)?.value?.trim()
            ?.takeIf { it.length in 4..20 && !Regex("^\\d+([.,]\\d+)?$").matches(it) }

    private fun firstInt(s: String): Int? = Regex("\\d{2,5}").find(s.replace(".", "").replace(" ", ""))?.value?.toIntOrNull()

    private fun fuelOf(s: String): String {
        val l = s.lowercase()
        return when {
            "diz" in l || "diesel" in l -> "dizel"
            "benc" in l || "petrol" in l || "benzin" in l -> "bencin"
            "elek" in l -> "elektrika"
            "hib" in l || "hyb" in l -> "hibrid"
            "lpg" in l || "plin" in l -> "LPG"
            else -> s.trim()
        }
    }

    private fun cleanValue(s: String) = s.trim().trim('(', ')', ':', '.').trim()

    private fun looksLikePlate(s: String) = s.length in 5..12 && s.any(Char::isDigit) && s.any(Char::isLetter)

    private fun String.titleCaseWords(): String =
        split(' ').joinToString(" ") { w ->
            if (w.length <= 3 && w.all { it.isUpperCase() || it.isDigit() }) w // BMW, VW, KIA, i30
            else w.lowercase().replaceFirstChar { it.uppercase() }
        }
}
