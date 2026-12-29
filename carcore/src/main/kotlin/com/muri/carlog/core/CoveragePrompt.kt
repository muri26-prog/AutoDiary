package com.muri.carlog.core

import java.net.URLEncoder
import java.time.LocalDate

/**
 * A question about one policy and one damage, written out for a chat AI in the browser (ChatGPT,
 * Claude): no API key is needed and the user sees and can edit the text before it is sent.
 *
 * Personal data stays out: no policy number, plate, VIN, names, addresses or ID numbers; quotes from
 * the policy text are filtered for them.
 */
object CoveragePrompt {

    /** Web chats cut long links; the full text also goes to the clipboard. */
    const val MAX_URL_CHARS = 6000

    fun build(policy: InsurancePolicy, vehicle: Vehicle?, damage: Damage?, question: String, today: LocalDate): String {
        val profile = SloInsurers.byName(policy.insurer)
        val check = damage?.let { InsuranceCheck.check(policy, it, today) }
        val lines = mutableListOf<String>()
        lines += tr("Imam avtomobilsko zavarovanje in potrebujem oceno, ali polica krije spodnjo škodo. Odgovori v jeziku tega sporočila.")
        lines += ""
        lines += tr("POLICA")
        lines += tr("Zavarovalnica: {0}", policy.insurer.ifBlank { tr("neznana") }) +
            (profile?.underwriter?.let { " (" + tr("zavarovatelj: {0}", it) + ")" } ?: "")
        if (policy.product.isNotBlank()) lines += tr("Produkt: {0}", policy.product)
        vehicle?.let { v -> listOfNotNull(v.title.ifBlank { null }, v.year?.toString(), v.fuel.ifBlank { null }).joinToString(", ").takeIf { it.isNotBlank() }?.let { lines += tr("Vozilo: {0}", it) } }
        if (policy.validFrom != null || policy.validTo != null) {
            lines += tr("Velja: {0} – {1}", policy.validFrom?.let(::fmt) ?: "?", policy.validTo?.let(::fmt) ?: "?")
        }
        policy.premium?.let { lines += tr("Premija: {0}", fmtNum(it, 2) + " " + policy.currency.ifBlank { "EUR" }) }
        if (policy.bonus.isNotBlank()) lines += tr("Bonus / malus: {0}", policy.bonus)
        if (policy.covers.isNotEmpty()) {
            lines += tr("Kritja na polici:")
            policy.covers.forEach { c ->
                lines += "- " + listOfNotNull(
                    c.cover.label + (c.name.takeIf { it.isNotBlank() && !it.equals(c.cover.label, true) }?.let { " ($it)" } ?: ""),
                    c.sumInsured.takeIf { it.isNotBlank() }?.let { tr("vsota {0}", it) },
                    c.deductible.takeIf { it.isNotBlank() }?.let { tr("franšiza {0}", it) },
                    c.notes.takeIf { it.isNotBlank() },
                ).joinToString(", ")
            }
        } else {
            lines += tr("Kritja na polici niso znana.")
        }
        if (policy.exclusions.isNotEmpty()) lines += tr("Izključitve: {0}", policy.exclusions.joinToString("; "))
        if (policy.notes.isNotBlank()) lines += tr("Opombe: {0}", clean(policy.notes, policy))
        lines += ""
        lines += tr("ŠKODA")
        damage?.let { lines += tr("Vrsta: {0}", it.label) }
        if (question.isNotBlank()) lines += tr("Opis: {0}", question.trim())
        lines += tr("Datum: {0}", fmt(today))
        check?.let { lines += tr("Ocena aplikacije po kritjih na polici: {0}", it.verdict.label) }
        val quotes = quotes(policy, damage, question)
        if (quotes.isNotEmpty()) {
            lines += ""
            lines += tr("ODLOMKI IZ POLICE IN POGOJEV")
            quotes.forEach { lines += "\"$it\"" }
        }
        lines += ""
        lines += tr("NALOGA")
        lines += "1. " + (profile?.website?.let { tr("Poišči na spletu ({0}) veljavne splošne in posebne pogoje te zavarovalnice za to vrsto zavarovanja.", it) }
            ?: tr("Poišči na spletu veljavne splošne in posebne pogoje te zavarovalnice za to vrsto zavarovanja."))
        lines += "2. " + tr("Oceni: krito, delno krito, ni krito, plača zavarovalnica povzročitelja ali nejasno.")
        lines += "3. " + tr("Navedi kritje, ki plača, franšizo in kaj plačam sam, ter vpliv na bonus.")
        lines += "4. " + tr("Citiraj odločilni člen pogojev in dodaj povezavo nanj.")
        lines += "5. " + tr("Napiši korake prijave škode, roke in potrebne dokumente.")
        lines += tr("Ne obljubljaj izplačila: o škodi odloči zavarovalnica. Če podatkov ni dovolj, povej, kaj moram preveriti.")
        return lines.joinToString("\n")
    }

    /** A link that opens the chat with [prompt] filled in; too long a prompt is cut at a line end. */
    fun chatUrl(base: String, prompt: String): String {
        var text = prompt
        while (URLEncoder.encode(text, "UTF-8").length > MAX_URL_CHARS && '\n' in text) text = text.substringBeforeLast('\n')
        return base + URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }

    const val CHATGPT = "https://chatgpt.com/?q="
    const val CLAUDE = "https://claude.ai/new?q="

    /** Lines of the policy and its terms about this damage, without personal data, at most 8. */
    fun quotes(policy: InsurancePolicy, damage: Damage?, question: String): List<String> {
        if (policy.text.isBlank()) return emptyList()
        val words = (damage?.words.orEmpty() + question.split(Regex("\\s+")).filter { it.length >= 5 }).distinct()
        return words.asSequence()
            .flatMap { InsuranceCheck.search(policy.text, it).asSequence() }
            .map { clean(it.text, policy) }
            .filter { it.length >= 20 && !PERSONAL.containsMatchIn(InsuranceCheck.fold(it)) }
            .distinct().take(8).map { it.take(400) }.toList()
    }

    private val PERSONAL = Regex("zavarovalec|zavarovanec|lastnik|emso|davcna|naslov|rojen|ime in priimek|versicherungsnehmer|tomador|asegurado|policyholder")

    /** Removes the plate, VIN, policy number and long ID numbers. */
    private fun clean(text: String, policy: InsurancePolicy): String {
        var t = text
        listOf(policy.plate, policy.vin, policy.policyNumber).filter { it.length >= 4 }.forEach { t = t.replace(it, "…", ignoreCase = true) }
        return t.replace(Regex("\\b\\d{8,}\\b"), "…").replace(Regex("\\s+"), " ").trim()
    }
}
