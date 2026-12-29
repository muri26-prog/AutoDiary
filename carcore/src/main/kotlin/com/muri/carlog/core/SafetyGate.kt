@file:UseSerializers(LocalDateSerializer::class)

package com.muri.carlog.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicInteger

/** One "Motor vehicles" alert of the EU Safety Gate (the Commission's rapid alert system). */
@Serializable
data class GateAlert(
    val id: String,
    val date: LocalDate? = null,
    val product: String = "",
    val brand: String = "",
    val name: String = "",
    val typeApproval: String = "",
    val risk: String = "",
    val danger: String = "",
    val measures: String = "",
    val recallUrl: String = "",
    val url: String = "",
    val production: String = "",
    val description: String = "",
)

/** Weekly reports already read, kept on the phone so later checks only fetch new weeks. */
@Serializable
data class GateCache(
    val reports: Set<Long> = emptySet(),
    val alerts: List<GateAlert> = emptyList(),
    val updated: LocalDate? = null,
) {
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun decode(text: String?): GateCache =
            text?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() } ?: GateCache()
    }
}

data class GateReport(val year: Int, val week: Int, val id: Long)

data class GateResult(val recalls: List<Recall>, val notes: List<String>, val cache: GateCache)

/**
 * EU Safety Gate: recalls of cars sold in the EU/EEA, notified by national authorities (KBA,
 * DGEC ...), free and without a key. Its search is closed to apps, so the app downloads the weekly
 * reports filtered to motor vehicles (a few KB each) and matches them on the phone: by type approval
 * (registration field K) when known, else by make, model and production period.
 */
object SafetyGate {
    const val SOURCE = "EU Safety Gate"
    private const val BASE = "https://ec.europa.eu/safety-gate-alerts/api/download/weeklyReport"
    private const val LIST_URL = "$BASE/list/xml/en"

    fun reportUrl(id: Long) =
        "$BASE/detail/xml/$id?language=en&search=WEB_REPORT%7C:%7C$id,PRODUCT_CATEGORY%7C:%7CMOTOR_VEHICLES,"

    /** Reads new weekly reports since [fromYear] into the cache, then matches the vehicle. */
    suspend fun check(
        vehicle: Vehicle,
        cache: GateCache,
        today: LocalDate,
        progress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): GateResult {
        val year = vehicle.year ?: vehicle.firstRegistration?.year
        val notes = mutableListOf<String>()
        val updated = runCatching { sync(cache, ((year ?: 2015) - 1).coerceAtLeast(2005), today, progress) }
            .onFailure { notes += tr("EU Safety Gate ni dosegljiv: {0}", it.message ?: tr("napaka omrežja")) }
            .getOrDefault(cache)
        val hits = updated.alerts.mapNotNull { a -> matchReason(a, vehicle)?.let { a to it } }
            .distinctBy { it.first.id }
            .sortedByDescending { it.first.date ?: LocalDate.MIN }
        val recalls = hits.map { (a, why) -> toRecall(a, why) }
        if (updated.alerts.isNotEmpty()) {
            val brandCount = updated.alerts.count { sameBrand(it.brand, vehicle.make) }
            notes += tr("EU Safety Gate (Evropska komisija): {0} odpoklicev za {1}.", recalls.size, vehicle.title) + " " +
                tr("Pregledanih {0} evropskih opozoril za vozila, od tega {1} za znamko {2}.", updated.alerts.size, brandCount, vehicle.make) +
                if (recalls.isEmpty() && brandCount > 0) " " + tr("Nobeno ne navaja tega modela in letnika.") else ""
        }
        return GateResult(recalls, notes, updated)
    }

    suspend fun sync(
        cache: GateCache,
        fromYear: Int,
        today: LocalDate,
        progress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): GateCache = withContext(Dispatchers.IO) {
        val list = parseList(Http.get(LIST_URL, "application/xml") ?: error(tr("seznam poročil ni na voljo")))
        if (list.isEmpty()) error(tr("seznam poročil je prazen"))
        // The two newest weeks may still get addenda, so they are read again.
        val newest = list.sortedByDescending { it.id }.take(2).map { it.id }.toSet()
        val todo = list.filter { it.year >= fromYear && (it.id !in cache.reports || it.id in newest) }
        val done = AtomicInteger()
        val gate = Semaphore(6)
        val fetched = coroutineScope {
            todo.map { r ->
                async {
                    gate.withPermit {
                        val alerts = runCatching { Http.get(reportUrl(r.id), "application/xml")?.let(::parseReport) }.getOrNull()
                        progress(done.incrementAndGet(), todo.size)
                        alerts?.let { r.id to it }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        val alerts = (fetched.flatMap { it.second } + cache.alerts).distinctBy { it.id }
        GateCache(cache.reports + fetched.map { it.first }, alerts, today)
    }

    // --- Parsing ---------------------------------------------------------------------

    fun parseList(xml: String): List<GateReport> =
        Regex("<reference>\\s*Report-(\\d{4})-0*(\\d+)\\s*</reference>.*?/detail/xml/(\\d+)", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml).map { GateReport(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toLong()) }
            .distinctBy { it.id }.toList()

    fun parseReport(xml: String): List<GateAlert> =
        Regex("<notifications\\b.*?</notifications>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
            val n = m.value
            val category = tag(n, "category")
            if (category.isNotBlank() && !category.contains("vehicle", true)) return@mapNotNull null
            val id = tag(n, "caseNumber").ifBlank { tag(n, "reference") }
            if (id.isBlank()) return@mapNotNull null
            GateAlert(
                id = id,
                date = runCatching { LocalDate.parse(tag(n, "publicationDate"), DMY) }.getOrNull(),
                product = tag(n, "product"),
                brand = tag(n, "brand"),
                name = tag(n, "name"),
                typeApproval = tag(n, "type_numberOfModel"),
                risk = tag(n, "riskType"),
                danger = tag(n, "danger"),
                measures = tag(n, "measures"),
                recallUrl = tag(n, "URLrecall"),
                url = tag(n, "reference"),
                production = tag(n, "productionDates"),
                description = tag(n, "description"),
            )
        }.toList()

    private val DMY = DateTimeFormatter.ofPattern("dd-MM-yyyy")

    private fun tag(xml: String, name: String): String {
        val m = Regex("<$name(?:\\s[^>]*)?>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(xml) ?: return ""
        return m.groupValues[1].replace("<![CDATA[", "").replace("]]>", "")
            .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
            .replace(Regex("\\s+"), " ").trim()
    }

    // --- Matching --------------------------------------------------------------------

    /** Why the alert concerns this vehicle, or null when it does not. */
    fun matchReason(a: GateAlert, v: Vehicle): String? {
        val approval = v.profile?.specs?.firstOrNull { it.label.contains("(K)") || it.label.contains("homolog", true) }?.value
        val base = approval?.let(::approvalBase)?.takeIf { it.count { c -> c == '*' } >= 2 }
        if (base != null && a.typeApproval.split(',', ';', ' ').map(::approvalBase).any { it == base }) {
            return tr("Številka homologacije {0} se ujema s prometnim dovoljenjem (polje K).", base)
        }
        if (!sameBrand(a.brand, v.make)) return null
        val model = modelPattern(v.model) ?: return null
        val text = plain("${a.name} ${a.typeApproval} ${a.description} ${a.product}").uppercase()
        if (!model.containsMatchIn(text)) return null
        val year = v.year ?: v.firstRegistration?.year
        val range = productionYears(a.production)
        if (year != null && range != null && year !in (range.first - 1)..(range.last + 1)) return null
        if (year != null && range == null && (a.date?.year ?: 9999) < year - 1) return null
        return buildString {
            append(tr("Znamka in model se ujemata"))
            if (range != null) append(", ").append(tr("izdelava {0}–{1}", range.first, range.last)) else append("; ").append(tr("obdobje izdelave ni navedeno"))
            append(". ").append(tr("Ali velja za vaše vozilo, potrdi servis po VIN."))
        }
    }

    fun sameBrand(alertBrand: String, make: String): Boolean {
        val m = brandKey(make).takeIf { it.length >= 2 } ?: return false
        return alertBrand.split(',', '/', '&', ';').map(::brandKey).any { b ->
            b.isNotBlank() && (b == m || (b.length >= 3 && m.length >= 3 && (b.startsWith(m) || m.startsWith(b))))
        }
    }

    private fun brandKey(s: String): String {
        val p = plain(s.substringBefore(" (")).lowercase()
            .replace(Regex("\\b(ag|gmbh|s\\.?a\\.?|ltd|inc|motor company|motors?|automobiles?|cars|werke|group|deutschland)\\b"), "")
            .replace(Regex("[^a-z0-9]"), "")
        return when (p) {
            "vw", "volkswagenpkw", "volkswagennutzfahrzeuge" -> "volkswagen"
            "mercedesbenz", "mercedes", "mercedesamg" -> "mercedes"
            "bmwmotorrad" -> "bmwmotorrad"
            "seatcupra", "cupra" -> "cupra"
            else -> p
        }
    }

    /** "Focus Karavan" -> FOCUS, "Golf VII" -> GOLF, "C-razred (204)" -> C-CLASS or C-KLASSE. */
    fun modelPattern(model: String): Regex? {
        val clean = plain(model.substringBefore('(')).uppercase()
        Regex("^([A-Z]{1,3})-?RAZRED").find(clean.trim())?.let { m ->
            val c = m.groupValues[1]
            return Regex("(?<![A-Z0-9])$c[ -]?(CLASS|KLASSE|CLASSE)(?![A-Z])|(?<![A-Z0-9])$c ?\\d{3}")
        }
        val words = clean.split(Regex("[\\s/]+")).filter { it.isNotBlank() && it !in GENERIC && !it.matches(ROMAN) && !it.matches(Regex("MK\\d+")) }
        val first = words.firstOrNull() ?: return null
        Regex("^SERIJA$|^SERIES$|^SERIE$").find(first)?.let {
            val n = words.getOrNull(1) ?: return null
            // Also BMW's own lists such as "1, 2, 3, 4, 5, X1".
            return Regex("(?<![A-Z0-9])($n ?(SERIES|ER|SERIE)|(SERIES|SERIE) ?$n)(?![A-Z0-9])|(^|[,;/] )$n(?= ?[,;/] )")
        }
        if (first.length < 2) return null
        return Regex("(?<![A-Z0-9])${Regex.escape(first)}(?![A-Z0-9])")
    }

    private val GENERIC = setOf(
        "KARAVAN", "VARIANT", "COMBI", "KOMBI", "SPORTWAGEN", "LIMUZINA", "LIMOUSINE", "HATCHBACK", "SEDAN", "COUPE",
        "CABRIO", "KABRIOLET", "AVANT", "TOURING", "ESTATE", "SW", "SPORTBACK", "GRANDTOUR", "NOVI", "NEW",
    )
    private val ROMAN = Regex("^(I|II|III|IV|V|VI|VII|VIII|IX|X)$")

    /** Production years named by the campaign ("04.10.2016 - 23.01.2025", "from 01/2018 to 05/2019"). */
    fun productionYears(text: String): IntRange? {
        val years = Regex("(?<!\\d)(19[89]\\d|20[0-4]\\d)(?!\\d)").findAll(text).map { it.value.toInt() }.toList()
        if (years.isEmpty()) return null
        return years.min()..years.max()
    }

    /** "e1*2007/46*0123*05" -> "E1*2007/46*0123": the extension changes with every revision. */
    fun approvalBase(raw: String): String {
        val parts = raw.uppercase().replace(" ", "").trim('*', '.').split('*').filter { it.isNotBlank() }
        return if (parts.size >= 3) parts.take(3).joinToString("*") else parts.joinToString("*")
    }

    fun toRecall(a: GateAlert, reason: String): Recall = Recall(
        id = a.id,
        date = a.date,
        component = riskName(a.risk),
        summary = a.danger.substringBefore(" The product does not comply").trim(),
        consequence = "",
        remedy = measuresText(a.measures),
        source = SOURCE,
        url = a.url,
        affected = listOfNotNull(
            listOf(a.brand, a.name).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null },
            a.production.ifBlank { null }?.let { tr("izdelano {0}", it) },
            a.typeApproval.ifBlank { null }?.let { tr("homologacija/tip: {0}", it) },
        ).joinToString(" · "),
        match = reason,
        manufacturerUrl = a.recallUrl.takeIf { it.startsWith("http") }.orEmpty(),
    )

    private fun riskName(raw: String): String = raw.split(',').joinToString(", ") {
        when (it.trim().lowercase()) {
            "injuries" -> tr("Nevarnost poškodb")
            "fire" -> tr("Nevarnost požara")
            "burns" -> tr("Opekline")
            "electric shock" -> tr("Električni udar")
            "environment" -> tr("Okolje")
            "chemical" -> tr("Kemična nevarnost")
            "damage to sight" -> tr("Poškodbe vida")
            "cuts" -> tr("Ureznine")
            else -> it.trim()
        }
    }.ifBlank { tr("Odpoklic") }

    /** "Type of economic operator ...: ManufacturerCategory of measure(s): Recall ...Date of entry into force: 19/10/2026". */
    fun measuresText(raw: String): String {
        if (raw.isBlank()) return ""
        val who = Regex("operator taking notified measure\\(s\\):\\s*(.*?)(?=Category of measure|$)").find(raw)?.groupValues?.get(1)?.trim()
        val what = Regex("Category of measure\\(s\\):\\s*(.*?)(?=Date of entry|$)").find(raw)?.groupValues?.get(1)?.trim()
        val date = Regex("Date of entry into force:\\s*([\\d/]+)").find(raw)?.groupValues?.get(1)
        if (who == null && what == null) return raw
        val whoSi = when (who?.lowercase()) {
            "manufacturer" -> tr("proizvajalec")
            "importer" -> tr("uvoznik")
            "distributor" -> tr("distributer")
            "authorised representative" -> tr("pooblaščeni zastopnik")
            else -> who
        }
        val whatSi = what?.replace("Recall of the product from end users", tr("odpoklic vozil pri lastnikih"))
            ?.replace("Withdrawal of the product from the market", tr("umik s trga"))
            ?.replace("Ban on the marketing of the product and any accompanying measures", tr("prepoved prodaje"))
        return listOfNotNull(
            whatSi?.replaceFirstChar { it.uppercase() },
            whoSi?.let { tr("izvaja: {0}", it) },
            date?.let { tr("od {0}", it) },
        ).joinToString(", ") + "."
    }

    private fun plain(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
}
