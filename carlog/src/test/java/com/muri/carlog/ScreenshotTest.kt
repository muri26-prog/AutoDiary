package com.muri.carlog

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.muri.carlog.core.AppData
import com.muri.carlog.core.CarPicture
import com.muri.carlog.core.Cover
import com.muri.carlog.core.Damage
import com.muri.carlog.core.InsurancePolicy
import com.muri.carlog.core.PolicyCover
import com.muri.carlog.ui.InsuranceScreen
import com.muri.carlog.core.Category
import com.muri.carlog.core.DemoObdTransport
import com.muri.carlog.core.ObdAnalysis
import com.muri.carlog.core.ObdReport
import com.muri.carlog.core.ObdSession
import com.muri.carlog.core.newId
import com.muri.carlog.obd.ObdDevice
import com.muri.carlog.ui.ObdScreen
import com.muri.carlog.ui.ObdState
import kotlinx.coroutines.runBlocking
import com.muri.carlog.core.IssueExample
import com.muri.carlog.core.KnownIssue
import com.muri.carlog.core.Lang
import com.muri.carlog.core.Recall
import com.muri.carlog.core.SafetyGate
import com.muri.carlog.core.ServiceItem
import com.muri.carlog.core.ServiceRecord
import com.muri.carlog.core.Spec
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.VehicleInsights
import com.muri.carlog.core.VehicleProfile
import com.muri.carlog.storage.Store
import com.muri.carlog.ui.AppColors
import com.muri.carlog.ui.AppTheme
import com.muri.carlog.ui.AppViewModel
import com.muri.carlog.ui.RecordEditScreen
import com.muri.carlog.ui.SettingsScreen
import com.muri.carlog.ui.VehicleEditScreen
import com.muri.carlog.ui.VehicleDetailScreen
import com.muri.carlog.ui.VehicleListScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * Renders the main screens with sample data into build/screenshots/ (light and dark), so changes to
 * the design can be checked without a phone. CI publishes them with the build.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h900dp-xxhdpi")
class ScreenshotTest {
    private val today = LocalDate.now()

    private val octavia = Vehicle(
        id = "octavia", make = "Škoda", model = "Octavia Combi", variant = "Style", year = 2017,
        engine = "2.0 TDI 110 kW", engineCode = "CRLB", fuel = "dizel", powerKw = 110, displacementCcm = 1968,
        transmission = "DSG 7", plate = "LJ AB-123", vin = "TMBJJ7NE5H0123456",
        firstRegistration = LocalDate.of(2017, 4, 12), currentKm = 148_200, currentKmDate = today.minusDays(10),
        registrationExpiry = today.plusDays(18), insuranceExpiry = today.plusDays(140),
        profile = VehicleProfile(
            updated = today,
            specs = listOf(
                Spec("Karoserija", "estate, 5 doors", "NHTSA vPIC"), Spec("Tovarna (mesto)", "Mladá Boleslav", "NHTSA vPIC"),
                Spec("Emisijski razred (V.9)", "EURO 6", "Prometno dovoljenje"), Spec("Številka homologacije (K)", "e8*2007/46*0313*12", "Prometno dovoljenje"),
            ),
            about = "The Škoda Octavia Mk3 (5E) is a small family car produced by the Czech manufacturer Škoda Auto from 2012 to 2020.",
            aboutTitle = "Škoda Octavia (5E)",
        ),
        insights = VehicleInsights(
            updated = today,
            recalls = listOf(
                Recall(
                    id = "A12/01234/26", date = today.minusMonths(2), component = "Nevarnost poškodb",
                    summary = "Moisture ingress could lead to corrosion of a steering rack bolt, which may result in a loss of steering control.",
                    remedy = "Recall of vehicles from owners, carried out by: manufacturer.", source = SafetyGate.SOURCE,
                    affected = "Skoda Octavia III, Superb III, Karoq · built 09.03.2015 - 04.06.2024",
                    match = "Make and model match, built 2015–2024. Whether it applies to your vehicle is confirmed by a workshop from the VIN.",
                ),
            ),
            issues = listOf(
                KnownIssue(
                    title = "Menjalnik DSG / mehatronika", component = "Menjalnik", kmFrom = 120_000, kmTo = 165_000, reports = 41,
                    severity = "srednja", description = "41 owner complaints, km stated in 23.", source = "NHTSA pritožbe (ZDA)",
                    examples = listOf(IssueExample("Transmission jerks when shifting from 1st to 2nd gear at low speed.", km = 131_000)),
                ),
                KnownIssue(
                    title = "Vodna črpalka / termostat", component = "Hlajenje", kmFrom = 90_000, kmTo = 140_000, reports = 12,
                    severity = "nizka", description = "12 owner complaints.", source = "NHTSA pritožbe (ZDA)",
                ),
            ),
            notes = listOf("EU Safety Gate (European Commission): 1 recall for Škoda Octavia Combi."),
        ),
    )

    private val golf = Vehicle(
        id = "golf", make = "Volkswagen", model = "Golf VII", year = 2019, engine = "1.5 TSI", plate = "KR 45-XYZ",
        currentKm = 61_000, currentKmDate = today.minusDays(5), registrationExpiry = today.plusDays(200),
    )

    private val records = listOf(
        ServiceRecord(
            id = "r1", vehicleId = "octavia", date = today.minusMonths(14), km = 126_400, workshop = "City Car Service",
            totalCost = 289.40,
            items = listOf(
                ServiceItem(Category.SERVICE, "Minor service"), ServiceItem(Category.OIL, "Castrol Edge 5W-30, 4.7 l"),
                ServiceItem(Category.AIR_FILTER), ServiceItem(Category.CABIN_FILTER),
            ),
        ),
        ServiceRecord(
            id = "r2", vehicleId = "octavia", date = today.minusMonths(2), km = 146_900, workshop = "Tyre Centre",
            totalCost = 64.0, items = listOf(ServiceItem(Category.TYRES_WINTER, "Winter tyres fitted, wheels balanced")),
        ),
        ServiceRecord(
            id = "r3", vehicleId = "octavia", date = today.minusMonths(26), km = 109_800, workshop = "Škoda Service Centre",
            totalCost = 612.75,
            items = listOf(ServiceItem(Category.BRAKES_FRONT, "Front discs and pads"), ServiceItem(Category.BRAKE_FLUID)),
        ),
        ServiceRecord(id = "r4", vehicleId = "golf", date = today.minusMonths(3), km = 58_000, workshop = "VW Service Centre", totalCost = 245.0,
            items = listOf(ServiceItem(Category.SERVICE), ServiceItem(Category.OIL))),
    )

    /** Marks the model picture as already searched, so the test does not go to Wikipedia. */
    private fun Vehicle.searched() = copy(profile = (profile ?: VehicleProfile(updated = today)).copy(imageFor = CarPicture.key(this)))

    private fun viewModel(data: AppData): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // Screenshots for the README and the website are in English.
        Store(app).apply { language = Lang.EN.code }.save(data)
        return AppViewModel(app)
    }

    private fun shoot(name: String, data: AppData, prepare: (AppViewModel) -> Unit = {}, content: @Composable (AppViewModel) -> Unit) {
        File("build/screenshots").mkdirs()
        for (dark in listOf(false, true)) {
            val vm = viewModel(data).also(prepare)
            captureRoboImage("build/screenshots/$name${if (dark) "_dark" else ""}.png") {
                AppTheme(dark = dark) { content(vm) }
            }
        }
    }

    /** The Status tab in the white and the grey colour theme (one picture each). */
    private fun shootColors(name: String, colors: AppColors) {
        File("build/screenshots").mkdirs()
        val vm = viewModel(sample)
        captureRoboImage("build/screenshots/$name.png") {
            AppTheme(colors = colors) { VehicleDetailScreen(vm, octavia, initialTab = 0, openGroups = "SERVICE") }
        }
    }

    @Test fun colorsWhite() = shootColors("17_bela", AppColors.WHITE)

    @Test fun colorsGrey() = shootColors("18_siva", AppColors.GREY)

    /** A reading from the demo adapter, as if it came from the Octavia, and live values after a few rounds. */
    private val demo: Triple<ObdReport, Map<Int, Double>, ObdSession> by lazy {
        runBlocking {
            val session = ObdSession(DemoObdTransport(latencyMs = 0))
            session.start()
            val report = session.report("octavia", today).copy(vin = octavia.vin, odometerKm = 148_950)
            var live = emptyMap<Int, Double>()
            repeat(8) { live = session.liveRound() }
            Triple(report, live, session)
        }
    }

    private val readings: List<ObdReport> by lazy {
        val now = demo.first
        listOf(
            now,
            now.copy(id = newId(), date = today.minusMonths(2), pending = emptyList(), batteryVolts = 12.5, odometerKm = 146_800),
            now.copy(id = newId(), date = today.minusMonths(7), stored = emptyList(), pending = emptyList(), freezeCode = "", freezeFrame = emptyList(), batteryVolts = 12.7, odometerKm = 139_400),
        )
    }

    /** A made-up policy (insurer and numbers are invented), read in English. */
    private val policy by lazy {
        InsurancePolicy(
            insurer = "Northway Insurance", product = "Car Comfort", policyNumber = "AV-2026-0418377",
            validFrom = today.minusDays(225), validTo = today.plusDays(140), premium = 684.20,
            plate = octavia.plate, vin = octavia.vin, bonus = "-45 %",
            claimsPhone = "080 12 34", assistancePhone = "+386 1 530 70 00",
            covers = listOf(
                PolicyCover(Cover.LIABILITY, "Motor third-party liability", sumInsured = "€6,450,000"),
                PolicyCover(Cover.LIABILITY_PLUS, "Liability plus"),
                PolicyCover(Cover.FULL_CASCO, "Comprehensive", deductible = "1 %, min. €200"),
                PolicyCover(Cover.GLASS, "Glass", deductible = "€0", notes = "all windows"),
                PolicyCover(Cover.ASSISTANCE, "Assistance Europe", notes = "towing up to 150 km"),
            ),
            exclusions = listOf(
                "Driving under the influence of alcohol or drugs (Art. 12)",
                "Theft when the keys were left in or on the car",
                "Report a claim within 3 working days",
            ),
            text = """
                COMPREHENSIVE COVER - SPECIAL TERMS
                Article 9: Damage caused by hail, storm, flood or a falling tree is covered.
                Hail damage is paid without the excess when the car was parked.
                Article 12: Exclusions. No cover when the driver was under the influence of alcohol.
            """.trimIndent(),
            readBy = "Claude", updated = today,
        )
    }

    private val insured by lazy { AppData(vehicles = listOf(octavia.searched().copy(insurance = policy))) }

    private val sample by lazy { AppData(vehicles = listOf(octavia.searched(), golf.searched()), records = records, obdReports = readings) }

    private fun connected(vm: AppViewModel) {
        vm.obd.chooseAdapter("vgate-ble")
        vm.obd.chooseDevice(ObdDevice("8C:DE:52:11:22:33", "IOS-Vlink", ble = true, bonded = false))
        val (report, live, session) = demo
        vm.obd.state = ObdState(
            vehicleId = "octavia", connected = true, report = report, available = session.available, live = live,
            min = live.mapValues { it.value * 0.92 }, max = live.mapValues { it.value * 1.12 }, rate = 2.4,
            findings = ObdAnalysis.findings(report, octavia, 148_200, live),
        )
    }

    @Test fun vehicles() = shoot("01_vozila", sample) { VehicleListScreen(it) }

    @Test fun empty() = shoot("00_prazno", AppData()) { VehicleListScreen(it) }

    @Test fun reminders() = shoot("02_opomniki", sample) { VehicleDetailScreen(it, octavia, initialTab = 0, openGroups = "SERVICE") }

    @Test fun history() = shoot("03_zgodovina", sample) { VehicleDetailScreen(it, octavia, initialTab = 1) }

    @Test fun issues() = shoot("04_tezave", sample) { VehicleDetailScreen(it, octavia, initialTab = 2) }

    @Test fun diagnostics() = shoot("16_diagnostika", sample) { VehicleDetailScreen(it, octavia, initialTab = 3) }

    @Test fun data() = shoot("05_podatki", sample) { VehicleDetailScreen(it, octavia, initialTab = 4) }

    @Test fun vehicleForm() = shoot("06_uredi_vozilo", sample, { it.startVehicleEdit("octavia") }) { VehicleEditScreen(it, it.vehicleDraft!!) }

    @Test fun newVehicle() = shoot("07_novo_vozilo", sample, { it.startVehicleEdit(null) }) { VehicleEditScreen(it, it.vehicleDraft!!) }

    @Test fun recordForm() = shoot("08_zapis", sample, { it.startRecordEdit("octavia", "r1") }) { RecordEditScreen(it, it.recordDraft!!) }

    @Test fun settings() = shoot("09_nastavitve", sample, { it.obd.chooseAdapter("carly") }) { SettingsScreen(it) }

    @Test fun obdEmpty() = shoot("10_obd_zacetek", AppData(vehicles = listOf(octavia.searched()))) { ObdScreen(it, octavia) }

    @Test fun obdOverview() = shoot("11_obd_pregled", sample, ::connected) { ObdScreen(it, octavia, initialTab = 0) }

    @Test fun obdLive() = shoot("12_obd_v_zivo", sample, ::connected) { ObdScreen(it, octavia, initialTab = 1) }

    @Test fun insurance() = shoot("14_zavarovanje", insured) { InsuranceScreen(it, insured.vehicles.first()) }

    @Test fun insuranceCheck() = shoot("15_kritje", insured) { InsuranceScreen(it, insured.vehicles.first(), initialDamage = Damage.NATURAL) }

    @Test fun obdHistory() = shoot("13_obd_zgodovina", sample, ::connected) { ObdScreen(it, octavia, initialTab = 2) }
}
