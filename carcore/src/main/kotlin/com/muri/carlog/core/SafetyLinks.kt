package com.muri.carlog.core

import java.net.URLEncoder

/** A web page to open in the browser, with what it is for. */
data class WebLink(val group: String, val title: String, val url: String)

/**
 * Free sources that have no open API (forums, EU/German recall databases, TÜV/ADAC reliability
 * reports): the app opens a ready-made search in the browser instead of copying their content.
 */
object SafetyLinks {
    fun forVehicle(v: Vehicle): List<WebLink> {
        val make = v.make.substringBefore(" (").trim()
        val model = v.model.trim()
        val name = listOf(make, model).filter { it.isNotBlank() }.joinToString(" ")
        if (name.isBlank()) return emptyList()
        val year = (v.year ?: v.firstRegistration?.year)?.toString().orEmpty()
        val engine = v.engineCode.ifBlank { v.engine }.trim()
        val withEngine = listOf("\"$name\"", engine).filter { it.isNotBlank() }.joinToString(" ")

        val recalls = tr("Odpoklici in tovarniške napake")
        val issues = tr("Znane težave na forumih")
        val reliability = tr("Zanesljivost (statistike)")
        return buildList {
            add(WebLink(recalls, tr("Proizvajalec: preverjanje odpoklica po VIN"), google("$make recall check VIN odpoklic")))
            add(WebLink(recalls, tr("EU Safety Gate (odpoklici v EU)"), google("site:ec.europa.eu safety-gate $name")))
            add(WebLink(recalls, tr("KBA Rückrufe (Nemčija)"), google("KBA Rückruf $name $year")))
            add(WebLink(issues, tr("Slovenski forumi"), google(tr("{0} težave okvara km forum", withEngine))))
            add(WebLink(issues, tr("Nemški forumi (motor-talk)"), google("site:motor-talk.de $withEngine Probleme km")))
            add(WebLink(issues, "Reddit", google("site:reddit.com $withEngine problems miles")))
            if (make.isNotBlank() && model.isNotBlank()) {
                add(
                    WebLink(
                        issues, tr("CarComplaints (ZDA)"),
                        "https://www.carcomplaints.com/${path(make)}/${path(model.substringBefore(' '))}/" + (if (year.isNotBlank()) "$year/" else ""),
                    ),
                )
            }
            add(WebLink(reliability, tr("TÜV Report (napake na tehničnem pregledu)"), google("TÜV Report $name Mängel")))
            add(WebLink(reliability, tr("ADAC statistika okvar"), google("ADAC Pannenstatistik $name")))
        }
    }

    private fun google(q: String) = "https://www.google.com/search?q=" + URLEncoder.encode(q.trim(), "UTF-8")

    private fun path(s: String) = URLEncoder.encode(s.replace(' ', '_'), "UTF-8")
}
