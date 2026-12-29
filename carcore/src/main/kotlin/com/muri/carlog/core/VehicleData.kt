package com.muri.carlog.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
import java.time.LocalDate

/** Minimal HTTP GET for the free JSON services. Returns null for "not found" answers. */
internal object Http {
    // Wikipedia asks API clients to identify themselves; nothing about the user is sent.
    private const val AGENT = "AvtoDnevnik/1.0 (Android app; car maintenance log)"

    fun get(url: String, accept: String = "application/json"): String? {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 25_000
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", AGENT)
        }
        try {
            val code = conn.responseCode
            if (code == 400 || code == 404) return null
            if (code != 200) error("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun enc(v: String): String = URLEncoder.encode(v, "UTF-8").replace("+", "%20")

    fun json(text: String?): JsonElement? = text?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() }
}

internal fun JsonObject.str(key: String): String {
    val v = this[key] ?: entries.firstOrNull { it.key.equals(key, true) }?.value
    return (v as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim()?.takeIf { it != "null" }.orEmpty()
}

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonElement?.results(): List<JsonObject> {
    val o = this as? JsonObject ?: return emptyList()
    return (o.entries.firstOrNull { it.key.equals("results", true) }?.value as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
}

/** US NHTSA crash-test ratings (5-star programme), free and without a key. */
object NhtsaRatings {
    private const val BASE = "https://api.nhtsa.gov/SafetyRatings"

    suspend fun lookup(make: String, model: String, year: Int): SafetyRating? = withContext(Dispatchers.IO) {
        for (candidate in NhtsaSafety.modelCandidates(model)) {
            val list = Http.json(Http.get("$BASE/modelyear/$year/make/${Http.enc(NhtsaSafety.usMake(make))}/model/${Http.enc(candidate)}"))
            val id = pickVehicle(list) ?: continue
            return@withContext parseRating(Http.get("$BASE/VehicleId/$id"))
        }
        null
    }

    /** The first rated variant; ratings of body and drive variants rarely differ by more than a star. */
    fun pickVehicle(list: JsonElement?): String? =
        list.results().map { it.str("VehicleId") }.firstOrNull { it.isNotBlank() }

    fun parseRating(text: String?): SafetyRating? {
        val r = Http.json(text).results().firstOrNull() ?: return null
        fun stars(key: String) = r.str(key).toIntOrNull()?.takeIf { it in 1..5 }
        val rating = SafetyRating(
            description = r.str("VehicleDescription"),
            overall = stars("OverallRating"),
            front = stars("OverallFrontCrashRating"),
            side = stars("OverallSideCrashRating"),
            rollover = stars("RolloverRating"),
            pictureUrl = r.str("VehiclePicture").takeIf { it.startsWith("http") }.orEmpty(),
        )
        return rating.takeIf { it.overall != null || it.front != null || it.side != null || it.rollover != null || it.pictureUrl.isNotBlank() }
    }
}

/** Description and picture of the model generation from Wikipedia, free and without a key. */
object WikiCar {
    data class Article(val title: String, val extract: String, val url: String, val imageUrl: String)

    suspend fun lookup(make: String, model: String, generation: String?, year: Int?): Article? = withContext(Dispatchers.IO) {
        // The article of the car's own generation first, then a plain search.
        CarPicture.find(make, model, generation, year)?.let { return@withContext it }
        val name = "$make $model".trim()
        val queries = listOfNotNull(
            generation?.let { "$make ${it.substringBefore(" (")}" },
            year?.let { "$name $it" },
            name,
        ).distinct()
        for (q in queries) {
            val key = pickPage(Http.get("https://en.wikipedia.org/w/rest.php/v1/search/page?q=${Http.enc(q)}&limit=5"), model) ?: continue
            parseSummary(Http.get("https://en.wikipedia.org/api/rest_v1/page/summary/${Http.enc(key)}"))?.let { return@withContext it }
        }
        null
    }

    /** Key of the first result whose title names the model ("Golf" in "Volkswagen Golf Mk7"). */
    fun pickPage(text: String?, model: String): String? {
        val word = model.trim().substringBefore(' ').lowercase()
        val pages = ((Http.json(text) as? JsonObject)?.get("pages") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        return pages.firstOrNull { word.isNotBlank() && word in it.str("title").lowercase() }?.str("key")?.ifBlank { null }
    }

    fun parseSummary(text: String?): Article? {
        val o = Http.json(text) as? JsonObject ?: return null
        if (o.str("type") == "disambiguation") return null
        val extract = o.str("extract").ifBlank { return null }
        return Article(
            title = o.str("title"),
            extract = extract,
            url = o.obj("content_urls")?.obj("desktop")?.str("page").orEmpty(),
            imageUrl = leadImage(o),
        )
    }

    /**
     * The lead picture at 960 px: sharp in the header, light enough for a phone. Wikimedia serves fixed
     * thumbnail widths, so a smaller original is used as it is.
     */
    fun leadImage(o: JsonObject): String {
        fun https(u: String) = if (u.startsWith("//")) "https:$u" else u
        val original = o.obj("originalimage")
        val thumb = https(o.obj("thumbnail")?.str("source").orEmpty())
        val width = original?.str("width")?.toIntOrNull() ?: 0
        val sized = Regex("/\\d+px-")
        if (thumb.isNotBlank() && width > 960 && sized.containsMatchIn(thumb)) return thumb.replace(sized, "/960px-")
        return https(original?.str("source").orEmpty()).ifBlank { thumb }
    }
}

/** Result of collecting data for one vehicle, with a line per source for the user. */
data class LookupReport(val vehicle: Vehicle, val lines: List<String>)

/**
 * Collects as much as the free sources know about a car from its VIN: the VIN itself (offline),
 * the NHTSA vPIC decoder, NHTSA crash-test ratings and Wikipedia. Fields the user or a document
 * already filled in are never overwritten; everything else goes into the vehicle's profile.
 */
object VehicleLookup {
    val OFFLINE = N("VIN (brez povezave)")

    suspend fun fromVin(vehicle: Vehicle, today: LocalDate): LookupReport = coroutineScope {
        val info = VinDecoder.decode(vehicle.vin, today)
        val lines = mutableListOf<String>()
        var v = vehicle
        if (info.valid) {
            v = v.copy(
                vin = info.vin,
                make = v.make.ifBlank { info.manufacturer?.substringBefore(" (").orEmpty() },
                model = v.model.ifBlank { info.model.orEmpty() },
                variant = v.variant.ifBlank { info.generation.orEmpty() },
                year = v.year ?: info.modelYearGuess.takeUnless { info.yearUncertain },
            ).withSpecs(OFFLINE, offlineSpecs(info), today)
            lines += tr("Brez povezave: {0}", info.summary())

            val vpic = runCatching { VpicClient.lookup(info.vin) }
            vpic.getOrNull()?.let { found ->
                found.info?.let { v = it.fillMissing(v, today) }
                lines += "NHTSA vPIC: ${found.message}" + (found.info?.specs?.size?.takeIf { it > 0 }?.let { " (" + trn(it, "{0} podatek|{0} podatka|{0} podatki|{0} podatkov") + ")" }.orEmpty())
            } ?: run { lines += tr("NHTSA vPIC ni dosegljiva: {0}", vpic.exceptionOrNull()?.message ?: tr("napaka omrežja")) }
        } else {
            lines += info.problems.joinToString(" ")
        }

        val year = v.year ?: v.firstRegistration?.year
        if (v.make.isNotBlank() && v.model.isNotBlank()) {
            val safety = async { if (year != null) runCatching { NhtsaRatings.lookup(v.make, v.model, year) } else null }
            val wiki = async { runCatching { WikiCar.lookup(v.make, v.model, info.generation, year) } }
            val rating = safety.await()
            rating?.getOrNull()?.let { r ->
                v = v.withProfile(today) { it.copy(safety = r, imageUrl = it.imageUrl.ifBlank { r.pictureUrl }) }
                lines += tr("Ocene varnosti NHTSA: {0}", r.overall?.let { tr("{0}/5 zvezdic", it) } ?: tr("brez skupne ocene"))
            } ?: run {
                lines += when {
                    year == null -> tr("Ocene varnosti: manjka letnik.")
                    rating?.isFailure == true -> tr("Ocene varnosti NHTSA niso dosegljive.")
                    else -> tr("Ocene varnosti NHTSA: model ni bil testiran v ZDA (preverite Euro NCAP).")
                }
            }
            val article = wiki.await()
            article.getOrNull()?.let { a ->
                v = v.withProfile(today) {
                    it.copy(
                        about = a.extract, aboutTitle = a.title, aboutUrl = a.url, imageUrl = a.imageUrl.ifBlank { it.imageUrl },
                        imageFor = if (a.imageUrl.isNotBlank()) CarPicture.key(v) else it.imageFor,
                    )
                }
                lines += "Wikipedia: ${a.title}"
            } ?: run { lines += if (article.isFailure) tr("Wikipedia ni dosegljiva.") else tr("Wikipedia: ni članka za ta model.") }
        } else {
            lines += tr("Za ocene varnosti in opis modela manjkata znamka in model.")
        }
        LookupReport(v, lines)
    }

    /** What the VIN itself says, position by position. */
    fun offlineSpecs(info: VinInfo): List<Spec> {
        val vin = info.vin
        if (vin.length != 17) return emptyList()
        return buildList {
            info.manufacturer?.let { add(Spec(N("Proizvajalec (WMI)"), it)) }
            info.country?.let { add(Spec(N("Država proizvodnje"), it)) }
            info.generation?.let { add(Spec(N("Generacija iz kode v VIN"), it)) }
            info.modelYearGuess?.let {
                add(Spec(N("Modelno leto (10. znak)"), if (info.yearUncertain) "$it (${tr("negotovo pri tej znamki")})" else it.toString()))
            }
            add(Spec(N("Opisni del VDS (4.–9. znak)"), vin.substring(3, 9)))
            add(Spec(N("Oznaka tovarne (11. znak)"), vin[10].toString()))
            add(Spec(N("Serijska številka (12.–17. znak)"), vin.substring(11)))
            add(
                Spec(
                    N("Kontrolna številka (9. znak)"),
                    when (info.checkDigitOk) {
                        true -> N("pravilna")
                        false -> N("se ne ujema (preverite VIN)")
                        null -> N("ni uporabljena (običajno pri evropskih vozilih)")
                    },
                ),
            )
        }
    }
}

private fun Vehicle.withProfile(today: LocalDate, change: (VehicleProfile) -> VehicleProfile): Vehicle =
    copy(profile = change(profile ?: VehicleProfile(today)).copy(updated = today))
