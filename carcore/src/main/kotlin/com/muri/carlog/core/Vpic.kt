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
            if (conn.responseCode != 200) return@withContext VinLookup(null, "Spletna baza VIN ni dosegljiva (HTTP ${conn.responseCode}).")
            parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    fun parse(text: String): VinLookup {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        val r = (root?.get("Results") as? JsonArray)?.firstOrNull() as? JsonObject
            ?: return VinLookup(null, "Spletna baza VIN je vrnila nepričakovan odgovor.")

        val make = r.s("Make").titleCase()
        val model = r.s("Model")
        if (make.isBlank() && model.isBlank()) {
            return VinLookup(null, "Spletna baza (NHTSA) tega VIN-a ne pozna. Pogosto pri vozilih za evropski trg.")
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
        val transmission = listOf(r.s("TransmissionStyle"), r.s("TransmissionSpeeds").ifBlank { null }?.let { "$it-stopenjski" }.orEmpty())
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
            notes = "Vir: NHTSA vPIC (brezplačna spletna baza)." +
                r.s("PlantCountry").ifBlank { null }?.let { " Tovarna: ${it.titleCase()}." }.orEmpty(),
            specs = specs(r),
            specsSource = SOURCE,
        )
        val found = listOf(info.make, info.model, info.year?.toString(), info.engine).count { !it.isNullOrBlank() }
        return VinLookup(info, if (found >= 3) "Najdeno v spletni bazi NHTSA." else "Spletna baza NHTSA pozna le del podatkov.")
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
        "Manufacturer" to "Proizvajalec", "VehicleType" to "Vrsta vozila", "BodyClass" to "Karoserija",
        "Series" to "Serija", "Series2" to "Serija 2", "Trim" to "Izvedba", "Trim2" to "Izvedba 2",
        "Doors" to "Število vrat", "Seats" to "Število sedežev", "SeatRows" to "Vrste sedežev",
        "DriveType" to "Pogon", "EngineModel" to "Oznaka motorja", "EngineManufacturer" to "Proizvajalec motorja",
        "EngineConfiguration" to "Razporeditev valjev", "EngineCylinders" to "Število valjev",
        "DisplacementCC" to "Prostornina (ccm)", "DisplacementL" to "Prostornina (l)",
        "EngineKW" to "Moč (kW)", "EngineHP" to "Moč (KM, SAE)", "FuelTypePrimary" to "Gorivo",
        "FuelTypeSecondary" to "Drugo gorivo", "FuelInjectionType" to "Vbrizg goriva", "Turbo" to "Turbo",
        "ValveTrainDesign" to "Krmiljenje ventilov", "OtherEngineInfo" to "Drugo o motorju",
        "ElectrificationLevel" to "Elektrifikacija", "BatteryKWh" to "Baterija (kWh)", "BatteryType" to "Vrsta baterije",
        "TransmissionStyle" to "Menjalnik", "TransmissionSpeeds" to "Število prestav",
        "WheelBaseShort" to "Medosna razdalja (in)", "TrackWidth" to "Kolotek (in)",
        "WheelSizeFront" to "Platišča spredaj (in)", "WheelSizeRear" to "Platišča zadaj (in)",
        "GVWR" to "Največja masa (razred ZDA)", "CurbWeightLB" to "Masa praznega vozila (lb)",
        "BrakeSystemType" to "Zavorni sistem", "ABS" to "ABS", "ESC" to "ESP", "TractionControl" to "Nadzor zdrsa",
        "TPMS" to "Nadzor tlaka v pnevmatikah", "AirBagLocFront" to "Zračne blazine spredaj",
        "AirBagLocSide" to "Stranske zračne blazine", "AirBagLocCurtain" to "Zavese", "AirBagLocKnee" to "Blazine za kolena",
        "SeatBeltsAll" to "Varnostni pasovi", "Pretensioner" to "Zategovalniki pasov",
        "AdaptiveCruiseControl" to "Prilagodljivi tempomat", "ForwardCollisionWarning" to "Opozorilo pred trkom",
        "CIB" to "Samodejno zaviranje v sili", "PedestrianAutomaticEmergencyBraking" to "Zaviranje za pešce",
        "BlindSpotMon" to "Nadzor mrtvega kota", "LaneDepartureWarning" to "Opozorilo za zapustitev pasu",
        "LaneKeepSystem" to "Ohranjanje pasu", "RearCrossTrafficAlert" to "Opozorilo za prečni promet zadaj",
        "RearVisibilitySystem" to "Vzvratna kamera", "ParkAssist" to "Pomoč pri parkiranju",
        "DaytimeRunningLight" to "Dnevne luči", "LowerBeamHeadlampLightSource" to "Žarometi (vir svetlobe)",
        "AdaptiveDrivingBeam" to "Prilagodljive dolge luči", "KeylessIgnition" to "Vžig brez ključa",
        "EntertainmentSystem" to "Infozabavni sistem", "PlantCompanyName" to "Tovarna (podjetje)",
        "PlantCity" to "Tovarna (mesto)", "PlantState" to "Tovarna (regija)", "PlantCountry" to "Tovarna (država)",
        "BasePrice" to "Osnovna cena (USD)", "Note" to "Opomba",
    )

    private fun translate(v: String): String = when (v) {
        "Standard" -> "standardno"
        "Optional" -> "opcijsko"
        "Yes" -> "da"
        "No" -> "ne"
        else -> v
    }

    /** "WheelBaseLong" -> "Wheel base long". */
    private fun words(key: String): String =
        key.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ").lowercase().replaceFirstChar { it.uppercase() }

    private fun fuel(value: String): String = when {
        value.isBlank() -> ""
        value.contains("Diesel", true) -> "dizel"
        value.contains("Gasoline", true) -> "bencin"
        value.contains("Electric", true) -> "elektrika"
        value.contains("Hybrid", true) -> "hibrid"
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
