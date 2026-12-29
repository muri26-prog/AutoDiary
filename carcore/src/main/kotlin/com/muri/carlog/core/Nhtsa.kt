package com.muri.carlog.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

/** One owner complaint filed with NHTSA. */
data class Complaint(
    val id: String,
    val date: LocalDate?,
    val components: List<String>,
    val summary: String,
    val crash: Boolean,
    val fire: Boolean,
    /** Odometer at failure, read from the owner's text (converted from miles), when stated. */
    val km: Int?,
)

/** What the free US safety databases returned for one model. */
data class SafetyReport(
    val recalls: List<Recall>,
    val issues: List<KnownIssue>,
    val notes: List<String>,
    val complaintCount: Int,
)

/**
 * Free databases of the US road safety agency (NHTSA), no key or sign-up:
 * recalls by make/model/year, and owner complaints, which we group into the faults owners
 * report most often and the mileage at which they report them.
 *
 * Coverage is the US market. Models sold there (VW Golf/Passat/Tiguan, Audi, BMW, Mercedes,
 * Toyota, Honda, Hyundai, Kia, Ford, Volvo, Mazda ...) share most parts and many campaigns with
 * the EU versions; models never sold in the US (Škoda, Renault, Peugeot, Opel, Dacia ...) have no data.
 */
object NhtsaSafety {
    private const val BASE = "https://api.nhtsa.gov"

    suspend fun check(make: String, model: String, year: Int): SafetyReport = withContext(Dispatchers.IO) {
        val notes = mutableListOf<String>()
        val nhtsaMake = usMake(make)
        var usedModel = model
        var recalls = emptyList<Recall>()
        var complaints = emptyList<Complaint>()
        var reached = false
        for (candidate in modelCandidates(model)) {
            val r = runCatching { get("/recalls/recallsByVehicle", nhtsaMake, candidate, year) }
            val c = runCatching { get("/complaints/complaintsByVehicle", nhtsaMake, candidate, year) }
            if (r.isFailure && c.isFailure) {
                notes += tr("NHTSA ni dosegljiva: {0}", r.exceptionOrNull()?.message ?: tr("napaka omrežja"))
                break
            }
            reached = true
            recalls = r.getOrNull()?.let(::parseRecalls).orEmpty()
            complaints = c.getOrNull()?.let(::parseComplaints).orEmpty()
            usedModel = candidate
            if (recalls.isNotEmpty() || complaints.isNotEmpty()) break
        }
        if (reached) {
            if (recalls.isEmpty() && complaints.isEmpty()) {
                notes += tr("NHTSA (ZDA) nima podatkov za {0} {1} {2}. Model verjetno ni bil prodajan v ZDA ali ima tam drugo ime.", make, model, year)
            } else {
                notes += tr("NHTSA (ZDA), {0} {1} {2}: {3} odpoklicev, {4} pritožb lastnikov. Podatki so za ameriško različico; evropska ima lahko drug motor in druge akcije.", nhtsaMake, usedModel, year, recalls.size, complaints.size)
            }
        }
        SafetyReport(recalls, summarize(complaints), notes, complaints.size)
    }

    private fun get(path: String, make: String, model: String, year: Int): String {
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val url = URI("$BASE$path?make=${enc(make)}&model=${enc(model)}&modelYear=$year").toURL()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            // The API answers "no results" with 400 for unknown model names.
            if (code == 400 || code == 404) return "{}"
            if (code != 200) error("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    // --- Parsing ---------------------------------------------------------------------

    fun parseRecalls(text: String): List<Recall> = results(text).mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val id = o.s("NHTSACampaignNumber").ifBlank { o.s("campaignNumber") }
        val summary = o.s("Summary")
        if (id.isBlank() && summary.isBlank()) return@mapNotNull null
        Recall(
            id = id.ifBlank { o.s("Component").ifBlank { "Odpoklic" } },
            date = parseDate(o.s("ReportReceivedDate"), dayFirst = true),
            component = o.s("Component"),
            summary = summary,
            consequence = o.s("Consequence"),
            remedy = o.s("Remedy"),
            source = N("NHTSA (ZDA)"),
            url = if (id.isNotBlank()) "https://www.nhtsa.gov/recalls?nhtsaId=$id" else "",
        )
    }.distinctBy { it.id }.sortedByDescending { it.date ?: LocalDate.MIN }

    fun parseComplaints(text: String): List<Complaint> = results(text).mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val summary = o.s("summary")
        val comps = when (val c = o.get("components")) {
            is JsonArray -> c.mapNotNull { (it as? JsonPrimitive)?.content }
            // "FUEL SYSTEM, GASOLINE,ENGINE": a comma with a space belongs to the name.
            is JsonPrimitive -> c.content.split(Regex(",(?! )"))
            else -> emptyList()
        }.map { it.trim() }.filter { it.isNotBlank() && it != "null" }
        Complaint(
            id = o.s("odiNumber"),
            date = parseDate(o.s("dateOfIncident"), dayFirst = false) ?: parseDate(o.s("dateComplaintFiled"), dayFirst = false),
            components = comps,
            summary = summary,
            crash = o.s("crash").equals("true", true) || o.s("crash").equals("Y", true),
            fire = o.s("fire").equals("true", true) || o.s("fire").equals("Y", true),
            km = mileageKm(summary),
        )
    }.distinctBy { it.id.ifBlank { it.summary } }

    /** The `results` array; key casing differs between NHTSA endpoints. */
    private fun results(text: String): List<JsonElement> {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        if (root is JsonArray) return root
        val o = root as? JsonObject ?: return emptyList()
        return (o.entries.firstOrNull { it.key.equals("results", true) }?.value as? JsonArray).orEmpty()
    }

    /** Accepts ISO dates, "/Date(ms)/" and d/m/y or m/d/y (which one by [dayFirst] when ambiguous). */
    fun parseDate(raw: String, dayFirst: Boolean): LocalDate? {
        if (raw.isBlank()) return null
        Regex("""/Date\((-?\d+)""").find(raw)?.let { m ->
            return Instant.ofEpochMilli(m.groupValues[1].toLong()).atZone(ZoneOffset.UTC).toLocalDate()
        }
        Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(raw)?.let { m ->
            return runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
        }
        Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})""").find(raw)?.let { m ->
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toInt()
            val y = m.groupValues[3].toInt()
            val (day, month) = when {
                a > 12 -> a to b
                b > 12 -> b to a
                dayFirst -> a to b
                else -> b to a
            }
            return runCatching { LocalDate.of(y, month, day) }.getOrNull()
        }
        Regex("""^(\d{4})(\d{2})(\d{2})$""").find(raw)?.let { m ->
            return runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
        }
        return null
    }

    private val MILEAGE_STATED = Regex(
        """(?i)MILEAGE\s+(?:WAS|IS|OF|AT|:)?\s*(?:APPROXIMATELY|APPROX\.?|ABOUT|AROUND)?\s*(\d{1,3}(?:,\d{3})+|\d{3,6})""",
    )
    private val MILES = Regex("""(?i)(\d{1,3}(?:,\d{3})+|\d{3,6})\s*(?:MILES|MI\b)""")
    private val K_MILES = Regex("""(?i)\b(\d{1,3})\s?K\s*(?:MILES|MI\b)""")

    /**
     * Odometer at failure from an owner's text: "THE FAILURE MILEAGE WAS 45,000", "AT 62000 MILES",
     * "80K MILES". Short distances ("DROVE 5 MILES") are ignored. Returns km rounded to 1000.
     */
    fun mileageKm(text: String): Int? {
        fun num(s: String) = s.replace(",", "").toIntOrNull()
        val miles = MILEAGE_STATED.find(text)?.groupValues?.get(1)?.let(::num)
            ?: (MILES.findAll(text).mapNotNull { num(it.groupValues[1]) } +
                K_MILES.findAll(text).mapNotNull { num(it.groupValues[1])?.times(1000) })
                .filter { it in 500..400_000 }.maxOrNull()
        val valid = miles?.takeIf { it in 500..400_000 } ?: return null
        return ((valid * 1.609344) / 1000).roundToInt() * 1000
    }

    // --- Grouping complaints into known faults ------------------------------------------

    /** A recognisable fault in owner complaints: English search terms, Slovenian name. */
    private class Term(val title: String, val component: String, vararg words: String) {
        val regex = Regex("(?i)\\b(" + words.joinToString("|") + ")\\b")
    }

    private val TERMS = listOf(
        Term(N("Veriga ali jermen razvoda"), N("Motor"), "TIMING CHAIN", "TIMING BELT", "CHAIN TENSIONERS?", "CAM ?CHAIN"),
        Term(N("Vodna črpalka / termostat"), N("Hlajenje"), "WATER PUMP", "THERMOSTAT(?: HOUSING)?"),
        Term(N("Puščanje hladilne tekočine"), N("Hlajenje"), "COOLANT LEAKS?", "LEAKING COOLANT", "LOSING COOLANT", "COOLANT LOSS"),
        Term(N("Turbopuhalo"), N("Motor"), "TURBO(?:CHARGER)?", "WASTEGATE"),
        Term(N("Poraba olja"), N("Motor"), "OIL CONSUMPTION", "BURNING OIL", "CONSUMING OIL"),
        Term(N("Puščanje olja"), N("Motor"), "OIL LEAKS?", "LEAKING OIL"),
        Term(N("Vžigalne tuljave / svečke"), N("Motor"), "IGNITION COILS?", "COIL PACKS?", "SPARK PLUGS?"),
        Term(N("Vbrizgalne šobe"), N("Gorivo"), "INJECTORS?"),
        Term(N("Visokotlačna črpalka goriva"), N("Gorivo"), "HIGH PRESSURE FUEL PUMP", "HPFP", "FUEL PUMP"),
        Term(N("Ventil EGR"), N("Izpuh"), "EGR"),
        Term(N("Filter trdih delcev (DPF)"), N("Izpuh"), "DPF", "PARTICULATE FILTER"),
        Term(N("AdBlue / SCR"), N("Izpuh"), "ADBLUE", "DEF SYSTEM", "DEF HEATER", "DIESEL EXHAUST FLUID", "SCR"),
        Term(N("Katalizator / lambda sonda"), N("Izpuh"), "CATALYTIC CONVERTERS?", "O2 SENSORS?", "OXYGEN SENSORS?"),
        Term(N("Zaganjanje / ugašanje motorja"), N("Motor"), "STALL(?:ED|S|ING)?", "WILL NOT START", "WOULD NOT START", "NO START"),
        Term(N("Izguba moči (zasilni način)"), N("Motor"), "LIMP MODE", "LOSS OF POWER", "LOST POWER", "REDUCED POWER"),
        Term(N("Menjalnik DSG / mehatronika"), N("Menjalnik"), "DSG", "MECHATRONIC", "DUAL CLUTCH", "DCT"),
        Term(N("Avtomatski menjalnik"), N("Menjalnik"), "AUTOMATIC TRANSMISSION", "TRANSMISSION SLIP\\w*", "HARSH SHIFT\\w*", "SHIFTING HARD", "JERK\\w*"),
        Term(N("Sklopka / dvomasni vztrajnik"), N("Menjalnik"), "CLUTCH(?:ES)?", "FLYWHEEL"),
        Term(N("Akumulator / polnjenje"), N("Elektrika"), "BATTERY", "BATTERIES", "ALTERNATOR"),
        Term(N("Elektronika / opozorilne lučke"), N("Elektrika"), "WARNING LIGHTS?", "ELECTRICAL", "CHECK ENGINE"),
        Term(N("Infozabavni sistem / zaslon"), N("Elektrika"), "INFOTAINMENT", "TOUCH ?SCREEN", "RADIO", "BLUETOOTH"),
        Term(N("Vzvratna kamera"), N("Elektrika"), "REAR ?VIEW CAMERA", "BACKUP CAMERA", "BACK-UP CAMERA"),
        Term(N("Zavore"), N("Zavore"), "BRAKE PEDAL", "BRAKES? FAIL\\w*", "ABS", "BRAKE BOOSTER", "VACUUM PUMP"),
        Term(N("Električna ročna zavora"), N("Zavore"), "PARKING BRAKE", "EPB"),
        Term(N("Servo volan"), N("Krmiljenje"), "POWER STEERING", "STEERING ASSIST", "STEERING RACK"),
        Term(N("Podvozje / blažilniki"), N("Podvozje"), "SUSPENSION", "STRUTS?", "SHOCK ABSORBERS?", "CONTROL ARMS?", "COIL SPRINGS?"),
        Term(N("Pogonske gredi / ležaji"), N("Podvozje"), "WHEEL BEARINGS?", "CV JOINTS?", "DRIVE ?SHAFTS?", "AXLES?"),
        Term(N("Zračne blazine"), N("Varnost"), "AIR ?BAGS?"),
        Term(N("Varnostni pasovi"), N("Varnost"), "SEAT ?BELTS?"),
        Term(N("Sistem za preprečevanje trkov"), N("Varnost"), "FORWARD COLLISION", "AUTOMATIC EMERGENCY BRAK\\w*", "PHANTOM BRAK\\w*", "FRONT ASSIST"),
        Term(N("Klima naprava"), N("Udobje"), "AIR CONDITION\\w*", "A/C", "AC COMPRESSOR", "HVAC"),
        Term(N("Vdor vode / puščanje"), N("Karoserija"), "WATER LEAKS?", "SUNROOF", "WATER IN"),
        Term(N("Luči"), N("Elektrika"), "HEADLIGHTS?", "HEADLAMPS?", "TAIL ?LIGHTS?", "BULBS?"),
        Term(N("Ključavnice / vrata"), N("Karoserija"), "DOOR LOCKS?", "DOOR HANDLES?", "LATCH(?:ES)?", "KEY FOBS?"),
        Term(N("Brisalci / vidljivost"), N("Karoserija"), "WIPERS?", "WINDSHIELD"),
    )

    /** Owner complaints grouped by fault, with the typical km range (middle half of stated readings). */
    fun summarize(complaints: List<Complaint>): List<KnownIssue> {
        if (complaints.isEmpty()) return emptyList()
        val issues = TERMS.mapNotNull { term ->
            val hits = complaints.filter { term.regex.containsMatchIn(it.summary) }
            if (hits.size < 2) return@mapNotNull null
            val kms = hits.mapNotNull { it.km }.sorted()
            val crashes = hits.count { it.crash }
            val fires = hits.count { it.fire }
            KnownIssue(
                title = term.title,
                component = term.component,
                kmFrom = kms.takeIf { it.size >= 2 }?.let { percentile(it, 0.25) },
                kmTo = kms.takeIf { it.size >= 2 }?.let { percentile(it, 0.75) },
                reports = hits.size,
                severity = when {
                    fires > 0 || crashes > 0 -> N("visoka")
                    hits.size >= 10 -> N("srednja")
                    else -> N("nizka")
                },
                description = buildString {
                    append(tr("{0} pritožb lastnikov", hits.size))
                    if (kms.isNotEmpty()) append(", ").append(tr("km navedenih v {0}", kms.size))
                    if (crashes > 0) append(", ").append(tr("{0} s trkom", crashes))
                    if (fires > 0) append(", ").append(tr("{0} s požarom", fires))
                    append(".")
                    hits.maxByOrNull { it.summary.length.coerceAtMost(400) }?.summary?.let {
                        append(" ").append(tr("Primer:")).append(" \"").append(it.take(220).trim()).append(if (it.length > 220) "…\"" else "\"")
                    }
                },
                source = N("NHTSA pritožbe (ZDA)"),
                examples = examples(hits),
            )
        }
        // Components with many complaints that no term covers, so nothing big goes missing.
        val covered = issues.flatMap { i -> complaints.filter { c -> TERMS.first { it.title == i.title }.regex.containsMatchIn(c.summary) } }.toSet()
        val byComponent = complaints.filter { it !in covered }
            .flatMap { c -> c.components.map { componentName(it) to c } }
            .groupBy({ it.first }, { it.second })
            .filter { it.value.size >= 3 && it.key != "Drugo" }
            .map { (name, hits) ->
                val kms = hits.mapNotNull { it.km }.sorted()
                KnownIssue(
                    title = tr("{0} (druge težave)", tr(name)),
                    component = name,
                    kmFrom = kms.takeIf { it.size >= 2 }?.let { percentile(it, 0.25) },
                    kmTo = kms.takeIf { it.size >= 2 }?.let { percentile(it, 0.75) },
                    reports = hits.size,
                    severity = if (hits.any { it.crash || it.fire }) N("visoka") else N("nizka"),
                    description = tr("{0} pritožb lastnikov v skupini \"{1}\".", hits.size, tr(name)),
                    source = N("NHTSA pritožbe (ZDA)"),
                    examples = examples(hits),
                )
            }
        return (issues + byComponent).sortedByDescending { it.reports ?: 0 }
    }

    /** Up to four reports, first those with a mileage, then crashes and fires, then the longest. */
    private fun examples(hits: List<Complaint>): List<IssueExample> = hits
        .sortedWith(compareByDescending<Complaint> { it.km != null }.thenByDescending { it.crash || it.fire }.thenByDescending { it.summary.length.coerceAtMost(600) })
        .take(4)
        .map { c ->
            val t = c.summary.replace(Regex("\\s+"), " ").trim()
            IssueExample(
                text = if (t.length > 500) t.take(500).substringBeforeLast(' ') + " …" else t,
                km = c.km, date = c.date, crash = c.crash, fire = c.fire, id = c.id,
            )
        }

    private fun percentile(sorted: List<Int>, p: Double): Int {
        val index = ((sorted.size - 1) * p).roundToInt().coerceIn(0, sorted.size - 1)
        return (sorted[index] / 1000.0).roundToInt() * 1000
    }

    /** Slovenian name for an NHTSA component path such as "POWER TRAIN:AUTOMATIC TRANSMISSION". */
    fun componentName(raw: String): String {
        val top = raw.substringBefore(':').trim().uppercase()
        return COMPONENTS.entries.firstOrNull { top.startsWith(it.key) }?.value ?: top.lowercase().replaceFirstChar { it.uppercase() }
    }

    private val COMPONENTS = linkedMapOf(
        "ENGINE AND ENGINE COOLING" to N("Motor in hlajenje"), "ENGINE" to N("Motor"), "POWER TRAIN" to N("Pogon in menjalnik"),
        "ELECTRICAL" to N("Elektrika"), "AIR BAG" to N("Zračne blazine"), "STEERING" to N("Krmiljenje"),
        "SERVICE BRAKES" to N("Zavore"), "PARKING BRAKE" to N("Ročna zavora"), "SUSPENSION" to N("Podvozje"),
        "FUEL/PROPULSION" to N("Gorivni sistem"), "FUEL SYSTEM" to N("Gorivni sistem"), "HYBRID PROPULSION" to N("Hibridni pogon"),
        "EXTERIOR LIGHTING" to N("Zunanje luči"), "VISIBILITY" to N("Vidljivost"), "SEAT BELTS" to N("Varnostni pasovi"),
        "SEATS" to N("Sedeži"), "STRUCTURE" to N("Karoserija"), "WHEELS" to N("Platišča"), "TIRES" to N("Pnevmatike"),
        "VEHICLE SPEED CONTROL" to N("Tempomat"), "BACK OVER PREVENTION" to N("Vzvratna kamera"),
        "FORWARD COLLISION" to N("Preprečevanje trkov"), "LANE DEPARTURE" to N("Ohranjanje pasu"),
        "ELECTRONIC STABILITY" to N("ESP"), "LATCHES" to N("Ključavnice in vrata"), "EQUIPMENT" to N("Oprema"),
        "COMMUNICATION" to N("Komunikacija"), "UNKNOWN OR OTHER" to N("Drugo"),
    )

    // --- Names -------------------------------------------------------------------------

    /** Model names to try: the full name, then the first word ("Golf Variant" -> "Golf"). */
    fun modelCandidates(model: String): List<String> {
        val raw = model.substringBefore('(').trim().replace(Regex("\\s+"), " ")
        // Mercedes "C-razred" is "C-Class" in the US.
        Regex("^([A-Za-z]{1,3})-?razred", RegexOption.IGNORE_CASE).find(raw)?.let {
            val c = it.groupValues[1].uppercase()
            return listOf("$c-Class", "$c Class", c)
        }
        val words = raw.split(' ').filter { w ->
            w.isNotBlank() && w.uppercase() !in EU_BODY && !w.uppercase().matches(Regex("(I|II|III|IV|V|VI|VII|VIII|IX|X|MK\\d+)"))
        }
        val clean = words.joinToString(" ")
        return listOf(raw, clean, words.firstOrNull().orEmpty(), clean.replace(" ", "-"))
            .filter { it.isNotBlank() }.distinct()
    }

    /** Body names used in Europe that the US model names do not carry. */
    private val EU_BODY = setOf(
        "KARAVAN", "VARIANT", "COMBI", "KOMBI", "LIMUZINA", "HATCHBACK", "AVANT", "TOURING", "ESTATE", "SW",
        "GRANDTOUR", "SPORTBACK", "KABRIOLET", "NOVI",
    )

    /** NHTSA make names for makers we label differently. */
    fun usMake(make: String): String {
        val m = make.substringBefore(" (").trim()
        return when (m.lowercase()) {
            "mercedes", "mercedes benz" -> "Mercedes-Benz"
            "vw" -> "Volkswagen"
            "seat / cupra" -> "Seat"
            "citroën" -> "Citroen"
            "škoda" -> "Skoda"
            else -> m
        }
    }

    private fun JsonObject.s(key: String): String {
        val v = this[key] ?: entries.firstOrNull { it.key.equals(key, true) }?.value
        return (v as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim()?.takeIf { it != "null" }.orEmpty()
    }
}
