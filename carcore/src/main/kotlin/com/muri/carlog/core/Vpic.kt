package com.muri.carlog.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.HttpURLConnection
import java.net.URI

/** Result of an online VIN lookup: the vehicle data found, or why nothing was found. */
data class VinLookup(val info: VehicleInfo?, val message: String)

/**
 * Free online VIN decoder of the US road safety agency (NHTSA vPIC). No key, no sign-up.
 * Its data comes from manufacturers selling in the US, so many European-market VINs
 * (Ford Europe, Škoda, Renault, Peugeot, Opel ...) return only the maker or nothing.
 */
object VpicClient {
    // The "Extended" variant also returns the safety-equipment fields.
    private const val BASE = "https://vpic.nhtsa.dot.gov/api/vehicles/DecodeVinValuesExtended/"
    const val SOURCE = "NHTSA vPIC"

    suspend fun lookup(vin: String): VinLookup = withContext(Dispatchers.IO) {
        val url = URI("$BASE$vin?format=json").toURL()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode != 200) return@withContext VinLookup(null, tr("Spletna baza VIN ni dosegljiva (HTTP {0}).", conn.responseCode))
            parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    fun parse(text: String): VinLookup {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        val r = (root?.get("Results") as? JsonArray)?.firstOrNull() as? JsonObject
            ?: return VinLookup(null, tr("Spletna baza VIN je vrnila nepričakovan odgovor."))

        val make = r.s("Make").titleCase()
        val model = r.s("Model")
        if (make.isBlank() && model.isBlank()) {
            return VinLookup(null, tr("Spletna baza (NHTSA) tega VIN-a ne pozna. Pogosto pri vozilih za evropski trg."))
        }
        val kw = r.s("EngineKW").toDoubleOrNull()?.toInt()
            ?: r.s("EngineHP").toDoubleOrNull()?.let { (it * 0.7457).toInt() }
        val ccm = r.s("DisplacementCC").toDoubleOrNull()?.toInt()
            ?: r.s("DisplacementL").toDoubleOrNull()?.let { (it * 1000).toInt() }
        val engine = listOfNotNull(
            r.s("DisplacementL").toDoubleOrNull()?.let { "%.1f".format(java.util.Locale.ROOT, it) },
            r.s("EngineConfiguration").ifBlank { null }?.let { cfg -> r.s("EngineCylinders").ifBlank { null }?.let { "$cfg $it" } ?: cfg },
            kw?.let { "$it kW" },
        ).joinToString(" ")
        val transmission = listOf(r.s("TransmissionStyle"), r.s("TransmissionSpeeds").ifBlank { null }?.let { tr("{0}-stopenjski", it) }.orEmpty())
            .filter { it.isNotBlank() }.joinToString(", ")
        val info = VehicleInfo(
            make = make,
            model = model,
            variant = listOf(r.s("Series"), r.s("Trim"), r.s("BodyClass")).filter { it.isNotBlank() }.joinToString(" · "),
            year = r.s("ModelYear").toIntOrNull(),
            engine = engine,
            engineCode = r.s("EngineModel"),
            fuel = fuel(r.s("FuelTypePrimary")),
            powerKw = kw,
            displacementCcm = ccm,
            transmission = transmission,
            notes = tr("Vir: NHTSA vPIC (brezplačna spletna baza).") +
                r.s("PlantCountry").ifBlank { null }?.let { " " + tr("Tovarna: {0}.", it.titleCase()) }.orEmpty(),
            specs = specs(r),
            specsSource = SOURCE,
        )
        val found = listOf(info.make, info.model, info.year?.toString(), info.engine).count { !it.isNullOrBlank() }
        return VinLookup(info, if (found >= 3) tr("Najdeno v spletni bazi NHTSA.") else tr("Spletna baza NHTSA pozna le del podatkov."))
    }

    /** Every filled-in field of the answer, with Slovenian labels for the known ones. */
    fun specs(r: JsonObject): List<Spec> = r.keys
        .filterNot { key -> key in SKIP || key.startsWith("NCSA") || key.endsWith("ID") || key.endsWith("Id") }
        .mapNotNull { key ->
            val value = r.s(key).ifBlank { return@mapNotNull null }
            Spec(LABELS[key] ?: words(key), translate(value))
        }
        .sortedBy { spec -> LABELS.values.indexOf(spec.label).let { if (it < 0) Int.MAX_VALUE else it } }

    private val SKIP = setOf(
        "ErrorCode", "ErrorText", "AdditionalErrorText", "SuggestedVIN", "PossibleValues", "VIN", "VehicleDescriptor",
        "Make", "Model", "ModelYear", "DisplacementCI",
    )

    private val LABELS = linkedMapOf(
        "Manufacturer" to N("Proizvajalec"), "VehicleType" to N("Vrsta vozila"), "BodyClass" to N("Karoserija"),
        "Series" to N("Serija"), "Series2" to N("Serija 2"), "Trim" to N("Izvedba"), "Trim2" to N("Izvedba 2"),
        "Doors" to N("Število vrat"), "Seats" to N("Število sedežev"), "SeatRows" to N("Vrste sedežev"),
        "DriveType" to N("Pogon"), "EngineModel" to N("Oznaka motorja"), "EngineManufacturer" to N("Proizvajalec motorja"),
        "EngineConfiguration" to N("Razporeditev valjev"), "EngineCylinders" to N("Število valjev"),
        "DisplacementCC" to N("Prostornina (ccm)"), "DisplacementL" to N("Prostornina (l)"),
        "EngineKW" to N("Moč (kW)"), "EngineHP" to N("Moč (KM, SAE)"), "FuelTypePrimary" to N("Gorivo"),
        "FuelTypeSecondary" to N("Drugo gorivo"), "FuelInjectionType" to N("Vbrizg goriva"), "Turbo" to N("Turbo"),
        "ValveTrainDesign" to N("Krmiljenje ventilov"), "OtherEngineInfo" to N("Drugo o motorju"),
        "ElectrificationLevel" to N("Elektrifikacija"), "BatteryKWh" to N("Baterija (kWh)"), "BatteryType" to N("Vrsta baterije"),
        "TransmissionStyle" to N("Menjalnik"), "TransmissionSpeeds" to N("Število prestav"),
        "WheelBaseShort" to N("Medosna razdalja (in)"), "TrackWidth" to N("Kolotek (in)"),
        "WheelSizeFront" to N("Platišča spredaj (in)"), "WheelSizeRear" to N("Platišča zadaj (in)"),
        "GVWR" to N("Največja masa (razred ZDA)"), "CurbWeightLB" to N("Masa praznega vozila (lb)"),
        "BrakeSystemType" to N("Zavorni sistem"), "ABS" to N("ABS"), "ESC" to N("ESP"), "TractionControl" to N("Nadzor zdrsa"),
        "TPMS" to N("Nadzor tlaka v pnevmatikah"), "AirBagLocFront" to N("Zračne blazine spredaj"),
        "AirBagLocSide" to N("Stranske zračne blazine"), "AirBagLocCurtain" to N("Zavese"), "AirBagLocKnee" to N("Blazine za kolena"),
        "SeatBeltsAll" to N("Varnostni pasovi"), "Pretensioner" to N("Zategovalniki pasov"),
        "AdaptiveCruiseControl" to N("Prilagodljivi tempomat"), "ForwardCollisionWarning" to N("Opozorilo pred trkom"),
        "CIB" to N("Samodejno zaviranje v sili"), "PedestrianAutomaticEmergencyBraking" to N("Zaviranje za pešce"),
        "BlindSpotMon" to N("Nadzor mrtvega kota"), "LaneDepartureWarning" to N("Opozorilo za zapustitev pasu"),
        "LaneKeepSystem" to N("Ohranjanje pasu"), "RearCrossTrafficAlert" to N("Opozorilo za prečni promet zadaj"),
        "RearVisibilitySystem" to N("Vzvratna kamera"), "ParkAssist" to N("Pomoč pri parkiranju"),
        "DaytimeRunningLight" to N("Dnevne luči"), "LowerBeamHeadlampLightSource" to N("Žarometi (vir svetlobe)"),
        "AdaptiveDrivingBeam" to N("Prilagodljive dolge luči"), "KeylessIgnition" to N("Vžig brez ključa"),
        "EntertainmentSystem" to N("Infozabavni sistem"), "PlantCompanyName" to N("Tovarna (podjetje)"),
        "PlantCity" to N("Tovarna (mesto)"), "PlantState" to N("Tovarna (regija)"), "PlantCountry" to N("Tovarna (država)"),
        "BasePrice" to N("Osnovna cena (USD)"), "Note" to N("Opomba"),
    )

    private fun translate(v: String): String = when (v) {
        "Standard" -> N("standardno")
        "Optional" -> N("opcijsko")
        "Yes" -> N("da")
        "No" -> N("ne")
        else -> v
    }

    /** "WheelBaseLong" -> "Wheel base long". */
    private fun words(key: String): String =
        key.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ").lowercase().replaceFirstChar { it.uppercase() }

    private fun fuel(value: String): String = when {
        value.isBlank() -> ""
        value.contains("Diesel", true) -> N("dizel")
        value.contains("Gasoline", true) -> N("bencin")
        value.contains("Electric", true) -> N("elektrika")
        value.contains("Hybrid", true) -> N("hibrid")
        else -> value
    }

    private fun String.titleCase(): String =
        lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }.let {
            if (this.length <= 3) this else it // keep short acronyms such as BMW, MG
        }

    private fun JsonObject.s(key: String): String =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" && it != "Not Applicable" }.orEmpty()
}
