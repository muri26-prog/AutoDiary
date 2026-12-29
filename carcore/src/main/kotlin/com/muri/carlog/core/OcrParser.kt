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
        val lines = joinWrittenWork(lines(text))
        val warnings = mutableListOf(tr("Prebrano brez AI: razvrstitev del, cene in priporočila so približni. Preverite vse."))

        val date = documentDate(text, today) ?: today.also { warnings += tr("Datum ni bil prepoznan, nastavljen je današnji.") }
        val km = odometer(text)
        if (km == null) warnings += tr("Stanje kilometrov ni bilo prepoznano.")

        val recommendations = mutableListOf<String>()
        val items = mutableListOf<ServiceItem>()
        var nextDate: LocalDate? = null
        var nextKm: Int? = null
        var lastWasItem = false
        for ((i, raw) in lines.withIndex()) {
            val line = raw.trim()
            val lower = line.lowercase()
            if (NEXT_SERVICE.containsMatchIn(lower)) {
                val window = line + " " + lines.getOrElse(i + 1) { "" }
                nextDate = findDates(window).firstOrNull { it.isAfter(date) }
                nextKm = kmIn(window)
                lastWasItem = false
                continue
            }
            if (RECOMMEND.containsMatchIn(lower)) {
                recommendations += line.take(160)
                lastWasItem = false
                continue
            }
            if (isSummaryLine(lower)) { lastWasItem = false; continue }
            val item = lineItem(line, date) ?: handwrittenWork(line)
            if (item != null) {
                if (items.size < 60) items += item
                lastWasItem = true
                continue
            }
            // Lines under an item belong to it: its part number ("11177246"), the rest of a long
            // description ("VODE"), a brand ("S-MAX"), and its second row of prices and discount.
            if (lastWasItem && items.isNotEmpty()) {
                val merged = continuation(items.last(), line)
                if (merged != null) {
                    items[items.lastIndex] = merged
                    continue
                }
            }
            lastWasItem = false
        }
        if (items.isEmpty()) warnings += tr("Na dokumentu ni bilo prepoznanih znanih del. Dodajte jih ročno.")
        val printedTotal = total(lines, items.mapNotNull { it.cost }.maxOrNull() ?: 0.0)
        val sum = items.mapNotNull { it.cost }.sum()
        // Work added by hand under the printed total ("DELO 20", then "180"): the hand-written amount
        // that equals all the items is the new total, and a later one below it (a rounded price) is what was paid.
        val written = writtenTotals(lines)
        val handWork = items.filter { it.writtenByHand }.sumOf { it.cost ?: 0.0 }
        val totalCost = if (printedTotal != null && handWork > 0) {
            // Printed total plus the work written by hand; a hand-written amount near that (rounded,
            // or a cash discount on the crossed-out sum) is what was actually paid.
            val expected = printedTotal + handWork
            val paid = written.lastOrNull { it in expected * 0.8..expected + 1.0 }
            (paid ?: expected).also {
                warnings += tr("Skupaj z ročno dopisanim delom: {0} (natisnjeno {1}). Preverite.", fmtNum(it, 2), fmtNum(printedTotal, 2))
            }
        } else printedTotal
        if (totalCost != null && items.count { it.cost != null } >= 2 && kotlin.math.abs(sum - totalCost) > 1.0 &&
            (handWork == 0.0 || kotlin.math.abs(sum - (printedTotal ?: 0.0) - handWork) > 1.0)) {
            warnings += tr("Vsota postavk ({0}) se ne ujema s skupnim zneskom ({1}). Preverite ročno dopisane ali prečrtane zneske.", fmtNum(sum, 2), fmtNum(totalCost, 2))
        }

        val cleaned = items.map { it.copy(writtenByHand = false) }
        return ScanResult(
            record = ServiceRecord(
                vehicleId = vehicleId,
                date = date,
                km = km,
                workshop = workshop(lines).orEmpty(),
                documentNumber = documentNumber(text).orEmpty(),
                totalCost = totalCost,
                items = cleaned,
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
            readBy = PHONE,
        )
    }

    /** [ScanResult.readBy] of a document read on the phone without AI. */
    const val PHONE = "phone"

    private val SUMMARY = Regex(
        "^[(\\[*\\s-]*(skupaj|za pla[cč]ilo|znesek|osnova|ddv|pdv|mwst|ust\\.|vat|iva|popust|rabat|od:|neto|netto|brutto|gesamt|summe|zu zahlen|total|subtotal|importe|base imponible|" +
            "datum|date|zapade|rok pla[cč]ila|valuta|f[aä]llig|[sš]tevilka|referenca|sklic|kraj|iban|trr|swift|bic|ra[cč]un [sš]t|id za ddv|dav[cč]na|mati[cč]na|tel|fax|e-?mail|www|" +
            "gotovina|kartica|pla[cč]ano|pla[cč]ilo|stran|page|seite)\\b",
    )

    /** Totals, VAT and header fields, which carry amounts but are not work done. */
    private fun isSummaryLine(lower: String): Boolean =
        SUMMARY.containsMatchIn(lower) || Regex("\\b(skupaj|za pla[cč]ilo|gesamtbetrag|total due|zu zahlen|ddv|mwst)\\b").containsMatchIn(lower)

    private val QUANTITY = Regex("(?iu)(?<=^|\\s)(\\d+(?:[.,]\\d+)?)\\s?(kom|kos|grt|gar|kpl|set|stk|st[uü]ck|pcs|pc|x|l|lit|ltr|h|ur|ure)\\b\\.?")

    /**
     * One row of an invoice table: description, quantity and the row's amount (the last money
     * column, usually the value after discount with VAT). Rows that name a known job get its
     * category; other parts are repairs, labour and consumables are "Drugo".
     */
    fun lineItem(line: String, date: LocalDate? = null): ServiceItem? {
        val lower = line.lowercase()
        val segments = line.replace(ROW_NUMBER, "").split(Regex("\\s{3,}|\\t")).map { it.trim() }.filter { it.isNotEmpty() }
        val first = segments.firstOrNull().orEmpty()
        var description = if (segments.size > 1 && first.count(Char::isLetter) >= 3) first else {
            val cut = listOfNotNull(QUANTITY.find(line)?.range?.first, moneyRanges(line).firstOrNull()?.first).minOrNull() ?: line.length
            line.substring(0, cut)
        }
        description = description.replace(ROW_NUMBER, "")
        description = description.trim().trimEnd(',', ';', ':', '-').trim().replace(Regex("\\s+"), " ")
        if (description.count(Char::isLetter) < 3) return null
        val rest = line.substring(minOf(line.length, line.indexOf(description.take(8)).coerceAtLeast(0) + description.length))
        val cost = moneyRanges(rest).lastOrNull()?.let { rest.substring(it) }?.let { amounts(it).firstOrNull() }
        val category = categoryOf(lower, date)
        if (cost == null && (category == null || line.length > 90)) return null
        val quantity = QUANTITY.find(rest)?.let { m ->
            val n = m.groupValues[1].replace(Regex("[.,]0+$"), "")
            "$n ${m.groupValues[2].lowercase()}"
        }.orEmpty()
        val folded = InsuranceCheck.fold(lower)
        return ServiceItem(
            category = category ?: when {
                LABOUR.containsMatchIn(folded) -> Category.LABOUR
                Regex("potrosn|drobni material|material|verbrauch|kleinteil|consumable|ekolog|odpad|taksa|gebuhr|fee").containsMatchIn(folded) -> Category.OTHER
                else -> Category.REPAIR
            },
            description = description.take(100),
            partNumber = partNumber(description).orEmpty(),
            quantity = quantity,
            cost = cost,
            position = when (category) {
                Category.BRAKES_FRONT -> tr("spredaj")
                Category.BRAKES_REAR -> tr("zadaj")
                else -> ""
            },
        )
    }

    /** "1.", "12)" in front of a row: the row number of the table. */
    private val ROW_NUMBER = Regex("^\\s*\\d{1,3}[.)]\\s+(?=\\p{L})")

    /** Labour: hours of work, "servisna ura", "delo", "Arbeitszeit", "mano de obra". */
    private val LABOUR = Regex("\\b(delo|dela|delovn\\w* ur\\w*|servisn\\w* ur\\w*|ur[ae]? dela|norma ur\\w*|storitev|storitve|montaz\\w*|arbeit\\w*|lohn|labou?r|mano de obra|work)\\b")

    /** A part number on its own: "11177246", "10339670/10086177", "1K0 698 451". */
    private val PART_ALONE = Regex("^(?=(?:[^\\d]*\\d){5})[A-Z0-9][A-Z0-9/.\\-]{4,40}(?: [A-Z0-9]{2,6}){0,3}$")

    /**
     * The item with [line] added when the line belongs to it, else null. The line's numbers are
     * its second row of prices ("82,5086   5,00 %") and are dropped; what is left is a part number,
     * the rest of the description, or a brand.
     */
    private fun continuation(item: ServiceItem, line: String): ServiceItem? {
        val segments = line.split(Regex("\\s{3,}|\\t")).map { it.trim() }.filter { it.isNotEmpty() }
        val numeric = Regex("^[-+(]?\\d[\\d.,]*\\s*(%|€|eur)?\\)?(\\s*\\(\\d+[.,]?\\d*\\s?%\\))?$", RegexOption.IGNORE_CASE)
        // A whole number of 5 or more digits is a part number, not a price ("11177246").
        val words = segments.filter { !numeric.matches(it) || Regex("^\\d{5,}$").matches(it) }
        if (words.isEmpty()) return item.takeIf { segments.isNotEmpty() }
        if (words.size > 2 || words.any { it.length > 40 }) return null
        var out = item
        for (w in words) {
            out = when {
                PART_ALONE.matches(w.uppercase()) && out.partNumber.isBlank() -> out.copy(partNumber = w)
                PART_ALONE.matches(w.uppercase()) -> out.copy(partNumber = "${out.partNumber}, $w".take(60))
                w.count(Char::isLetter) < 2 -> return null
                // A word on the row of prices continues the description; a word alone is a brand or detail.
                segments.size > words.size -> out.copy(description = "${out.description} $w".take(100))
                else -> out.copy(description = "${out.description} ($w)".take(100))
            }
        }
        return out
    }

    /** "DELO" and its hand-written amount read as two rows: one line again. */
    private fun joinWrittenWork(lines: List<String>): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            val next = lines.getOrNull(i + 1)
            if (next != null && Regex("(?iu)^(delo|dela|storitev|ura dela)\\s*(\\(\\s?\\d+[.,]?\\d*\\s?h\\s?\\))?$").matches(l.trim()) &&
                Regex("^\\d{1,4}(?:[.,]\\d{2})?\\s*(€|eur)?$", RegexOption.IGNORE_CASE).matches(next.trim())) {
                out += "$l   $next"; i += 2
            } else { out += l; i++ }
        }
        return out
    }

    /** Money amounts on a line, without percentages ("10,00 %") and VAT rates. */
    private fun moneyRanges(line: String): List<IntRange> =
        Regex("(?<![\\d.,])(\\d{1,3}(?:\\.\\d{3})+,\\d{2}|\\d+,\\d{2}|\\d+\\.\\d{2})(?![\\d])(?!\\s?%)").findAll(line).map { it.range }.toList()

    /** Keyword rules in Slovenian, German and English. Order matters: specific before generic. */
    fun categoryOf(lower: String, date: LocalDate? = null): Category? {
        fun has(vararg words: String) = words.any { lower.contains(it) }
        return when {
            has("grelna sveč", "grelne sveč", "glühkerze", "gluhkerze", "glow plug") -> Category.GLOW_PLUGS
            has("vžigaln", "vzigaln", "svečk", "sveck", "zündkerze", "zundkerze", "spark plug") -> Category.SPARK_PLUGS
            has("zobati jermen", "zobni jermen", "jermen zobat", "jermen zobni", "jermen razvod", "komplet razvod", "veriga razvod", "zahnriemen", "steuerkette", "timing belt", "timing chain") -> Category.TIMING_BELT
            has("klinast", "rebrast", "jermen alternator", "jermenica", "jermen mikro", "mikro jermen", "pomožni jermen", "keilrippen", "poly-v", "drive belt") -> Category.AUX_BELT
            has("zračni filter", "zracni filter", "filter zraka", "čistilec zraka", "cistilec zraka", "luftfilter", "air filter") -> Category.AIR_FILTER
            has("filter kabin", "kabinski filter", "čistilec kabine", "cistilec kabine", "filter notranj", "potniškega prostora", "cvetni prah", "pollen", "innenraum", "cabin filter", "klima filter") -> Category.CABIN_FILTER
            has("filter goriva", "gorivni filter", "čistilec goriva", "cistilec goriva", "filter dizl", "kraftstofffilter", "dieselfilter", "fuel filter") -> Category.FUEL_FILTER
            has("olje menjalnik", "olje za menjalnik", "olje za dsg", "olje za avtomat", "filter avtom", "filter menjalnik", "menjalniško olje", "menjalnisko olje", "getriebeöl", "getriebeol", "atf", "dsg olje", "gearbox oil", "transmission fluid") -> Category.GEARBOX_OIL
            has("oljni filter", "filter olja", "čistilec olja", "cistilec olja", "ölfilter", "olfilter", "oil filter", "motorno olje", "motorolje", "motoröl", "motorol", "menjava olja", "engine oil") ||
                Regex("\\b(0|5|10|15)\\s?w\\s?-?\\s?(20|30|40|50)\\b").containsMatchIn(lower) ||
                (has("olje", "oil", "öl") && Regex("\\b(0|5|10|15)\\s?-\\s?(20|30|40|50)\\b").containsMatchIn(lower)) -> Category.OIL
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
            has("amortizer", "blažilnik", "blazilnik", "vzmet", "vilic", "querlenker", "control arm", "spona", "končnik", "koncnik", "stabilizator", "uležaj", "ulezaj", "spurstange", "brazo de suspension", "amortiguador", "stoßdämpfer", "stossdampfer", "shock absorber", "homokinet", "silent", "ležaj kolesa", "lezaj kolesa") -> Category.SUSPENSION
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
        // Not followed by another separator and digit: "19.11.2025" is a date, not 19.11.
        Regex("(?<![\\d.,])(\\d{1,3}(?:\\.\\d{3})+,\\d{2}|\\d+,\\d{2}|\\d+\\.\\d{2})(?!\\d|[.,/-]\\d)").findAll(line).mapNotNull { m ->
            val s = m.value
            (if (',' in s) s.replace(".", "").replace(',', '.') else s).toDoubleOrNull()
        }.toList()

    private val LABOUR_WRITTEN = Regex("(?iu)^(delo|dela|storitev|storitve|montaža|montaza|ura dela|labou?r|arbeit|arbeitszeit|lohn|mano de obra)\\b([^\\d]{0,30}(\\(\\s?\\d+[.,]?\\d*\\s?h\\s?\\))?[^\\d]{0,10})(\\d{1,4}(?:[.,]\\d{2})?)\\s*(€|eur|,-)?$")

    /** Work written by hand without decimals or columns: "DELO   20", "delo (3h) 105,00". */
    private fun handwrittenWork(line: String): ServiceItem? {
        val m = LABOUR_WRITTEN.find(line.trim()) ?: return null
        val cost = m.groupValues[4].replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        val description = (m.groupValues[1] + m.groupValues[2]).replace(Regex("\\s+"), " ").trim()
        val hours = Regex("(\\d+[.,]?\\d*)\\s?h").find(m.groupValues[3])?.groupValues?.get(1)?.let { "$it h" }.orEmpty()
        return ServiceItem(category = Category.LABOUR, description = description, quantity = hours, cost = cost, writtenByHand = true)
    }

    /** Amounts alone on a line below the amount due, as written by hand ("180", "750 €"). */
    private fun writtenTotals(lines: List<String>): List<Double> {
        val due = lines.indexOfLast { Regex("(?iu)za pla[čc]ilo|zu zahlen|total due|a pagar|skupaj eur").containsMatchIn(it) }
        if (due < 0) return emptyList()
        return lines.drop(due + 1).mapNotNull { l ->
            Regex("^(\\d{1,5}(?:[.,]\\d{2})?)\\s*(€|eur|,-)?$", RegexOption.IGNORE_CASE).find(l.trim())?.groupValues?.get(1)
                ?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it >= 1 }
        }
    }

    /** A discount or tax amount inside a line: "(Popust 60,73)", "DDV 121,51", "Rabatt: 12,00". */
    private val NOT_TOTAL = Regex("(?iu)\\(?\\s*(popust|rabat\\w*|discount|descuento|ddv|mwst|ust\\.?|iva|vat|osnova|netto|base imponible)\\b[^\\d\\n]{0,20}\\d[\\d.,]*\\s*(%|€|eur)?\\s*\\)?")

    private fun moneyIn(line: String): List<Double> = amounts(NOT_TOTAL.replace(line, " "))

    /**
     * The amount due. Labels and values are often read as separate columns, so a label with no
     * amount on its own line or the next is not trusted; then the largest amount on the page is
     * taken, which on an invoice is the total. Discounts and tax lines never count.
     */
    private fun total(lines: List<String>, largestItem: Double): Double? {
        val due = listOf("za plačilo", "za placilo", "skupaj za", "gesamtbetrag", "zu zahlen", "total due", "amount due", "a pagar", "importe total")
        for (label in due) {
            for ((i, line) in lines.withIndex()) {
                if (!line.lowercase().contains(label)) continue
                (moneyIn(line).lastOrNull() ?: moneyIn(lines.getOrElse(i + 1) { "" }).firstOrNull())
                    ?.takeIf { it >= largestItem - 0.01 }?.let { return it }
            }
        }
        val labelled = listOf("skupaj", "gesamt", "total", "znesek").firstNotNullOfOrNull { label ->
            lines.withIndex().firstNotNullOfOrNull { (i, line) ->
                if (!line.lowercase().contains(label)) null
                else (moneyIn(line).lastOrNull() ?: moneyIn(lines.getOrElse(i + 1) { "" }).firstOrNull())?.takeIf { it >= largestItem - 0.01 }
            }
        }
        val largest = lines.flatMap(::moneyIn).maxOrNull()
        return listOfNotNull(labelled, largest).maxOrNull()?.takeIf { it > 0 }
    }

    private fun documentNumber(text: String): String? =
        Regex("(?iu)(?<!\\p{L})(račun|racun|delovni nalog|nalog|invoice|rechnung|factura)[ \\t]*(št\\.?|st\\.?|nr\\.?|no\\.?|#)?[ \\t]*[:.]?[ \\t]*([A-Z0-9][A-Z0-9/\\-]{2,20})")
            .findAll(text).map { it.groupValues[3] }.firstOrNull { it.count(Char::isDigit) >= 2 }
            ?: Regex("(?imu)^[ \\t]*(številka|stevilka|št\\.|nummer|nr\\.|number|n[º°o]\\.?|n[uú]mero)[ \\t]*(računa|racuna|dokumenta|naloga)?[ \\t]*[:.]?[ \\t]*([A-Z0-9][A-Z0-9/\\-]{2,20})")
                .findAll(text).map { it.groupValues[3] }.firstOrNull { it.count(Char::isDigit) >= 3 }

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
