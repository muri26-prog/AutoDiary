package com.muri.carlog.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Runs only with LIVE_WIKI=1: prints which article and picture each sample car gets. */
class CarPictureLiveTest {
    @Test
    fun samples() = runBlocking {
        assumeTrue(System.getenv("LIVE_WIKI") == "1")
        val out = StringBuilder()
        val api = "https://en.wikipedia.org/w/api.php?format=json&formatversion=2"
        for (t in listOf("Ford Focus (fourth generation)", "Opel Astra")) {
            val text = Http.get("$api&action=query&prop=revisions&rvprop=content&rvslots=main&redirects=1&titles=${Http.enc(t)}")
            val content = CarPicture.pageContents(text).firstOrNull()?.second.orEmpty()
            out.appendLine("DIAG $t length=${content.length} start=${content.take(200).replace("\n", "\\n")}")
            Regex("(?m)^.*(production|model_years|Infobox|\\| *image).*$").findAll(content).take(40).forEach { out.appendLine("DIAG   ${it.value.take(160)}") }
            out.appendLine("DIAG $t images=${CarPicture.generationImages(content, 2026)}")
            delay(3000)
        }
        val titles = CarPicture.prefixTitles(Http.get("$api&action=query&list=prefixsearch&pslimit=30&pssearch=Opel%20Astra"))
        out.appendLine("DIAG Opel Astra titles=$titles")
        File("build/live-pictures.txt").writeText(out.toString())
    }
}
