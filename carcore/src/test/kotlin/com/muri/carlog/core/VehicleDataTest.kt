package com.muri.carlog.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class VehicleDataTest {
    private val today = LocalDate.of(2026, 12, 29)

    @Test
    fun vpicReturnsEveryFilledFieldAsSpec() {
        val json = """{"Results":[{"Make":"VOLKSWAGEN","Model":"Golf","ModelYear":"2019","BodyClass":"Hatchback/Liftback/Notchback",
            "Doors":"4","ABS":"Standard","ESC":"Standard","AirBagLocFront":"1st Row (Driver and Passenger)",
            "PlantCity":"WOLFSBURG","PlantCountry":"GERMANY","WheelBaseLong":"","MakeID":"482","NCSAMake":"Volkswagen",
            "ErrorCode":"0","ErrorText":"0 - VIN decoded clean","EngineHP":"147","Turbo":"Yes","CoolingType":"Water",
            "TPMS":"Not Applicable"}]}"""
        val info = VpicClient.parse(json).info!!
        assertEquals(VpicClient.SOURCE, info.specsSource)
        val specs = info.specs.associate { it.label to it.value }
        assertEquals("standardno", specs["ABS"])
        assertEquals("standardno", specs["ESP"])
        assertEquals("4", specs["Število vrat"])
        assertEquals("da", specs["Turbo"])
        assertEquals("WOLFSBURG", specs["Tovarna (mesto)"])
        assertEquals("Water", specs["Cooling type"]) // unknown keys keep an English label
        assertFalse(specs.keys.any { "Error" in it || "ID" in it || it.startsWith("NCSA") })
        assertFalse("Not Applicable is dropped", specs.containsKey("Nadzor tlaka v pnevmatikah"))
        assertFalse(specs.containsKey("Wheel base long"))
        // Known labels come first, in a sensible order.
        assertEquals("Karoserija", info.specs.first().label)
    }

    @Test
    fun parsesCrashTestRatings() {
        val list = """{"Count":2,"Message":"Results returned successfully","Results":[
            {"VehicleDescription":"2015 Volkswagen GOLF 4 DR FWD","VehicleId":9403},
            {"VehicleDescription":"2015 Volkswagen GOLF 2 DR FWD","VehicleId":9404}]}"""
        assertEquals("9403", NhtsaRatings.pickVehicle(Http.json(list)))
        assertNull(NhtsaRatings.pickVehicle(Http.json("""{"Count":0,"Results":[]}""")))
        val detail = """{"Count":1,"Results":[{"VehiclePicture":"https://static.nhtsa.gov/images/vehicles/9403_st0640_046.png",
            "OverallRating":"5","OverallFrontCrashRating":"4","OverallSideCrashRating":"5","RolloverRating":"Not Rated",
            "VehicleDescription":"2015 Volkswagen GOLF 4 DR FWD","VehicleId":9403}]}"""
        val r = NhtsaRatings.parseRating(detail)!!
        assertEquals(5, r.overall)
        assertEquals(4, r.front)
        assertNull(r.rollover)
        assertTrue(r.pictureUrl.startsWith("https://"))
        assertNull(NhtsaRatings.parseRating("""{"Results":[{"OverallRating":"Not Rated"}]}"""))
    }

    @Test
    fun picksWikipediaArticleForTheModel() {
        val search = """{"pages":[{"id":1,"key":"Volkswagen_Group","title":"Volkswagen Group"},
            {"id":2,"key":"Volkswagen_Golf_Mk7","title":"Volkswagen Golf Mk7","thumbnail":{"url":"//upload.wikimedia.org/x.jpg"}}]}"""
        assertEquals("Volkswagen_Golf_Mk7", WikiCar.pickPage(search, "Golf Variant"))
        assertNull(WikiCar.pickPage(search, "Octavia"))
        val summary = """{"type":"standard","title":"Volkswagen Golf Mk7","extract":"The Volkswagen Golf Mk7 is a compact car.",
            "thumbnail":{"source":"https://upload.wikimedia.org/thumb.jpg"},
            "content_urls":{"desktop":{"page":"https://en.wikipedia.org/wiki/Volkswagen_Golf_Mk7"}}}"""
        val a = WikiCar.parseSummary(summary)!!
        assertEquals("Volkswagen Golf Mk7", a.title)
        assertEquals("https://upload.wikimedia.org/thumb.jpg", a.imageUrl)
        assertEquals("https://en.wikipedia.org/wiki/Volkswagen_Golf_Mk7", a.url)
        assertNull(WikiCar.parseSummary("""{"type":"disambiguation","extract":"Golf may refer to"}"""))
    }

    @Test
    fun describesVinPositions() {
        val info = VinDecoder.decode("WVWZZZAUZFW123456", today)
        assertFalse("VW group EU VINs carry the model year", info.yearUncertain)
        val specs = VehicleLookup.offlineSpecs(info).associate { it.label to it.value }
        assertEquals("Golf VII (AU)", specs["Generacija iz kode v VIN"])
        assertEquals("123456", specs["Serijska številka (12.–17. znak)"])
        assertEquals("W", specs["Oznaka tovarne (11. znak)"])
        assertEquals("2015", specs["Modelno leto (10. znak 'F')"])
        assertTrue(specs.getValue("Kontrolna številka (9. znak)").startsWith("ni uporabljena"))

        val ford = VinDecoder.decode("WF0XXXGCDXJR12345", today)
        assertTrue("Ford Europe does not encode the year reliably", ford.yearUncertain)
        assertTrue(VehicleLookup.offlineSpecs(ford).first { it.label.startsWith("Modelno leto") }.value.contains("negotovo"))
    }

    @Test
    fun readsFurtherRegistrationFields() {
        val text = """
            REPUBLIKA SLOVENIJA PROMETNO DOVOLJENJE
            A LJ AB-123
            B 12.03.2015
            D.1 VOLKSWAGEN
            D.2 AU / CRKBX0
            D.3 GOLF
            E WVWZZZAUZFW123456
            F.1 1.830
            G 1395
            J M1
            K e1*2007/46*0623*11
            P.1 1598
            P.2 81
            P.3 DIZEL
            P.5 CRK 123456
            R SIVA
            S.1 5
            T 198
            V.7 106
            V.9 EURO 6
        """.trimIndent()
        val info = OcrParser.parseVehicle(text, today)
        val specs = info.specs.associate { it.label to it.value }
        assertEquals("1830 kg", specs["Največja tehnično dovoljena masa (F.1)"])
        assertEquals("1395 kg", specs["Masa vozila (G)"])
        assertEquals("M1", specs["Kategorija vozila (J)"])
        assertEquals("e1*2007/46*0623*11", specs["Številka homologacije (K)"])
        assertEquals("CRK 123456", specs[OcrParser.ENGINE_LABEL])
        assertEquals("siva", specs["Barva (R)"])
        assertEquals("5", specs["Število sedežev (S.1)"])
        assertEquals("198 km/h", specs["Največja hitrost (T)"])
        assertEquals("106 g/km", specs["CO2 (V.7)"])
        assertEquals("Euro 6", specs["Emisijski razred (V.9)"])
        assertEquals("CRK", info.engineCode)
        assertEquals("Prometno dovoljenje", info.specsSource)
        // The basic fields still work.
        assertEquals(81, info.powerKw)
        assertEquals("WVWZZZAUZFW123456", info.vin)
    }

    @Test
    fun specsLandInTheProfileBySource() {
        val v = Vehicle(make = "VW")
        val fromDoc = VehicleInfo(model = "Golf", specs = listOf(Spec("Barva (R)", "siva")), specsSource = "Prometno dovoljenje")
        val a = fromDoc.applyTo(v, today)
        assertEquals("siva", a.profile!!.value("Barva (R)"))
        // A later lookup only fills empty fields and replaces only its own source.
        val vpic = VehicleInfo(make = "Volkswagen", model = "Jetta", year = 2015, specs = listOf(Spec("ABS", "standardno")), specsSource = "NHTSA vPIC")
        val b = vpic.fillMissing(a, today)
        assertEquals("VW", b.make)
        assertEquals("Golf", b.model)
        assertEquals(2015, b.year)
        assertEquals(2, b.profile!!.specs.size)
        val c = VehicleInfo(specs = listOf(Spec("ESP", "standardno")), specsSource = "NHTSA vPIC").fillMissing(b, today)
        assertEquals(listOf("Barva (R)", "ESP"), c.profile!!.specs.map { it.label })
        // Survives saving.
        assertEquals(c.profile, AppData.decode(AppData(vehicles = listOf(c)).encode()).vehicles.single().profile)
    }

    @Test
    fun readsAiSpecs() {
        val r = CarAi.parseVehicle("""{"make":"Ford","model":"Focus","specs":[{"label":"Emisijski razred","value":"Euro 6d-TEMP"},{"label":"","value":"x"}]}""")
        assertEquals(1, r.specs.size)
        assertEquals("Euro 6d-TEMP", r.specs.single().value)
        assertNotNull(r.specsSource)
    }
}
