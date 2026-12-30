package com.muri.carlog.ui

import com.muri.carlog.core.CoverageAnswer
import com.muri.carlog.core.InsuranceParser
import com.muri.carlog.core.InsurancePolicy
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.muri.carlog.core.AppData
import com.muri.carlog.core.CarAi
import com.muri.carlog.core.CarPicture
import com.muri.carlog.core.VehicleProfile
import com.muri.carlog.core.WikiCar
import com.muri.carlog.core.Category
import com.muri.carlog.core.IntervalSetting
import com.muri.carlog.core.ObdAnalysis
import com.muri.carlog.core.ObdReport
import com.muri.carlog.core.ReminderEngine
import com.muri.carlog.core.ReminderSettings
import com.muri.carlog.core.ScanResult
import com.muri.carlog.core.ScheduleResearch
import com.muri.carlog.core.ServiceRecord
import com.muri.carlog.core.ServiceItem
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.GateCache
import com.muri.carlog.core.NhtsaSafety
import com.muri.carlog.core.SafetyGate
import com.muri.carlog.core.OcrParser
import com.muri.carlog.core.SafetyReport
import com.muri.carlog.core.VehicleInsights
import com.muri.carlog.core.fmt
import com.muri.carlog.core.VinDecoder
import com.muri.carlog.core.DecoderText
import com.muri.carlog.core.VehicleLookup
import com.muri.carlog.notify.ReminderWorker
import com.muri.carlog.ocr.OcrReader
import com.muri.carlog.storage.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import com.muri.carlog.core.tr
import com.muri.carlog.core.I18n

sealed interface Screen {
    data object Vehicles : Screen
    data class VehicleEdit(val vehicleId: String?) : Screen
    data class VehicleDetail(val vehicleId: String) : Screen
    data class Scan(val vehicleId: String) : Screen
    data class RecordEdit(val vehicleId: String, val recordId: String?) : Screen
    data class RecordDetail(val recordId: String) : Screen
    data class Intervals(val vehicleId: String) : Screen
    data object Settings : Screen
    /** A web VIN decoder in the in-app browser, read automatically into the vehicle draft. */
    data class WebDecoder(val name: String, val url: String) : Screen
    /** Diagnosis and live dashboard through an OBD adapter. */
    data class Obd(val vehicleId: String) : Screen
    /** The vehicle's insurance policy, the coverage check and search. */
    data class Insurance(val vehicleId: String) : Screen
    data class InsuranceScan(val vehicleId: String) : Screen
    data class InsuranceEdit(val vehicleId: String) : Screen
    /** Scanning the registration certificate of a saved vehicle (from the Data tab). */
    data class RegistrationScan(val vehicleId: String) : Screen
}

/** A policy being reviewed after a scan or edited by hand. */
data class InsuranceDraft(
    val policy: InsurancePolicy,
    val isNew: Boolean,
    val pages: List<File> = emptyList(),
    val warnings: List<String> = emptyList(),
)

/** What the vehicle editor is working on, including Claude's read-out of a document or VIN. */
data class VehicleDraft(
    val vehicle: Vehicle,
    val isNew: Boolean,
    val aiNote: String? = null,
    /** Pages of the registration certificate to keep with the vehicle when it is saved. */
    val pages: List<File> = emptyList(),
)

/** A service record being entered by hand or reviewed after a scan. */
data class RecordDraft(
    val record: ServiceRecord,
    val isNew: Boolean,
    val pages: List<File> = emptyList(),
    val scan: ScanResult? = null,
)

/** Longest scanned text kept with a record. */
private const val SCAN_TEXT_MAX = 50_000

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    private val ocr by lazy { OcrReader(app) }
    private val history = ArrayDeque<Screen>()
    private var job: Job? = null

    var data by mutableStateOf(store.load())
        private set

    /** The language texts are shown in; the screens are composed again when it changes. */
    var lang by mutableStateOf(I18n.lang)
        private set

    /** The user's choice: "" follows the phone. */
    var languageSetting by mutableStateOf(store.language)
        private set

    fun setLanguage(code: String) {
        store.language = code
        languageSetting = code
        lang = I18n.lang
        obd.refreshFindings()
    }

    /** Colour theme chosen in Settings. */
    var colors by mutableStateOf(AppColors.of(store.colors))
        private set

    fun chooseColors(value: AppColors) {
        store.colors = value.key
        colors = value
    }

    var screen by mutableStateOf<Screen>(Screen.Vehicles)
        private set
    var apiKey by mutableStateOf(store.apiKey)
        private set
    var model by mutableStateOf(store.model)
        private set
    var provider by mutableStateOf(store.provider)
        private set
    var openAiKey by mutableStateOf(store.openAiKey)
        private set
    var openAiModel by mutableStateOf(store.openAiModel)
        private set

    /** Progress text while Claude works; null when idle. */
    var busy by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    var vehicleDraft by mutableStateOf<VehicleDraft?>(null)
        private set
    var recordDraft by mutableStateOf<RecordDraft?>(null)
        private set
    /** Pages collected on the scan screen before Claude reads them. */
    var pages by mutableStateOf<List<File>>(emptyList())
        private set

    val usesOpenAi: Boolean get() = provider == "openai"
    val hasAi: Boolean get() = if (usesOpenAi) openAiKey.isNotBlank() else apiKey.isNotBlank()
    /** Name of the selected AI, for buttons and progress messages. */
    val aiName: String get() = if (usesOpenAi) "ChatGPT" else "Claude"

    private fun newAi(): CarAi = if (usesOpenAi) CarAi.openAi(openAiKey, openAiModel) else CarAi.anthropic(apiKey, model)
    val reminderSettings: ReminderSettings get() = ReminderSettings(store.soonDays, store.soonKm)

    // --- Navigation ------------------------------------------------------------------

    fun open(target: Screen) {
        history.addLast(screen)
        screen = target
    }

    fun back() {
        if (busy != null) cancelWork()
        // The OBD connection stays when leaving its screen: only "Prekini" or closing the app ends it.
        screen = history.removeLastOrNull() ?: Screen.Vehicles
    }

    private fun replace(target: Screen) {
        screen = target
    }

    // --- Model pictures ------------------------------------------------------------------

    /** Searches already started in this session, so a car without an article is not asked again and again. */
    private val pictureSearches = mutableSetOf<String>()

    init {
        fetchMissingPictures()
    }

    /** Looks up the usual Wikipedia picture of each car's model and generation, once per make/model/year. */
    private fun fetchMissingPictures() = data.vehicles.forEach { fetchPicture(it.id) }

    private fun fetchPicture(vehicleId: String, manual: Boolean = false) {
        val v = vehicle(vehicleId) ?: return
        val key = CarPicture.key(v)
        if (v.make.isBlank() || v.model.isBlank()) {
            if (manual) message = tr("Za sliko vpišite znamko in model vozila.")
            return
        }
        if (!manual && (v.profile?.imageFor == key || !pictureSearches.add(key))) return
        if (manual) message = tr("Iščem sliko …")
        viewModelScope.launch {
            val year = v.year ?: v.firstRegistration?.year
            val generation = v.vin.takeIf { it.length == 17 }?.let { VinDecoder.decode(it, LocalDate.now()).generation }
            // On a network error nothing is stored, so the next start tries again.
            val found = runCatching { WikiCar.lookup(v.make, v.model, generation, year) }.getOrElse {
                if (manual) message = tr("Wikipedia trenutno ni dosegljiva ({0}). Poskusite kasneje.", it.message ?: tr("napaka omrežja"))
                return@launch
            }
            val current = vehicle(vehicleId)?.takeIf { CarPicture.key(it) == key } ?: return@launch
            if (found == null || found.imageUrl.isBlank()) {
                // Not stored: the next start searches again (a model name may be completed meanwhile).
                if (manual) message = tr("Za \"{0}\" na Wikipediji ni slike. Preverite znamko in model (npr. \"Octavia\", ne \"Octavia Combi RS\").", CarPicture.wikiName(v.make, v.model))
                return@launch
            }
            val profile = current.profile ?: VehicleProfile(updated = LocalDate.now())
            val updated = profile.copy(
                imageUrl = found.imageUrl,
                imageFor = key,
                about = profile.about.ifBlank { found.extract },
                aboutTitle = profile.aboutTitle.ifBlank { found.title },
                aboutUrl = profile.aboutUrl.ifBlank { found.url },
            )
            commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) current.copy(profile = updated) else it }))
            if (manual) message = tr("Slika: {0}", found.title)
        }
    }

    /** Searches the model picture again (tap on the picture in the vehicle header). */
    fun refreshPicture(vehicleId: String) = fetchPicture(vehicleId, manual = true)

    fun vehicle(id: String): Vehicle? = data.vehicles.firstOrNull { it.id == id }
    fun record(id: String): ServiceRecord? = data.records.firstOrNull { it.id == id }
    fun records(vehicleId: String): List<ServiceRecord> = data.recordsFor(vehicleId)
    /** Reminders the owner has not hidden: header counts, list badges. */
    fun reminders(vehicle: Vehicle) = ReminderEngine.visible(vehicle, allReminders(vehicle))

    /** Every reminder, hidden ones included (the Status tab lists those apart). */
    fun allReminders(vehicle: Vehicle) = ReminderEngine.reminders(vehicle, data.records, LocalDate.now(), reminderSettings)

    /** Hides a reminder for good, or shows it again. */
    fun setReminderHidden(vehicleId: String, hideKey: String, hidden: Boolean) {
        val v = vehicle(vehicleId) ?: return
        val keys = if (hidden) (v.hiddenReminders + hideKey).distinct() else v.hiddenReminders - hideKey
        commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) v.copy(hiddenReminders = keys) else it }))
    }

    private fun commit(newData: AppData) {
        data = newData
        store.save(newData)
    }

    // --- OBD adapter ----------------------------------------------------------------------

    val obd = ObdController(
        context = app,
        store = store,
        scope = viewModelScope,
        vehicle = ::vehicle,
        estimatedKm = { id -> vehicle(id)?.let { ReminderEngine.estimateKm(it, records(id), LocalDate.now())?.km } },
        save = ::saveObdReport,
        history = { id -> data.obdFor(id) },
    )

    fun obdReports(vehicleId: String): List<ObdReport> = data.obdFor(vehicleId)

    fun openObd(vehicleId: String) {
        obd.prepare(vehicleId, obdReports(vehicleId).firstOrNull())
        open(Screen.Obd(vehicleId))
    }

    /**
     * Keeps a reading in the history (the last 50 per vehicle) and fills in what the car told:
     * the VIN when the app has none, and the odometer when it is higher than the one entered.
     */
    private fun saveObdReport(report: ObdReport) {
        val v = vehicle(report.vehicleId)
        var vehicles = data.vehicles
        if (v != null) {
            var nv: Vehicle = v
            if (nv.vin.isBlank() && report.vin.isNotBlank()) nv = nv.copy(vin = report.vin)
            report.odometerKm?.let { km -> if ((nv.currentKm ?: 0) < km) nv = nv.copy(currentKm = km, currentKmDate = report.date) }
            if (nv != v) vehicles = vehicles.map { if (it.id == v.id) nv else it }
        }
        val others = data.obdReports.filterNot { it.vehicleId == report.vehicleId }
        commit(data.copy(vehicles = vehicles, obdReports = listOf(report) + data.obdFor(report.vehicleId).take(49) + others))
        message = tr("Meritev shranjena: {0}.", ObdAnalysis.summary(report))
        ReminderWorker.runNow(getApplication())
    }

    fun deleteObdReport(id: String) {
        commit(data.copy(obdReports = data.obdReports.filterNot { it.id == id }))
    }

    override fun onCleared() {
        obd.disconnect()
        super.onCleared()
    }

    // --- Vehicles --------------------------------------------------------------------

    fun startVehicleEdit(vehicleId: String?) {
        val existing = vehicleId?.let(::vehicle)
        vehicleDraft = VehicleDraft(existing ?: Vehicle(), isNew = existing == null)
        open(Screen.VehicleEdit(vehicleId))
    }

    fun updateVehicleDraft(change: (Vehicle) -> Vehicle) {
        vehicleDraft = vehicleDraft?.let { it.copy(vehicle = change(it.vehicle)) }
    }

    fun saveVehicle() {
        val draft = vehicleDraft ?: return
        var v = draft.vehicle.copy(vin = VinDecoder.normalize(draft.vehicle.vin).takeIf { draft.vehicle.vin.isNotBlank() }.orEmpty())
        if (v.currentKm != null && v.currentKmDate == null) v = v.copy(currentKmDate = LocalDate.now())
        val old = vehicle(v.id)
        if (draft.pages.isNotEmpty()) {
            // A new scan of the registration certificate replaces the stored one.
            store.deleteAttachments(registrationFolder(v.id))
            v = v.copy(registrationPages = store.keepPages(registrationFolder(v.id), draft.pages), registrationScanned = LocalDate.now())
        }
        // A safety check may have finished while the editor was open: keep its result.
        v = v.copy(insights = old?.insights ?: v.insights)
        commit(data.copy(vehicles = data.vehicles.filterNot { it.id == v.id } + v))
        vehicleDraft = null
        val modelChanged = old == null || old.make != v.make || old.model != v.model || old.year != v.year
        if (modelChanged && v.make.isNotBlank() && v.model.isNotBlank() && safetyYear(v) != null) {
            checkSafetyInBackground(v.id)
        }
        fetchPicture(v.id)
        if (draft.isNew) {
            history.clear()
            history.addLast(Screen.Vehicles)
            screen = Screen.VehicleDetail(v.id)
        } else {
            back()
        }
        ReminderWorker.runNow(getApplication())
    }

    fun deleteVehicle(id: String) {
        data.records.filter { it.vehicleId == id }.forEach { store.deleteAttachments(it.id) }
        vehicle(id)?.insurance?.let { store.deleteAttachments(InsurancePolicy.pagesFolder(it.id)) }
        store.deleteAttachments(registrationFolder(id))
        commit(
            data.copy(
                vehicles = data.vehicles.filterNot { it.id == id }, records = data.records.filterNot { it.vehicleId == id },
                obdReports = data.obdReports.filterNot { it.vehicleId == id },
            ),
        )
        history.clear()
        vehicleDraft = null
        screen = Screen.Vehicles
    }

    fun updateKm(vehicleId: String, km: Int) {
        val v = vehicle(vehicleId) ?: return
        commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) v.copy(currentKm = km, currentKmDate = LocalDate.now()) else it }))
        ReminderWorker.runNow(getApplication())
    }

    /** Reads the VIN plate / registration certificate on the collected pages into the vehicle draft. */
    fun readVehicleFromPages(useAi: Boolean = hasAi, onDone: () -> Unit = {}) {
        val files = pages
        if (files.isEmpty()) return
        if (!useAi) {
            readVehicleOnPhone(files, onDone)
            return
        }
        val vin = vehicleDraft?.vehicle?.vin?.takeIf { it.isNotBlank() }?.let { VinDecoder.decode(it) }
        runAi(tr("{0} bere dokument …", aiName)) { ai ->
            val info = ai.readVehicle(files.map(store::toAttachment), vin, LocalDate.now())
            vehicleDraft = vehicleDraft?.let { d ->
                d.copy(
                    vehicle = info.applyTo(d.vehicle, LocalDate.now()),
                    aiNote = info.rawText ?: listOf(info.notes, info.confidence.ifBlank { null }?.let { tr("Zanesljivost: {0}", it) })
                        .filter { !it.isNullOrBlank() }.joinToString("\n"),
                )
            }
            clearPages()
            onDone()
        }
    }

    /**
     * Free path: text recognition on the phone, rule-based reading of VIN and registration fields,
     * then the free NHTSA database for model and engine when a VIN was found.
     */
    private fun readVehicleOnPhone(files: List<File>, onDone: () -> Unit = {}) {
        runLocal(tr("Berem besedilo na telefonu …")) {
            val text = ocr.read(files)
            val info = OcrParser.parseVehicle(text, LocalDate.now())
            var note = info.notes
            val decoded = info.vin.takeIf { it.isNotBlank() }?.let { VinDecoder.decode(it) }
            if (decoded != null) note += "\nVIN: ${info.vin} (${decoded.summary()})"
            vehicleDraft = vehicleDraft?.let { d ->
                val read = info.applyTo(d.vehicle, LocalDate.now())
                d.copy(
                    vehicle = read.copy(
                        model = read.model.ifBlank { decoded?.model.orEmpty() },
                        variant = read.variant.ifBlank { decoded?.generation.orEmpty() },
                    ),
                    aiNote = note,
                )
            }
            if (info.vin.isNotBlank()) {
                busy = tr("Zbiram podatke o vozilu …")
                val base = vehicleDraft?.vehicle
                if (base != null) {
                    val report = runCatching { VehicleLookup.fromVin(base, LocalDate.now()) }
                        .getOrElse { e -> if (e is CancellationException) throw e else null }
                    if (report != null) {
                        note += "\n\n" + report.lines.joinToString("\n")
                        // Values read from the document win; the lookup only fills what is still empty.
                        vehicleDraft = vehicleDraft?.copy(vehicle = report.vehicle, aiNote = note)
                    }
                }
            }
            if (text.isBlank()) {
                error = tr("Na sliki ni bilo prepoznanega besedila. Poskusite z ostrejšo, bolje osvetljeno fotografijo.")
                return@runLocal
            }
            clearPages()
            onDone()
        }
    }

    // --- Registration certificate of a saved vehicle (Data tab) -----------------------

    private fun registrationFolder(vehicleId: String) = "registration-$vehicleId"

    fun startRegistrationScan(vehicleId: String) {
        clearPages()
        open(Screen.RegistrationScan(vehicleId))
    }

    /**
     * Reads the certificate into a copy of the vehicle and opens the editor to check it; the pages
     * are kept with the vehicle when it is saved.
     */
    fun readRegistration(vehicleId: String, useAi: Boolean = hasAi) {
        val v = vehicle(vehicleId) ?: return
        if (pages.isEmpty()) return
        vehicleDraft = VehicleDraft(v, isNew = false, pages = pages)
        readVehicleFromPages(useAi) { replace(Screen.VehicleEdit(vehicleId)) }
    }

    /** Keeps the pages without reading them; the user checks the data by hand. */
    fun keepRegistrationPages(vehicleId: String) {
        val v = vehicle(vehicleId) ?: return
        if (pages.isEmpty()) return
        vehicleDraft = VehicleDraft(v, isNew = false, pages = pages)
        clearPages()
        replace(Screen.VehicleEdit(vehicleId))
    }

    // --- Recalls and known faults ------------------------------------------------------

    private fun safetyYear(v: Vehicle): Int? = v.year ?: v.firstRegistration?.year

    private val gateFile get() = File(getApplication<Application>().filesDir, "safetygate.json")

    /**
     * EU recalls (Safety Gate, weekly reports cached on the phone) and US recalls and owner
     * complaints (NHTSA), side by side.
     */
    private suspend fun safetyReport(v: Vehicle, year: Int, progress: ((String) -> Unit)? = null): SafetyReport = coroutineScope {
        val us = async {
            runCatching { NhtsaSafety.check(v.make, v.model, year) }
                .getOrElse { SafetyReport(emptyList(), emptyList(), listOf(tr("NHTSA ni dosegljiva: {0}", it.message)), 0) }
        }
        val cache = withContext(Dispatchers.IO) { GateCache.decode(gateFile.takeIf { it.exists() }?.readText()) }
        val gate = SafetyGate.check(v, cache, LocalDate.now()) { done, total ->
            if (done == total || done % 10 == 0) progress?.invoke(tr("Evropski odpoklici (Safety Gate): tedenska poročila {0}/{1} …", done, total))
        }
        if (gate.cache !== cache) withContext(Dispatchers.IO) { runCatching { gateFile.writeText(gate.cache.encode()) } }
        val u = us.await()
        SafetyReport(gate.recalls + u.recalls, u.issues, gate.notes + u.notes, u.complaintCount)
    }

    /** Free check (EU Safety Gate and NHTSA), with a progress dialog. */
    fun checkSafety(vehicleId: String) {
        val v = vehicle(vehicleId) ?: return
        val year = safetyYear(v)
        if (v.make.isBlank() || v.model.isBlank() || year == null) {
            error = tr("Za preverjanje vnesite znamko, model in letnik vozila.")
            return
        }
        val first = !gateFile.exists()
        runLocal(if (first) tr("Prvič prenašam evropsko bazo odpoklicev (nekaj MB, do 1 minute) …") else tr("Preverjam odpoklice in pritožbe lastnikov …")) {
            val report = safetyReport(v, year) { busy = it }
            storeSafety(vehicleId, report)
            val eu = report.recalls.count { it.source == SafetyGate.SOURCE }
            message = tr("Najdeno: {0} odpoklicev (EU {1}, ZDA {2}), {3} znanih težav.", report.recalls.size, eu, report.recalls.size - eu, report.issues.size)
        }
    }

    private fun checkSafetyInBackground(vehicleId: String) {
        val v = vehicle(vehicleId) ?: return
        val year = safetyYear(v) ?: return
        viewModelScope.launch {
            runCatching { safetyReport(v, year) }.getOrNull()?.let { storeSafety(vehicleId, it) }
        }
    }

    private fun isFreeSource(source: String) = source.startsWith("NHTSA") || source == SafetyGate.SOURCE
    private fun isFreeNote(note: String) = note.startsWith("NHTSA") || note.startsWith("EU Safety Gate")

    /** Replaces what the free databases returned before; findings of the AI research stay. */
    private fun storeSafety(vehicleId: String, report: SafetyReport) {
        val current = vehicle(vehicleId) ?: return
        val old = current.insights
        val keep = { source: String -> !isFreeSource(source) }
        val insights = VehicleInsights(
            updated = LocalDate.now(),
            recalls = report.recalls + old?.recalls.orEmpty().filter { keep(it.source) },
            issues = report.issues + old?.issues.orEmpty().filter { keep(it.source) },
            notes = report.notes + old?.notes.orEmpty().filterNot(::isFreeNote),
            summary = old?.summary.orEmpty(),
            dismissed = old?.dismissed.orEmpty(),
        )
        commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) current.copy(insights = insights) else it }))
        ReminderWorker.runNow(getApplication())
    }

    /** Forums, reliability reports and EU recall databases via the AI's web search (needs a key). */
    fun researchIssues(vehicleId: String) {
        val v = vehicle(vehicleId) ?: return
        val km = ReminderEngine.estimateKm(v, records(vehicleId), LocalDate.now())?.km
        runAi(tr("{0} išče znane težave in odpoklice za {1} …", aiName, v.title)) { ai ->
            val result = ai.researchIssues(v, km, LocalDate.now())
            val raw = result.rawText
            if (raw != null) {
                error = tr("{0} ni vrnil berljivega odgovora.\n\n{1}", aiName, raw.take(800))
                return@runAi
            }
            val current = vehicle(vehicleId) ?: return@runAi
            val old = current.insights
            val fromNhtsa = ::isFreeSource
            val insights = VehicleInsights(
                updated = LocalDate.now(),
                recalls = old?.recalls.orEmpty().filter { fromNhtsa(it.source) } + result.recalls,
                issues = old?.issues.orEmpty().filter { fromNhtsa(it.source) } + result.issues,
                notes = old?.notes.orEmpty().filter(::isFreeNote) +
                    tr("{0}: {1} znanih težav, {2} odpoklicev ({3}).", aiName, result.issues.size, result.recalls.size, fmt(LocalDate.now())),
                summary = result.summary,
                dismissed = old?.dismissed.orEmpty(),
            )
            commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) current.copy(insights = insights) else it }))
            message = tr("Najdeno: {0} znanih težav, {1} odpoklicev.", result.issues.size, result.recalls.size)
            ReminderWorker.runNow(getApplication())
        }
    }

    /** Marks a recall/known-fault reminder as checked, so it stops showing. */
    fun dismissInsight(vehicleId: String, key: String) {
        val v = vehicle(vehicleId) ?: return
        val insights = v.insights ?: return
        commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) v.copy(insights = insights.copy(dismissed = insights.dismissed + key)) else it }))
    }

    /**
     * Collects everything the free sources know from the typed VIN (VIN itself, NHTSA vPIC, NHTSA
     * crash tests, Wikipedia), then asks the AI for the rest when a key is set.
     */
    fun decodeVin() {
        val draft = vehicleDraft ?: return
        val info = VinDecoder.decode(draft.vehicle.vin)
        if (!info.valid) {
            error = info.problems.joinToString(" ")
            return
        }
        job?.cancel()
        busy = tr("Zbiram podatke o vozilu …")
        job = viewModelScope.launch {
            var note = ""
            try {
                val report = VehicleLookup.fromVin(draft.vehicle, LocalDate.now())
                note = report.lines.joinToString("\n") + hints(info)
                vehicleDraft = vehicleDraft?.copy(vehicle = report.vehicle, aiNote = note)

                if (hasAi) {
                    busy = tr("{0} išče dodatne podatke o VIN …", aiName)
                    val result = newAi().decodeVin(info, LocalDate.now())
                    note += "\n\n$aiName: " + (result.rawText ?: result.notes) +
                        (result.specs.size.takeIf { it > 0 }?.let { tr("\n({0} dodatnih podatkov v zavihku Podatki)", it) }.orEmpty())
                    vehicleDraft = vehicleDraft?.let { d -> d.copy(vehicle = result.fillMissing(d.vehicle, LocalDate.now()), aiNote = note) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vehicleDraft = vehicleDraft?.copy(aiNote = note.ifBlank { null })
                error = tr("Napaka: {0}", e.message ?: e.javaClass.simpleName)
            } finally {
                busy = null
            }
        }
    }

    /** Text the user copied from a web VIN decoder: fills empty fields, keeps the rest as specs. */
    fun applyDecoderText(text: String?) {
        if (text.isNullOrBlank()) {
            error = tr("Odložišče je prazno. Na strani dekoderja označite rezultat, ga kopirajte in tapnite znova.")
            return
        }
        val info = DecoderText.parse(text)
        if (info.specs.isEmpty()) {
            error = tr("V kopiranem besedilu ni bilo podatkov oblike \"Oznaka: vrednost\". Kopirajte samo tabelo z rezultatom.")
            return
        }
        applyDecoderInfo(info, tr("Spletni dekoder"))
    }

    /** Result read from a decoder page in the in-app browser; returns to the editor. */
    fun takeWebDecoderResult(info: com.muri.carlog.core.VehicleInfo, site: String) {
        applyDecoderInfo(info, site)
        back()
    }

    private fun applyDecoderInfo(info: com.muri.carlog.core.VehicleInfo, site: String) {
        val draft = vehicleDraft ?: return
        val typedVin = VinDecoder.normalize(draft.vehicle.vin)
        val warning = if (info.vin.isNotBlank() && typedVin.length == 17 && info.vin != typedVin) {
            tr("\nPozor: VIN v besedilu ({0}) se razlikuje od vpisanega.", info.vin)
        } else ""
        val filled = info.copy(vin = "").fillMissing(draft.vehicle, LocalDate.now())
            .let { if (it.vin.isBlank() && info.vin.isNotBlank()) it.copy(vin = info.vin) else it }
        vehicleDraft = draft.copy(
            vehicle = filled,
            aiNote = listOfNotNull(draft.aiNote, tr("{0}: prevzetih {1} podatkov; prazna polja izpolnjena.{2}", site, info.specs.size, warning))
                .joinToString("\n\n"),
        )
    }

    private fun hints(info: com.muri.carlog.core.VinInfo): String = buildString {
        if (info.yearUncertain) append(tr("\n\nLetnik iz 10. znaka pri tej znamki ni zanesljiv; preverite ga na prometnem dovoljenju (polje B)."))
        if (info.checkDigitOk == false) append(tr("\nKontrolna številka se ne ujema: preverite, ali je VIN pravilno vnesen."))
        if (info.region == "Evropa") {
            append(tr("\n\nOznake motorja, emisijskega razreda in mas pri evropskih vozilih ni v VIN. "))
            append(tr("Slikajte prometno dovoljenje (polja P.5, V.9, F.1, G) in tapnite \"Preberi podatke na telefonu\"."))
        }
    }

    /** Refreshes the collected data of a saved vehicle (detail screen). */
    fun refreshVehicleData(vehicleId: String) {
        val v = vehicle(vehicleId) ?: return
        if (v.vin.isBlank() && (v.make.isBlank() || v.model.isBlank())) {
            error = tr("Vnesite VIN ali vsaj znamko in model.")
            return
        }
        runLocal(tr("Zbiram podatke o vozilu …")) {
            val report = VehicleLookup.fromVin(v, LocalDate.now())
            val current = vehicle(vehicleId) ?: return@runLocal
            val updated = current.copy(
                make = report.vehicle.make, model = report.vehicle.model, variant = report.vehicle.variant,
                year = report.vehicle.year, engine = report.vehicle.engine, engineCode = report.vehicle.engineCode,
                fuel = report.vehicle.fuel, powerKw = report.vehicle.powerKw, displacementCcm = report.vehicle.displacementCcm,
                transmission = report.vehicle.transmission, profile = report.vehicle.profile,
            )
            commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) updated else it }))
            message = report.lines.joinToString("\n")
        }
    }

    // --- Scanned pages ---------------------------------------------------------------

    fun addPage(uri: Uri) = addPages(listOf(uri))

    /** Imports pages one after another, so they keep the order they were scanned or picked in. */
    fun addPages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            for (uri in uris) {
                try {
                    val file = withContext(Dispatchers.IO) { store.importPage(uri) }
                    pages = pages + file
                } catch (e: Exception) {
                    error = tr("Strani ni bilo mogoče dodati: {0}", e.message ?: e.javaClass.simpleName)
                }
            }
        }
    }

    fun removePage(file: File) {
        pages = pages - file
        file.delete()
    }

    fun clearPages() {
        pages = emptyList()
    }

    // --- Service records -------------------------------------------------------------

    fun startScan(vehicleId: String) {
        clearPages()
        open(Screen.Scan(vehicleId))
    }

    fun analyzePages(vehicleId: String, useAi: Boolean = hasAi) {
        val v = vehicle(vehicleId) ?: return
        val files = pages
        if (files.isEmpty()) return
        if (!useAi) {
            runLocal(tr("Berem besedilo na telefonu …")) {
                val text = ocr.read(files)
                if (text.isBlank()) {
                    error = tr("Na dokumentu ni bilo prepoznanega besedila. Poskusite z ostrejšo, bolje osvetljeno fotografijo.")
                    return@runLocal
                }
                val scan = OcrParser.parseService(text, v.id, LocalDate.now())
                recordDraft = RecordDraft(scan.record.copy(scanText = text.take(SCAN_TEXT_MAX)), isNew = true, pages = files, scan = scan)
                pages = emptyList()
                replace(Screen.RecordEdit(vehicleId, null))
            }
            return
        }
        runAi(tr("{0} bere servisni dokument …", aiName)) { ai ->
            val scan = ai.readServiceDocument(files.map(store::toAttachment), v, LocalDate.now())
            // The phone's text as well, so the document can be searched and looked at later.
            val text = runCatching { ocr.read(files) }.getOrDefault("")
            recordDraft = RecordDraft(scan.record.copy(scanText = text.take(SCAN_TEXT_MAX)), isNew = true, pages = files, scan = scan)
            pages = emptyList()
            replace(Screen.RecordEdit(vehicleId, null))
        }
    }

    /** Saves the pages without Claude and lets the user type the record. */
    fun manualFromPages(vehicleId: String) {
        recordDraft = RecordDraft(ServiceRecord(vehicleId = vehicleId, date = LocalDate.now()), isNew = true, pages = pages)
        pages = emptyList()
        replace(Screen.RecordEdit(vehicleId, null))
    }

    /** Opens the editor; a new entry from a reminder starts with that work filled in. */
    fun startRecordEdit(vehicleId: String, recordId: String?, category: Category? = null) {
        val existing = recordId?.let(::record)
        val km = vehicle(vehicleId)?.currentKm
        val items = category?.let { listOf(ServiceItem(category = it, description = it.label)) }.orEmpty()
        recordDraft = RecordDraft(existing ?: ServiceRecord(vehicleId = vehicleId, date = LocalDate.now(), km = km, items = items), isNew = existing == null)
        open(Screen.RecordEdit(vehicleId, recordId))
    }

    fun updateRecordDraft(change: (ServiceRecord) -> ServiceRecord) {
        recordDraft = recordDraft?.let { it.copy(record = change(it.record)) }
    }

    fun saveRecord() {
        val draft = recordDraft ?: return
        val stored = if (draft.pages.isNotEmpty()) store.keepPages(draft.record.id, draft.pages) else emptyList()
        val record = draft.record.copy(attachments = draft.record.attachments + stored)
        commit(data.copy(records = data.records.filterNot { it.id == record.id } + record))
        recordDraft = null
        message = tr("Zapis shranjen.")
        screen = history.removeLastOrNull() ?: Screen.Vehicles
        if (screen !is Screen.VehicleDetail && screen !is Screen.RecordDetail) {
            screen = Screen.VehicleDetail(record.vehicleId)
        }
        ReminderWorker.runNow(getApplication())
    }

    fun deleteRecord(id: String) {
        val r = record(id) ?: return
        store.deleteAttachments(id)
        commit(data.copy(records = data.records.filterNot { it.id == id }))
        history.clear()
        history.addLast(Screen.Vehicles)
        screen = Screen.VehicleDetail(r.vehicleId)
    }

    fun discardRecordDraft() {
        recordDraft?.pages?.forEach { it.delete() }
        recordDraft = null
        back()
    }

    // --- Intervals -------------------------------------------------------------------

    fun setInterval(vehicleId: String, category: Category, setting: IntervalSetting?) {
        val v = vehicle(vehicleId) ?: return
        val intervals = if (setting == null) v.intervals - category else v.intervals + (category to setting)
        commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) v.copy(intervals = intervals) else it }))
    }

    fun researchSchedule(vehicleId: String) {
        val v = vehicle(vehicleId) ?: return
        val km = ReminderEngine.estimateKm(v, records(vehicleId), LocalDate.now())
        val perYear = km?.kmPerDay?.let { (it * 365).toInt() }
        runAi(tr("{0} raziskuje servisne intervale za {1} …", aiName, v.title)) { ai ->
            val result = ai.researchSchedule(v, perYear, LocalDate.now())
            if (result.intervals.isEmpty()) {
                error = tr("{0} ni vrnil intervalov.", aiName) + (result.rawText?.let { "\n\n$it" } ?: "")
                return@runAi
            }
            val current = vehicle(vehicleId) ?: return@runAi
            // Intervals the user set by hand stay; Claude's research fills in the rest.
            val manual = current.intervals.filterValues { it.source == "ročno" }
            val researched = result.intervals.mapValues { it.value.copy(source = aiName) }
            val updated = current.copy(
                intervals = researched + manual,
                scheduleResearch = ScheduleResearch(LocalDate.now(), result.summary, result.sources),
            )
            commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) updated else it }))
            message = tr("Intervali posodobljeni za {0}.", v.title)
            ReminderWorker.runNow(getApplication())
        }
    }

    // --- Settings & backup -----------------------------------------------------------

    fun saveSettings(
        newProvider: String, key: String, newModel: String, newOpenAiKey: String, newOpenAiModel: String,
        soonDays: Int, soonKm: Int,
    ) {
        store.provider = newProvider
        store.apiKey = key
        store.model = newModel
        store.openAiKey = newOpenAiKey
        store.openAiModel = newOpenAiModel
        store.soonDays = soonDays
        store.soonKm = soonKm
        provider = store.provider
        apiKey = store.apiKey
        model = store.model
        openAiKey = store.openAiKey
        openAiModel = store.openAiModel
        back()
    }

    fun exportJson(): String = data.encode()

    fun importJson(text: String) {
        try {
            val imported = AppData.decode(text)
            commit(imported)
            fetchMissingPictures()
            message = tr("Uvoženo: {0} vozil, {1} zapisov.", imported.vehicles.size, imported.records.size)
            ReminderWorker.runNow(getApplication())
        } catch (e: Exception) {
            error = tr("Datoteke ni bilo mogoče uvoziti: {0}", e.message)
        }
    }

    fun kmPerYear(vehicleId: String): Int? {
        val v = vehicle(vehicleId) ?: return null
        val est = ReminderEngine.estimateKm(v, records(vehicleId), LocalDate.now()) ?: return null
        return est.kmPerDay?.let { (it * 365).toInt() }
    }

    // --- Insurance ------------------------------------------------------------------

    var insuranceDraft by mutableStateOf<InsuranceDraft?>(null)
        private set
    /** The AI's answer to the last coverage question, for the policy on screen. */
    var coverageAnswer by mutableStateOf<CoverageAnswer?>(null)

    fun openInsurance(vehicleId: String) {
        coverageAnswer = null
        open(Screen.Insurance(vehicleId))
    }

    fun startInsuranceScan(vehicleId: String) {
        clearPages()
        open(Screen.InsuranceScan(vehicleId))
    }

    /** Reads the collected pages: on the phone, or with the AI (the phone's text is kept for search). */
    fun readInsurance(vehicleId: String, useAi: Boolean = hasAi) {
        val v = vehicle(vehicleId) ?: return
        val files = pages
        if (files.isEmpty()) return
        val today = LocalDate.now()
        val phoneWarning = tr("Prebrano brez AI: kritja, franšize in izključitve so približni. Preverite vse.")
        if (!useAi) {
            runLocal(tr("Berem besedilo na telefonu …")) {
                val text = ocr.read(files)
                if (text.isBlank()) {
                    error = tr("Na dokumentu ni bilo prepoznanega besedila. Poskusite z ostrejšo, bolje osvetljeno fotografijo.")
                    return@runLocal
                }
                val policy = InsuranceParser.parse(text, v, today)
                insuranceDraft = InsuranceDraft(policy, isNew = true, pages = files, warnings = listOf(phoneWarning) + policyWarnings(policy, v))
                pages = emptyList()
                replace(Screen.InsuranceEdit(vehicleId))
            }
            return
        }
        runAi(tr("{0} bere zavarovalno polico …", aiName)) { ai ->
            val text = runCatching { ocr.read(files) }.getOrDefault("")
            val scan = ai.readInsurance(files.map(store::toAttachment), v, text, today)
            // Fill what the AI left empty from the phone's reading.
            val phone = if (text.isNotBlank()) InsuranceParser.parse(text, v, today) else null
            var policy = scan.policy
            if (phone != null) policy = policy.copy(
                insurer = policy.insurer.ifBlank { phone.insurer },
                policyNumber = policy.policyNumber.ifBlank { phone.policyNumber },
                validFrom = policy.validFrom ?: phone.validFrom,
                validTo = policy.validTo ?: phone.validTo,
                plate = policy.plate.ifBlank { phone.plate },
                vin = policy.vin.ifBlank { phone.vin },
                claimsPhone = policy.claimsPhone.ifBlank { phone.claimsPhone },
                assistancePhone = policy.assistancePhone.ifBlank { phone.assistancePhone },
                covers = policy.covers.ifEmpty { phone.covers },
            )
            val warnings = buildList {
                if (scan.documentType == "not_insurance") add(tr("{0} meni, da to ni zavarovalna polica.", aiName))
                addAll(scan.warnings)
                scan.rawText?.let { add(tr("{0} ni vrnil strukturiranih podatkov:\n{1}", aiName, it)) }
                addAll(policyWarnings(policy, v))
            }
            insuranceDraft = InsuranceDraft(policy, isNew = true, pages = files, warnings = warnings)
            pages = emptyList()
            replace(Screen.InsuranceEdit(vehicleId))
        }
    }

    private fun policyWarnings(policy: InsurancePolicy, v: Vehicle): List<String> = buildList {
        if (policy.vin.isNotBlank() && v.vin.isNotBlank() && VinDecoder.normalize(v.vin) != VinDecoder.normalize(policy.vin)) {
            add(tr("VIN na polici ({0}) se ne ujema z VIN vozila ({1}).", policy.vin, v.vin))
        }
        val plate = { s: String -> s.uppercase().filter { it.isLetterOrDigit() } }
        if (policy.plate.isNotBlank() && v.plate.isNotBlank() && plate(policy.plate) != plate(v.plate)) {
            add(tr("Registrska številka na polici ({0}) se ne ujema z vozilom ({1}).", policy.plate, v.plate))
        }
        if (policy.validTo == null) add(tr("Datum poteka police ni bil prepoznan."))
        if (policy.covers.isEmpty()) add(tr("Kritja niso bila prepoznana. Označite jih ročno."))
    }

    /** Saves the collected pages without reading them, then the user types the policy. */
    fun manualInsuranceFromPages(vehicleId: String) {
        insuranceDraft = InsuranceDraft(InsurancePolicy(updated = LocalDate.now()), isNew = true, pages = pages)
        pages = emptyList()
        replace(Screen.InsuranceEdit(vehicleId))
    }

    fun editInsurance(vehicleId: String) {
        val v = vehicle(vehicleId) ?: return
        insuranceDraft = InsuranceDraft(v.insurance ?: InsurancePolicy(validTo = v.insuranceExpiry, plate = v.plate, updated = LocalDate.now()), isNew = v.insurance == null)
        open(Screen.InsuranceEdit(vehicleId))
    }

    fun updateInsuranceDraft(change: (InsurancePolicy) -> InsurancePolicy) {
        insuranceDraft = insuranceDraft?.let { it.copy(policy = change(it.policy)) }
    }

    fun saveInsurance(vehicleId: String) {
        val draft = insuranceDraft ?: return
        val v = vehicle(vehicleId) ?: return
        val old = v.insurance
        // A newly scanned policy replaces the old one and its pages.
        if (old != null && old.id != draft.policy.id) store.deleteAttachments(InsurancePolicy.pagesFolder(old.id))
        val kept = store.keepPages(InsurancePolicy.pagesFolder(draft.policy.id), draft.pages)
        val policy = draft.policy.copy(attachments = draft.policy.attachments + kept, updated = LocalDate.now())
        commit(data.copy(vehicles = data.vehicles.map {
            if (it.id == vehicleId) it.copy(insurance = policy, insuranceExpiry = policy.validTo ?: it.insuranceExpiry) else it
        }))
        insuranceDraft = null
        coverageAnswer = null
        message = tr("Polica shranjena")
        if (history.lastOrNull() is Screen.Insurance) back() else replace(Screen.Insurance(vehicleId))
    }

    fun deleteInsurance(vehicleId: String) {
        val v = vehicle(vehicleId) ?: return
        v.insurance?.let { store.deleteAttachments(InsurancePolicy.pagesFolder(it.id)) }
        commit(data.copy(vehicles = data.vehicles.map { if (it.id == vehicleId) it.copy(insurance = null) else it }))
        coverageAnswer = null
    }

    /** Asks the AI whether the policy pays for the described damage, with the policy pages. */
    fun askCoverage(vehicleId: String, question: String) {
        val policy = vehicle(vehicleId)?.insurance ?: return
        if (question.isBlank()) return
        runAi(tr("{0} preverja polico …", aiName)) { ai ->
            val pages = policy.attachments.map(store::attachmentFile).filter { it.exists() }.take(12).map(store::toAttachment)
            coverageAnswer = ai.askCoverage(policy, pages, question.trim(), LocalDate.now())
        }
    }

    // --- AI plumbing ----------------------------------------------------------------

    private fun runAi(progress: String, block: suspend (CarAi) -> Unit) {
        if (!hasAi) {
            error = tr("Za branje dokumentov vnesite API ključ za {0} v Nastavitvah.", aiName)
            return
        }
        job?.cancel()
        busy = progress
        job = viewModelScope.launch {
            try {
                block(newAi())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = tr("Napaka: {0}", e.message ?: e.javaClass.simpleName)
            } finally {
                busy = null
            }
        }
    }

    /** Like [runAi], for work that needs no API key (on-device OCR, free databases). */
    private fun runLocal(progress: String, block: suspend () -> Unit) {
        job?.cancel()
        busy = progress
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = tr("Napaka: {0}", e.message ?: e.javaClass.simpleName)
            } finally {
                busy = null
            }
        }
    }

    fun cancelWork() {
        job?.cancel()
        busy = null
    }
}
