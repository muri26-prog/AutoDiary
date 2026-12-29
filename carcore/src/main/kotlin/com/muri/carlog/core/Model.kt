@file:UseSerializers(LocalDateSerializer::class)

package com.muri.carlog.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

/**
 * Kinds of work that get logged. [km] and [months] are generic default intervals, used until
 * the user (or Claude's research for the exact model) sets vehicle-specific ones.
 * null means "no fixed interval": the work is logged, but only wear or a workshop decides when.
 */
enum class Category(private val sl: String, val km: Int?, val months: Int?) {
    SERVICE(N("Redni servis (pregled)"), 30_000, 24),
    OIL(N("Motorno olje in oljni filter"), 15_000, 12),
    AIR_FILTER(N("Zračni filter"), 30_000, 24),
    CABIN_FILTER(N("Filter kabine (klima)"), 15_000, 12),
    FUEL_FILTER(N("Filter goriva"), 60_000, 48),
    SPARK_PLUGS(N("Vžigalne svečke"), 60_000, 48),
    GLOW_PLUGS(N("Grelne svečke"), null, null),
    TIMING_BELT(N("Zobati jermen in vodna črpalka"), 120_000, 72),
    AUX_BELT(N("Pomožni (klinasti) jermen"), null, null),
    BRAKE_FLUID(N("Zavorna tekočina"), null, 24),
    BRAKES_FRONT(N("Zavore spredaj (ploščice, diski)"), null, null),
    BRAKES_REAR(N("Zavore zadaj (ploščice, diski)"), null, null),
    COOLANT(N("Hladilna tekočina"), null, 60),
    GEARBOX_OIL(N("Olje menjalnika"), null, null),
    AC_SERVICE(N("Servis klime"), null, 24),
    BATTERY(N("Akumulator"), null, null),
    WIPERS(N("Metlice brisalcev"), null, 12),
    TYRES_WINTER(N("Menjava na zimske pnevmatike"), null, null),
    TYRES_SUMMER(N("Menjava na letne pnevmatike"), null, null),
    TYRES_NEW(N("Nove pnevmatike"), null, 72),
    ALIGNMENT(N("Geometrija koles"), null, null),
    SUSPENSION(N("Podvozje in vzmetenje"), null, null),
    EXHAUST(N("Izpušni sistem"), null, null),
    INSPECTION(N("Tehnični pregled"), null, null),
    REPAIR(N("Popravilo"), null, null),
    LABOUR(N("Delo"), null, null),
    OTHER(N("Drugo"), null, null);

    val label: String get() = tr(sl)

    val hasDefaultInterval: Boolean get() = km != null || months != null

    companion object {
        fun parse(value: String?): Category =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: OTHER
    }
}

/** A vehicle-specific interval. Overrides [Category.km]/[Category.months] when present. */
@Serializable
data class IntervalSetting(
    val km: Int? = null,
    val months: Int? = null,
    val enabled: Boolean = true,
    /** Short explanation, e.g. "po podatkih proizvajalca, LongLife" or "veriga, brez intervala". */
    val note: String = "",
    /** Where it came from: "ročno", "Claude" (with sources in the vehicle's research). */
    val source: String = "",
)

@Serializable
data class Vehicle(
    val id: String = newId(),
    val vin: String = "",
    val make: String = "",
    val model: String = "",
    val variant: String = "",
    val year: Int? = null,
    val engine: String = "",
    val engineCode: String = "",
    val fuel: String = "",
    val powerKw: Int? = null,
    val displacementCcm: Int? = null,
    val transmission: String = "",
    val plate: String = "",
    val firstRegistration: LocalDate? = null,
    /** Odometer reading entered by the user and the day it was read. */
    val currentKm: Int? = null,
    val currentKmDate: LocalDate? = null,
    /** In Slovenia registration validity follows the roadworthiness test (tehnični pregled). */
    val registrationExpiry: LocalDate? = null,
    val insuranceExpiry: LocalDate? = null,
    /** Scanned pages of the registration certificate, stored by the app next to the data file. */
    val registrationPages: List<String> = emptyList(),
    val registrationScanned: LocalDate? = null,
    /** The current insurance policy, scanned or entered by hand. */
    val insurance: InsurancePolicy? = null,
    /** false for all-season tyres: no seasonal change reminders. */
    val seasonalTyres: Boolean = true,
    val intervals: Map<Category, IntervalSetting> = emptyMap(),
    val scheduleResearch: ScheduleResearch? = null,
    /** Recalls and known faults found online for this model. */
    val insights: VehicleInsights? = null,
    /** Everything collected about the car from its VIN, documents and free databases. */
    val profile: VehicleProfile? = null,
    val notes: String = "",
    /** Reminders the owner does not want to see, by [ReminderEngine.hideKey]. */
    val hiddenReminders: List<String> = emptyList(),
) {
    val title: String
        get() = listOf(make, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { tr("Vozilo") }

    val subtitle: String
        get() = listOfNotNull(
            year?.toString(), variant.ifBlank { null }, engine.ifBlank { null }, plate.ifBlank { null },
        ).joinToString(" · ")

    /** The interval that applies: the vehicle's own setting, else the generic default. null if disabled or none. */
    fun intervalFor(category: Category, today: LocalDate = LocalDate.now()): IntervalSetting? {
        val own = intervals[category]
        if (own != null) return own.takeIf { it.enabled && (it.km != null || it.months != null) }
        if (category == Category.SERVICE && isOld(today)) return null
        return if (category.hasDefaultInterval) IntervalSetting(category.km, category.months, source = N("privzeto")) else null
    }

    /** Full years since first registration (or the middle of the model year). */
    fun ageYears(today: LocalDate = LocalDate.now()): Int? =
        (firstRegistration ?: year?.let { LocalDate.of(it, 7, 1) })?.let { java.time.temporal.ChronoUnit.YEARS.between(it, today).toInt() }

    /**
     * Older than [OLD_YEARS]: no regular service package by default; oil, filters, belts and the
     * other jobs keep their own reminders. A service interval set by hand still applies.
     */
    fun isOld(today: LocalDate = LocalDate.now()): Boolean = (ageYears(today) ?: 0) >= OLD_YEARS

    companion object {
        const val OLD_YEARS = 8
    }
}

@Serializable
data class ScheduleResearch(
    val researchedOn: LocalDate,
    val summary: String,
    val sources: List<Source> = emptyList(),
)

@Serializable
data class Source(val title: String, val url: String)

/** One piece of technical data, e.g. "Emisijski razred" = "Euro 6", with where it came from. */
@Serializable
data class Spec(val label: String, val value: String, val source: String = "")

/** Crash-test stars (1-5) from the US NHTSA programme. */
@Serializable
data class SafetyRating(
    val description: String,
    val overall: Int? = null,
    val front: Int? = null,
    val side: Int? = null,
    val rollover: Int? = null,
    val pictureUrl: String = "",
)

@Serializable
data class VehicleProfile(
    val updated: LocalDate,
    val specs: List<Spec> = emptyList(),
    val imageUrl: String = "",
    /** CarPicture.key of the vehicle the picture was searched for; another search runs when it changes. */
    val imageFor: String = "",
    /** Short description of the model generation (Wikipedia). */
    val about: String = "",
    val aboutTitle: String = "",
    val aboutUrl: String = "",
    val safety: SafetyRating? = null,
) {
    /** Replaces the data from [source] with [items]; data from other sources stays. */
    fun withSpecs(source: String, items: List<Spec>): VehicleProfile =
        copy(specs = specs.filterNot { it.source == source } + items.map { it.copy(source = source) }.distinctBy { it.label })

    fun value(label: String): String? = specs.firstOrNull { it.label == label }?.value
}

/** Adds or replaces the data from one source in the vehicle's profile. */
fun Vehicle.withSpecs(source: String, items: List<Spec>, today: LocalDate): Vehicle {
    if (items.isEmpty() && profile == null) return this
    val base = profile ?: VehicleProfile(today)
    return copy(profile = base.withSpecs(source, items).copy(updated = today))
}

/** A recall / factory campaign for the model. */
@Serializable
data class Recall(
    /** Campaign number, or a title when the source has none. */
    val id: String,
    val date: LocalDate? = null,
    val component: String = "",
    val summary: String = "",
    val consequence: String = "",
    val remedy: String = "",
    /** Where it comes from, e.g. "NHTSA (ZDA)" or the AI that found it. */
    val source: String = "",
    val url: String = "",
    /** Models, production period and type approvals the campaign names. */
    val affected: String = "",
    /** Why the app thinks it applies to this vehicle. */
    val match: String = "",
    /** The manufacturer's own recall page, when the source names one. */
    val manufacturerUrl: String = "",
)

/** One owner's report behind a known fault. */
@Serializable
data class IssueExample(
    val text: String,
    val km: Int? = null,
    val date: LocalDate? = null,
    val crash: Boolean = false,
    val fire: Boolean = false,
    val id: String = "",
)

/** A fault that owners of this model report, ideally with the mileage at which it shows up. */
@Serializable
data class KnownIssue(
    val title: String,
    val component: String = "",
    val kmFrom: Int? = null,
    val kmTo: Int? = null,
    /** Number of owner complaints behind it, when counted. */
    val reports: Int? = null,
    /** "visoka", "srednja", "nizka" or empty. */
    val severity: String = "",
    val description: String = "",
    val fix: String = "",
    val source: String = "",
    val links: List<Source> = emptyList(),
    /** A few owner reports, preferably with the mileage stated. */
    val examples: List<IssueExample> = emptyList(),
) {
    val key: String get() = "issue-" + (component + "|" + title).lowercase().hashCode().toUInt().toString(16)
}

@Serializable
data class VehicleInsights(
    val updated: LocalDate,
    val recalls: List<Recall> = emptyList(),
    val issues: List<KnownIssue> = emptyList(),
    /** What each source returned, for the user (e.g. "NHTSA: model ni prodajan v ZDA"). */
    val notes: List<String> = emptyList(),
    val summary: String = "",
    /** Reminder keys the user marked as checked. */
    val dismissed: Set<String> = emptySet(),
)

@Serializable
data class ServiceItem(
    val category: Category = Category.OTHER,
    val description: String = "",
    val partNumber: String = "",
    val quantity: String = "",
    val cost: Double? = null,
    /** e.g. "spredaj", "zadaj levo"; free text from the document. */
    val position: String = "",
    /** Only while a scan is parsed: the amount was written by hand on the document. */
    @kotlinx.serialization.Transient val writtenByHand: Boolean = false,
)

@Serializable
data class ServiceRecord(
    val id: String = newId(),
    val vehicleId: String,
    val date: LocalDate,
    val km: Int? = null,
    val workshop: String = "",
    val documentNumber: String = "",
    val totalCost: Double? = null,
    val currency: String = "EUR",
    val items: List<ServiceItem> = emptyList(),
    /** Work the workshop recommended but did not do. Shown as "check" reminders. */
    val recommendations: List<String> = emptyList(),
    /** Next service as printed on the document (sticker or invoice), if any. */
    val nextServiceDate: LocalDate? = null,
    val nextServiceKm: Int? = null,
    val notes: String = "",
    /** File names of scanned pages, stored by the app next to the data file. */
    val attachments: List<String> = emptyList(),
    val scanned: Boolean = false,
    /** Text read from the scanned pages on the phone, kept so it can be looked at later. */
    val scanText: String = "",
) {
    val categories: Set<Category> get() = items.map { it.category }.toSet()
}

/** Everything the app stores, as one JSON document (also the backup format). */
@Serializable
data class AppData(
    val version: Int = 1,
    val vehicles: List<Vehicle> = emptyList(),
    val records: List<ServiceRecord> = emptyList(),
    /** Readings through an OBD adapter, newest first. */
    val obdReports: List<ObdReport> = emptyList(),
) {
    fun obdFor(vehicleId: String): List<ObdReport> = obdReports.filter { it.vehicleId == vehicleId }.sortedByDescending { it.date }

    fun recordsFor(vehicleId: String): List<ServiceRecord> =
        records.filter { it.vehicleId == vehicleId }.sortedWith(compareByDescending<ServiceRecord> { it.date }.thenByDescending { it.km ?: 0 })

    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        val JSON = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = false }
        fun decode(text: String): AppData = if (text.isBlank()) AppData() else JSON.decodeFromString(serializer(), text)
    }
}

fun newId(): String = UUID.randomUUID().toString()

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}
