package com.muri.carlog.core

import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * App languages. Texts are written in Slovenian in the code and that text is the key into
 * resources/i18n/strings.tsv, which holds the English, German and Spanish translations.
 * Stored data (spec labels, categories) keeps the Slovenian key and is translated when shown.
 */
enum class Lang(val code: String, val label: String, val locale: Locale, val englishName: String) {
    SL("sl", "Slovenščina", Locale.forLanguageTag("sl-SI"), "Slovenian"),
    EN("en", "English", Locale.forLanguageTag("en-GB"), "English"),
    DE("de", "Deutsch", Locale.forLanguageTag("de-DE"), "German"),
    ES("es", "Español", Locale.forLanguageTag("es-ES"), "Spanish");

    companion object {
        fun of(code: String?): Lang? = entries.firstOrNull { it.code == code }
    }
}

object I18n {
    /** The language texts are shown in. Set at start from the user's setting. */
    @Volatile
    var lang: Lang = Lang.SL

    val locale: Locale get() = lang.locale

    /** The user's setting ("" = follow the phone), with the phone's language as the fallback; English when unsupported. */
    fun resolve(setting: String?, system: Locale = Locale.getDefault()): Lang =
        Lang.of(setting) ?: Lang.of(system.language) ?: Lang.EN

    private val table: Map<String, Array<String>> by lazy { load() }
    private val warned = ConcurrentHashMap.newKeySet<String>()

    /** Slovenian key → translations in Lang order after SL (en, de, es). */
    val keys: Set<String> get() = table.keys

    fun translations(sl: String): List<String>? = table[sl]?.toList()

    fun translate(sl: String, lang: Lang = this.lang): String {
        if (lang == Lang.SL || sl.isEmpty()) return sl
        val row = table[sl] ?: run { warned.add(sl); return sl }
        return row.getOrNull(lang.ordinal - 1)?.takeIf { it.isNotEmpty() }
            ?: row.getOrNull(0)?.takeIf { it.isNotEmpty() }
            ?: sl
    }

    /** Texts asked for that have no translation (for tests and debugging). */
    val missing: Set<String> get() = warned

    private fun load(): Map<String, Array<String>> {
        val stream = I18n::class.java.getResourceAsStream("/i18n/strings.tsv") ?: return emptyMap()
        val out = HashMap<String, Array<String>>(4096)
        stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line in lines) {
                if (line.isEmpty() || line.startsWith("#")) continue
                val cols = line.split('\t').map(::unescape)
                if (cols.size < 2) continue
                out[cols[0]] = Array(Lang.entries.size - 1) { cols.getOrElse(it + 1) { "" } }
            }
        }
        return out
    }

    fun unescape(s: String): String {
        if ('\\' !in s) return s
        val b = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'n' -> b.append('\n'); 't' -> b.append('\t'); '\\' -> b.append('\\')
                    else -> b.append(c).append(s[i + 1])
                }
                i += 2
            } else {
                b.append(c); i++
            }
        }
        return b.toString()
    }

    fun fill(text: String, args: Array<out Any?>): String {
        if (args.isEmpty()) return text
        var out = text
        args.forEachIndexed { i, a -> out = out.replace("{$i}", a?.toString() ?: "") }
        return out
    }

    /** Index of the plural form: Slovenian has four (1, 2, 3-4, other), the others two (1, other). */
    fun pluralIndex(n: Long, lang: Lang = this.lang): Int = when (lang) {
        Lang.SL -> when ((Math.abs(n) % 100).toInt()) { 1 -> 0; 2 -> 1; 3, 4 -> 2; else -> 3 }
        else -> if (Math.abs(n) == 1L) 0 else 1
    }
}

/** The text in the app's language. [sl] is the Slovenian text; {0}, {1} … are replaced with [args]. */
fun tr(sl: String, vararg args: Any?): String = I18n.fill(I18n.translate(sl), args)

/**
 * Plural: [forms] is "one|two|few|other" in Slovenian (e.g. "{0} koda|{0} kodi|{0} kode|{0} kod"),
 * translated as "one|other". {0} is [n]; further args are {1} ….
 */
fun trn(n: Number, forms: String, vararg args: Any?): String {
    val parts = I18n.translate(forms).split('|')
    val text = parts[I18n.pluralIndex(n.toLong()).coerceAtMost(parts.size - 1)]
    return I18n.fill(text, arrayOf(n, *args))
}

/** Marks a Slovenian text for translation without translating it now: it is stored, or translated later with tr(). */
@Suppress("FunctionName")
fun N(sl: String): String = sl

/** A date in the app's language, e.g. "29. 12. 2026", "29 Dec 2026", "29.12.2026", "29/12/2026". */
fun fmt(date: LocalDate): String = when (I18n.lang) {
    Lang.SL -> "${date.dayOfMonth}. ${date.monthValue}. ${date.year}"
    Lang.EN -> date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Lang.EN.locale))
    Lang.DE -> "${date.dayOfMonth}.${date.monthValue}.${date.year}"
    Lang.ES -> "${date.dayOfMonth}/${date.monthValue}/${date.year}"
}

/** A number with the app's grouping and decimal separators. */
fun fmtNum(value: Number, decimals: Int = 0): String =
    if (decimals == 0) String.format(I18n.locale, "%,d", value.toLong())
    else String.format(I18n.locale, "%,.${decimals}f", value.toDouble())
