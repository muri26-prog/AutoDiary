package com.muri.carlog.core

import java.text.Normalizer
import kotlin.math.roundToInt

/**
 * Reads the result of a web VIN decoder (vindecoder.pl, vindecoderz, carVertical, ...) that the user
 * copied from the browser and pasted into the app. These sites have no free API, so the user opens
 * them and copies the result; we turn "Label: value" text in English, Polish, German or Slovenian
 * into vehicle fields and keep the rest as specs.
 */
object DecoderText {
    val SOURCE = N("Spletni dekoder (prilepljeno)")

    private enum class Field { VIN, MAKE, MODEL, VARIANT, YEAR, ENGINE, ENGINE_CODE, DISPLACEMENT, POWER, FUEL, TRANSMISSION }

    /** Labels, without accents and in lower case. The first match wins, so the longer phrases come first. */
    private val LABELS: List<Pair<String, Field>> = listOf(
        "engine code" to Field.ENGINE_CODE, "kod silnika" to Field.ENGINE_CODE, "oznaczenie silnika" to Field.ENGINE_CODE,
        "motorcode" to Field.ENGINE_CODE, "motorkennbuchstabe" to Field.ENGINE_CODE, "motorkennung" to Field.ENGINE_CODE,
        "oznaka motorja" to Field.ENGINE_CODE,
        "model year" to Field.YEAR, "rok modelowy" to Field.YEAR, "modeljahr" to Field.YEAR, "modelno leto" to Field.YEAR,
        "production year" to Field.YEAR, "rok produkcji" to Field.YEAR, "baujahr" to Field.YEAR, "letnik" to Field.YEAR,
        "year" to Field.YEAR,
        "engine displacement" to Field.DISPLACEMENT, "displacement" to Field.DISPLACEMENT, "pojemnosc" to Field.DISPLACEMENT,
        "hubraum" to Field.DISPLACEMENT, "prostornina" to Field.DISPLACEMENT, "engine capacity" to Field.DISPLACEMENT,
        "engine power" to Field.POWER, "max power" to Field.POWER, "power" to Field.POWER, "moc" to Field.POWER,
        "leistung" to Field.POWER, "moc silnika" to Field.POWER,
        "fuel type" to Field.FUEL, "rodzaj paliwa" to Field.FUEL, "fuel" to Field.FUEL, "paliwo" to Field.FUEL,
        "kraftstoff" to Field.FUEL, "gorivo" to Field.FUEL,
        "skrzynia biegow" to Field.TRANSMISSION, "transmission" to Field.TRANSMISSION, "gearbox" to Field.TRANSMISSION,
        "getriebe" to Field.TRANSMISSION, "menjalnik" to Field.TRANSMISSION, "skrzynia" to Field.TRANSMISSION,
        "engine type" to Field.ENGINE, "typ silnika" to Field.ENGINE, "engine" to Field.ENGINE, "silnik" to Field.ENGINE,
        "motor" to Field.ENGINE,
        "vin" to Field.VIN,
        "make" to Field.MAKE, "marka" to Field.MAKE, "brand" to Field.MAKE, "hersteller" to Field.MAKE, "znamka" to Field.MAKE,
        "model" to Field.MODEL, "modell" to Field.MODEL,
        "generation" to Field.VARIANT, "generacja" to Field.VARIANT, "version" to Field.VARIANT, "wersja" to Field.VARIANT,
        "trim" to Field.VARIANT, "series" to Field.VARIANT, "generacija" to Field.VARIANT, "razlicica" to Field.VARIANT,
    )

    private val KNOWN = LABELS.map { it.first }.toSet()

    /** Words that may follow a label without changing its meaning ("Pojemność skokowa", "Power (kW)"). */
    private val SUFFIXES = setOf("skokowa", "silnika", "type", "typ", "(kw)", "(km)", "(hp)", "(ps)", "(ccm)", "(cm3)", "(l)", "kw", "km", "hp")

    private fun matches(key: String, name: String): Boolean =
        key == name || (key.startsWith("$name ") && key.removePrefix("$name ").trim() in SUFFIXES)

    fun parse(text: String): VehicleInfo {
        val pairs = pairs(text)
        val values = mutableMapOf<Field, String>()
        val specs = mutableListOf<Spec>()
        for ((label, value) in pairs) {
            val key = plain(label)
            val field = LABELS.firstOrNull { (name, _) -> matches(key, name) }?.second
            if (field != null && field !in values) {
                // "Moc (kW): 81" carries the unit in the label.
                values[field] = if (field == Field.POWER || field == Field.DISPLACEMENT) "$value $key" else value
            }
            specs += Spec(label, value)
        }
        val vin = values[Field.VIN]?.let(VinDecoder::normalize)?.takeIf { VinDecoder.decode(it).valid }
            ?: OcrParser.findVin(text).orEmpty()
        return VehicleInfo(
            vin = vin,
            make = values[Field.MAKE].orEmpty(),
            model = values[Field.MODEL].orEmpty(),
            variant = values[Field.VARIANT].orEmpty(),
            year = values[Field.YEAR]?.let { Regex("(19|20)\\d{2}").find(it)?.value?.toInt() },
            engine = values[Field.ENGINE].orEmpty(),
            engineCode = values[Field.ENGINE_CODE]?.uppercase()?.substringBefore(' ')?.takeIf { it.length in 2..8 }.orEmpty(),
            fuel = values[Field.FUEL]?.let(::fuel).orEmpty(),
            powerKw = values[Field.POWER]?.let(::kw),
            displacementCcm = values[Field.DISPLACEMENT]?.let(::ccm),
            transmission = values[Field.TRANSMISSION].orEmpty(),
            specs = specs.distinctBy { it.label.lowercase() },
            specsSource = SOURCE,
            notes = tr("Iz prilepljenega besedila: {0}.", trn(specs.size, "{0} podatek|{0} podatka|{0} podatki|{0} podatkov")),
        )
    }

    /** How many of the main vehicle fields were found (make, model, year, engine ...). */
    fun basicFields(info: VehicleInfo): Int = listOf(
        info.make.isNotBlank(), info.model.isNotBlank(), info.year != null, info.engine.isNotBlank(),
        info.engineCode.isNotBlank(), info.powerKw != null, info.displacementCcm != null, info.fuel.isNotBlank(),
        info.transmission.isNotBlank(),
    ).count { it }

    /**
     * "Label: value", "Label<TAB>value", "Label   value" (columns) or a known label alone on a line
     * with its value on the next line. Long lines and menus are skipped.
     */
    fun pairs(text: String): List<Pair<String, String>> {
        val lines = text.lines().map { it.replace('\u00A0', ' ').trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Pair<String, String>>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val split = Regex("^([^:\\t]{2,40}?)\\s*(?::|\\t|\\s{3,})\\s*(.{1,120})$").find(line)
            if (split != null && line.length <= 160) {
                val label = split.groupValues[1].trim()
                val value = split.groupValues[2].trim()
                if (label.any(Char::isLetter) && !label.startsWith("http") && value.isNotBlank()) out += label to value
            } else if (KNOWN.any { matches(plain(line.trimEnd(':')), it) } && i + 1 < lines.size && lines[i + 1].length <= 80) {
                out += line.trimEnd(':') to lines[i + 1]
                i++
            }
            i++
        }
        return out
    }

    /** Lower case, accents removed: "Pojemność" -> "pojemnosc". */
    private fun plain(s: String): String =
        Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
            .replace('ł', 'l').replace(Regex("\\s+"), " ")

    /** Power in kW from "81 kW", "110 KM", "150 PS" or "147 hp"; kW wins when both are given. */
    fun kw(v: String): Int? {
        val s = v.replace(',', '.')
        Regex("(\\d{2,4}(?:\\.\\d)?)\\s*kw", RegexOption.IGNORE_CASE).find(s)?.let { return it.groupValues[1].toDouble().roundToInt() }
        Regex("(\\d{2,4})\\s*(km|ps|ch|cv)\\b", RegexOption.IGNORE_CASE).find(s)?.let { return (it.groupValues[1].toInt() * 0.7355).roundToInt() }
        Regex("(\\d{2,4})\\s*(hp|bhp)\\b", RegexOption.IGNORE_CASE).find(s)?.let { return (it.groupValues[1].toInt() * 0.7457).roundToInt() }
        // Unit only in the label, e.g. "81 moc (kw)".
        val n = Regex("\\d{2,4}").find(s)?.value?.toInt() ?: return null
        val l = s.lowercase()
        return when {
            "kw" in l -> n
            Regex("\\b(km|ps)\\b").containsMatchIn(l) -> (n * 0.7355).roundToInt()
            Regex("\\b(hp|bhp)\\b").containsMatchIn(l) -> (n * 0.7457).roundToInt()
            else -> null
        }
    }

    /** Displacement in ccm from "1598 ccm", "1 598 cm3" or "1.6 l". */
    fun ccm(v: String): Int? {
        val s = v.lowercase().replace(Regex("(?<=\\d)[ .](?=\\d{3}\\b)"), "")
        Regex("(\\d{3,5})\\s*(cc|ccm|cm3|cm³|cm)?").find(s)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 400..9000 }?.let { return it }
        Regex("(\\d)[.,](\\d)\\s*(l\\b|litr|.*\\(l\\))").find(s)?.let { return it.groupValues[1].toInt() * 1000 + it.groupValues[2].toInt() * 100 }
        return null
    }

    private fun fuel(v: String): String {
        val l = plain(v)
        return when {
            "diesel" in l || "olej nap" in l || "dizel" in l -> "dizel"
            "petrol" in l || "gasoline" in l || "benzyn" in l || "benzin" in l || "bencin" in l -> "bencin"
            "hybrid" in l || "hybryd" in l || "hibrid" in l -> "hibrid"
            "electric" in l || "elektr" in l -> "elektrika"
            "lpg" in l -> "LPG"
            else -> v.trim()
        }
    }
}
