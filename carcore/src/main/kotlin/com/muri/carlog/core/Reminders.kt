package com.muri.carlog.core

import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

enum class Status(private val sl: String, val rank: Int) {
    OVERDUE(N("Zapadlo"), 0),
    DUE_SOON(N("Kmalu"), 1),
    CHECK(N("Preveri"), 2),
    OK(N("V redu"), 3),
    UNKNOWN(N("Ni podatka"), 4);

    val label: String get() = tr(sl)
}

data class Reminder(
    /** Stable id, used to avoid repeating the same notification. */
    val key: String,
    val title: String,
    val detail: String,
    val status: Status,
    val category: Category? = null,
    val dueDate: LocalDate? = null,
    val dueKm: Int? = null,
    val lastDate: LocalDate? = null,
    val lastKm: Int? = null,
)

data class ReminderSettings(val soonDays: Int = 30, val soonKm: Int = 1_500, val kmStaleDays: Int = 45)

/** Odometer estimate from the readings we have (records, manual entries, first registration). */
data class KmEstimate(
    val km: Int,
    val asOf: LocalDate,
    val kmPerDay: Double?,
    val lastReadingDate: LocalDate,
    val lastReadingKm: Int,
) {
    /** Estimated reading on [date]. */
    fun at(date: LocalDate): Int =
        km + ((kmPerDay ?: 0.0) * ChronoUnit.DAYS.between(asOf, date)).roundToInt().coerceAtLeast(0)

    /** Day the odometer is expected to reach [target], or null without a driving rate. */
    fun dateFor(target: Int): LocalDate? {
        val rate = kmPerDay?.takeIf { it > 0.5 } ?: return null
        val days = ((target - km) / rate).roundToInt()
        return asOf.plusDays(days.toLong())
    }
}

/** Sections of the Status tab. */
enum class ReminderGroup(private val sl: String) {
    KM(N("Kilometri")),
    SERVICE(N("Servis in vzdrževanje")),
    PAPERS(N("Zavarovanje in registracija")),
    ISSUES(N("Odpoklici in znane težave"));

    val label: String get() = tr(sl)
}

object ReminderEngine {

    /** The section a reminder belongs to. */
    fun groupOf(r: Reminder): ReminderGroup = when {
        r.key.startsWith("km-") -> ReminderGroup.KM
        r.key == "registration" || r.key == "insurance" -> ReminderGroup.PAPERS
        r.key.startsWith("issue-") || r.key.startsWith("recalls-") -> ReminderGroup.ISSUES
        else -> ReminderGroup.SERVICE
    }

    /**
     * What is remembered when the owner hides a reminder: the kind of reminder, not this year's or
     * this record's copy of it, so a hidden tyre change or next service stays hidden.
     */
    fun hideKey(r: Reminder): String = when {
        r.key.startsWith("next-service-") -> "next-service"
        r.key.startsWith("tyres-winter-") -> "tyres-winter"
        r.key.startsWith("tyres-summer-") -> "tyres-summer"
        else -> r.key
    }

    /** The reminders the owner has not hidden. */
    fun visible(vehicle: Vehicle, reminders: List<Reminder>): List<Reminder> =
        if (vehicle.hiddenReminders.isEmpty()) reminders else reminders.filter { hideKey(it) !in vehicle.hiddenReminders }


    fun estimateKm(vehicle: Vehicle, records: List<ServiceRecord>, today: LocalDate): KmEstimate? {
        val points = buildList {
            records.forEach { r -> r.km?.let { add(r.date to it) } }
            if (vehicle.currentKm != null) add((vehicle.currentKmDate ?: today) to vehicle.currentKm)
        }.filter { !it.first.isAfter(today) }.sortedBy { it.first }
        if (points.isEmpty()) return null
        val latest = points.maxWith(compareBy<Pair<LocalDate, Int>> { it.first }.thenBy { it.second })
        // Recent readings describe current driving best; with too short a history,
        // first registration at 0 km anchors the average.
        val readingsSpan = ChronoUnit.DAYS.between(points.first().first, latest.first)
        val anchors = if (readingsSpan >= 90) points else points + listOfNotNull(vehicle.firstRegistration?.let { it to 0 })
        val earliest = anchors.minBy { it.first }
        val span = ChronoUnit.DAYS.between(earliest.first, latest.first)
        val rate = if (span >= 30 && latest.second > earliest.second) {
            (latest.second - earliest.second).toDouble() / span
        } else null
        val estimate = KmEstimate(latest.second, latest.first, rate, latest.first, latest.second)
        return estimate.copy(km = estimate.at(today), asOf = today)
    }

    fun reminders(
        vehicle: Vehicle,
        allRecords: List<ServiceRecord>,
        today: LocalDate = LocalDate.now(),
        settings: ReminderSettings = ReminderSettings(),
    ): List<Reminder> {
        val records = allRecords.filter { it.vehicleId == vehicle.id }.sortedByDescending { it.date }
        val km = estimateKm(vehicle, records, today)
        val out = mutableListOf<Reminder>()

        for (category in Category.entries) {
            val interval = vehicle.intervalFor(category, today) ?: continue
            out += intervalReminder(vehicle, category, interval, records, km, today, settings)
        }

        // Next service printed on the most recent document that has one.
        records.firstOrNull { it.nextServiceDate != null || it.nextServiceKm != null }?.let { r ->
            val newerService = records.any { it.date.isAfter(r.date) && Category.SERVICE in it.categories }
            if (!newerService) {
                out += dueReminder(
                    key = "next-service-${r.id}", title = tr("Naslednji servis (po servisnem nalogu)"),
                    category = Category.SERVICE, dueDate = r.nextServiceDate, dueKm = r.nextServiceKm,
                    lastDate = r.date, lastKm = r.km, km = km, today = today, settings = settings,
                    extra = r.workshop.ifBlank { null }?.let { tr("Servis: {0}", it) },
                )
            }
        }

        vehicle.registrationExpiry?.let {
            out += dateReminder("registration", tr("Registracija in tehnični pregled"), it, today, settings, Category.INSPECTION)
        }
        vehicle.insuranceExpiry?.let {
            out += dateReminder("insurance", tr("Zavarovanje (AO / kasko)"), it, today, settings, null)
        }
        if (vehicle.seasonalTyres) seasonalTyres(records, today)?.let { out += it }

        // Work the workshop recommended on the latest document that lists recommendations.
        records.firstOrNull { it.recommendations.isNotEmpty() }
            ?.takeIf { ChronoUnit.MONTHS.between(it.date, today) < 12 }
            ?.let { r ->
                r.recommendations.forEachIndexed { i, text ->
                    out += Reminder(
                        key = "rec-${r.id}-$i", title = tr("Priporočilo servisa"), detail = "$text (${fmt(r.date)})",
                        status = Status.CHECK, lastDate = r.date, lastKm = r.km,
                    )
                }
            }

        vehicle.insights?.let { out += insightReminders(it, km?.km) }

        if (km != null && ChronoUnit.DAYS.between(km.lastReadingDate, today) > settings.kmStaleDays) {
            out += Reminder(
                key = "km-stale", title = tr("Posodobite stanje kilometrov"),
                detail = tr("Zadnji vpis: {0} ({1}). Ocena danes: {2}. Opomniki po km so točni le s svežim stanjem.", fmtKm(km.lastReadingKm), fmt(km.lastReadingDate), fmtKm(km.km)),
                status = Status.CHECK,
            )
        } else if (km == null) {
            out += Reminder(
                key = "km-missing", title = tr("Vnesite stanje kilometrov"),
                detail = tr("Brez stanja kilometrov ni mogoče izračunati opomnikov po prevoženih km."),
                status = Status.CHECK,
            )
        }

        return out.sortedWith(compareBy<Reminder> { it.status.rank }.thenBy { it.dueDate ?: LocalDate.MAX })
    }

    /**
     * Recalls to check at the dealer, and known faults whose typical mileage the car is reaching
     * (from 10 000 km before the range to its end). Items the user marked as checked are skipped.
     */
    fun insightReminders(insights: VehicleInsights, km: Int?): List<Reminder> {
        val out = mutableListOf<Reminder>()
        if (insights.recalls.isNotEmpty()) {
            val key = "recalls-" + insights.recalls.map { it.id }.sorted().joinToString().hashCode().toUInt().toString(16)
            if (key !in insights.dismissed) {
                val names = insights.recalls.take(4).joinToString("; ") { it.component.ifBlank { it.id }.substringBefore(':').lowercase() }
                out += Reminder(
                    key = key,
                    title = tr("Odpoklici: {0} za ta model", insights.recalls.size),
                    detail = tr("Pri pooblaščenem servisu po VIN preverite, ali so bili opravljeni ({0}). Podrobnosti so v zavihku Težave.", names + if (insights.recalls.size > 4) " …" else ""),
                    status = Status.CHECK,
                )
            }
        }
        if (km != null) {
            insights.issues
                .filter { it.key !in insights.dismissed }
                .filter { i ->
                    val from = i.kmFrom ?: return@filter false
                    val to = i.kmTo ?: (from + 40_000)
                    km in (from - 10_000)..to
                }
                .sortedWith(compareBy<KnownIssue> { severityRank(it.severity) }.thenByDescending { it.reports ?: 0 })
                .distinctBy { it.key } // the same fault from NHTSA and from the AI
                .take(5)
                .forEach { i ->
                    val range = if (i.kmTo != null && i.kmTo != i.kmFrom) tr("{0} do {1}", fmtKm(i.kmFrom), fmtKm(i.kmTo)) else tr("okoli {0}", fmtKm(i.kmFrom))
                    out += Reminder(
                        key = i.key,
                        title = tr("Znana težava: {0}", i.title),
                        detail = tr("Pri tem modelu se pogosto pojavi pri {0} (vir: {1}). Ob naslednjem servisu naj preverijo.", range, tr(i.source)),
                        status = Status.CHECK,
                    )
                }
        }
        return out
    }

    private fun severityRank(s: String) = when (s.lowercase()) {
        "visoka", "high" -> 0
        "srednja", "medium" -> 1
        else -> 2
    }

    private fun intervalReminder(
        vehicle: Vehicle, category: Category, interval: IntervalSetting, records: List<ServiceRecord>,
        km: KmEstimate?, today: LocalDate, settings: ReminderSettings,
    ): Reminder {
        val last = lastDone(category, records)
        val intervalText = intervalText(interval)
        if (last == null) {
            // Never logged: only flag it when the car is already past the interval.
            val ageMonths = vehicle.firstRegistration?.let { ChronoUnit.MONTHS.between(it, today) }
            val pastKm = interval.km != null && km != null && km.km >= interval.km
            val pastAge = interval.months != null && ageMonths != null && ageMonths >= interval.months
            return Reminder(
                key = "interval-${category.name}", title = category.label, category = category,
                status = if (pastKm || pastAge) Status.CHECK else Status.UNKNOWN,
                detail = if (pastKm || pastAge) {
                    tr("Ni zapisa o menjavi, vozilo pa je že čez interval ({0}). Vnesite zadnjo menjavo ali preverite.", intervalText)
                } else tr("Ni zapisa. Interval: {0}.", intervalText),
            )
        }
        val dueDate = interval.months?.let { last.date.plusMonths(it.toLong()) }
        val dueKm = if (interval.km != null && last.km != null) last.km + interval.km else null
        return dueReminder(
            key = "interval-${category.name}", title = category.label, category = category,
            dueDate = dueDate, dueKm = dueKm, lastDate = last.date, lastKm = last.km,
            km = km, today = today, settings = settings, extra = tr("Interval: {0}", intervalText),
        )
    }

    /** Latest record that lists this kind of work (records are sorted newest first). */
    private fun lastDone(category: Category, records: List<ServiceRecord>): ServiceRecord? =
        records.firstOrNull { category in it.categories }

    private fun dueReminder(
        key: String, title: String, category: Category?, dueDate: LocalDate?, dueKm: Int?,
        lastDate: LocalDate?, lastKm: Int?, km: KmEstimate?, today: LocalDate, settings: ReminderSettings,
        extra: String?,
    ): Reminder {
        val daysLeft = dueDate?.let { ChronoUnit.DAYS.between(today, it) }
        val kmLeft = if (dueKm != null && km != null) dueKm - km.km else null
        val status = when {
            (daysLeft != null && daysLeft < 0) || (kmLeft != null && kmLeft < 0) -> Status.OVERDUE
            (daysLeft != null && daysLeft <= settings.soonDays) || (kmLeft != null && kmLeft <= settings.soonKm) -> Status.DUE_SOON
            daysLeft == null && kmLeft == null -> Status.UNKNOWN
            else -> Status.OK
        }
        // When the km limit will be reached first, show that projected day as the due date.
        val kmDate = dueKm?.let { km?.dateFor(it) }
        val effectiveDate = listOfNotNull(dueDate, kmDate).minOrNull()
        val parts = mutableListOf<String>()
        if (dueDate != null) parts += tr("do {0} ({1})", fmt(dueDate), daysText(daysLeft!!))
        if (dueKm != null) {
            parts += tr("pri {0}", fmtKm(dueKm)) + (kmLeft?.let { " (${kmLeftText(it)})" } ?: "")
            if (kmDate != null && (dueDate == null || kmDate.isBefore(dueDate))) parts += tr("glede na vožnjo okoli {0}", fmt(kmDate))
        }
        val lastText = lastDate?.let { tr("Zadnjič: {0}", fmt(it) + (lastKm?.let { k -> ", ${fmtKm(k)}" } ?: "")) }
        return Reminder(
            key = key, title = title, category = category, status = status,
            detail = listOfNotNull(parts.joinToString(", ").ifBlank { null }, lastText, extra).joinToString("\n"),
            dueDate = effectiveDate, dueKm = dueKm, lastDate = lastDate, lastKm = lastKm,
        )
    }

    private fun dateReminder(
        key: String, title: String, date: LocalDate, today: LocalDate, settings: ReminderSettings, category: Category?,
    ): Reminder {
        val days = ChronoUnit.DAYS.between(today, date)
        val status = when {
            days < 0 -> Status.OVERDUE
            days <= settings.soonDays -> Status.DUE_SOON
            else -> Status.OK
        }
        return Reminder(key, title, tr("Poteče {0} ({1})", fmt(date), daysText(days)), status, category, dueDate = date)
    }

    /**
     * Slovenia: winter equipment is mandatory from 15 November to 15 March (in winter conditions).
     * Reminds from 15 October to fit winter tyres and from 15 March to switch back.
     */
    fun seasonalTyres(records: List<ServiceRecord>, today: LocalDate): Reminder? {
        val md = MonthDay.from(today)
        val lastWinter = records.firstOrNull { Category.TYRES_WINTER in it.categories }?.date
        val lastSummer = records.firstOrNull { Category.TYRES_SUMMER in it.categories }?.date
        val winterOn = lastWinter != null && (lastSummer == null || lastWinter.isAfter(lastSummer))

        val inWinterPrep = md >= MonthDay.of(10, 15) || md < MonthDay.of(3, 15)
        if (inWinterPrep && !winterOn) {
            val seasonStart = if (today.monthValue >= 10) today.year else today.year - 1
            val deadline = LocalDate.of(seasonStart, 11, 15)
            val status = when {
                lastWinter == null && lastSummer == null -> Status.CHECK // nothing logged yet: may already be fitted
                !today.isBefore(deadline) -> Status.OVERDUE
                else -> Status.DUE_SOON
            }
            return Reminder(
                key = "tyres-winter-$seasonStart", title = Category.TYRES_WINTER.label, category = Category.TYRES_WINTER,
                status = status, dueDate = deadline,
                detail = tr("Zimska oprema je obvezna od 15. 11. do 15. 3. (v zimskih razmerah).") + " " +
                    (lastSummer?.let { tr("Zadnja menjava na letne: {0}.", fmt(it)) } ?: tr("Ni zapisa o menjavi.")),
            )
        }
        val inSummerPrep = md >= MonthDay.of(3, 15) && md <= MonthDay.of(5, 15)
        if (inSummerPrep && winterOn) {
            return Reminder(
                key = "tyres-summer-${today.year}", title = Category.TYRES_SUMMER.label, category = Category.TYRES_SUMMER,
                status = Status.DUE_SOON, dueDate = LocalDate.of(today.year, 4, 30),
                detail = tr("Obdobje zimske opreme se je končalo 15. 3. Zimske pnevmatike se poleti hitreje obrabijo in slabše zavirajo.") + " " +
                    tr("Na zimske ste zamenjali {0}.", fmt(lastWinter!!)),
            )
        }
        return null
    }

    fun intervalText(interval: IntervalSetting): String = listOfNotNull(
        interval.km?.let { fmtKm(it) },
        interval.months?.let { monthsText(it) },
    ).joinToString(tr(" ali ")) + if (interval.km != null && interval.months != null) " " + tr("(kar prej nastopi)") else ""

    private fun monthsText(m: Int): String = when {
        m % 12 == 0 -> trn(m / 12, "{0} leto|{0} leti|{0} leta|{0} let")
        else -> tr("{0} mes.", m)
    }

    private fun daysText(days: Long): String = when {
        days < 0 -> trn(-days, "pred {0} dnevom|pred {0} dnevoma|pred {0} dnevi|pred {0} dnevi")
        days == 0L -> tr("danes")
        days == 1L -> tr("jutri")
        else -> trn(days, "čez {0} dan|čez {0} dneva|čez {0} dni|čez {0} dni")
    }

    private fun kmLeftText(kmLeft: Int): String =
        if (kmLeft < 0) tr("{0} čez", fmtKm(-kmLeft)) else tr("še {0}", fmtKm(kmLeft))
}

fun fmtKm(km: Int?): String = if (km == null) "? km" else fmtNum(km) + " km"
