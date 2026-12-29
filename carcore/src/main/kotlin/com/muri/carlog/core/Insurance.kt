@file:UseSerializers(LocalDateSerializer::class)

package com.muri.carlog.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.text.Normalizer
import java.time.LocalDate

/**
 * Kinds of cover a car insurance policy can include. [words] are lower-case, accent-free
 * stems in Slovenian, German, Spanish and English, used to find the cover in recognised text.
 */
enum class Cover(private val sl: String, private val slInfo: String, val words: List<String>) {
    LIABILITY(
        N("Obvezno zavarovanje (AO)"), N("Škoda, ki jo z vozilom povzročite drugim osebam in njihovemu premoženju."),
        listOf("avtomobilska odgovornost", "avtomobilske odgovornosti", "obvezno zavarovanje", "zavarovanje odgovornosti", "kfz-haftpflicht", "haftpflicht", "third party liability", "liability", "responsabilidad civil", "seguro obligatorio"),
    ),
    LIABILITY_PLUS(
        N("AO plus"), N("Poškodbe voznika, ko je sam kriv za nesrečo, in dodatne ugodnosti k obveznemu zavarovanju."),
        listOf("ao plus", "ao+", "ao-plus", "odgovornost plus"),
    ),
    FULL_CASCO(
        N("Kasko (polni)"), N("Škoda na vašem vozilu, tudi ko ste sami krivi, ob vandalizmu ali neznanem povzročitelju."),
        listOf("kasko", "kaska", "kasku", "vollkasko", "fully comprehensive", "comprehensive", "todo riesgo", "casco"),
    ),
    PARTIAL_CASCO(
        N("Delni kasko"), N("Kraja, požar, naravne nesreče, steklo in trk z živaljo; ne škoda, ki jo povzročite sami."),
        listOf("delni kasko", "teilkasko", "partial casco", "fire and theft", "terceros ampliado"),
    ),
    GLASS(
        N("Stekla"), N("Vetrobransko, stransko in zadnje steklo."),
        listOf("stekl", "stekel", "glasbruch", "glass", "windscreen", "windshield", "lunas", "cristales"),
    ),
    THEFT(
        N("Kraja"), N("Kraja vozila ali delov in vlom."),
        listOf("kraja", "kraje ", "tatvin", "vlom", "diebstahl", "theft", "robo"),
    ),
    NATURAL(
        N("Naravne nesreče"), N("Toča, vihar, poplava, udar strele, padajoče drevo."),
        listOf("toca", "toce", "toco", "toci", "vihar", "poplav", "neurj", "naravn", "hagel", "sturm", "unwetter", "elementar", "hail", "storm", "flood", "granizo", "fenomenos atmosfericos", "inundacion"),
    ),
    FIRE(
        N("Požar"), N("Požar, eksplozija, udar strele."),
        listOf("pozar", "eksplozij", "feuer", "brand", "fire", "incendio"),
    ),
    ANIMALS(
        N("Živali in divjad"), N("Trk z divjadjo, poškodbe kun in glodalcev."),
        listOf("divjad", "zival", "kun", "glodal", "wild", "tierbiss", "marder", "animal", "deer", "marten", "roedor"),
    ),
    PARKING(
        N("Parkirna škoda"), N("Poškodba na parkirišču, ko povzročitelj ni znan."),
        listOf("parkirn", "parkschaden", "parking", "aparcamiento"),
    ),
    DRIVER_ACCIDENT(
        N("Nezgodno zavarovanje voznika in potnikov"), N("Smrt, invalidnost ali poškodbe voznika in potnikov."),
        listOf("nezgodn", "voznika in potnikov", "insassen", "fahrerschutz", "personal accident", "accidentes", "conductor"),
    ),
    ASSISTANCE(
        N("Asistenca"), N("Vleka, pomoč na cesti, prenočišče in vrnitev domov."),
        listOf("asistenc", "pomoc na cesti", "vleka", "schutzbrief", "pannenhilfe", "assistance", "breakdown", "asistencia", "grua"),
    ),
    REPLACEMENT_CAR(
        N("Nadomestno vozilo"), N("Vozilo za čas popravila ali po kraji."),
        listOf("nadomestn", "ersatzfahrzeug", "mietwagen", "replacement car", "courtesy car", "vehiculo de sustitucion"),
    ),
    LEGAL(
        N("Pravna zaščita"), N("Stroški odvetnika in sodišča po prometni nesreči."),
        listOf("pravna zascita", "pravno zascito", "pravno varstvo", "rechtsschutz", "legal protection", "legal expenses", "defensa juridica"),
    ),
    TYRES(
        N("Pnevmatike in platišča"), N("Poškodba pnevmatik ali platišč."),
        listOf("pnevmatik", "platisc", "reifen", "felgen", "tyre", "tire", "neumatic", "llantas"),
    ),
    BONUS_PROTECTION(
        N("Zaščita bonusa"), N("Bonus se po škodi ne zniža."),
        listOf("zascita bonusa", "odkup 1. skode", "odkup prve skode", "odkup skode", "bonusschutz", "rabattschutz", "protected no claims", "proteccion de bonificacion"),
    );

    val label: String get() = tr(sl)
    val info: String get() = tr(slInfo)

    companion object {
        fun parse(value: String?): Cover? = entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
    }
}

/** One cover as it is on the policy. Amounts stay as printed ("10.000 €", "1 % min. 300 €"). */
@Serializable
data class PolicyCover(
    val cover: Cover,
    val name: String = "",
    val sumInsured: String = "",
    val deductible: String = "",
    val notes: String = "",
)

/** The vehicle's current insurance policy, read from a scan or entered by hand. */
@Serializable
data class InsurancePolicy(
    val id: String = newId(),
    val insurer: String = "",
    val product: String = "",
    val policyNumber: String = "",
    val validFrom: LocalDate? = null,
    val validTo: LocalDate? = null,
    val premium: Double? = null,
    val currency: String = "EUR",
    val plate: String = "",
    val vin: String = "",
    /** Bonus/malus class as printed, e.g. "-50 %" or "SF 12". */
    val bonus: String = "",
    val claimsPhone: String = "",
    val assistancePhone: String = "",
    val covers: List<PolicyCover> = emptyList(),
    /** Exclusions and obligations from the terms that often decide a claim (read by AI). */
    val exclusions: List<String> = emptyList(),
    val notes: String = "",
    /** Everything recognised on the pages, for searching the policy and its terms. */
    val text: String = "",
    /** File names of the scanned pages, stored by the app next to the data file. */
    val attachments: List<String> = emptyList(),
    /** Who read it: "telefon", "Claude", "ChatGPT", or empty when entered by hand. */
    val readBy: String = "",
    val updated: LocalDate? = null,
) {
    fun has(cover: Cover): Boolean = covers.any { it.cover == cover }
    fun cover(cover: Cover): PolicyCover? = covers.firstOrNull { it.cover == cover }

    /** "AO, Kasko (polni), Asistenca" for cards. */
    val coverSummary: String get() = covers.joinToString(", ") { it.cover.label }

    fun isValid(today: LocalDate): Boolean = (validFrom == null || !today.isBefore(validFrom)) && (validTo == null || !today.isAfter(validTo))

    companion object {
        /** Folder name of the policy's scanned pages. */
        fun pagesFolder(id: String) = "insurance-$id"
    }
}

/** What happened to the car, and which covers usually pay for it. */
enum class Damage(private val sl: String, val needs: List<Cover>, private val slNote: String, val words: List<String>) {
    OTHER_AT_FAULT(
        N("Drug voznik je kriv za nesrečo"), emptyList(),
        N("Škodo na vašem vozilu in vaše poškodbe plača zavarovalnica povzročitelja iz njegovega obveznega zavarovanja. Zapišite njegovo registrsko številko, zavarovalnico in številko police (evropsko poročilo o nesreči). S kaskom lahko škodo prijavite tudi svoji zavarovalnici, ki nato terja povzročitelja."),
        listOf("povzrocitelj", "nasprotn", "unfallgegner", "contrario", "other party"),
    ),
    I_CAUSED_OTHERS(
        N("Povzročil sem škodo drugemu vozilu ali osebi"), listOf(Cover.LIABILITY),
        N("Škodo drugim plača vaše obvezno zavarovanje (AO). Škodo na vašem vozilu krije le kasko."),
        listOf("odgovornost", "tretj", "haftpflicht", "terceros", "third part"),
    ),
    OWN_FAULT(
        N("Škoda na mojem vozilu, ko sem sam kriv"), listOf(Cover.FULL_CASCO),
        N("Lastno škodo, ko ste sami krivi (trk, zdrs s ceste, udarec v steber), krije le polni kasko, običajno z odbitno franšizo."),
        listOf("trk", "prometn", "nesrec", "kollision", "unfall", "colision", "accidente", "collision"),
    ),
    HIT_AND_RUN(
        N("Neznan povzročitelj ali parkirišče"), listOf(Cover.PARKING, Cover.FULL_CASCO),
        N("Ko povzročitelj ni znan, škodo na vozilu krije le kasko ali parkirno kritje. Škodo takoj prijavite policiji."),
        listOf("neznan", "parkir", "unbekannt", "fahrerflucht", "desconocido", "aparcamiento", "unknown"),
    ),
    VANDALISM(
        N("Vandalizem (praske, razbito ogledalo)"), listOf(Cover.FULL_CASCO),
        N("Namerne poškodbe krije polni kasko; delni kasko jih običajno ne. Škodo prijavite policiji."),
        listOf("vandal", "namern", "mutwillig", "vandalismo"),
    ),
    NATURAL(
        N("Toča, vihar, poplava, padlo drevo"), listOf(Cover.NATURAL, Cover.PARTIAL_CASCO, Cover.FULL_CASCO),
        N("Naravne nesreče krijeta delni in polni kasko ali posebno kritje za točo in vihar."),
        Cover.NATURAL.words,
    ),
    GLASS(
        N("Razbito ali počeno steklo"), listOf(Cover.GLASS, Cover.PARTIAL_CASCO, Cover.FULL_CASCO),
        N("Steklo krije zavarovanje stekel ali kasko; pri nekaterih zavarovalnicah le vetrobransko steklo."),
        Cover.GLASS.words,
    ),
    THEFT(
        N("Kraja vozila ali vlom"), listOf(Cover.THEFT, Cover.PARTIAL_CASCO, Cover.FULL_CASCO),
        N("Krajo krijeta delni in polni kasko ali posebno kritje za krajo. Takoj obvestite policijo; ključi ne smejo ostati v vozilu."),
        Cover.THEFT.words,
    ),
    FIRE(
        N("Požar"), listOf(Cover.FIRE, Cover.PARTIAL_CASCO, Cover.FULL_CASCO),
        N("Požar krijeta delni in polni kasko."),
        Cover.FIRE.words,
    ),
    WILD_ANIMAL(
        N("Trk z divjadjo"), listOf(Cover.ANIMALS, Cover.PARTIAL_CASCO, Cover.FULL_CASCO),
        N("Trk z divjadjo krijeta kasko ali kritje za živali. Pokličite policijo ali lovsko družino, da izda potrdilo."),
        listOf("divjad", "srn", "jelen", "wild", "reh", "animal", "ciervo", "deer"),
    ),
    MARTEN(
        N("Kuna ali glodalci (pregrizeni kabli)"), listOf(Cover.ANIMALS, Cover.FULL_CASCO),
        N("Ugrize kun pogosto krije le dodatno kritje ali polni kasko, včasih brez posledične škode na motorju."),
        listOf("kun", "glodal", "marder", "tierbiss", "roedor", "marten"),
    ),
    INJURY(
        N("Poškodbe voznika ali potnikov"), listOf(Cover.DRIVER_ACCIDENT, Cover.LIABILITY_PLUS),
        N("Potnike krije obvezno zavarovanje voznika, ki je kriv. Voznika, ki je sam kriv, krije le AO plus ali nezgodno zavarovanje."),
        listOf("nezgod", "poskodb", "invalid", "insassen", "unfallversicherung", "lesion", "injur"),
    ),
    BREAKDOWN(
        N("Okvara ali vleka"), listOf(Cover.ASSISTANCE),
        N("Vleko in pomoč na cesti krije asistenca. Pokličite številko asistence, preden naročite vleko sami."),
        listOf("asistenc", "vleka", "okvar", "pannenhilfe", "abschlepp", "schutzbrief", "grua", "asistencia", "breakdown", "towing"),
    ),
    TYRES(
        N("Poškodovana pnevmatika ali platišče"), listOf(Cover.TYRES),
        N("Pnevmatike in platišča običajno krije le posebno kritje; kasko jih pogosto izključi, če ni poškodovano še kaj drugega."),
        Cover.TYRES.words,
    );

    val label: String get() = tr(sl)
    val note: String get() = tr(slNote)
}

enum class Verdict(private val sl: String) {
    COVERED(N("Verjetno krito")),
    PARTLY(N("Delno krito")),
    NOT_COVERED(N("Verjetno ni krito")),
    OTHER_PARTY(N("Plača zavarovalnica povzročitelja")),
    UNCLEAR(N("Ni jasno")),
    NO_POLICY(N("Ni police"));

    val label: String get() = tr(sl)

    companion object {
        fun parse(value: String?): Verdict = when (value?.trim()?.lowercase()) {
            "covered" -> COVERED
            "partly", "partial" -> PARTLY
            "not_covered", "not covered" -> NOT_COVERED
            "other_party" -> OTHER_PARTY
            else -> UNCLEAR
        }
    }
}

/** A policy read from scanned pages, with what the reader was unsure about. */
data class InsuranceScan(
    val policy: InsurancePolicy,
    val warnings: List<String>,
    /** "policy", "offer", "green_card", "terms", "not_insurance" or empty. */
    val documentType: String = "",
    val rawText: String? = null,
)

/** A piece of the policy text around a search hit; [hits] are the ranges to highlight. */
data class Snippet(val text: String, val hits: List<IntRange>)

data class CoverageCheck(
    val damage: Damage,
    val verdict: Verdict,
    /** The policy's covers that pay for this damage. */
    val covers: List<PolicyCover>,
    val notes: List<String>,
    /** Places in the policy text that mention this kind of damage. */
    val snippets: List<Snippet>,
)

/** The AI's reading of the policy for one described damage. */
data class CoverageAnswer(
    val question: String,
    val verdict: Verdict,
    val cover: String = "",
    val deductible: String = "",
    val explanation: String = "",
    val quotes: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val rawText: String? = null,
)

/** Rule-based checks and search on a stored policy; works without internet. */
object InsuranceCheck {

    fun check(policy: InsurancePolicy?, damage: Damage, today: LocalDate): CoverageCheck {
        if (policy == null) return CoverageCheck(damage, Verdict.NO_POLICY, emptyList(), listOf(damage.note), emptyList())
        val notes = mutableListOf(damage.note)
        if (policy.validTo != null && today.isAfter(policy.validTo)) notes += tr("Polica je potekla {0}. Preverite, ali imate novo.", fmt(policy.validTo))
        val snippets = search(policy.text, damage.words, limit = 4)
        if (damage == Damage.OTHER_AT_FAULT) {
            val helps = policy.covers.filter { it.cover in setOf(Cover.FULL_CASCO, Cover.LEGAL, Cover.REPLACEMENT_CAR, Cover.ASSISTANCE) }
            return CoverageCheck(damage, Verdict.OTHER_PARTY, helps, notes, snippets)
        }
        val matching = damage.needs.mapNotNull(policy::cover)
        val verdict = when {
            matching.isNotEmpty() -> Verdict.COVERED
            policy.covers.isEmpty() -> Verdict.UNCLEAR.also { notes += tr("Na polici ni prepoznanih kritij. Dodajte jih z Uredi ali preberite polico z AI.") }
            else -> Verdict.NOT_COVERED
        }
        if (verdict == Verdict.NOT_COVERED) {
            notes += tr("Za to škodo potrebujete: {0}.", damage.needs.joinToString(tr(" ali ")) { it.label })
        }
        return CoverageCheck(damage, verdict, matching, notes, snippets)
    }

    /** Finds lines of [text] that contain the [query] words, most hits first. Accents and case do not matter. */
    fun search(text: String, query: String, limit: Int = 20): List<Snippet> {
        // Endings change with case in Slovenian, German and Spanish ("toča", "toče", "točo"): match the stem.
        val words = fold(query).split(Regex("[^\\p{L}\\p{N}+]+")).filter { it.length >= 3 || it.any(Char::isDigit) }
            .map { w -> if (w.length >= 4 && w.last() in "aeiouy") w.trimEnd('a', 'e', 'i', 'o', 'u', 'y').let { if (it.length >= 3) it else w } else w }
            .distinct()
        if (words.isEmpty()) return emptyList()
        return search(text, words, limit, requireAll = true).ifEmpty { search(text, words, limit, requireAll = false) }
    }

    private fun search(text: String, stems: List<String>, limit: Int, requireAll: Boolean = false): List<Snippet> {
        if (text.isBlank() || stems.isEmpty()) return emptyList()
        val lines = text.lines().map { it.trim() }.filter { it.length >= 3 }
        val found = mutableListOf<Pair<Int, Snippet>>()
        for ((i, line) in lines.withIndex()) {
            // A line with the context around it: OCR often breaks a sentence over lines.
            val context = listOfNotNull(lines.getOrNull(i - 1)?.takeIf { it.length < 120 && !it.endsWith(".") }, line, lines.getOrNull(i + 1)?.takeIf { !line.endsWith(".") })
                .joinToString(" ").take(320)
            val folded = fold(context)
            val inLine = fold(line)
            val present = stems.filter { inLine.contains(it) }
            if (present.isEmpty()) continue
            if (requireAll && stems.any { !folded.contains(it) }) continue
            val hits = stems.flatMap { stem -> Regex(Regex.escape(stem)).findAll(folded).map { it.range }.toList() }.sortedBy { it.first }
            found += present.size to Snippet(context, hits)
        }
        return found.sortedByDescending { it.first }.map { it.second }
            .distinctBy { it.text }.take(limit)
    }

    /** Lower case without accents, so "toča" matches "toca" and "Glasbruch" matches "glasbruch". Same length as the input. */
    fun fold(s: String): String {
        val out = StringBuilder(s.length)
        for (c in s) {
            val base = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull { Character.getType(it) != Character.NON_SPACING_MARK.toInt() } ?: c
            out.append(when (c) { 'ß' -> 's'; else -> base.lowercaseChar() })
        }
        return out.toString()
    }
}

/** Reads a policy from text recognised on the phone. Approximate: the user checks the result. */
/**
 * An insurer that sells car insurance in Slovenia: the names found on its policies (also former
 * names and brands), the site with its terms, and product names that tell which covers a policy has.
 * Sources: the insurance supervisor's register (a-zn.si), the insurers' published terms and IPID sheets.
 */
data class InsurerProfile(
    val name: String,
    /** Folded (lower case, no accents) names as printed on policies, the most specific first. */
    val aliases: List<String>,
    val website: String? = null,
    val products: List<Product> = emptyList(),
    /** For a brand: the company that carries the risk. */
    val underwriter: String? = null,
    /** Lettered partial casco combinations ("D brez franšize") and what they cover. */
    val combinations: Map<Char, Cover> = emptyMap(),
) {
    /** [match] is folded (lower case, no accents) as printed; [display] is shown to the user. */
    data class Product(val match: String, val display: String, val covers: List<Cover> = emptyList())
}

object SloInsurers {
    private fun p(match: String, display: String, vararg covers: Cover) = InsurerProfile.Product(match, display, covers.toList())

    val all = listOf(
        InsurerProfile(
            "Zavarovalnica Triglav, d.d.", listOf("zavarovalnica triglav", "triglav direkt", "triglav"), "triglav.si",
            listOf(p("triglav direkt", "Triglav Direkt"), p("kasko maksi", "Kasko Maksi", Cover.FULL_CASCO), p("avtomobilska asistenca", "Avtomobilska asistenca", Cover.ASSISTANCE)),
        ),
        InsurerProfile(
            "Zavarovalnica Sava, d.d.", listOf("zavarovalnica sava", "zav-sava", "sava"), "zav-sava.si",
            listOf(
                p("fleksi ak", "Fleksi AK", Cover.FULL_CASCO), p("polni ak", "Polni AK", Cover.FULL_CASCO), p("avto kasko", "Avto kasko", Cover.FULL_CASCO),
                p("asistenca premium", "Asistenca Premium", Cover.ASSISTANCE), p("asistenca plus", "Asistenca Plus", Cover.ASSISTANCE),
            ),
            // Sava's terms (PP AK-OV): D wildlife and domestic animals, E glass, H car park (unknown vehicle),
            // I replacement car, J glass, lights and mirrors, T theft.
            combinations = mapOf('D' to Cover.ANIMALS, 'E' to Cover.GLASS, 'H' to Cover.PARKING, 'I' to Cover.REPLACEMENT_CAR, 'J' to Cover.GLASS, 'T' to Cover.THEFT),
        ),
        InsurerProfile(
            "Generali zavarovalnica d.d.", listOf("generali zavarovalnica", "generali", "adriatic slovenica"), "generali.si",
            listOf(p("g24 avto", "G24 Avto"), p("avto asistenca", "Avto asistenca", Cover.ASSISTANCE)),
        ),
        InsurerProfile("WIZ (Generali zavarovalnica d.d.)", listOf("wiz avto", "wiz.si", "wiz"), "wiz.si", listOf(p("wiz avto", "WIZ Avto")), underwriter = "Generali zavarovalnica d.d."),
        InsurerProfile(
            "GRAWE zavarovalnica d.d.", listOf("grawe zavarovalnica", "grawe"), "grawe.si",
            listOf(p("kasko elite", "Kasko elite", Cover.FULL_CASCO), p("grawe avto", "GRAWE AVTO")),
        ),
        InsurerProfile("Groupama zavarovalnica d.d.", listOf("groupama zavarovalnica", "groupama"), "groupama.si", listOf(p("flexi kasko", "Flexi kasko", Cover.FULL_CASCO))),
        InsurerProfile("Allianz (podružnica v Sloveniji)", listOf("allianz")),
        InsurerProfile("Wiener Städtische (podružnica Ljubljana)", listOf("wiener stadtische")),
        InsurerProfile("Merkur zavarovalnica d.d.", listOf("merkur zavarovalnica", "merkur")),
    )

    private fun matches(text: String, alias: String) =
        Regex("(?<![a-z])" + Regex.escape(alias) + "(?![a-z])").containsMatchIn(text)

    /** The profile whose name appears in [folded] text; long names count anywhere, single words only in [head]. */
    fun find(head: String, folded: String = head): InsurerProfile? =
        all.firstOrNull { p -> p.aliases.any { a -> ' ' in a && matches(folded, a) } }
            ?: all.firstOrNull { p -> p.aliases.any { a -> matches(head, a) } }

    fun byName(name: String): InsurerProfile? = InsuranceCheck.fold(name).let { f -> all.firstOrNull { p -> p.aliases.any { matches(f, it) } } }

    /** Product names of [profile] printed on the policy. */
    fun products(profile: InsurerProfile, folded: String): List<InsurerProfile.Product> =
        profile.products.filter { matches(folded, it.match) }
}

object InsuranceParser {

    /** Insurers outside Slovenia (Slovenian ones are in [SloInsurers]). */
    private val INSURERS = listOf(
        "sava osiguranje" to "Sava osiguranje", "uniqa" to "Uniqa",
        "croatia osiguranje" to "Croatia osiguranje", "huk-coburg" to "HUK-COBURG", "huk24" to "HUK24", "adac" to "ADAC",
        "devk" to "DEVK", "r+v" to "R+V", "ergo" to "ERGO", "axa" to "AXA", "zurich" to "Zurich", "hdi" to "HDI",
        "vhv" to "VHV", "lvm" to "LVM", "cosmosdirekt" to "CosmosDirekt", "wurttembergische" to "Württembergische",
        "donau versicherung" to "Donau Versicherung", "mapfre" to "Mapfre", "mutua madrilena" to "Mutua Madrileña",
        "linea directa" to "Línea Directa", "reale seguros" to "Reale Seguros", "pelayo" to "Pelayo", "verti" to "Verti",
        "liberty seguros" to "Liberty Seguros", "qualitas" to "Qualitas", "genertel" to "Genertel",
    )

    private val TERMS = Regex("splosni pogoji|pogoji za zavarovanje|posebni pogoji|allgemeine bedingungen|versicherungsbedingungen|\\bakb\\b|condiciones generales|general terms|general conditions|policy wording")

    fun parse(text: String, vehicle: Vehicle?, today: LocalDate): InsurancePolicy {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val folded = lines.map(InsuranceCheck::fold)
        val (from, to) = validity(text, today)
        val insurer = insurer(lines, folded).orEmpty()
        val all = folded.joinToString(" ")
        val profile = SloInsurers.byName(insurer)
        val products = profile?.let { SloInsurers.products(it, all) }.orEmpty()
        val covers = covers(lines, folded, profile).toMutableList()
        for (p in products) for (c in p.covers) if (covers.none { it.cover == c }) covers += PolicyCover(c, name = p.display)
        return InsurancePolicy(
            insurer = insurer,
            product = products.joinToString(", ") { it.display },
            policyNumber = policyNumber(text).orEmpty(),
            validFrom = from,
            validTo = to,
            premium = premium(lines, folded),
            plate = plate(text, vehicle).orEmpty(),
            vin = OcrParser.findVin(text).orEmpty(),
            bonus = bonus(text).orEmpty(),
            claimsPhone = phoneNear(lines, folded, Regex("prijav\\w* skod|skodn|skode|schaden|siniestro|claim")).orEmpty(),
            assistancePhone = phoneNear(lines, folded, Regex("asistenc|pomoc na cesti|assistance|pannenhilfe|schutzbrief|asistencia|grua|breakdown")).orEmpty(),
            covers = covers,
            notes = Regex("(?iu)stanje[ \\t]+(št\\.?[ \\t]+)?(km|števca)[ \\t]*:?[ \\t]*(\\d{3,7})").find(text)
                ?.let { tr("Stanje km ob sklenitvi: {0} km", fmtNum(it.groupValues[3].toInt())) }.orEmpty(),
            text = text.take(MAX_TEXT),
            readBy = N("telefon"),
            updated = today,
        )
    }

    const val MAX_TEXT = 200_000

    private val GENERIC = Regex("zavarovalnica|versicherung|seguros|insurance|osiguranje")

    /**
     * A known insurer in the page head (a logo is often read as two lines, "SAVA" and
     * "ZAVAROVALNICA", so lines are joined with spaces), else in the footer with the company
     * details, else a short line that names an insurer and more than the word itself.
     */
    private fun insurer(lines: List<String>, folded: List<String>): String? {
        val head = folded.take(40).joinToString(" ")
        val all = folded.joinToString(" ")
        SloInsurers.find(head, all)?.let { return it.name }
        fun known(text: String, longOnly: Boolean) = INSURERS.firstOrNull { (key, _) ->
            (!longOnly || ' ' in key) && Regex("(?<![a-z])" + Regex.escape(key) + "(?![a-z])").containsMatchIn(text)
        }?.second
        (known(head, longOnly = false) ?: known(all, longOnly = true))?.let { return it }
        for ((i, line) in folded.take(40).withIndex()) {
            if (line.length >= 60 || !GENERIC.containsMatchIn(line)) continue
            val rest = GENERIC.replace(line, "").replace(Regex("[^a-z]"), "")
            if (rest.length >= 3) return lines[i].take(60)
            // Only the generic word: the name is on the line above or below (a logo).
            listOfNotNull(lines.getOrNull(i - 1), lines.getOrNull(i + 1))
                .firstOrNull { it.length in 3..30 && it.none(Char::isDigit) }
                ?.let { return "${lines[i]} $it".take(60) }
        }
        return null
    }

    private val NUMBER_LABEL = Regex(
        "(?iu)(številka[ \\t]+(zavarovalne[ \\t]+)?police|stevilka[ \\t]+police|št\\.?[ \\t]*police|polica[ \\t]*(št\\.?|številka|st\\.?|nr\\.?)|zavarovalna[ \\t]+polica|policy[ \\t]*(no\\.?|number|#)|" +
            "versicherungs(schein)?[- ]?(nr\\.?|nummer)|vertragsnummer|vertrags-?nr\\.?|n[º°o]\\.?[ \\t]*(de[ \\t]+)?p[oó]liza|n[uú]mero[ \\t]+de[ \\t]+p[oó]liza|p[oó]liza[ \\t]*(n[º°o]\\.?|n[uú]m\\.?)|polica)[ \\t]*[:.#]?[ \\t]*(\\n[ \\t]*)?([A-Z0-9][A-Z0-9 ./\\-]{3,24})",
    )

    /** The number after its label, on the same line first, else on the next line (labels and values in columns). */
    private fun policyNumber(text: String): String? {
        val found = NUMBER_LABEL.findAll(text).map { m ->
            val nextLine = m.groupValues[m.groupValues.size - 2].isNotEmpty()
            nextLine to m.groupValues.last().trim().trimEnd('.', '-', '/').substringBefore("  ")
        }.toList()
        fun ok(v: String, min: Int) = v.count(Char::isDigit) >= min && OcrParser.findDates(v).isEmpty()
        return found.firstOrNull { (next, v) -> !next && ok(v, 4) }?.second
            ?: found.firstOrNull { (next, v) -> next && ok(v, 5) }?.second
            ?: numberBelowLabel(text)
    }

    /** With labels and values in columns the number can be a few lines below its label, alone on a line. */
    private fun numberBelowLabel(text: String): String? {
        val lines = text.lines().map { it.trim() }
        val label = Regex("(?iu)(številka|stevilka|št\\.?)[ \\t]+police|polica[ \\t]*(št|številka)|policy[ \\t]*(no|number)|versicherungs(schein)?[- ]?(nr|nummer)|n[uú]mero[ \\t]+de[ \\t]+p[oó]liza")
        val number = Regex("^[A-Z0-9][A-Z0-9./\\-]{4,24}$")
        for ((i, line) in lines.withIndex()) {
            if (!label.containsMatchIn(line)) continue
            lines.subList(i + 1, minOf(lines.size, i + 6))
                .firstOrNull { number.matches(it) && it.count(Char::isDigit) >= 5 && OcrParser.findDates(it).isEmpty() }
                ?.let { return it }
        }
        return null
    }

    private val DATE = "(\\d{1,2}\\s?[./-]\\s?\\d{1,2}\\s?[./-]\\s?\\d{2,4})"
    private val RANGE = Regex("(?iu)(od|vom|ab|desde|del|from|veljavnost|zavarovalna doba|trajanje)?\\D{0,12}$DATE[^\\n\\d]{0,6}(\\d{1,2}[:.]\\d{2}\\s?(h|ure|uhr)?)?[^\\n\\d]{0,12}(do|bis|hasta|al|to|-|–)\\s*$DATE")

    /** Start and end of cover: "od 12.03.2026 do 12.03.2027", "vom ... bis ...", "desde ... hasta ...", else two dates a year apart. */
    fun validity(text: String, today: LocalDate): Pair<LocalDate?, LocalDate?> {
        for (m in RANGE.findAll(text)) {
            val a = OcrParser.findDates(m.groupValues[2]).firstOrNull()
            val b = OcrParser.findDates(m.groupValues[6]).firstOrNull()
            if (a != null && b != null && b.isAfter(a) && b.isBefore(a.plusYears(6))) return a to b
        }
        // "Začetek zavarovanja: 19.11.2025 ob 00.00" and "Potek zavarovanja: 19.11.2026 ob 24.00" on separate lines.
        val begins = labelledDate(text, START)
        val ends = labelledDate(text, END)
        if (begins != null && ends != null && ends.isAfter(begins) && ends.isBefore(begins.plusYears(6))) return begins to ends
        val dates = OcrParser.findDates(text).distinct()
        for (a in dates) {
            val b = dates.firstOrNull { d -> !d.isBefore(a.plusYears(1).minusDays(2)) && !d.isAfter(a.plusYears(1).plusDays(1)) }
            if (b != null) return a to b
        }
        val end = Regex("(?iu)(velja do|poteče|potek|ablauf|endet am|vencimiento|expiry|expires)\\D{0,15}$DATE").find(text)
            ?.let { OcrParser.findDates(it.groupValues[2]).firstOrNull() }
        return null to end
    }

    /** Labels of the premium, the most specific first. */
    private val START = Regex("(?iu)(začetek|zacetek)[ \\t]+(zavarovanja|kritja)|zavarovanje[ \\t]+velja[ \\t]+od|velja[ \\t]+od|versicherungsbeginn|beginn|fecha[ \\t]+de[ \\t]+efecto|inicio|start date|valid from")
    private val END = Regex("(?iu)(potek|konec|iztek)[ \\t]+(zavarovanja|kritja|police)|velja[ \\t]+do|ablauf|versicherungsende|vencimiento|fecha[ \\t]+de[ \\t]+vencimiento|end date|expiry date|valid until")

    /** The first date after [label], on its line or one of the next two (labels and values in columns). */
    private fun labelledDate(text: String, label: Regex): LocalDate? {
        val lines = text.lines()
        for ((i, line) in lines.withIndex()) {
            val m = label.find(line) ?: continue
            OcrParser.findDates(line.substring(m.range.last + 1)).firstOrNull()?.let { return it }
            (i + 1..i + 2).firstNotNullOfOrNull { j -> lines.getOrNull(j)?.let { OcrParser.findDates(it).firstOrNull() } }?.let { return it }
        }
        return null
    }

    private val PREMIUM = listOf(
        "skupaj za placilo", "za placilo", "premija z davkom", "skupaj z dpzp", "obracunana premija", "skupna premija", "premija skupaj", "letna premija", "bruto premija",
        "gesamtbeitrag", "jahresbeitrag", "zu zahlen", "prima total", "importe total", "total a pagar",
        "total premium", "annual premium", "premija", "beitrag", "prima", "premium",
    )

    private fun premium(lines: List<String>, folded: List<String>): Double? {
        fun amount(line: String?) = line?.let { OcrParser.amounts(DATE_ANY.replace(it, " ")) }
        for (label in PREMIUM) {
            for ((i, line) in folded.withIndex()) {
                if (!line.contains(label)) continue
                // On the line, else on one of the next two (a date often sits between label and amount).
                (amount(lines[i])?.lastOrNull()
                    ?: (i + 1..i + 2).firstNotNullOfOrNull { j -> amount(lines.getOrNull(j))?.firstOrNull() })
                    ?.takeIf { it in 10.0..20_000.0 }?.let { return it }
            }
        }
        return null
    }

    private val DATE_ANY = Regex(DATE)

    private fun plate(text: String, vehicle: Vehicle?): String? {
        val compact = text.uppercase().replace(Regex("[\\s\\-]"), "")
        vehicle?.plate?.takeIf { it.isNotBlank() }?.let { p ->
            if (compact.contains(p.uppercase().replace(Regex("[\\s\\-]"), ""))) return p
        }
        return Regex("(?iu)(registrsk\\w*\\s*(številka|oznaka|tablica)|reg\\.\\s*(št|oznaka)\\.?([ \\t]*/[ \\t]*mrvl[ \\t]*id)?|kennzeichen|matr[ií]cula|registration)[ \\t]*[:.]?[ \\t]*([A-ZČŠŽ]{1,3}[ -]?[A-Z0-9]{1,3}[ -]?[A-Z0-9]{2,4})")
            .find(text)?.groupValues?.last()?.trim()
    }

    private fun bonus(text: String): String? =
        // Sava: "P-PR3 45 % premije" is premium class 3, 45 % off.
        Regex("(?iu)\\bP-?PR[ \\t]?(\\d{1,2})[ \\t]+(\\d{1,2})[ \\t]?%").find(text)?.let { m -> tr("razred {0}, -{1} %", m.groupValues[1], m.groupValues[2]) }
            ?: Regex("(?iu)premijski[ \\t]+razred[ \\t]*:?[ \\t]*(\\d{1,2})").find(text)?.let { m -> tr("razred {0}", m.groupValues[1]) }
            ?: Regex("(?iu)(bonus\\s*(razred)?|malus|sf-?klasse|schadenfreiheitsklasse|bonificaci[oó]n)\\s*[:]?\\s*([-+]?\\d{1,2}\\s?%|[-+]?\\d{1,2}(,\\d)?|SF\\s?\\d{1,2}|M\\d?)")
            .find(text)?.let { m -> (m.groupValues[1].trim() + " " + m.groupValues[3].trim()).trim() }

    private val PHONE = Regex("(?<![\\d,.])(\\+?\\d{1,4}(?:\\s?\\(0\\))?(?:[ /.-]?\\d{1,4}){2,5})(?!\\d|,\\d)")

    /** A phone number on a line with [label], or on the line after it. */
    private fun phoneNear(lines: List<String>, folded: List<String>, label: Regex): String? {
        for ((i, line) in folded.withIndex()) {
            if (!label.containsMatchIn(line)) continue
            for (candidate in listOf(lines[i], lines.getOrElse(i + 1) { "" })) {
                PHONE.findAll(candidate).map { it.value.trim() }
                    .firstOrNull { p -> p.count(Char::isDigit) in 6..15 && OcrParser.findDates(p).isEmpty() && !Regex("^\\d{1,3}([. ]\\d{3})+$").matches(p) }
                    ?.let { return it }
            }
        }
        return null
    }

    /**
     * Covers named on the policy page. The general terms describe every cover the insurer sells, so
     * only the text before them counts, and only short lines (a cover with its premium or sum).
     */
    fun covers(lines: List<String>, folded: List<String>, profile: InsurerProfile? = null): List<PolicyCover> {
        var end = folded.size
        var chars = 0
        for ((i, line) in folded.withIndex()) {
            chars += line.length
            // The terms, or the numbered clauses under the premium ("KL1027: ..."), describe what is not on this policy.
            if ((chars > 500 && TERMS.containsMatchIn(line)) || FOOTNOTE.containsMatchIn(line)) { end = i; break }
        }
        val found = linkedMapOf<Cover, PolicyCover>()
        var inEquipment = false
        for (i in 0 until end) {
            val line = folded[i]
            // The vehicle's extra equipment (alloy wheels, tinted glass, parking aids) and the casco base value are not covers.
            if (EQUIPMENT.containsMatchIn(line)) inEquipment = true
            else if (inEquipment && COVER_HEAD.containsMatchIn(line)) inEquipment = false
            if (inEquipment || NOT_COVER.containsMatchIn(line) || line.length > 140) continue
            combination(lines[i], profile)?.let { c ->
                found[c] = PolicyCover(c, name = lines[i].substringBefore(",").take(80), deductible = deductible(lines[i]).orEmpty())
                continue
            }
            val covers = coversIn(line, lines[i])
            for (c in covers) {
                if (c in found) continue
                found[c] = PolicyCover(c, name = lines[i].substringBefore(", POGOJI").substringBefore(", pogoji").take(80), sumInsured = sumInsured(lines[i]).orEmpty(), deductible = deductible(lines[i]).orEmpty())
            }
        }
        // A deductible printed on its own line belongs to the casco cover.
        val deductibleLine = (0 until end).firstOrNull { Regex("fransiz|soudelezb|selbstbeteiligung|selbstbehalt|franquicia|excess|deductible").containsMatchIn(folded[it]) }
        deductibleLine?.let { deductible(lines[it]) ?: deductible(lines.getOrElse(it + 1) { "" }) }?.let { d ->
            for (c in listOf(Cover.FULL_CASCO, Cover.PARTIAL_CASCO)) found[c]?.takeIf { it.deductible.isBlank() }?.let { found[c] = it.copy(deductible = d) }
        }
        return found.values.toList()
    }

    private val FOOTNOTE = Regex("^kl\\d{3,5}:")
    private val EQUIPMENT = Regex("^(dodatna oprema|oprema vozila|zusatzausstattung|sonderausstattung|equipamiento)")
    private val COVER_HEAD = Regex("^(zavarovanje|delna zavarovanja|asistenca|odkup|nezgodno|ao\\b)")
    private val NOT_COVER = Regex("^(osnova za|vrednost dodatne|zavarovalna vsota vozila|predpolice)|popust|doplacilo")

    /** A lettered partial casco combination of this insurer: "D brez franšize, POGOJI ...". */
    private fun combination(line: String, profile: InsurerProfile?): Cover? {
        if (profile == null || profile.combinations.isEmpty()) return null
        val m = Regex("^([A-Z])(?:[ \\t]*-?[ \\t]*(plus|premium))?[ \\t]+(brez|s|z)[ \\t]+fran", RegexOption.IGNORE_CASE).find(line.trim()) ?: return null
        return profile.combinations[m.groupValues[1].uppercase().first()]
    }

    /** A sum insured printed with a cover: the large amounts before its premium ("Za osebe: 6.450.000,00   854,41"). */
    private fun sumInsured(line: String): String? {
        val amounts = Regex("\\d{1,3}(?:\\.\\d{3})+(?:,\\d{2})?").findAll(line).map { it.value }.toList()
        val values = amounts.map { it.replace(".", "").replace(',', '.').toDouble() }
        return amounts.withIndex().firstOrNull { (i, _) -> values[i] >= 1000 && (i < amounts.lastIndex || OcrParser.amounts(line).size > 1) }?.value
            ?.let { "$it EUR" }
    }

    private fun coversIn(folded: String, original: String): List<Cover> {
        val out = mutableListOf<Cover>()
        when {
            Regex("\\bAO\\s*[-–]?\\s*(plus|PLUS|Plus|\\+)").containsMatchIn(original) || folded.contains("odgovornost plus") -> out += Cover.LIABILITY_PLUS
            Regex("\\bAO\\b").containsMatchIn(original) -> out += Cover.LIABILITY
        }
        val partial = Cover.PARTIAL_CASCO.words.any { folded.contains(it) }
        if (partial) out += Cover.PARTIAL_CASCO
        else if (Cover.FULL_CASCO.words.any { Regex("(?<![a-z])" + Regex.escape(it)).containsMatchIn(folded) }) out += Cover.FULL_CASCO
        for (c in Cover.entries) {
            if (c in out || c == Cover.FULL_CASCO || c == Cover.PARTIAL_CASCO || c == Cover.LIABILITY_PLUS) continue
            if (c == Cover.LIABILITY && Cover.LIABILITY_PLUS in out) continue
            if (c.words.any { w -> Regex("(?<![a-z])" + Regex.escape(w)).containsMatchIn(folded) }) out += c
        }
        return out
    }

    private fun deductible(line: String): String? {
        val l = InsuranceCheck.fold(line)
        // Sava writes "(fr. 0%)" after the cover; "brez franšize" means none.
        Regex("(?i)\\(fr\\.?\\s*(\\d{1,2}(?:,\\d)?\\s?%)").find(line)?.let { return it.groupValues[1].replace(" ", "") }
        if (Regex("brez fransiz|ohne selbstbeteiligung|sin franquicia|no excess").containsMatchIn(l)) return tr("brez franšize")
        if (!Regex("fransiz|soudelezb|selbstbeteiligung|selbstbehalt|sb\\b|franquicia|excess|deductible").containsMatchIn(l)) return null
        return Regex("(?i)(\\d{1,2}(,\\d)?\\s?%(\\s*(min|najmanj|mindestens|minimo|minimum)\\.?\\s*\\d[\\d.,]*\\s?(€|eur)?)?|\\d[\\d.]*(,\\d{2})?\\s?(€|eur|EUR))")
            .find(line)?.value?.trim()
    }
}
