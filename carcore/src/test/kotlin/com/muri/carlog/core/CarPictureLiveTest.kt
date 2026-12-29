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
        out.appendLine("DIAG clio titles=" + CarPicture.prefixTitles(Http.get("$api&action=query&list=prefixsearch&pslimit=30&pssearch=Renault%20Clio")))
        delay(3000)
        val clio = CarPicture.pageContents(Http.get("$api&action=query&prop=revisions&rvprop=content&rvslots=main&redirects=1&titles=Renault%20Clio")).firstOrNull()?.second.orEmpty()
        out.appendLine("DIAG clio images=" + CarPicture.generationImages(clio, 2026))
        Regex("(?m)^.*(production|Infobox|\\{\\{Main).*$").findAll(clio).take(30).forEach { out.appendLine("DIAG   ${it.value.take(150)}") }
        delay(6000)
        val cars = listOf(
            Triple("Renault", "Clio", 2015), Triple("Volkswagen", "Passat", 2012), Triple("Volkswagen", "Golf VII", 2015),
        )
        for ((make, model, year) in cars) {
            val a = runCatching { WikiCar.lookup(make, model, null, year) }
            out.appendLine("$make $model $year -> ${a.getOrNull()?.title} | ${a.getOrNull()?.imageUrl} ${a.exceptionOrNull()?.message.orEmpty()}")
            delay(6000)
        }
        File("build/live-pictures.txt").writeText(out.toString())
    }
}
