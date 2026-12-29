package com.muri.carlog.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.text.Normalizer
import java.time.LocalDate

/**
 * Finds the Wikipedia article of the car's own generation ("Škoda Octavia (5E)", "Volkswagen Golf Mk7")
 * and its lead picture: the photo Wikipedia, its sister wikis and search engines show for the model.
 * Free and without a key.
 */
object CarPicture {
    private const val API = "https://en.wikipedia.org/w/api.php?format=json&formatversion=2"

    /** What the picture was searched for; a new search runs when make, model or year change. */
    fun key(v: Vehicle): String =
        listOf(v.make, v.model, (v.year ?: v.firstRegistration?.year)?.toString().orEmpty()).joinToString("|") { it.trim().lowercase() }

    suspend fun find(make: String, model: String, generation: String?, year: Int?, today: LocalDate = LocalDate.now()): WikiCar.Article? =
        withContext(Dispatchers.IO) {
            val name = wikiName(make, model)
            if (name.isBlank()) return@withContext null
            val titles = prefixTitles(get("$API&action=query&list=prefixsearch&pslimit=30&pssearch=${Http.enc(name)}"))
            val main = titles.firstOrNull { fold(it) == fold(name) }
            val generations = generationTitles(name, titles)
            val chosen = pickByHint(generations, generation, markHint(model))
                ?: if (year != null && generations.isNotEmpty()) pickByYear(year, ranges(generations.take(10), today.year)) else null
            if (chosen != null) summary(chosen)?.takeIf { it.imageUrl.isNotBlank() }?.let { return@withContext it }
            if (main == null) return@withContext null
            val article = summary(main) ?: return@withContext null
            // One article for all generations (e.g. "Renault Clio"): its lead picture is the newest car,
            // so take the picture from the infobox of the generation that covers the year.
            if (year != null) {
                // Network errors are not caught: the caller then tries again later instead of keeping a wrong picture.
                val wikitext = pageContents(get("$API&action=query&prop=revisions&rvprop=content&rvslots=main&redirects=1&titles=${Http.enc(main)}"))
                    .firstOrNull()?.second
                val file = wikitext?.let { pickImageByYear(year, generationImages(it, today.year)) }
                val url = file?.let { fileUrl(it) }
                if (!url.isNullOrBlank()) return@withContext article.copy(imageUrl = url)
            }
            article.takeIf { it.imageUrl.isNotBlank() }
        }

    private suspend fun summary(title: String): WikiCar.Article? =
        WikiCar.parseSummary(get("https://en.wikipedia.org/api/rest_v1/page/summary/${Http.enc(title.replace(' ', '_'))}"))

    /** Picture file and production years of each car infobox in an article. */
    fun generationImages(wikitext: String, thisYear: Int): List<Pair<IntRange, String>> {
        val starts = Regex("\\{\\{\\s*Infobox automobile", RegexOption.IGNORE_CASE).findAll(wikitext).map { it.range.first }.toList()
        return starts.mapIndexedNotNull { i, start ->
            val next = starts.getOrNull(i + 1) ?: wikitext.length
            val end = wikitext.indexOf("\n}}", start).let { if (it in start until next) it + 3 else next }
            val box = wikitext.substring(start, end)
            val image = Regex("\\|\\s*image\\s*=\\s*([^\\n|]+)").find(box)?.groupValues?.get(1)
                ?.replace(Regex("^\\[*\\s*(File|Image):", RegexOption.IGNORE_CASE), "")?.replace("]", "")?.trim()
                ?.takeIf { it.contains('.') } ?: return@mapIndexedNotNull null
            productionYears(box, thisYear)?.let { it to image }
        }
    }

    /** Of the generations that cover the year, the one that started last. */
    fun pickImageByYear(year: Int, images: List<Pair<IntRange, String>>): String? =
        images.filter { year in it.first }.maxByOrNull { it.first.first }?.second

    /** 960 px address of a Wikimedia Commons file. */
    private suspend fun fileUrl(file: String): String? {
        val text = get("$API&action=query&prop=imageinfo&iiprop=url&iiurlwidth=960&titles=${Http.enc("File:$file")}")
        val page = ((Http.json(text) as? JsonObject)?.obj("query")?.get("pages") as? JsonArray)?.firstOrNull() as? JsonObject
        val info = (page?.get("imageinfo") as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        return info.str("thumburl").ifBlank { info.str("url") }.ifBlank { null }
    }

    /** English Wikipedia name: "Mercedes-Benz C-Class" for "Mercedes C-razred", "BMW 3 Series" for "BMW Serija 3". */
    fun wikiName(make: String, model: String): String {
        val m = make.substringBefore(" (").substringBefore(" / ").trim().let {
            when (fold(it)) {
                "vw" -> "Volkswagen"
                "mercedes", "mercedes benz" -> "Mercedes-Benz"
                "skoda" -> "Škoda"
                "citroen" -> "Citroën"
                else -> if (it.length > 3 && it == it.uppercase()) it.lowercase().replaceFirstChar(Char::titlecase) else it
            }
        }
        val raw = model.substringBefore('(').trim().replace(Regex("\\s+"), " ")
        Regex("^([A-Za-z]{1,3})-?razred", RegexOption.IGNORE_CASE).find(raw)?.let { return "$m ${it.groupValues[1].uppercase()}-Class" }
        Regex("^serija\\s*(\\d)", RegexOption.IGNORE_CASE).find(raw)?.let { return "$m ${it.groupValues[1]} Series" }
        val words = raw.split(' ').filter { w -> w.isNotBlank() && w.uppercase() !in BODY && markNumber(w) == null }
        return "$m ${words.joinToString(" ")}".trim()
    }

    /** "Golf VII" and "Golf Mk7" both mean the seventh generation. */
    fun markHint(model: String): Int? = model.split(' ', '(', ')').firstNotNullOfOrNull { markNumber(it) }

    private fun markNumber(word: String): Int? {
        val w = word.uppercase()
        Regex("^MK ?(\\d{1,2})$").find(w)?.let { return it.groupValues[1].toInt() }
        return ROMAN.indexOf(w).takeIf { it >= 1 }
    }

    fun prefixTitles(text: String?): List<String> {
        val q = (Http.json(text) as? JsonObject)?.obj("query") ?: return emptyList()
        return (q["prefixsearch"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.str("title")?.ifBlank { null } }
    }

    /** Titles of generation articles: the name followed by "(5E)", "Mk7", "(third generation)" or a roman numeral. */
    fun generationTitles(name: String, titles: List<String>): List<String> {
        val base = fold(name)
        return titles.filter { t ->
            val f = fold(t)
            if (!f.startsWith(base) || f == base) return@filter false
            val rest = f.removePrefix(base)
            rest.matches(Regex(" \\(.+\\)| mk ?\\d+.*| mark [ivx\\d]+| (i|ii|iii|iv|v|vi|vii|viii|ix|x)"))
        }.distinct()
    }

    /** A generation code from the VIN ("5E") or a mark number ("VII") points straight at the article. */
    fun pickByHint(generations: List<String>, generation: String?, mark: Int?): String? {
        val code = generation?.let { Regex("\\(([^)]+)\\)").find(it)?.groupValues?.get(1) }?.let(::fold)
        if (!code.isNullOrBlank()) generations.firstOrNull { fold(it).contains("($code)") }?.let { return it }
        if (mark != null) {
            val ordinal = ORDINALS.getOrNull(mark)
            generations.firstOrNull { t ->
                val f = fold(t)
                Regex("mk ?$mark(?!\\d)").containsMatchIn(f) || (ordinal != null && f.contains("($ordinal generation)")) ||
                    (ROMAN.getOrNull(mark)?.let { f.endsWith(" " + it.lowercase()) } == true)
            }?.let { return it }
        }
        return null
    }

    /**
     * The generation whose production covers the year; of several, the one that started last. Versions
     * built for other markets ("Volkswagen Passat (North America and China)") only count when no
     * European one fits, since the app is for cars driven in Europe.
     */
    fun pickByYear(year: Int, ranges: Map<String, IntRange>): String? {
        val covering = ranges.filter { year in it.value }
        val european = covering.filterKeys { t -> OTHER_MARKETS.none { fold(t).contains(it) } }
        return european.ifEmpty { covering }.maxByOrNull { it.value.first }?.key
    }

    private val OTHER_MARKETS = listOf(
        "north america", "americas", "china", "chinese", "brazil", "south america", "japan", "india", "australia", "russia", "mexico",
    )

    /**
     * Production years of the generation articles, read from their infobox. One request for all of them
     * (Wikipedia limits how often an app may ask); page by page only if that is refused.
     */
    internal suspend fun ranges(titles: List<String>, thisYear: Int): Map<String, IntRange> {
        val batch = get("$API&action=query&prop=revisions&rvprop=content&rvslots=main&rvsection=0&redirects=1&titles=${Http.enc(titles.joinToString("|"))}")
        val found = pageContents(batch).mapNotNull { (title, text) -> productionYears(text, thisYear)?.let { title to it } }.toMap()
        if (found.isNotEmpty()) return found
        val result = mutableMapOf<String, IntRange>()
        for (t in titles.take(6)) {
            val text = get("$API&action=parse&prop=wikitext&section=0&redirects=1&page=${Http.enc(t)}")
            ((Http.json(text) as? JsonObject)?.obj("parse"))?.str("wikitext")?.let { productionYears(it, thisYear) }?.let { result[t] = it }
            delay(300)
        }
        return result
    }

    /** Title and wikitext of each page in a "prop=revisions" answer. */
    fun pageContents(text: String?): List<Pair<String, String>> {
        val pages = ((Http.json(text) as? JsonObject)?.obj("query")?.get("pages") as? JsonArray).orEmpty()
        return pages.mapNotNull { page ->
            val o = page as? JsonObject ?: return@mapNotNull null
            val rev = (o["revisions"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@mapNotNull null
            val content = rev.obj("slots")?.obj("main")?.str("content")?.ifBlank { null } ?: rev.str("content").ifBlank { null }
            content?.let { o.str("title") to it }
        }
    }

    /** GET that waits and tries again when Wikipedia answers "too many requests". */
    private suspend fun get(url: String): String? {
        repeat(2) { attempt ->
            try {
                return Http.get(url)
            } catch (e: IllegalStateException) {
                if (e.message?.contains("429") != true) throw e
                delay(1500L * (attempt + 1))
            }
        }
        return Http.get(url)
    }

    /** Years in the infobox "production" field: "November 2012 – 2020" is 2012..2020, "2019–present" runs to this year. */
    fun productionYears(wikitext: String, thisYear: Int): IntRange? {
        val clean = wikitext
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("<ref[^>]*/>"), "")
            .replace(Regex("<ref[^>]*>.*?</ref>", RegexOption.DOT_MATCHES_ALL), "")
        val field = fieldValue(clean, "production") ?: fieldValue(clean, "model_years") ?: return null
        val years = Regex("(?<!\\d)(19[4-9]\\d|20[0-4]\\d)(?!\\d)").findAll(field).map { it.value.toInt() }.toMutableList()
        if (Regex("present|current|ongoing", RegexOption.IGNORE_CASE).containsMatchIn(field)) years += thisYear
        if (years.isEmpty()) return null
        return years.min()..years.max()
    }

    /**
     * Value of an infobox field, also when it is a list over several lines
     * ("| production = {{unbulleted list\n | 2018–2025 (Europe)\n | 2019–present (China)}}").
     */
    fun fieldValue(text: String, name: String): String? {
        val m = Regex("\\|\\s*$name\\s*=").find(text) ?: return null
        var i = m.range.last + 1
        var braces = 0
        var links = 0
        val value = StringBuilder()
        while (i < text.length) {
            val c = text[i]
            when {
                text.startsWith("{{", i) -> { braces++; value.append("{{"); i += 2; continue }
                text.startsWith("}}", i) -> { if (braces == 0) break; braces--; value.append("}}"); i += 2; continue }
                text.startsWith("[[", i) -> { links++; value.append("[["); i += 2; continue }
                text.startsWith("]]", i) -> { if (links > 0) links--; value.append("]]"); i += 2; continue }
                braces == 0 && links == 0 && c == '|' -> break
            }
            value.append(c)
            i++
        }
        return value.toString().trim().ifBlank { null }
    }

    /** Lower case without accents, so "Skoda" finds "Škoda". */
    fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().replace('-', ' ').replace(Regex("\\s+"), " ").trim()

    private val BODY = setOf(
        "KARAVAN", "VARIANT", "COMBI", "KOMBI", "LIMUZINA", "HATCHBACK", "AVANT", "TOURING", "ESTATE", "SW",
        "GRANDTOUR", "SPORTBACK", "KABRIOLET", "NOVI", "SEDAN", "COUPE", "KUPE",
    )
    private val ROMAN = listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")
    private val ORDINALS = listOf("", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth")
}
