package com.muri.carlog.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class CarPictureTest {
    @Test
    fun englishNames() {
        assertEquals("Škoda Octavia", CarPicture.wikiName("ŠKODA", "Octavia Combi"))
        assertEquals("Volkswagen Golf", CarPicture.wikiName("VW", "Golf VII Variant"))
        assertEquals("Mercedes-Benz C-Class", CarPicture.wikiName("Mercedes", "C-razred"))
        assertEquals("BMW 3 Series", CarPicture.wikiName("BMW", "Serija 3 Touring"))
        assertEquals("Ford Focus", CarPicture.wikiName("Ford", "Focus"))
        assertEquals(7, CarPicture.markHint("Golf VII"))
        assertEquals(8, CarPicture.markHint("Golf Mk8"))
        assertNull(CarPicture.markHint("Octavia Combi"))
    }

    private val octaviaTitles = listOf(
        "Škoda Octavia", "Škoda Octavia (1959)", "Škoda Octavia (1U)", "Škoda Octavia (1Z)", "Škoda Octavia (5E)",
        "Škoda Octavia (NX)", "Škoda Octavia RS", "Škoda Octavia Scout",
    )

    @Test
    fun generationArticles() {
        val gens = CarPicture.generationTitles("Skoda Octavia", octaviaTitles)
        assertEquals(listOf("Škoda Octavia (1959)", "Škoda Octavia (1U)", "Škoda Octavia (1Z)", "Škoda Octavia (5E)", "Škoda Octavia (NX)"), gens)
        val golf = CarPicture.generationTitles(
            "Volkswagen Golf",
            listOf("Volkswagen Golf", "Volkswagen Golf Mk7", "Volkswagen Golf Mk8", "Volkswagen Golf GTI", "Volkswagen Golf Sportsvan"),
        )
        assertEquals(listOf("Volkswagen Golf Mk7", "Volkswagen Golf Mk8"), golf)
    }

    @Test
    fun hintsPointAtTheArticle() {
        val gens = CarPicture.generationTitles("Škoda Octavia", octaviaTitles)
        assertEquals("Škoda Octavia (5E)", CarPicture.pickByHint(gens, "Octavia III (5E)", null))
        assertEquals("Volkswagen Golf Mk7", CarPicture.pickByHint(listOf("Volkswagen Golf Mk6", "Volkswagen Golf Mk7"), null, 7))
        assertEquals(
            "Ford Focus (third generation)",
            CarPicture.pickByHint(listOf("Ford Focus (second generation)", "Ford Focus (third generation)"), null, 3),
        )
        assertNull(CarPicture.pickByHint(gens, null, null))
    }

    @Test
    fun yearPicksTheGeneration() {
        val ranges = mapOf(
            "Škoda Octavia (1Z)" to 2004..2013,
            "Škoda Octavia (5E)" to 2012..2020,
            "Škoda Octavia (NX)" to 2019..2026,
        )
        assertEquals("Škoda Octavia (5E)", CarPicture.pickByYear(2017, ranges))
        assertEquals("Škoda Octavia (5E)", CarPicture.pickByYear(2013, ranges))
        assertEquals("Škoda Octavia (NX)", CarPicture.pickByYear(2020, ranges))
        assertEquals("Škoda Octavia (1Z)", CarPicture.pickByYear(2008, ranges))
        assertNull(CarPicture.pickByYear(1990, ranges))
        val passat = mapOf(
            "Volkswagen Passat (B7)" to 2010..2015,
            "Volkswagen Passat (North America and China)" to 2011..2022,
            "Volkswagen Passat (B8)" to 2014..2023,
        )
        assertEquals("Volkswagen Passat (B7)", CarPicture.pickByYear(2012, passat))
        assertEquals("Volkswagen Passat (North America and China)", CarPicture.pickByYear(2022, passat - "Volkswagen Passat (B8)"))
    }

    @Test
    fun productionField() {
        val infobox = """
            {{Short description|Compact car}}
            {{Infobox automobile
            | name = Škoda Octavia (5E)
            | image = 2017 Skoda Octavia SE TDi 1.6 Front.jpg
            | production = November 2012 – 2020<ref>{{cite web|title=x|access-date=2023-05-01}}</ref>
            | assembly = Mladá Boleslav
            | model_years = 2013–2020
            }}
        """.trimIndent()
        assertEquals(2012..2020, CarPicture.productionYears(infobox, 2026))
        val current = "{{Infobox automobile\n| production = {{plainlist|\n* 2019–present\n}}\n| class = Compact car\n}}"
        assertEquals(2019..2026, CarPicture.productionYears(current, 2026))
        assertNull(CarPicture.productionYears("{{Infobox automobile\n| class = Compact\n}}", 2026))
        val focus = "{{Infobox automobile\n| image = 2018 Ford Focus Titanium X 1.0.jpg\n| production = {{unbulleted list\n" +
            "  | 2018 – November 2025 (Europe)<ref>{{Cite web |title=x |date=2025}}</ref>\n  | 2019–2022 (China)\n}}\n" +
            "| assembly = [[Saarlouis Body and Assembly|Saarlouis]], Germany\n| designer = 2014\n}}"
        assertEquals(2018..2025, CarPicture.productionYears(focus, 2026))
        val inline = "{{Infobox automobile | production = 2009–2015<br />2012–2018 (GTC) | class = Compact 2030 }}"
        assertEquals(2009..2018, CarPicture.productionYears(inline, 2026))
    }

    @Test
    fun prefixSearchAndLeadImage() {
        val search = """{"batchcomplete":true,"query":{"prefixsearch":[{"ns":0,"title":"Škoda Octavia","pageid":1},{"ns":0,"title":"Škoda Octavia (5E)","pageid":2}]}}"""
        assertEquals(listOf("Škoda Octavia", "Škoda Octavia (5E)"), CarPicture.prefixTitles(search))

        val big = Json.parseToJsonElement(
            """{"thumbnail":{"source":"https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Car.jpg/330px-Car.jpg","width":330},
               "originalimage":{"source":"https://upload.wikimedia.org/wikipedia/commons/a/ab/Car.jpg","width":4000}}""",
        ) as JsonObject
        assertEquals("https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Car.jpg/960px-Car.jpg", WikiCar.leadImage(big))
        val small = Json.parseToJsonElement(
            """{"thumbnail":{"source":"https://upload.wikimedia.org/x/thumb/Car.jpg/330px-Car.jpg"},"originalimage":{"source":"https://upload.wikimedia.org/x/Car.jpg","width":800}}""",
        ) as JsonObject
        assertEquals("https://upload.wikimedia.org/x/Car.jpg", WikiCar.leadImage(small))
    }

    @Test
    fun keyFollowsTheModel() {
        val v = Vehicle(make = "Škoda", model = "Octavia", year = 2017)
        assertEquals("škoda|octavia|2017", CarPicture.key(v))
        assertEquals("škoda|octavia|", CarPicture.key(v.copy(year = null)))
    }
}

class CarPictureBatchTest {
    @Test
    fun revisionsAnswer() {
        val text = """{"batchcomplete":true,"query":{"pages":[
            {"pageid":1,"ns":0,"title":"Škoda Octavia (5E)","revisions":[{"slots":{"main":{"contentmodel":"wikitext","content":"{{Infobox automobile\n| production = 2012–2020\n}}"}}}]},
            {"ns":0,"title":"Škoda Octavia (XX)","missing":true}]}}"""
        val pages = CarPicture.pageContents(text)
        assertEquals(1, pages.size)
        assertEquals("Škoda Octavia (5E)", pages[0].first)
        assertEquals(2012..2020, CarPicture.productionYears(pages[0].second, 2026))
    }
}

class CarPictureSectionsTest {
    @Test
    fun picturePerGeneration() {
        val article = """
            {{Infobox automobile
            | name = Renault Clio
            | image = 2019 Renault Clio V front.jpg
            | production = 1990–present
            }}
            == Clio III ==
            {{Infobox automobile
            | image = [[File:Renault Clio III front.jpg]]
            | production = 2005–2014
            }}
            == Clio IV ==
            {{Infobox automobile
            | image = 2013 Renault Clio IV.jpg
            | production = 2012–2019<ref>x 2024</ref>
            }}
            == Clio V ==
            {{Infobox automobile
            | image = 2019 Renault Clio V front.jpg
            | production = 2019–present
            }}
        """.trimIndent()
        val images = CarPicture.generationImages(article, 2026)
        assertEquals(4, images.size)
        assertEquals("Renault Clio III front.jpg", images[1].second)
        assertEquals("2013 Renault Clio IV.jpg", CarPicture.pickImageByYear(2015, images))
        assertEquals("2019 Renault Clio V front.jpg", CarPicture.pickImageByYear(2021, images))
        assertEquals("Renault Clio III front.jpg", CarPicture.pickImageByYear(2008, images))
    }
}
