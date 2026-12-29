package com.muri.carlog.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Manual check against live Wikipedia, skipped unless LIVE_WIKI=1:
 * LIVE_WIKI=1 ./gradlew :carcore:test --tests '*CarPictureLiveTest*', then read carcore/build/live-pictures.txt.
 */
class CarPictureLiveTest {
    @Test
    fun samples() = runBlocking {
        assumeTrue(System.getenv("LIVE_WIKI") == "1")
        val out = StringBuilder()
        val cars = listOf(
            Triple("Škoda", "Octavia Combi", 2017), Triple("Volkswagen", "Golf VII", 2015), Triple("Ford", "Focus", 2019),
            Triple("Renault", "Clio", 2015), Triple("Opel", "Astra", 2017), Triple("Volkswagen", "Passat", 2012),
        )
        for ((make, model, year) in cars) {
            val a = runCatching { WikiCar.lookup(make, model, null, year) }
            out.appendLine("$make $model $year -> ${a.getOrNull()?.title} | ${a.getOrNull()?.imageUrl} ${a.exceptionOrNull()?.message.orEmpty()}")
            delay(6000)
        }
        File("build/live-pictures.txt").writeText(out.toString())
    }
}
