package app.gahomatherapy.agnihotramitra.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

class AgnihotraTimingCalculatorTest {

    private fun toSeconds(hms: String): Int {
        val parts = hms.split(":")
        return parts[0].toInt() * 3600 + parts[1].toInt() * 60 + parts[2].toInt()
    }

    private fun assertWithinSeconds(
        expectedRise: String,
        expectedSet: String,
        actual: AgnihotraTimingCalculator.DailyTimings,
        maxDiffSec: Int = 2
    ) {
        val actualRise = actual.sunrise ?: error("Expected sunrise $expectedRise, got null")
        val actualSet = actual.sunset ?: error("Expected sunset $expectedSet, got null")
        val diffRise = abs(toSeconds(actualRise) - toSeconds(expectedRise))
        val diffSet = abs(toSeconds(actualSet) - toSeconds(expectedSet))
        assertTrue("Sunrise $actualRise vs expected $expectedRise (diff=${diffRise}s)", diffRise <= maxDiffSec)
        assertTrue("Sunset $actualSet vs expected $expectedSet (diff=${diffSet}s)", diffSet <= maxDiffSec)
    }

    @Test
    fun matchesHomatherapieForBudhanwadaAcross12Months() {
        val zone = ZoneId.of("Asia/Kolkata")
        val lat = 23.1292
        val lon = 78.6432

        val samples = listOf(
            Triple(LocalDate.of(2027, 1, 15), "07:02:45", "17:46:48"),
            Triple(LocalDate.of(2027, 2, 15), "06:51:52", "18:07:32"),
            Triple(LocalDate.of(2027, 3, 15), "06:28:29", "18:20:49"),
            Triple(LocalDate.of(2027, 4, 15), "05:59:04", "18:32:27"),
            Triple(LocalDate.of(2027, 5, 15), "05:38:27", "18:45:26"),
            Triple(LocalDate.of(2027, 6, 15), "05:33:27", "18:58:21"),
            Triple(LocalDate.of(2027, 7, 15), "05:42:29", "19:00:11"),
            Triple(LocalDate.of(2027, 8, 15), "05:55:20", "18:44:27"),
            Triple(LocalDate.of(2027, 9, 15), "06:05:28", "18:15:50"),
            Triple(LocalDate.of(2027, 10, 15), "06:15:47", "17:46:33"),
            Triple(LocalDate.of(2027, 11, 15), "06:32:33", "17:27:07"),
            Triple(LocalDate.of(2027, 12, 15), "06:52:32", "17:28:06")
        )

        for ((date, rise, set) in samples) {
            val actual = AgnihotraTimingCalculator.calculateForDate(date, lat, lon, zone)
            assertWithinSeconds(rise, set, actual, maxDiffSec = 1)
        }
    }

    @Test
    fun handlesDstTransitionsAndGlobalLongitudes() {
        // Berlin EU DST spring forward
        assertWithinSeconds(
            "05:58:51", "18:25:53",
            AgnihotraTimingCalculator.calculateForDate(LocalDate.of(2027, 3, 27), 52.5200, 13.4050, ZoneId.of("Europe/Berlin")),
            maxDiffSec = 1
        )
        assertWithinSeconds(
            "06:56:30", "19:27:38",
            AgnihotraTimingCalculator.calculateForDate(LocalDate.of(2027, 3, 28), 52.5200, 13.4050, ZoneId.of("Europe/Berlin")),
            maxDiffSec = 1
        )

        // New York US DST fall back
        assertWithinSeconds(
            "07:36:47", "17:42:05",
            AgnihotraTimingCalculator.calculateForDate(LocalDate.of(2027, 11, 6), 40.7128, -74.0060, ZoneId.of("America/New_York")),
            maxDiffSec = 1
        )
        assertWithinSeconds(
            "06:37:58", "16:41:00",
            AgnihotraTimingCalculator.calculateForDate(LocalDate.of(2027, 11, 7), 40.7128, -74.0060, ZoneId.of("America/New_York")),
            maxDiffSec = 1
        )

        // Sydney Southern Hemisphere DST
        assertWithinSeconds(
            "07:12:24", "18:44:22",
            AgnihotraTimingCalculator.calculateForDate(LocalDate.of(2027, 4, 3), -33.8688, 151.2093, ZoneId.of("Australia/Sydney")),
            maxDiffSec = 1
        )
        assertWithinSeconds(
            "06:13:09", "17:43:03",
            AgnihotraTimingCalculator.calculateForDate(LocalDate.of(2027, 4, 4), -33.8688, 151.2093, ZoneId.of("Australia/Sydney")),
            maxDiffSec = 1
        )

        // Auckland UTC+12 near Date Line
        assertWithinSeconds(
            "07:38:12", "17:06:39",
            AgnihotraTimingCalculator.calculateForDate(LocalDate.of(2027, 6, 20), -36.85, 174.76, ZoneId.of("Pacific/Auckland")),
            maxDiffSec = 1
        )
    }

    @Test
    fun handlesPolarMidnightSunAndGenerate301DaysCount() {
        val polar = AgnihotraTimingCalculator.calculateForDate(
            LocalDate.of(2027, 6, 21),
            70.0,
            25.0,
            ZoneId.of("Europe/Oslo")
        )
        assertNull(polar.sunrise)
        assertNull(polar.sunset)

        val entries = AgnihotraTimingCalculator.generate301Days(
            locationId = 1,
            lat = 23.1292,
            lon = 78.6432,
            timezoneId = "Asia/Kolkata",
            startDate = LocalDate.of(2027, 1, 1)
        )
        assertEquals(301, entries.size)
        assertEquals("01.01.2027", entries.first().date)
        assertEquals("28.10.2027", entries.last().date)

        val fullYearEntries = AgnihotraTimingCalculator.generateFullYearDays(
            locationId = 1,
            lat = 23.1292,
            lon = 78.6432,
            timezoneId = "Asia/Kolkata",
            baseDate = LocalDate.of(2027, 1, 1)
        )
        assertEquals(368, fullYearEntries.size)
        assertEquals("31.12.2026", fullYearEntries.first().date)
        assertEquals("02.01.2028", fullYearEntries.last().date)
    }

    @Test
    fun generatesCompleteTimetablesForScreenshotLocations() {
        val baseDate = LocalDate.of(2026, 12, 22)
        val locations = listOf(
            Triple("MP_78.6370_23.1314", 23.1314, 78.6370),
            Triple("Kalyan_73.1217_19.2633", 19.2633, 73.1217)
        )
        for ((label, lat, lon) in locations) {
            val entries = AgnihotraTimingCalculator.generateFullYearDays(
                locationId = 1,
                lat = lat,
                lon = lon,
                timezoneId = "Asia/Kolkata",
                baseDate = baseDate
            )
            assertEquals("$label entry count", 368, entries.size)
            val dateMap = entries.associateBy { it.date }
            val today = dateMap["22.12.2026"] ?: error("$label missing today 22.12.2026")
            val plus7 = dateMap["29.12.2026"] ?: error("$label missing today+7 29.12.2026")
            assertTrue("$label sunrise valid", QuerytoAPI.isValidTime(today.sunrise, isSunrise = true))
            assertTrue("$label sunset valid", QuerytoAPI.isValidTime(today.sunset, isSunrise = false))
            assertTrue("$label +7 sunrise valid", QuerytoAPI.isValidTime(plus7.sunrise, isSunrise = true))
            assertTrue("$label +7 sunset valid", QuerytoAPI.isValidTime(plus7.sunset, isSunrise = false))
        }
    }
}
