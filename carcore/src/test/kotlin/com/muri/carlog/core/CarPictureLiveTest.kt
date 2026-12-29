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
        val cars = listOf(
            Triple("Škoda", "Octavia Combi", 2017), Triple("Volkswagen", "Golf VII", 2015), Triple("Ford", "Focus", 2019),
            Triple("Renault", "Clio", 2015), Triple("BMW", "Serija 3", 2013), Triple("Mercedes", "C-razred", 2016),
            Triple("Toyota", "Yaris", 2021), Triple("Peugeot", "308", 2018), Triple("Opel", "Astra", 2017),
            Triple("Volkswagen", "Passat", 2012),
        )
        val out = StringBuilder()
        for ((make, model, year) in cars) {
            val a = runCatching { WikiCar.lookup(make, model, null, year) }
            out.appendLine("$make $model $year -> ${a.getOrNull()?.title} | ${a.getOrNull()?.imageUrl} ${a.exceptionOrNull()?.message.orEmpty()}")
            delay(3000)
        }
        File("build/live-pictures.txt").writeText(out.toString())
    }
}
